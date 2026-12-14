# str-agent · 安装、配置与运维

> 权威范围：环境与工具链、从零搭建、构建/测试/发布命令与风险、配置键与环境变量、数据落点、容器、CI、操作禁令。
> 不是权威：测试判据见 `TESTING.md`；工具用法见 `USAGE.md`；机制见 `ARCHITECTURE.md`；命令行为以代码为准。
> 合并说明：由 `D6-operations.md`、`QUICKSTART.md` 与 README 的安装/配置节合并（2026-12-03）；旧命令历史见 `records/archive-2026-12-03-doc-restructure/D6-operations.md`。

## 1. 环境与工具链

仓库自带 Gradle Wrapper（`./gradlew`），无需预装 Gradle。

| 工具 | 要求 | 用途 |
|---|---|---|
| JDK | **17**（设置 `JAVA_HOME`；建议 17.0.20+） | 全部模块编译运行 |
| Gradle | wrapper 锁定 **9.7.1**（`distributionSha256Sum` 已固定） | 构建 |
| Kotlin | **2.4.21**（由 Gradle 插件管理；只有经 ADR 显式授权的升级批次可动） | 编译 |
| Kotlinx | serialization-json 1.9.0 / coroutines 1.10.2（同上，显式授权才动） | 运行时 |
| Python 3 | **仅**运行 `scripts/` 门禁脚本（lint / check-docs / coverage-gate / gen-report-libs / fetch-external-bench / mutation-verify / secret-scan / publish）与 CI 时需要 | 静态检查 / CI |
| Docker | 仅构建/运行容器镜像时需要 | 部署 |
| 控制台 | Windows 先 `chcp 65001`，否则中文横幅与回包乱码（服务端数据本身是 UTF-8） | 显示 |
| ~~Android SDK~~ | **已不需要**（AD-020，无 Android 模块） | — |

本机示例路径（换设备替换为自己的，**不得写死进提交文件**）：JDK `%USERPROFILE%\.zcode\tools\jdk17\jdk-17.0.20.1+1` 或 `<本机用户目录>\toolchain\jdk-17`；Gradle `%USERPROFILE%\.zcode\tools\gradle\gradle-9.7.1`。`gradle.properties` 不再含 `org.gradle.java.home`，「默认 java 是 21」的机器必须显式 `JAVA_HOME=<JDK 17>`（脚本同理用 `STRAGENT_JDK17_HOME`）。

## 2. 从零搭建

1. 装 JDK 17 并设 `JAVA_HOME`（只需这一件；不需要 Android SDK / 签名 / `local.properties`）。
2. 拉取依赖：首次构建需联网（settings 已配镜像）；完全离线可把旧机 `~/.gradle` 缓存整体拷到新机同路径。
3. 验证：`./gradlew --offline :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:benchmark` 全绿。

**wrapper 离线播种**（网络受限时）：把 `gradle-9.7.1-bin.zip` 解压到 `~/.gradle/wrapper/dists/gradle-9.7.1-bin/<hash>/` 并在同目录建同名 `.ok` 空标记文件（`<hash>` = distributionUrl 的 MD5 按 base36 表示），之后 `./gradlew` 不再联网。

**换设备清单**（已迁移过，保留复用）：

1. 迁移：拷贝整个项目目录（含隐藏 `.git`），确认 `git status` 干净、基线提交对象可取。
2. 工具链：只装 JDK 17 + wrapper（离线按上段播种）。
3. 远程：`origin` = `ssh://git@<内网主机>:<port>/<user>/str-agent.git`（私有，SSH 端口 222，用户 `git`）；推送前 `git fetch origin` 记账。
4. 验证：`./gradlew --offline :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:benchmark` 全绿。

## 3. 构建与测试工作流

```bash
# 全量 JVM 测试（改代码后先 cleanTest；UP-TO-DATE 不等于跑过；:bench:test 含性能门真值表）
./gradlew cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test --no-daemon

# 评测基座（13 个自建套件 + 3 个可选外部套件）→ bench/build/reports/benchmark-*.md
./gradlew --offline :bench:benchmark

# 覆盖率报告（必须显式开启；覆盖率门禁依赖它）
./gradlew --offline :core:test :str-agent:test :data:test :engine-duckdb:test :host:test jacocoTestReport -Pcoverage
python scripts/coverage-gate.py            # 低于基线 0.1pp 退出 1；--write 才改基线
```

