# str-agent · 文档索引

> 权威范围：本页负责「读哪份、哪份权威、旧文档去哪了」——唯一导航、阅读路径、权威映射、取数命令。技术事实不在本页。
> 不是权威：架构见 `ARCHITECTURE.md`，命令见 `OPERATIONS.md`，工具面以运行时 `--list-tools` 为准。
> 合并说明：2026-12-03 将 31 份说明性文档收敛为 8 份日常文档 + `THIRD-PARTY.md` + `records/` 原文；明细见 `MIGRATION-2026-12-03.md`。

## 1. 阅读路径

| 你是 | 从这里开始 |
|---|---|
| 要用它（MCP 客户端 / 最终用户） | 根 [README.md](../README.md) → [USAGE.md](USAGE.md) → 卡住查 [TROUBLESHOOTING.md](TROUBLESHOOTING.md) |
| 要改它（开发者） | [ARCHITECTURE.md](ARCHITECTURE.md) → [CONTRIBUTING.md](CONTRIBUTING.md) → [TESTING.md](TESTING.md) |
| 要装它 / 运维它 | [OPERATIONS.md](OPERATIONS.md)（环境、构建、发布、CI） |
| 要评估它 | [README.md](../README.md)（边界与已知限制）→ [ARCHITECTURE.md](ARCHITECTURE.md) §10–11（硬约束与局限）→ [TESTING.md](TESTING.md) §5（未覆盖） |
| 接手 / 新会话 | 本页 §5（高频上下文）→ [records/D7-tasks.md](../records/D7-tasks.md)（待办权威源）→ [records/D8-记忆索引.md](../records/D8-记忆索引.md) |
| 追溯历史 | [records/INDEX.md](../records/INDEX.md) → `records/archive-2026-12-03-doc-restructure/` |

## 2. 文档地图与权威范围

| 文件 | 权威范围 | 不管什么 |
|---|---|---|
| [README.md](../README.md) / [README.en.md](../README.en.md) | 门面：定位、十节摘要、快速开始、边界 | 命令细节、工具参数 |
| [docs/INDEX.md](INDEX.md) | 导航、阅读路径、权威映射、取数命令、取代关系 | 技术事实 |
| [docs/ARCHITECTURE.md](ARCHITECTURE.md) | 定位与边界、术语、模块分层、数据流、集成、部署拓扑、硬约束、安全模型、架构局限 | 命令与配置（OPERATIONS）、工具参数（USAGE） |
| [docs/DECISIONS.md](DECISIONS.md) | 决策索引（AD-001~045）+ 关键决策摘要与状态规则 | 论证全文（[records 归档](../records/archive-2026-12-03-doc-restructure/D3-decisions.md)） |
| [docs/OPERATIONS.md](OPERATIONS.md) | 环境与工具链、构建/测试/发布命令与风险、配置键与环境变量、数据落点、CI、操作禁令 | 测试判据（TESTING）、用法（USAGE） |
| [docs/USAGE.md](USAGE.md) | 接入方式、MCP 工具面与传输、协议版本、调用示例、输出解读、退出码 | 环境搭建 |
| [docs/TESTING.md](TESTING.md) | 测试分层、门禁与判据、评测基座、覆盖率、变异测试、未覆盖清单 | 提交纪律（CONTRIBUTING） |
| [docs/CONTRIBUTING.md](CONTRIBUTING.md) | 新人动线、提交与分支规则、门禁清单、改一个工具的流程、文档纪律、安全与披露 | 技术机制（ARCHITECTURE） |
| [docs/TROUBLESHOOTING.md](TROUBLESHOOTING.md) | 现象→根因→处置→预防→验证→失败方案（TS-xxx 摘要） | 条目全文（[records 归档](../records/archive-2026-12-03-doc-restructure/D5-troubleshooting.md)） |
| [docs/THIRD-PARTY.md](THIRD-PARTY.md) | 公开项目引用台账：Gradle 依赖、基准语料、上游代码来源、仓库地址 | 上游许可与数据集卡 |
| [docs/MIGRATION-2026-12-03.md](MIGRATION-2026-12-03.md) | 本次合并的文件级映射、去重、待确认、验证、回滚 | 当前事实 |

## 3. 唯一权威映射（冲突裁决）

