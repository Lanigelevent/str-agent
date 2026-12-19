# STR Agent · 确定性溯源门禁数据分析 Agent

![License](https://img.shields.io/badge/license-Apache--2.0-blue)
![CI](https://github.com/Lanigelevent/str-agent/actions/workflows/ci.yml/badge.svg)
![JDK](https://img.shields.io/badge/JDK-17%2B-blue)
![MCP](https://img.shields.io/badge/MCP-2026--07--28-green)

[简体中文](README.md) | [English](README.en.md)

## 项目简介

把「手工导入数据 → 清洗 → 算指标 → 编报告」这一整条分析报告流水线交给一次工具调用：选好数据、点一次 `generate_report`，中文分析报告自动生成，且每一个数字都可回溯到原始行。

技术上它是一个纯 agent 插件：核心是零 UI 的 JVM 插件库，经参考宿主装配成无头 MCP 服务器（stdio / HTTP 双传输），即插即用进任何 MCP 客户端。只有数字由代码审计、报告由模型写；SQL 由调用方提供。

能力边界（务必先读）：本项目不做自带 UI / 安装包（AD-020）、不做自然语言转 SQL（AD-013/AD-024）、不做任意 Python/pandas 执行平台、不做 SaaS / 多租户；网络型 `web_search` / `web_fetch` 不进对外工具面。它做的是：数据 → 确定性门禁 → 中文报告。报告质量结论需要你自己核对，本页不替你背书。

| 关键事实 | 值 |
|---|---|
| 平台 | JVM 17+（Windows 实测；Linux + JDK 17 容器已实测；macOS 未实测）。纯 JVM 模块，无 Android / GUI 依赖 |
| 依赖 | 编译/运行必需 JDK 17；构建用仓库自带 Gradle Wrapper 9.7.1（SHA-256 固定）；运行时 core / str-agent 零三方依赖，宿主模块含 PDFBox 与 Batik，tier-2 用 DuckDB JDBC；仅门禁脚本需 Python 3 |
| 网络 | 工具自身不主动联网；HTTP 默认只绑 `127.0.0.1:7787`（Bearer）。出站仅有你配置的 LLM 端点、vision 接口、对象存储只读导入（可选）、OTel 导出（可选）、报告链内部 `web_search` |
| 许可 | Apache-2.0（两端一致，见「许可证」节） |

## 目录

- [项目简介](#项目简介)
- [适用场景](#适用场景)
- [核心功能](#核心功能)
- [安装与运行](#安装与运行)
- [配置说明](#配置说明)
- [使用示例](#使用示例)
- [目录结构](#目录结构)
- [测试](#测试)
- [贡献指南](#贡献指南)
- [许可证](#许可证)

## 适用场景

- 把 CSV / Excel 等数据导入后，生成带数字溯源的中文分析报告。
- 需要每个结论数字都能回溯到原始行、每次分析可重放复核的场景。
- 在 MCP 客户端（Claude Desktop 等）中以 stdio 或 HTTP 方式调用数据分析能力。
- 内网 / 离线环境：HTTP 默认只绑回环，OTel 未配即零出站。

不适用：

- 自带 UI 的桌面应用或安装包；自然语言转 SQL；任意 Python/pandas 执行平台。
- SaaS / 多租户 / 高可用；多并发作业（Tasks 只在进程内有界保存，重启即丢）。
- 期望「结论正确性由门禁保证」——门禁只保证数字可溯源，不保证观点正确。

## 核心功能

| 能力 | 说明 | 入口 |
|---|---|---|
| 数据契约（4 条） | `stragent_import_table` / `stragent_column_profile` / `stragent_group_aggregate` / `stragent_list_rows`，跨语言金标逐字段对拍 | MCP `tools/call` |
| 报告生成 | 数据 → 确定性门禁 → 中文报告；每个数字落进 `allowed_numbers` 白名单 | `stragent_generate_report` |
| 数字溯源与算式复核 | `verifyReport` 纯代码审计：白名单外的数字判「未溯源」，算式复核通过且操作数有依据才授权 | `core/verify` |
| 溯源清单 | 每次工具调用留痕（参数 + 结果哈希 + 数据集哈希），可当场重放 | `stragent_provenance` |
| 双轨数据层 | tier-1 内存引擎（≤ 10,000 行，报告路径恒走此档）；tier-2 DuckDB 列式引擎只服务探索与中间聚合 | `engine-duckdb/`；`engine-parity` 逐样本对拍 |
| 报告导出 | `.xlsx` / `.docx` / `.pdf` / `.pptx` / 离线 `.html` | 报告工具 |
| 独立方案审阅 | docx/pdf/xlsx/pptx/图片/链接 → 固定 7 段报告；覆盖图表、公式、合并单元格、隐藏内容、批注/修订、规范对照、联网核实与数字溯源 | `stragent_review_document` |
| 对话前置路由 | 四类意图（审阅/分析/追问/咨询）+ 歧义模型识别 + 一次提示词强化 + 低置信澄清 + 手机/语音/表格呈现约束 | `stragent_route_intent` |
| 人机交互 | 两轮 elicitation（表单 → 校验 → 再问）；无通道立刻返回 `cancel` | `stragent_elicit_input` |
| 进度与流式 | `_meta.progressToken` 进度帧；`Accept: text/event-stream` 走 SSE；正文逐 token 重组 | MCP 请求头/`_meta` |

### 已知限制

| 限制 | 含义 | 怎么核 |
|---|---|---|
| 数字门禁非语义门禁 | `verifyReport` 只判数字与算式溯源；观点对错靠粗粒度启发式，复杂句式可能漏过 | `:core:test --tests "com.stragent.core.verify.*"` |
| 审阅是基线不是签批 | 方案审阅用确定性规则 + 结构化解析；PDF 表格为启发式，图表趋势线/多轴配对、图片读数与规范解释仍需人工复核 | `:core:test --tests "com.stragent.core.review.*"` / `:host:test --tests "com.stragent.host.Review*"` |
| 报告口径 = 样本口径 | > 1 万行的大文件报告基于确定性系统抽样，数字代表样本而非全量 | 导入回执的 `rows` / `analyzedRows` / `sampling.fingerprint` |
| i18n 不完整 | 模型面（工具描述 / 回执 / prompt）刻意 zh-first；`messages_en` 仅覆盖框架性键 | `core/src/main/resources/i18n/messages_en.properties` |
| tier-2 只服务探索 | 百万行以上大字段无法在线报告；报告恒 tier-1 | `bench:benchmark` 的 `engine-parity` |
| 远程鉴权无真实 IdP 互操作 | OAuth 2.1 只测过 RS256 自建桩；远程绑定未配 issuer 拒绝启动（fail-closed） | `OAuthResourceServerTest` / `T146RemoteFailClosedTest` |
| 单 runner 单并发、CI 非沙箱 | 作业以 runner 用户权限执行，能读该用户全部文件 | 仓库与实例保持私有 |
| macOS 未实测 | Linux 已实测通过；macOS 无覆盖 | 在目标平台跑全量门禁 |
| 任务恢复为句柄级 | 重启后终态任务句柄可取，非终态转 failed（不续跑）；落盘 best-effort | `McpTaskStorePersistenceTest` |
| 双端许可证历史差异（已解决） | 2026-12-03 裁定统一 Apache-2.0；2026-12-07 已用 Apache-2.0 全文替换 内部 Git 服务 端旧专有 `LICENSE.txt`，两端一致 | 见「许可证」节 |

## 安装与运行

### 环境要求

| 项 | 要求 |
|---|---|
| JDK | 17+，设置 `JAVA_HOME` |
| 构建 | 仓库自带 Gradle Wrapper 9.7.1，无需预装 Gradle；首次构建需联网拉依赖 |
| 控制台 | Windows 先 `chcp 65001`，否则中文横幅与回包乱码（服务端数据本身是 UTF-8） |
| Python | 3.x，仅门禁脚本需要；产品运行不需要 |
| Docker | 仅容器方式需要 |

### 路线 A：HTTP 长驻服务（推荐）

```cmd
gradlew.bat :host:installDist
set STRAGENT_HOME=%USERPROFILE%\.str-agent
host\build\install\str-agent-mcp\bin\str-agent-mcp.bat
```

预期横幅（节选；指纹每次安装不同）：

```text
Str Agent · 纯 agent 插件宿主已启动
  MCP 桥  ：http://127.0.0.1:7787/mcp （Bearer 鉴权）
  MCP Token：鉴权已开启（指纹 xxxxxxxx；完整值用 --token 查看）
```

另开窗口取 token（只打印 32 位十六进制值）：

```cmd
host\build\install\str-agent-mcp\bin\str-agent-mcp.bat token
```

### 路线 B：stdio（宿主拉起，无 token）

MCP 客户端把服务器命令配成 `host\build\install\str-agent-mcp\bin\str-agent-mcp.bat --transport stdio` 即可；进程边界即信任边界，不需要 Bearer。

### 路线 C：容器（HTTP 传输）

```cmd
STRAGENT_OAUTH_ISSUER=https://idp.example.com docker compose up -d --build
```

拿到 JWT 后请求与路线 A 同形（`http://127.0.0.1:7787/mcp`，`Authorization: Bearer <JWT>`）；数据卷为 `str-agent-data`。容器内 `STRAGENT_HTTP_BIND=0.0.0.0` 由 compose 固定。compose 未设 `STRAGENT_OAUTH_ISSUER` 时 `up` 在启动前直接报错退出；启用 OAuth 后静态 Bearer token 失效。

## 配置说明

### 数据落点（`STRAGENT_HOME`，默认 `~/.str-agent`）

| 位置 | 存放内容 | 能否删除 |
|---|---|---|
| `<home>/kv/` | 数据集（内容指纹键，单集 32MB 上限）、用户指标、语义层与会话记忆 | 删了 = 清空已持久化数据集与指标 |
| `<home>/checkpoints/` | 阶段断点（原子 rename，POSIX 600） | 删了 = 放弃未完成任务续跑 |
| `<home>/prefs.properties` | 偏好（含 MCP token、`llm.nativeTools`、`agent.checkpoint`） | 删了 = 重新生成 token；明文 key 禁止落此文件 |
| `<home>/api-key` | LLM API Key（可选） | 只走环境变量或密钥文件，绝不入库 |
| `<home>/logs/` | 运行日志 | 可删 |
| `<home>/tasks.jsonl` | 任务句柄落盘（best-effort） | 删了 = 放弃句柄恢复 |

### 环境变量

| 变量 | 取值 / 默认 | 何时设置 |
|---|---|---|
| `STRAGENT_HOME` | `~/.str-agent` | 改数据/日志落点；Docker 用 `str-agent-data` 卷 |
| `STRAGENT_HTTP_BIND` | `127.0.0.1` | 需要局域网/容器可达时；远程绑定必须同时配 `STRAGENT_OAUTH_ISSUER`，否则拒绝启动 |
| `STRAGENT_API_KEY` | 无默认 | 报告链调用你的 LLM 端点 |
| `STRAGENT_SANDBOX` | 默认关 | 开启 = 允许任意 Python 代码（等同 RCE 授权）；只在信任调用方时开 |
| `STRAGENT_OAUTH_ISSUER` | 默认关 | 远程绑定切 OAuth 2.1 资源服务器（仅 RS256） |
| `STRAGENT_OTEL_FILE` | 无默认 | 无收集器时把追踪落本地 JSONL |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | 无默认 | 配了才导出 traces/metrics/logs |
| `STRAGENT_BENCH_EXTERNAL_DIR` | 无默认 | 外部 SQL 基准数据目录（缺数据显式 SKIP） |
| `STRAGENT_VISION_MODEL` / `STRAGENT_VISION_BASE_URL` | 无默认 | ChartQAPro 视觉评测的模型名/地址覆盖 |
| `llm.nativeTools`（prefs） | 默认 off | 设 `on` 启用原生 function calling（400 自动回落纯文本） |
| `agent.checkpoint`（prefs） | 默认 on | 设 `off` 关闭断点续跑 |

### 安全约束

- HTTP `/mcp` 与 `/events` 强制 Bearer（token = CSPRNG 128-bit / 32 hex，常量时间比较，横幅只打 8 hex 指纹）。
- 监听非回环地址必须显式 `STRAGENT_HTTP_BIND=0.0.0.0` 且配 `STRAGENT_OAUTH_ISSUER`；远程绑定默认 10 req/s（burst 20）。
- 写盘受白名单与 `STRAGENT_HOME` 约束；xlsx/ods/docx 解压总量上限 256MB（超出按疑似压缩炸弹失败）。
- SQL 只读：仅允许单条 SELECT / WITH + 5 万行上限 + 5s 看门狗；硬保证是数据库只读账号。
- Python 沙箱默认关闭；开启后等同 RCE 授权，不是 OS 级隔离。
- 出站 LLM 流量可选 PII 盾（`STRAGENT_PII_SHIELD=1`）；溯源清单密码字段脱敏为 `***`。

## 使用示例

**示例 1：列工具（无需 initialize）**

```json
{"jsonrpc":"2.0","id":1,"method":"tools/list"}
```

```cmd
curl -s -H "Authorization: Bearer <token>" -H "Content-Type: application/json; charset=utf-8" --data-binary @req.json http://127.0.0.1:7787/mcp
```

预期：`result.tools` 为当前形态条数（以 `--list-tools` 现取为准），首项为 `stragent_import_table`。协议 `2026-07-28` 是无状态核心，`tools/list` / `tools/call` 不依赖 `initialize`。

**示例 2：导入 4 行 CSV**

```json
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"stragent_import_table","arguments":{"name":"quickstart","csv":"门店,品类,销售额,数量\n东店,A,1200,10\n西店,A,800,8\n东店,B,500,5\n西店,B,700,6"}}}
```

预期：`datasetId` 为内容指纹（同一份 CSV 重复导入返回同一个 id），`rows` 4，`persisted` true。请求体必须是 UTF-8；GBK 字节照样返回 200，但列名会存成乱码，随后聚合才报「维度列不存在」。

**示例 3：分组聚合并回看原始行**

```json
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"stragent_get_group_aggregate","arguments":{"datasetId":"<datasetId>","dimension":"门店","metric":"销售额","mode":"sum"}}}
```

预期：`total` 2，`items` = 东店 1700（share 0.53125）/ 西店 1500（share 0.46875）；声明了 `outputSchema` 的工具双发 `structuredContent` 与文本结果。`stragent_list_rows` 可用 `sourceRow` 回链原始行。

## 目录结构

```text
core/           分析逻辑唯一真值源（csv / dataset / brief / report / ai / verify / engine）
                纯 Kotlin，零三方依赖，禁止 android.*
str-agent/      Agent 引擎插件本体：工具集、编辑部条线、插件形态
data/           适配层：文件仓库 / HTTP LLM / 偏好 / MCP 桥 / 工具注册
engine-duckdb/  tier-2 列式引擎（DuckDB）
bench/          评测基座 + perf / concurrency 回归门 + coverage 基线
host/           参考宿主 + 无头 MCP 桥进程
fixtures/       金标（随仓 vendoring，禁止手改数值，LF 锁定）
docs/           日常文档：INDEX + 8 份（ARCHITECTURE / DECISIONS / OPERATIONS / USAGE / TESTING / CONTRIBUTING / TROUBLESHOOTING）+ MIGRATION
records/        追加型记录原文（CHANGELOG / D4 进度 / D7 任务 / D8 记忆 / 旧 docs 归档）
scripts/        门禁脚本（lint / check-docs / coverage-gate / gen-report-libs / secret-scan / publish …）
registry/       MCP Registry 发布口径
.内部 Git 服务/workflows   CI 定义（本端）；GitHub 端另有 ci.yml / heavy-gates.yml
```

依赖方向单向：`host → data → str-agent → core`；`bench` / `engine-duckdb` → `core` 为旁路（AD-011 / C-02，`./gradlew apiCheck` 判公开面漂移）。

文档入口：[docs/INDEX.md](docs/INDEX.md)（唯一导航、权威映射、取数命令）；历史与证据：[records/INDEX.md](records/INDEX.md)（原文冻结，历史链接豁免）。

## 测试

```cmd
:: 全量测试（六模块）
gradlew.bat cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test --no-daemon
gradlew.bat :bench:benchmark

:: 覆盖率门禁（JaCoCo 需显式 -Pcoverage）
gradlew.bat test jacocoTestReport -Pcoverage
python scripts/coverage-gate.py

:: 静态 + 文档 + 生成物 + 公开面兼容
python scripts/lint.py
python scripts/check-docs.py
python scripts/gen-report-libs.py --check
python scripts/make-pptx-template.py --check
gradlew.bat apiCheck

:: secrets 全历史扫描
python scripts/secret-scan.py --self-test
python scripts/secret-scan.py
```

| 项 | 说明 |
|---|---|
| 通过判据 | Gradle 失败 = 1；`lint.py` / `check-docs.py` / `coverage-gate.py` 失败 = 1；外部基准无数据显式 SKIP 退出 0（评分卡不含通过数，不可读成通过） |
| CI（内部 Git 服务） | `.内部 Git 服务/workflows/smoke.yml`：smoke 探针 + build-gate 两 job，push/PR/手动同跑 |
| CI（GitHub） | `.github/workflows/ci.yml` + `heavy-gates.yml`；徽章即 ci.yml |
| 未覆盖 | 真实模型报告质量（opt-in `STRAGENT_REAL_LLM_KEY=... ./gradlew :host:realLlmTest --rerun`）、校验器变异测试（`python scripts/mutation-verify.py`，改 `core/verify` 后必跑）、外部基准、Docker 镜像、macOS |

三条红线：手改生成文件（`ReportLibData.kt` 等）→ `--check` 立红；改公开面不 `apiDump` → `apiCheck` 红；密钥/token 入库 → `secret-scan.py` 红。

## 贡献指南

- 分支/提交信息：`feat|fix|test|docs|bench: 一句话（T-xxx）`，含改了什么 / 为什么 / 怎么验证三要素。
- `git add <显式路径>`，禁止 `git add -A`；提交前 `git status` 核对暂存清单。
- PR 接收：附相关测试与门禁实测输出；新门禁配「故意造 FAIL」的负控证据。
- 提问与缺陷：仓库 Issue（内部 Git 服务 端渠道见根 `SECURITY.md`；敏感披露标题加 `[security]` 前缀并留空细节）。
- 协作行为与安全：GitHub 端 `CODE_OF_CONDUCT.md`（公开端文件，本端无此文件，纯文本提及）；安全政策两端均为根 `SECURITY.md`。
- 贡献指南入口按端区分（纯文本，不做跨端链接）：内部 Git 服务 端 `docs/CONTRIBUTING.md`；GitHub 端 `CONTRIBUTING.md`。
- 接手顺序：[docs/INDEX.md](docs/INDEX.md) → [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md) → 数值现取（[docs/INDEX.md](docs/INDEX.md) §6）→ 待办（[records/D7-tasks.md](records/D7-tasks.md)）→ 运维（[docs/OPERATIONS.md](docs/OPERATIONS.md)）。
- 惠及发版的仓规：公开面变更必 `apiDump`；生成文件必 `--write`；金标必 LF；依赖升级只走 ADR 显式授权批（AD-047）；推送需显式授权。

## 许可证

**Apache License 2.0**（2026-12-03 裁定两端统一授权，含专利授权条款）：允许在遵守许可证条款（保留版权与许可声明、标明修改）的前提下使用、修改与分发。

- 两端根目录均为 Apache-2.0 全文（2026-12-07 完成 内部 Git 服务 端替换，旧专有 `LICENSE.txt` 已删除，见 `records/D4-progress-log.md` P-288）。
- 第三方运行时依赖各自遵循其原始许可（kotlinx-* Apache-2.0、DuckDB JDBC MIT、PDFBox Apache-2.0、Batik Apache-2.0，见 [docs/DECISIONS.md](docs/DECISIONS.md) AD-004/AD-040/AD-042/AD-043）；测试数据集来源与许可分类见 GitHub 端 `FIXTURES.md`（公开端文件，本端无此文件，纯文本提及）。