- 测试报告：各模块 `build/reports/tests/test/index.html`，结果 XML 在 `build/test-results/test/*.xml`；用例数按 XML 或报告现取。
- 覆盖率口径：core / str-agent / data / engine-duckdb / host 五模块合并 LINE，bench 不计入；基线 `bench/baseline/coverage-baseline.json`。
- 本机内存吃紧时 Gradle 守护进程可能原生 OOM：用 `--no-daemon -Dorg.gradle.jvmargs="-Xmx1g"`（bench 给 `-Xmx2g`）。
- 大文件套件默认 500 万行合成数据（`-Dbench.largeData.rows=N` 覆盖）；`perf-baseline` 用 `-Dbench.perf.rows=N`。
- **提交前必做**：六模块测试全绿 + `:bench:benchmark` 全过（C-03）。bench 退出码包含性能回归：套件硬失败**或**性能回归 FAIL 都是 1。

**真实材料夹具（T-139）**：PDF / docx 用例的材料在仓库外（客户资产，不 vendored）。缺夹具时用例**显式跳过**（JUnit assumption → `skipped`），不是失败；守卫集中在 `host/src/test/kotlin/com/stragent/host/RealMaterialFixture.kt`，可用 `AB_REAL_PDF` / `AB_REAL_PDF4` / `AB_REAL_DOCX` 指向副本启用。2026-11-12 起桌面材料换代为 V3.0（≈39MB，超 32MB 导入上限且与断言结构不兼容），默认路径保持指向原材料 → 无夹具机器上 9 例全部跳过。

**非 Windows 平台**：2026-11-11 在 Linux（Ubuntu 22.04 容器，`eclipse-temurin:17-jdk-jammy`，locale=en_US）实跑全量门禁：1,340 例 0 失败 9 跳过、`apiCheck` 绿、用例总数与 Windows 相同。macOS **未实测**。复现：先建 Linux 卷缓存（Windows `modules-2` 只读挂载 → 复制到 Linux 卷），再 `gradle --no-daemon --offline --continue cleanTest … apiCheck`。

## 4. 宿主与 MCP 命令

```bash
./gradlew :host:run                                  # HTTP 长驻服务（默认 127.0.0.1:7787，Bearer）
./gradlew :host:run --args="--transport stdio"       # 被宿主拉起的 stdio 服务器
./gradlew :host:run --args="--manifest"              # 打印插件清单（外部 harness 发现用）
./gradlew :host:run --args="--dsh-manifest"          # 打印 the reference harness 清单
./gradlew :host:run --args="--capabilities"          # 打印能力面
./gradlew :host:run --args="--list-tools"            # 打印当前形态工具面（与 tools/list 同源；条数以现场输出为准）
./gradlew :host:run --args="--token"                 # 打印当前 Bearer token（横幅只显示 8 位指纹）
./gradlew :host:run --args="kv-export <file>"        # 备份 kv 快照（宿主自用，不进对外工具面）
./gradlew :host:run --args="kv-import <file>"        # 导入 kv 快照（默认只补缺失键）+ 回灌数据集
```

装机后等价入口：`host/build/install/str-agent-mcp/bin/str-agent-mcp.bat <mode>`（`:host:installDist` 产物）。`list-tools` 可带第二参数输出到文件，避免控制台编码问题；`--transport stdio` 时 stdout 只允许 JSON-RPC 帧，横幅与日志走 stderr。