| 事实类别 | 唯一权威 |
|---|---|
| 工具面规模、工具参数与回执 | 运行时 `tools/list`（`--list-tools` 同源）；快照见 `records/archive-2026-12-03-doc-restructure/mcp-tool-surface.md`（2026-12-02） |
| 协议版本与生命周期 | 代码 `data/McpProtocol.kt`；读者视图 `USAGE.md` §4 |
| 配置键与环境变量 | 代码读取处；读者视图 `OPERATIONS.md` §4 |
| 决策论证与状态 | `records/archive-2026-12-03-doc-restructure/D3-decisions.md`（索引与摘要见 `DECISIONS.md`） |
| 待办与任务边界 | `records/D7-tasks.md`（T-xxx，唯一待办事实源） |
| 排查条目全文 | `records/archive-2026-12-03-doc-restructure/D5-troubleshooting.md`（TS-xxx） |
| 版本号 | 根 `build.gradle.kts` 的 `version`（`BuildInfo` 与 `serverInfo.version` 读同一值） |
| 约定（C-xx） | `memory/CONVENTIONS.md` |
| 变更记录 | `records/CHANGELOG.md` |
| 披露渠道与支持版本 | 根 `SECURITY.md`（`CONTRIBUTING.md` §6 为读者视图） |
| MCP Registry 发布口径 | `registry/README.md`（`OPERATIONS.md` §7 为读者视图） |

## 4. 复核规则

- 8 份日常文档 + `THIRD-PARTY.md` 归「维护中」，所有者 = 项目维护者；复核期限：每次发布前复核一次，最长不超过 90 天（本次登记 2027-03-03）。
- 结构判据：`python scripts/check-docs.py` 与 `python scripts/lint.py`；合并后判据锚点尚未重指（脚本仍找 `docs/D1..D8`），当前为已知红项，见 `MIGRATION-2026-12-03.md` §4。
- `records/` 为原文冻结层：只追加、不改写；历史相对链接基于旧目录结构，不保证可达。

## 5. 高频上下文（新会话先读）

- **项目**：Str Agent（`str-agent`）——纯 agent 插件（Kotlin/JVM，Kotlin 2.0.21 / JDK 17 / Gradle Wrapper 8.10.2）。交付 = 插件库 + 参考宿主 `host` + 无头 MCP 服务器（stdio / HTTP）+ 插件清单；无 UI、无 APK、无安装包（AD-020）。
- **核心价值**：确定性数字溯源。报告数字可回溯到原始行；三层确定性门禁 = `verifyReport`（数字与算式）→ `WritingAudit`（写作）→ `ReviewerAgent`（语义一致性）；不用 LLM-as-judge（AD-003）。
- **模块方向**：`host → data → str-agent → core`；`bench` / `engine-duckdb → core` 为旁路；`core` 不知道 agent 存在。
- **双轨数据层**：tier-1 内存引擎（≤ 10,000 行，报告恒走此档，可逐行回溯）；tier-2 DuckDB（按 CSV 路径读，数据不进 JVM 堆，只服务探索与中间聚合）；`engine-parity` 逐样本对拍。
- **MCP 工具面**：注册面 53 条；默认形态下发 44 条（沙箱未开、视觉未就绪、db 未授权时裁剪），全部 `stragent_` 规范名。**条数与下发形态以 `--list-tools` 现取为准**。
- **传输与协议**：stdio（进程边界即信任边界）与 HTTP（默认 `127.0.0.1:7787`，Bearer，`Mcp-Session-Id` 分桶）；协议默认 2026-07-28 无状态核心，旧版兼容至 2027-07-28；Tasks 进程内有界；远程绑定可切 OAuth 2.1 RS（RS256），未配 issuer 拒绝启动（fail-closed）。
- **安全边界**：默认回环 + Bearer；对外工具面无网络型工具；SQL 只读由校验 + 护栏 + 只读账号保证；Python 沙箱默认关，开启即 RCE 授权。
- **版本**：单一事实源 = 根 `build.gradle.kts` 的 `version`。

## 6. 取数命令（禁止手抄静态数字）

| 数值 | 获取方式 |
|---|---|
| 版本 | 读根 `build.gradle.kts` 的 `version`；运行期读 `serverInfo.version`（`BuildInfo`，禁止 `unspecified`） |
| 工具面条数与名字 | `./gradlew :host:run --args="--list-tools"`；装机后 `host/build/install/str-agent-mcp/bin/str-agent-mcp.bat --list-tools`（可加第二参数输出到文件，避免控制台编码问题） |
| 各模块测试数 | `./gradlew cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test --no-daemon`，按 `build/test-results/test/*.xml` 统计；改代码后 UP-TO-DATE 不等于跑过 |
| bench 评分 | `./gradlew --offline :bench:benchmark` → `bench/build/reports/benchmark-*.md` |
| 外部基准分数 | `STRAGENT_BENCH_EXTERNAL_DIR=bench/external/data ./gradlew --offline :bench:externalBench`（缺数据显式 SKIP） |
| 覆盖率 | `./gradlew :core:test :str-agent:test :data:test :engine-duckdb:test :host:test jacocoTestReport -Pcoverage` → `python scripts/coverage-gate.py`（基线 `bench/baseline/coverage-baseline.json`） |
| MCP token | `./gradlew :host:run --args="--token"`（32 hex；横幅只显示 8 hex 指纹） |
| 插件清单 / 能力面 | `--manifest` / `--dsh-manifest` / `--capabilities` |
| 分发体积 | `du -sh host/build/install/str-agent-mcp`（先 `:host:installDist`） |
| 性能基线 | `bench/baseline/perf-baseline.json`（`-Pbench.updateBaseline` 由实跑覆盖） |
| git HEAD / 远端差 | `git log --oneline -1`；`git rev-list --count origin/master..master`（0 = 已同步） |
| 文档与静态门禁 | `python scripts/check-docs.py`；`python scripts/lint.py`（0 Errors 才过） |