- **token**：`SecureRandom` 128-bit → 32 hex；启动横幅与日志只出现 8 hex 指纹，完整 token 只经 `--token` 显式输出。升级后旧 16 hex token 一次性轮换（`mcp.token.version=2`），已配置客户端需重取。启用 OAuth 后 `token` 子命令拒绝执行（exit 2，静态 Bearer 已失效）。
- **请求体与解压上限**：`POST /mcp` 请求体上限 **8MB**（超限 413；分块请求按上限 +1 有界读取）；xlsx / ods / docx 解压总量上限 **256MB**（超出按「疑似压缩炸弹」报导入失败）。
- **会话**：HTTP 客户端可带 `Mcp-Session-Id` 分桶「当前数据集指针」；具名会话互相隔离，不带/缺省走 `default`（= 全局最近导入）。
- **进度**：`tools/call` 带 `_meta.progressToken` 订阅进度；HTTP 额外要求 `Accept: text/event-stream` 才走 SSE。`/events` 每连接 256 条有界队列，慢消费者丢帧在连接结束时打警告（累计值见 `McpBridge.droppedSseFrames()`）。
- **模型协议开关**：默认文本 JSON；`prefs.properties` 设 `llm.nativeTools=on` 启用原生 tools（400 时自动回落纯文本，可能多付一次调用）。429/5xx/连接超时/网络异常按 500ms、1.5s 重试，最多 2 次；`Retry-After` 优先但封顶 10s；401/403/400 与读超时（180s）不重试。
- **断点与恢复**：`<home>/checkpoints/` 落盘阶段断点；同数据 + 同插件/报告类型/篇幅重跑续跑；`agent.checkpoint=off` 关闭（排查/演示/只读盘）。
- **取消**：对同一 `Mcp-Session-Id` 发无 id 的通知帧 `{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":<原请求 id>}}`（回 204），长任务在章/步边界退出，原请求回 `-32800`。stdio 与 HTTP 都支持在途取消。
- **协议版本**：默认 2026-07-28，`tools/list` / `tools/call` 不需要 `initialize`；HTTP 可带 `MCP-Protocol-Version`（2026-07-28 / 2025-06-18 / 2025-03-26），未知版本 400 并列出支持集；旧版 `initialize` 可用但带 `Warning: 299` 与弃用元数据；旧会话头只作数据集指针路由。
- **Tasks 扩展**：`tools/call` 的 `params._meta.task` 出现即走异步；`tasks/get|update|cancel` 轮询/交付输入/取消；任务表只在进程内（有界 128 条，终态保留 15 分钟），可选落盘 `<home>/tasks.jsonl`（`STRAGENT_TASKS_FILE` 覆盖）：重启后终态句柄可取回、非终态转 failed。
- **elicitation**：`stragent_elicit_input` 经 stdio 或 `GET /mcp` 服务端消息流向人提问；无通道立即 `cancel`（`channelAvailable=false`）；只接受平铺原始字段。
- **OAuth 2.1**：仅远程绑定 + `STRAGENT_OAUTH_ISSUER` 时启用；可选 `STRAGENT_OAUTH_AUDIENCE`（缺省 `http://<bind>:<port>/mcp`）、`STRAGENT_OAUTH_JWKS_URI`、`STRAGENT_OAUTH_SCOPES`（缺省 `mcp`）。启用后 `/mcp` 与 `/events` 只认 RS256 JWT；401 `invalid_token` / 403 `insufficient_scope` 带 RFC 9728 元数据；回环不启用 OAuth；**远程未配 issuer 拒绝启动**（§6）。
- **OTel**（一个变量都不配 = 零导出、零成本）：`OTEL_EXPORTER_OTLP_ENDPOINT`（自动拼 `/v1/traces`，同时启用 metrics 与 logs）/ `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` / `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT` / `OTEL_EXPORTER_OTLP_LOGS_ENDPOINT`（完整 URL 优先）、`OTEL_EXPORTER_OTLP_HEADERS`、`OTEL_SERVICE_NAME`（缺省 `str-agent`）、`STRAGENT_OTEL_FILE` / `STRAGENT_OTEL_METRICS_FILE` / `STRAGENT_OTEL_LOGS_FILE`（落本地 JSONL）、`STRAGENT_COST_PER_1K_TOKENS`（不配不写成本）、`STRAGENT_OTEL_SAMPLER`（0.0–1.0，头采样，缺省全采）。导出队列有界（256），收集器挂掉只丢批计数。

**远程部署升级前检查（T-146，BREAKING）**：

1. 回环部署（默认 `127.0.0.1`）：无影响。
2. 远程部署且已配 issuer：无影响。
3. 远程部署且未配 issuer：升级后**启动失败**——错误信息给出两条出路（配 `STRAGENT_OAUTH_ISSUER`，或改回回环）。
4. 静态 token 不能就地切 OAuth：配了 issuer 后静态 Bearer 失效，token 需由 IdP 签发。
5. 容器编排层同样 fail-fast（未设 issuer 时 `docker compose up` 在启动前报错退出）。
6. 契约有测试钉住：`T146RemoteFailClosedTest`（宿主层）与 `OAuthResourceServerTest`（工厂层）。

## 5. 配置：数据落点、环境变量与 prefs

### 5.1 数据落点（`STRAGENT_HOME`，默认 `~/.str-agent`）

| 位置 | 存放内容 | 能否删除 |
|---|---|---|
| `<home>/kv/` | 数据集（键 `ability-dataset.<id>`，单集 32MB 上限）、用户指标（`semantic.metrics`）、语义层与会话记忆 | 删了 = 清空已持久化数据集与指标；内置 10 个指标不受影响 |
| `<home>/checkpoints/` | 阶段断点（原子 rename，POSIX 600） | 删了 = 放弃未完成任务续跑；不影响数据 |
| `<home>/prefs.properties` | 偏好（含 MCP token、`llm.nativeTools`、`agent.checkpoint`） | 删了 = 重新生成 token；明文 key **禁止**落此文件 |
| `<home>/api-key` | LLM API Key（可选） | 只走环境变量或密钥文件，绝不入库 |
| `<home>/logs/` | 运行日志 | 可删 |
| `<home>/plugins/` | 插件 JSON | 删了 = 导入的插件丢失 |
| `<home>/tasks.jsonl` | 任务句柄落盘（best-effort） | 删了 = 放弃句柄恢复 |

### 5.2 环境变量（默认值以代码为准）

| 变量 | 取值 / 默认 | 何时设置 |
|---|---|---|
| `STRAGENT_HOME` | `~/.str-agent` | 改数据/日志落点；Docker 用 `str-agent-data` 卷 |
| `STRAGENT_HTTP_BIND` | `127.0.0.1` | 需要局域网/容器可达时；远程绑定必须同时配 `STRAGENT_OAUTH_ISSUER`，否则拒绝启动 |
| `STRAGENT_API_KEY` | 无默认 | 报告链调用你的 LLM 端点（env 优先且不落盘） |
| `STRAGENT_SANDBOX` | 默认关 | 开启 = 允许任意 Python 代码（等同 RCE 授权）；只在信任调用方时开 |
| `STRAGENT_OAUTH_ISSUER` / `_AUDIENCE` / `_JWKS_URI` / `_SCOPES` | 默认关 | 远程绑定切 OAuth 2.1 资源服务器（仅 RS256） |
| `STRAGENT_OTEL_FILE` / `OTEL_*` | 无默认 | 见 §4 OTel 段 |
| `STRAGENT_BENCH_EXTERNAL_DIR` | 无默认 | 外部 SQL 基准数据目录（缺数据显式 SKIP） |
| `STRAGENT_BENCH_CHARTQAPRO_DIR` | `bench/external/data/chartqapro` | ChartQAPro 视觉评测数据目录（缺省 SKIP） |
| `STRAGENT_VISION_MODEL` / `STRAGENT_VISION_BASE_URL` | 无默认 | ChartQAPro 视觉评测的模型名/地址覆盖 |
| `STRAGENT_REAL_LLM_KEY` / `_MODEL` / `_BASE_URL` / `_RUNS` / `_TYPES` / `_SCORECARD` | 无默认 | opt-in 真实模型抽样（` :host:realLlmTest`，会真实计费） |
| `STRAGENT_DB_TOOLS` | 默认关 | `1` = 授权下发 `db_*` 6 条工具（与 prefs `tools.db.enabled=true` 等价） |
| `STRAGENT_PII_SHIELD` | 默认关 | `1` = 出站 LLM 流量过 PII 盾 |
| `STRAGENT_TASKS_FILE` | `<home>/tasks.jsonl` | 覆盖任务句柄落盘路径 |
| `STRAGENT_LANG` | 跟系统 locale | 覆盖输出语言 |
| `STRAGENT_S3_ENDPOINT` / `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` / `AWS_SESSION_TOKEN` / `AWS_REGION` | 无默认 | S3 只读导入；系统属性 `str-agent.s3.*` 优先 |
| `AB_REAL_PDF` / `AB_REAL_PDF4` / `AB_REAL_DOCX` | 无默认 | 真实材料夹具路径（缺省跳过对应用例） |