## 7. 取代关系（本次合并）

| 原位置 | 现位置 | 处理 |
|---|---|---|
| `docs/D1-overview.md` | `docs/ARCHITECTURE.md` §1–4、§12 | 合并重写 |
| `docs/D2-architecture.md` | `docs/ARCHITECTURE.md` §5–11 | 合并重写（结构性变更记录不再逐条复制，见原文） |
| `docs/D15-threat-model.md` | `docs/ARCHITECTURE.md` §9 | 安全节合并（攻击面/风险/残余/行动项） |
| `docs/D3-decisions.md` | `docs/DECISIONS.md`（索引+摘要）+ `records/archive-2026-12-03-doc-restructure/D3-decisions.md`（原文） | 索引化 |
| `docs/D6-operations.md` | `docs/OPERATIONS.md` + `docs/TESTING.md` + `docs/TROUBLESHOOTING.md` §症状表 | 拆分 |
| `docs/QUICKSTART.md` | `docs/OPERATIONS.md` §2、§9 + `docs/USAGE.md` §2–3 | 合并 |
| `docs/mcp-tool-surface.md` | `docs/USAGE.md` §3 + 原文归档 | 快照保留原文 |
| `docs/CONTRIBUTING.md` | `docs/CONTRIBUTING.md` | 合并重写 |
| `docs/D5-troubleshooting.md` | `docs/TROUBLESHOOTING.md`（摘要）+ 原文归档 | 摘要化 |
| `docs/D8-记忆索引.md` | 本页 §5–6 + `records/D8-记忆索引.md`（原文） | 索引化 |
| `docs/D7-tasks.md` | `records/D7-tasks.md`（原文，唯一待办源） | 原文迁移 |
| `docs/D4-progress-log.md` | `records/D4-progress-log.md`（原文） | 原文迁移 |
| `CHANGELOG.md` | `records/CHANGELOG.md`（原文） | 原文迁移 |
| `PROGRESS.md`（根，升级进度） | `records/PROGRESS.md`（原文） | 原文迁移 |
| 其余 `docs/D9–D27`、`T-063` 指南 | `records/archive-2026-12-03-doc-restructure/` | 原样归档 |

## 8. records 与归档（不参与日常阅读）

| 位置 | 内容 | 纪律 |
|---|---|---|
| [records/CHANGELOG.md](../records/CHANGELOG.md) | 逐版变更（Keep a Changelog 体例） | 只增不改 |
| [records/D4-progress-log.md](../records/D4-progress-log.md) | 进度日志（P-xxx） | 只增不改 |
| [records/D7-tasks.md](../records/D7-tasks.md) | 任务清单（T-xxx，唯一待办事实源） | 完成回填判据，不重写卡面 |
| [records/D8-记忆索引.md](../records/D8-记忆索引.md) | 旧记忆索引（取数方式与本页 §6 同源） | 历史快照 |
| [records/PROGRESS.md](../records/PROGRESS.md) | 2026-12-02 升级手册执行进度（内部 Git 服务 专有） | 历史快照 |
| `records/archive-2026-12-03-doc-restructure/` | 旧 docs 全树（D1–D27、QUICKSTART、mcp-tool-surface、CONTRIBUTING、T-063 等 31 份） | 冻结层；历史链接基于旧结构，不保证可达 |
| `bench/`、`fixtures/` | 评测基座与金标（代码与数据，原位保留） | 禁手改金标数值；LF 锁定 |

详见 [records/INDEX.md](../records/INDEX.md)（含路径基准与历史链接豁免声明）。

## 9. 目录约定

- 日常文档一律大写英文名（`INDEX` / `ARCHITECTURE` / `DECISIONS` / `OPERATIONS` / `USAGE` / `TESTING` / `CONTRIBUTING` / `TROUBLESHOOTING`）；不再新增 `D1/D2` 散件。
- 记录类只进 `records/`；归档非删除。
- 术语以 `ARCHITECTURE.md` §3 为准；`memory/CONVENTIONS.md` 管工程约定（C-xx）。