### 5.3 prefs 键（`<home>/prefs.properties`）

| 键 | 默认 | 说明 |
|---|---|---|
| `llm.nativeTools` | off | `on` 启用原生 function calling（400 回落纯文本） |
| `agent.checkpoint` | on | `off` 关闭断点续跑 |
| `compute.sandbox.enabled` | false | `true` = 开启 Python 沙箱（等同 RCE 授权） |
| `tools.db.enabled` | false | `true` = 授权 `db_*` 工具 |
| `mcp.token` / `mcp.token.version` | 自动生成 | MCP Bearer token（32 hex）与轮换标记 |
| `stepfun.vendor` / `stepfun.customModel` | stepfun | 模型服务商与自定义模型名（走 OpenAI 兼容协议） |

> 模型名与服务商**没有 env 通道**，只能写 prefs；`STRAGENT_API_KEY` 是唯一有 env 通道的凭据项。

## 6. 容器化

```bash
# 远程部署（容器 = 远程形态）：必须显式声明身份源（T-146 fail-closed）
STRAGENT_OAUTH_ISSUER=https://idp.example.com docker compose up -d --build
docker compose logs -f      # 看日志
docker compose down         # 停止（数据卷保留）
```

- **构建**用 `:host:installDist` 产物（`bin/ + lib/` 含全部运行时依赖），不用 plain jar（缺 kotlinx/duckdb 会 `NoClassDefFoundError`）；镜像构建允许联网解析依赖，本地开发仍按纪律 `--offline`。
- **镜像固定**：两阶段基础镜像按 **manifest-list digest** 固定（`gradle:9.7.1-jdk17@sha256:…` → `eclipse-temurin:17-jre-jammy@sha256:…`）；升级须同时改 digest 并重建验证；builder 内依赖校验生效。
- **监听地址**：容器内必须 `STRAGENT_HTTP_BIND=0.0.0.0`（否则端口映射到容器回环）；T-146 起还必须配 `STRAGENT_OAUTH_ISSUER`，compose 未设时 `up` 在启动前报错退出。
- **TLS（T-254）**：服务本身**不终止 TLS**（未内置 keystore/HTTPS 监听）。任何非 loopback 部署都必须在前置反代（Caddy / Traefik / nginx）上终止 TLS——否则 Bearer/JWT 与报告数据在链路上明文；compose 的 7787 端口只应绑定到反代或本机。
- **数据卷**：`str-agent-data`（容器内 `/data`）；`down` 后卷保留。
- **历史实测（2026-10-28，T-038）**：单容器构建成功，`--capabilities` / `manifest` 正常，映射端口后带 Bearer 调 `initialize` 与 `tools/list` 通过、中文表导入正常；`down` 后卷保留。**该记录是 T-146 前的流程**：`exec … token` 取静态 Bearer 再调用的路径已随 fail-closed 失效；OAuth 下的容器全链实测依赖真实 IdP，本机无 IdP，**如实登记为未验证**。
- **未验证**：`STRAGENT_API_KEY` 环境变量注入路径（当时无可用 Key）。
- 在 Windows Git Bash 里不要内联中文 JSON（会按 GBK 编码），用 `\uXXXX` 转义或 UTF-8 文件 `--data-binary @file`。

## 7. 发布与版本

- **版本单一事实源**：根 `build.gradle.kts` 的 `version`（子项目继承）；`BuildInfo` 由 Gradle 生成，MCP `serverInfo.version` 读同一值，禁止 `unspecified`。
- **提交**：每个功能一个 commit，message 写清「改了什么 / 为什么 / 怎么验证」；显式 `git add <文件>`，**禁止 `git add -A`**；提交前 `git status` 核对。
- **推送 内部 Git 服务**（属显式授权动作）：`origin` 已存在；推送前先 `git fetch origin` 记账；推送后必须自证四项——`git rev-list --count origin/master..master` = 0、`git log --oneline origin/master..HEAD` 为空、`git ls-remote origin refs/heads/master` 哈希 == `git rev-parse master`、基线提交仍在远端历史。
- **一键双仓发布**：`python scripts/publish.py`（六阶段：前置检查 → 全量门禁 → 内部 Git 服务 push → 导出 → 索引刷新 → GitHub 双写 → 验证）；`--dry-run` 零外部写；`--self-test` 纯函数自测（零网络零凭据）。前置检查拦 dirty / 未同步 / 非白名单未跟踪；索引刷新用 `git add -u` + 显式路径，**不用 `git add -A`**；两仓 CI 终态必须 `conclusion=success`（`completed` + `null` 也算红）。
- **MCP Registry 发版三步**（读者视图；权威见 `registry/README.md`）：① bump 根 `version`；② 公开仓同步（`export-public.py` → 导出仓索引刷新 → `sync-public-repo.py`）；③ 重建 mcpb（manifest v0.3 + 新 fatJar）→ 新 Release → 更新 `server.json` 的 `version` 与 `packages[0].identifier/fileSha256` → `mcp-publisher publish`。诚实边界：Registry 官方口径仍为 preview；本机到 github.com 的 OAuth 链路间歇不稳（设备流放弃，走 PAT）；listing 可被下架，发布 ≠ 永久收录。

## 8. CI

| 端 | 工作流 | 内容 |
|---|---|---|
| 内部 Git 服务（本仓） | `.内部 Git 服务/workflows/smoke.yml` | ①smoke 探针：工作区结构、wrapper 与 `gradle/verification-metadata.xml` 在位、`distributionSha256Sum` 已固定、金标检出后必须 LF；②build-gate：JDK 17 校验 → `test jacocoTestReport -Pcoverage` → `coverage-gate.py` → `:bench:benchmark` → `:bench:externalBench` → `gen-report-libs.py --check` → `lint.py` + `check-docs.py`；超时 30 分钟 |
| 内部 Git 服务 | `.内部 Git 服务/workflows/mutation.yml` | 校对器变异门（杀死率门槛） |
| 内部 Git 服务 | `.内部 Git 服务/workflows/renovate.yml` | Renovate 定时工作流（`RENOVATE_TOKEN` secret 由运维配置；未配则失败） |
| GitHub（公开镜像） | `ci.yml` + `heavy-gates.yml`（源文件在本仓 `export/.github/workflows/`，按叠加白名单导出） | 徽章指向 ci.yml；`heavy-gates` 每周一跑 bench / externalBench / mutation，性能套件统一带 `-Pbench.profile=github-hosted`——基线/门限读写 `bench/baseline/github-hosted/`，只在同类 runner 内比较（口径见 `TESTING.md`） |

- 触发：push `master` / `main`、`pull_request`、`workflow_dispatch`；按需重跑走 Actions API。
- **CI runner**：自托管 Windows CI 执行器（注册名 `stragent-win-02`，标签 `windows`，host 模式）；启动器显式设置 `JAVA_HOME`、`PATH`（含用户级 Python 与 Git）、`PYTHONIOENCODING=utf-8`、`PYTHONUTF8=1`、`GRADLE_USER_HOME`。必须用启动器启动（否则作业可能被旧 runner 抢走并 `python: command not found`）。当前无服务化/无自启，任务管理器结束进程即停；换机重注册先吊销旧注册再取 registration-token。
- **CI 不是沙箱**：作业以 runner 用户权限执行，能读该用户全部文件；单 runner 单并发；共享 `~/.gradle` 缓存。仓库与实例保持私有。
- 报告 artifact（JaCoCo / bench）是附件（`continue-on-error`），不参与门禁判定。
- **门禁锚点提示**：本次文档合并后 `check-docs.py` 仍按旧文件名（`docs/D1..D8`）找文档，在脚本重指前会报「缺失」；`lint.py` 不受影响。处置见 `MIGRATION-2026-12-03.md` §4。

## 9. 5 分钟上手（最小路径）

**路径 A · 本地 jar**：JDK 17 → `./gradlew :host:fatJar`（产物 `host/build/libs/host-<版本>-all.jar`）→ 设 `STRAGENT_API_KEY`（模型名/服务商写 prefs）→ `java -jar host/build/libs/host-*-all.jar --transport stdio`（或默认 HTTP，token 用 `token` 子命令取）。

**路径 B · Docker**：`STRAGENT_API_KEY=… STRAGENT_OAUTH_ISSUER=<IdP 元数据 URL> docker compose up -d --build`；token 由 issuer 签发 JWT（静态 Bearer 失效）。

**第一次调用**：`curl -H "Authorization: Bearer <token>" -H "Content-Type: application/json" -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}' http://127.0.0.1:7787/mcp`。典型链路：`stragent_import_table` / `stragent_import_text` → `stragent_generate_report` → `stragent_ask_followup`。详解见 `USAGE.md` §2–5。

## 10. 常用命令与风险

| 命令 | 用途 | 风险 |
|---|---|---|
| `./gradlew :core:compileKotlin` | 最小编译验收门 | 低 |
| `./gradlew :str-agent:test` / `:data:test` / `:host:test` | 分模块测试 | 低 |
| `./gradlew --offline :bench:benchmark` | 评测（13 自建 + 3 外部套件） | 低 |
| `STRAGENT_BENCH_EXTERNAL_DIR=bench/external/data ./gradlew --offline :bench:externalBench` | 外部 SQL 基准（≈950MB 数据，缺数据 SKIP） | 低 |
| `python scripts/fetch-external-bench.py --zip <sqlite.zip>` | 拉取/校验外部基准数据 | 中 |
| `./gradlew :core:test … jacocoTestReport -Pcoverage` | 生成覆盖率报告 | 低 |
| `python scripts/coverage-gate.py` | 覆盖率门禁（低于基线 0.1pp 退出 1；`--write` 才改基线） | 中 |
| `./gradlew :host:installDist` | 生成安装分发目录 | 低 |
| `python scripts/lint.py` | 静态分析（0 Errors 才过；警告预算制） | 中 |
| `python scripts/check-docs.py` | 文档一致性检查 | 低 |
| `python scripts/mutation-verify.py` | 校对器变异测试（杀死率 <80% 退出 1；独占构建，约 30 分钟） | 中 |
| `python scripts/gen-report-libs.py --check` | 报告库生成物一致性（`--write` 才是更新路径） | 中 |
| `python scripts/secret-scan.py --self-test` / `python scripts/secret-scan.py` | secrets 全历史扫描 | 中 |
| `python scripts/publish.py --dry-run` | 发布前全量检查（零外部写） | 低 |
| `python scripts/publish.py` | 双仓发布（push + 双写，需授权） | **高** |
| `docker build -t str-agent-mcp:verify .` | 构建镜像（允许联网） | 中 |
| `docker compose up -d --build` | 起容器（HTTP 7787，需 issuer） | 中 |

## 11. 操作禁令

- **禁止修改外部上游仓库 `the upstream host project`**；报告库字面数据只经 `scripts/reportlib/*.json` + `gen-report-libs.py --write` 更新。
- **禁止手改生成文件**：`ReportLibData.kt` / `ReportCasesData.kt` / `IndustryMatchData.kt`（`AbilityContracts.kt` 由本仓直接维护）。
- **禁止引入 Android / GUI / 安装包相关依赖**（AD-020）。
- **禁止依赖方向倒置**，**禁止 `core` / `data` / `str-agent` 依赖 `:engine-duckdb`**。
- **禁止升级依赖版本**（唯一例外：pdfbox，见 AD-042；batik 为冻结依赖）。
- **禁止明文 API Key 入库或进 `prefs.properties`**。
- **禁止 `git add -A`**；推送需显式授权。
- **禁止把「语法检查」写成「构建已验证」**；发布链只认实构建 + 容器冒烟。
- **禁止把静态工具清单当事实源**（AD-025）；工具面以运行时 `tools/list` 为准。
- **大规模验证前确认工作区静止**：有未提交改动或后台任务时跑全量门禁，结果不可归因。

## 12. 故障入口

首查 `TROUBLESHOOTING.md`（症状表 + TS 条目摘要）；条目全文在 `records/archive-2026-12-03-doc-restructure/D5-troubleshooting.md`。常见入口：MCP 连不上（§4）、远程启动失败（§6）、覆盖率/bench 红（`TESTING.md` §4）、CI 环境类失败（§8）。