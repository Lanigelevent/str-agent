# D6 · 开发与运维手册（Operations）

> 创建：2026-10-25 ｜ 状态：维护中（2026-10-28 校准环境/命令/远程状态）｜ 权威范围：环境搭建、构建/测试/发布命令、故障入口、操作禁令。换设备清单在 D8 顶部；数值类内容只写获取方式（D8 §4）。

## 1. 环境要求与首次搭建（设备无关）

本仓自带 **Gradle Wrapper（`./gradlew`）**，无需预装 Gradle。各工具只声明版本要求，路径由本机决定。

| 工具 | 要求 | 用途 |
|---|---|---|
| JDK | **17**（设置 `JAVA_HOME`；建议 17.0.20+） | 全部模块编译运行 |
| Gradle | wrapper 锁定 **8.10.2**（自动下载分发） | 构建 |
| Kotlin | **2.0.21**（由 Gradle 插件管理，禁止升级） | 编译 |
| Node 22 | **已不需要**（T-058 起报告库生成器改为本仓 Python 版；仅查阅冻结的 TS 参考实现时才装） | 历史沿革 |
| Python 3 | **仅**运行 `scripts/` 下的门禁脚本（`lint.py`、`check-docs.py`、`coverage-gate.py`、`gen-report-libs.py`、`fetch-external-bench.py`）与 CI 时需要；产品运行不需要 | 静态检查 / CI |
| Docker | 仅构建/运行容器镜像时需要；本地 JVM 开发不需要 | 部署 |
| ~~Android SDK~~ | ~~仅构建 `:app` 模块需要~~ | **已不需要**（AD-020，无 Android 模块） |

**首次在新设备搭建**：

1. 装 JDK 17 并设 `JAVA_HOME`（**只需这一件**；不需要 Android SDK / 签名 / `local.properties`）；
2. 拉取依赖：首次构建需联网（settings 已配 aliyun maven 镜像）；若需完全离线，把旧机 `~/.gradle` 缓存整体拷到新机同路径；
3. 验证：`./gradlew --offline :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:benchmark` 全绿。

> **wrapper 离线播种（网络受限时）**：把 `gradle-8.10.2-bin.zip` 解压到
> `~/.gradle/wrapper/dists/gradle-8.10.2-bin/<hash>/` 并在同目录建同名 `.ok` 空标记文件，
> `<hash>` = distributionUrl 的 MD5 按 base36 表示（可用 JDK 一行 Java 算出），之后 `./gradlew` 不再联网。
>
> 本机示例路径（换设备请替换为自己的）：JDK `%USERPROFILE%\.zcode\tools\jdk17\jdk-17.0.20.1+1`、
> 备选 `<本机用户目录>\toolchain\jdk-17`；Gradle `%USERPROFILE%\.zcode\tools\gradle\gradle-8.10.2`。
> 这些**不应写死**进提交文件（`gradle.properties` 已移除硬编码 `org.gradle.java.home`）。
> 2026-10-26 全量门禁与 bench 实跑用的是 `C:/Users/<user>/toolchain/jdk-17`（见 D5 TS-015）。

## 2. 常用工作流

### 2.1 构建与测试（风险：低）

```bash
# 全量 JVM 测试（改代码后先 cleanTest，UP-TO-DATE 不等于跑过；:bench:test 含性能门真值表）
./gradlew cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test --no-daemon

# 评测基座（13 个自建套件 + 可选外部套件）→ bench/build/reports/benchmark-*.md
./gradlew --offline :bench:benchmark

# 覆盖率报告（必须显式开启；覆盖率门禁依赖它）
./gradlew --offline :core:test :str-agent:test :data:test :engine-duckdb:test :host:test jacocoTestReport -Pcoverage
python scripts/coverage-gate.py            # 低于基线 0.1pp 退出 1；--write 才改基线
```

- 测试报告：各模块 `build/reports/tests/test/index.html`，结果 XML 在 `build/test-results/test/*.xml`；统计用例数请按 XML 或报告现取（D8 §4）。
- 覆盖率报告：各模块 `build/reports/jacoco/test/jacocoTestReport.xml`；口径 = core/str-agent/data/engine-duckdb/host 五模块合并 LINE，bench 不计入；基线 `bench/baseline/coverage-baseline.json`。
- 本机内存吃紧时 Gradle 守护进程可能原生 OOM（hs_err：malloc 失败）；用 `--no-daemon -Dorg.gradle.jvmargs="-Xmx1g"`（bench 给 `-Xmx2g`）。
- `large-data` 套件默认 500 万行合成数据；`-Dbench.largeData.rows=N` 覆盖。`perf-baseline` 用 `-Dbench.perf.rows=N` 覆盖行数。
- **提交前必做**：`:core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test` 全绿 + `:bench:benchmark` 全过（C-03）。bench 的退出码包含性能回归：套件硬失败**或**性能回归 FAIL 都是 1——不要只看日志横幅。

#### 2.1.1 真实材料夹具清单（T-139）

真实工程材料（PDF / docx）在**仓库外**（开发机桌面），因此**任何没装材料的机器**（CI runner、
Linux / macOS 容器、新同事的机器）都跑不到这些用例。仓内纪律是**显式跳过**而非硬失败——
缺夹具不是代码坏了，是环境没配；硬失败会让门禁对所有没装夹具的机器变红，**信号失真**。

| 夹具 | 环境变量 | 默认路径（开发机） | 用途 |
|---|---|---|---|
| 基坑监测总结报告（268 页 Word 导出 PDF） | `AB_REAL_PDF` | `C:/Users/<user>/Desktop/总结报告/一区二段/基坑安全监测总结报告_字处理版.pdf` | 文本抽取 / 总结采样 / 题库检索 / 语义重排 / 报告适配 / 多档对比 |
| 四区段总结报告（第二份 PDF） | `AB_REAL_PDF4` | `C:/Users/<user>/Desktop/总结报告/四区/基坑安全监测总结报告_字处理版.pdf` | 四区段两份材料各自命中且不串档 |
| 管廊连接围护监测方案（docx） | `AB_REAL_DOCX` | `C:/Users/<user>/Desktop/管廊连接围护监测方案/管廊连接围护监测方案.docx` | 真实文档 A/B 对比（导入 → 总结 → 追问 → 回执） |

- **材料换代实况（2026-11-12）**：桌面材料已被替换为 V3.0（`基坑安全监测总结报告_V3.0.pdf` ≈ 39MB，
  超过 32MB 导入上限；docx 内容结构性换代）——**与现有测试断言结构性不兼容**，因此默认路径保持指向
  原材料（`_字处理版.pdf` / 管廊 docx，已不存在）→ 9 例在**所有机器显式跳过**，不假红也不假绿。
  **怎么恢复**：提供一份 <32MB 的当前版 Word 导出 PDF 放到原默认路径（或设 `AB_REAL_PDF` 指向任意兼容副本），
  用例即恢复真跑；docx 用例同理（需与测试断言结构兼容的材料）。
- 守卫集中在 `host/src/test/kotlin/com/stragent/host/RealMaterialFixture.kt`（9 个用例共用一处），
  默认路径也只在那里定义一次；缺夹具 → **显式跳过**（JUnit assumption → `skipped`，不是 failure），
  跳过理由里写明「设哪个 env 可启用」。
- **怎么补**：把材料放到上表路径，或设对应环境变量指向任意副本，然后重跑该测试类即可
  （例：`AB_REAL_PDF=/path/to/x.pdf ./gradlew :host:test --tests "com.stragent.host.PdfRealDocTest"`）。
- **不打算 vendored 进仓**：真实工程材料是客户资产，不进仓库；代价是这些用例在无夹具机器上
  **不产生验证信号**（T-139 边界）。

#### 2.1.2 非 Windows 平台实测（T-139）

本仓主力开发/门禁环境是 Windows（中文 locale）。2026-11-11 首次在 **Linux（Ubuntu 22.04，
容器内 `eclipse-temurin:17-jdk-jammy`，locale=en_US）** 上实跑全量门禁：

| 项 | 实测 |
|---|---|
| 全量测试 | **1,340 例 0 失败 9 跳过**（跳过 = 真实材料缺失，与 Windows 的 1 跳过同族） |
| apiCheck | 绿 |
| 用例总数 | 与 Windows **完全相同**（1,340）→ 无平台相关用例缺失 |
| 实测环境 | Linux 6.18 / x86_64、JDK 17.0.20、Gradle 8.10.2、离线（依赖缓存由 Windows 侧复制到 Linux 卷） |

**复现方式**（Linux / 容器内）：

```bash
# 依赖缓存：Windows 的 modules-2 只读挂载 → 复制到 Linux 卷（不能直接读写挂载：
# Linux 写的 lock/metadata 会污染 Windows 缓存）
docker volume create stragent-linux-cache
# 源码：git archive 导出干净树（可复现），或直接挂载工作树
gradle --no-daemon --offline --continue \
  cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test apiCheck
```

- **边界**：只承诺「门禁能跑」——字节与性能读数按平台各记（D5 TS-027 族先例）；
  macOS **未实测**（无对应环境）；Linux 实测用的是容器内 JDK，非宿主机原生安装。
- 这次实测暴露并修掉了两类**真实缺陷**（见 D4 P-179）：门禁在无夹具机器上假红、
  以及若干断言绑死中文宿主（生产侧 i18n 是双语、跟随系统 locale）。

### 2.2 宿主与 MCP 命令（风险：低）

```bash
./gradlew :host:run                                  # HTTP 长驻服务（默认 127.0.0.1:7787，Bearer）
./gradlew :host:run --args="--transport stdio"       # 被宿主拉起的 stdio 服务器
./gradlew :host:run --args="--manifest"              # 打印插件清单（外部 harness 发现用）
./gradlew :host:run --args="--dsh-manifest"          # 打印 the reference harness 清单
./gradlew :host:run --args="--capabilities"          # 打印能力面
./gradlew :host:run --args="--list-tools"            # 打印当前形态工具面（默认 44 条；沙箱开启 46；视觉就绪 45；双就绪 47；db_* 6 条经 STRAGENT_DB_TOOLS=1 / prefs tools.db.enabled=true 授权后回归（db 授权 50 / 三就绪 53）；T-190）
./gradlew :host:run --args="--token"                 # 打印当前 Bearer token（启动横幅只显示 8 位指纹）
```

- token 形制（T-046）：`SecureRandom` 128-bit → 32 hex；**升级后旧 16 hex token 会一次性轮换**（`mcp.token.version=2` 标记），已配置的客户端需用 `--token` 重取一次。启动横幅与日志只出现 8 位指纹，完整 token 只经 `--token` 显式输出；`prefs.properties` 在 POSIX 上为 600（Windows ACL 由宿主负责）。
- **5 分钟接入（T-059）**：HTTP / stdio / 容器三条路线的可执行命令与实测输出见 README「我要用它（使用者）」；`./gradlew :host:run --args="--token"` 与安装包内 `str-agent-mcp token` 等价，`--transport stdio` 时 stdout 只允许 JSON-RPC 帧、横幅走 stderr。`POST /mcp` 请求体上限 **8MB**（超限 413；声明长度超限不等上传，分块请求按上限 +1 有界读取），xlsx / ods / docx 解压总量上限 **256MB**（超出按导入失败报「疑似压缩炸弹」）。
- **模型后端的无 Key 评测回放（T-060）**：没有厂商 API Key 时，评测用本地 OpenAI 兼容端点回放助手撰写的 48 份冻结正文，生产 `HttpLlmClient` 仍走真实 HTTP、Bearer、JSON 解析与错误分类；端点仅监听回环、只接受占位 Key（无 Key 客户端在发请求前抛 `no-key`，错 Key 返回 401 → `auth`）。命令：`./gradlew --offline :host:test --tests "com.stragent.host.ModelEvalSubstituteTest"`；这不是产品入口（设置页仍只连已配置厂商），端点不是模型，边界见 D19。
- **真实模型后端抽样（T-061，opt-in）**：有厂商 Key 时用 `:host:realLlmTest` 让生产 `HttpLlmClient` + classic 流水线现场生成 8 类型报告；Key 只从 `STRAGENT_REAL_LLM_KEY` 读入内存 `PrefsStore`，不落盘、不打印，默认 `:host:test` 与 CI **不跑**本任务、不需要 Key。单份失败（空回/超时）记录后继续，鉴权/缺 Key 整批上抛；评分卡写到 `host/build/model-eval/real/batch-*.md`（用 `STRAGENT_REAL_LLM_SCORECARD` 命名，分批互不覆盖）。实测发现推理模型会耗尽输出预算、语义审查 0/6，已由 **T-062** 修复并复验：审查预算 **16,384**（400 回落 8,192）、报告预算 **32,768**（= cap，400 回落 8,192）、读超时 **180 s**；审查失败不再静默，`qualityNotes` 写明「语义审查未完成（原因）」。真实复验 4 份成功样本审查 4/4、rubric 全 8.00，但单份 175–485 s、成功样本合计 216,641 tokens——推理后端慢且贵，边界见 D20 §5.1。

- HTTP 客户端可带 `Mcp-Session-Id` 分桶「当前数据集指针」：具名会话互相隔离；不带/缺省走 `default` 会话（= 全局最近导入，向后兼容）。
- 同步流式：`tools/call` 带 `_meta.progressToken` 即订阅进度；HTTP 额外要求 `Accept: text/event-stream` 才走 SSE 渐进响应。
- 进度/事件诊断（T-048）：编辑部 6 条记者线并行时进度随协程上下文传递，不再因换线程丢失；`/events` 是共享广播，每连接 256 条有界队列，慢消费者丢弃会在连接结束时打 `SSE 慢消费者丢帧` 警告（带 `session` 与 `dropped`），进程内累计值见 `McpBridge.droppedSseFrames()`。MCP 渐进响应同步写在请求自己的流上，慢客户端只影响自己那条连接。
- 模型协议开关与重试（T-049）：默认文本 JSON 协议；在 `prefs.properties` 设 `llm.nativeTools=on`（大小写不敏感，其余值等于 off）启用原生 `tools`/`tool_choice`。端点以 400 拒绝 tools 时客户端自动剥掉工具字段与 `role:"tool"` 历史、改打一次纯文本并标 `native=false`（**可能多付一次调用**），报告不会因此失败。429/5xx/连接超时/网络异常按 500ms、1.5s 重试，最多 2 次；`Retry-After` 优先但封顶 10s；401/403/400 与**读超时（180s，T-062 起；T-049 时为 60s）不重试**。原生通道非流式（报告在 `finish` 时出现），流式正文仍走默认 `streamChat`。
- 断点与恢复（T-050）：agent 单 Agent 与编辑部各阶段默认落盘到 `<home>/checkpoints/<runKey 前 32 位>/<stage 哈希>.json`（临时文件 + 原子 rename，POSIX 尽量 600）。同一份数据（按内容判，重新导入不影响）+ 同一插件/报告类型/目标篇幅重跑时，从最后完成的一轮续跑，已完成阶段不重复计费；改数据、模型、提示词、工具白名单、温度或步数即换代从头跑。整次任务成功过门禁或回落经典后自动清理，取消保留供下次续跑。**`prefs.properties` 设 `agent.checkpoint=off` 可整体关闭**（排查/演示/只读盘环境）；写盘失败只放弃断点，不打断报告。诊断：`<home>/checkpoints` 有残留目录说明上次未完成；`off` 不会删除既有文件，但也不会读取它们。
- 新导入源与对象存储（T-058）：`stragent_import_file` 现支持 **jsonl / ndjson / parquet** 与远程地址。JSONL 每行必须是 JSON 对象，坏行报「第 N 个非空行」并附行首；列是**全量扫描**的键并集，嵌套对象/数组转紧凑 JSON 文本（`nested=true`），空行与替换字符数进回执。Parquet 由 DuckDB `read_parquet` + `DESCRIBE` 读取（schema 来自文件本身），固定单线程与保序后系统抽样，嵌套列被字符串化。回执新增 `encoding`（`name`/`reason`/`bomBytes`，GB18030 等会写明判定理由）与 `schema`（`inferredBy` + 每列类型，Parquet 另带 `parquetType`/`nullable`）。远程只读：`s3://bucket/key`（有完整凭据走 SigV4，否则匿名 GET）、`gs://bucket/key`（**仅匿名公共桶**，私有桶请改用预签名 `https://` URL）、`https://`/`http://` 直链；对象先落系统临时目录、256MB 上限、导入后即删，URI 查询串在回包与错误里隐去。S3 端点与凭据按**系统属性优先、环境变量兜底**读取：`str-agent.s3.endpoint/accessKey/secretKey/sessionToken/region` 或 `STRAGENT_S3_ENDPOINT` / `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` / `AWS_SESSION_TOKEN` / `AWS_REGION`；只支持 path-style 自定义端点，无 STS/凭据文件链。远程地址必须带能被识别的扩展名（否则报「无法判断文件格式」）。
- 大文件与数据持久化（T-054）：百万行 CSV 用 `stragent_import_file`（按路径），自动做确定性系统抽样（每 ⌈总行数/10,000⌉ 行取 1 行），回执含 `rows`（源文件行数）/`analyzedRows`（样本行数）/`sampling.step`/`sampling.fingerprint`；报告与追问基于样本，数字用 `stragent_list_rows` 的 `sourceRow` 回源核对。数据集注册表落 `<home>/kv`（键 `ability-dataset.<id>`，单集 32MB 上限），**重启后同一 datasetId 可取回**；落盘的是分析用的那份（大文件为样本），不是源文件。清除 `<home>/kv` 即清空已持久化的数据集。导出：`stragent_export_report(format=excel)` 产出真 `.xlsx`（多工作表，Excel/WPS/LibreOffice 可打开），`format=html` 产出离线单文件（无 CDN/JS，图表内联 SVG）。
- 指标层运维（T-055）：用户指标落 `<home>/kv` 的 `semantic.metrics`，与数据集同目录、同备份口径（拷走 kv 即带走指标；删除该键等于清空用户指标，**内置 10 个指标不受影响**）。`stragent_define_metric` 的写入在**入口**拒绝：内置同名、签名相同的重复口径、签名不同的冲突口径（改口径=换别名或先删旧条目），并把非法聚合/粒度/测试类型当天拒掉；`stragent_list_metrics` 会标注每个定义在当前数据集上是否可解析。报告回执里 `metricsAvailable` 为空表示本次没有可用指标（简报不出现指标段），`metricConflicts` 非空说明读取时剔除了与内置冲突的用户定义——按提示改名或改口径后重定义。诊断：`stragent_evaluate_metric` 返回 `找不到匹配的列`/`存在歧义` 时，先看 `stragent_get_column_profile` 的真实列名，再决定改数据还是改指标别名。注意指标值是**跨数据集同口径**的确定性结果，但时间粒度只认第一个日期列，多日期列时口径由列序决定。
- Python 沙箱授权（T-054，**高危**）：默认关闭。开启方式：`prefs.properties` 设 `compute.sandbox.enabled=true`，或环境变量 `STRAGENT_SANDBOX=1`。**开启即等同允许调用方执行任意 Python 代码（RCE）**——宿主启动横幅会打印告警。纵深防御（不是系统级隔离）：导入白名单（标准库模式仅纯计算模块，`os`/`subprocess`/`socket`/`ctypes` 等拒绝）、禁网络（socket/ssl 替换为拒绝）、受限 builtins（`open`/`exec`/`eval`/`compile` 调用即拒绝）、封进程入口（`os.system/popen/fork/exec*/spawn*`）、stderr 64KB 与 stdout 32MB 上限、10s 超时后杀整个进程树。**只在信任调用方的环境开启**；需要强隔离时把宿主放进容器/独立账号，网络与文件系统边界交给 OS。
- 取消在途调用（MCP 标准通知，**stdio 与 HTTP 传输都可用**）：对同一 `Mcp-Session-Id` 发无 id 的通知帧
  `{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":<原请求 id>}}`（返回 204）；
  长任务在下一个章/步边界退出，原请求回 `-32800`。正在进行的模型调用会跑完；stdio 与 HTTP 都支持在途取消（stdio 的取消通知由读线程就地处理）；`stragent_ask_followup` 与截断续写轮同样受取消管辖（D2 §3.8）。
- 容器场景必须 `STRAGENT_HTTP_BIND=0.0.0.0`（默认只绑回环）。
- 协议版本与无状态核心（T-056）：默认 **2026-07-28**，`tools/list`/`tools/call` 不需要 `initialize`，也不需要 `Mcp-Session-Id`。HTTP 客户端可带 `MCP-Protocol-Version: 2026-07-28`（或 `2025-06-18` / `2025-03-26`），服务端原样回显；**未知版本会回 400 并列出支持集**。旧版 `initialize` 仍可用，但响应带 `Warning: 299` 与 `initialize._meta.deprecated`（移除时间 `2027-07-28`），旧会话头只作为数据集指针路由。`--list-tools` 与 `tools/list` 同源，默认形态 44 条（T-155/T-190 按部署形态裁剪：沙箱未开不下发受控计算两档、视觉未就绪不下发 analyze_image、db 未授权不下发 db_* 6 条；db 授权 50 条 / 三就绪 53 条）。
- Tasks 扩展（T-056；**T-166 起对齐官方 `io.modelcontextprotocol/tasks` wire 格式**）：`tools/call` 的 `params._meta.task` 出现即走异步——先回任务句柄（官方 `CreateTaskResult`：`resultType:"task"` + `taskId`/`status`/`createdAt`/`lastUpdatedAt`/`ttlMs`/`pollIntervalMs`），客户端用 `tasks/get` 轮询（官方 `GetTaskResult`：状态专属字段内联——`input_required` 带 `inputRequests`、`completed` 带 `result`、`failed` 带 `error` 对象 `{code,message,data?}`）、`tasks/update` 交付输入答案（回执是**空确认**；仓内兼容扩展：`ttlMs` 或 ISO-8601 `ttl` 续期）、`tasks/cancel` 取消（回执也是**空确认**）；未知/过期任务回 `-32602`。能力协商：服务端在 `capabilities.extensions."io.modelcontextprotocol/tasks"` 公布扩展（旧形状 `capabilities.tasks` 保留）。**中途输入**：客户端声明扩展能力后，任务中的提问点把任务推进到 `input_required`，客户端经 `tasks/update` 的 `inputResponses` 交付答案，服务端带上答案重跑该次调用（提问前的副作用会重复——本仓唯一提问工具 `stragent_elicit_input` 只读）；未声明扩展能力的客户端维持 SSE 直发通道。任务表**只在进程内**：有界 128 条，working / input_required 不因 TTL 删除，终态保留 15 分钟；重启即丢。取消是协作式的，工具不理会取消自己跑完会如实记 `completed`。
- OAuth 2.1（T-056）：只在**远程绑定**且配置 `STRAGENT_OAUTH_ISSUER` 时启用。可选变量：`STRAGENT_OAUTH_AUDIENCE`（缺省 `http://<bind>:<port>/mcp`）、`STRAGENT_OAUTH_JWKS_URI`（缺省从 issuer 推导）、`STRAGENT_OAUTH_SCOPES`（逗号分隔，缺省 `mcp`）。启用后 `/mcp` 与 `/events` 只认 RS256 JWT（静态 Bearer 失效）；401 `invalid_token` / 403 `insufficient_scope` 带 RFC 9728 `resource_metadata`，客户端按元数据续期。**回环绑定不会启用 OAuth**；远程绑定未配 issuer 时**拒绝启动**（T-146 fail-closed，升级前检查见 §2.2.1）。只验 RS256，无 introspection/DPoP。行为由 `T146RemoteFailClosedTest` 与 `OAuthResourceServerTest` 钉住。
- elicitation（T-056）：`stragent_elicit_input` 向人提问。stdio 在 `serve()` 期间自动可用；HTTP 需要客户端先建立 `GET /mcp` 服务端消息流。没有通道时**立刻**返回 `action=cancel`（带 `channelAvailable=false` 与原因），不阻塞；`decline` 表示用户拒绝回答，不要换问法重试。只接受平铺原始字段（string/number/integer/boolean，可带 enum）。
- OTel 追踪（T-056，可选）：**一个变量都不配 = 完全不导出、零成本**。常用组合：
  - `OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:4318`（自动拼 `/v1/traces`）或 `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT=<完整 URL>`（优先）；
  - `OTEL_EXPORTER_OTLP_HEADERS="k=v,k2=v2"`（租户/鉴权头）、`OTEL_SERVICE_NAME`（缺省 `str-agent`）；
  - `STRAGENT_OTEL_FILE=<path.jsonl>`（无收集器时落本地，便于离线排障）；
  - `STRAGENT_COST_PER_1K_TOKENS=<USD>`：**不配就不写成本**；配了也只写估算值并标 `str_agent.cost.basis=configured price per 1K tokens`。
  客户端带 `params._meta.traceparent`（W3C）即与 `tools/call` 串成同一条链；报告回执带 `traceId`。导出队列有界（256），收集器挂掉只会丢批计数，不阻塞报告。本地验证见 §3.2。
- OTel metrics 与头采样（T-065，可选，与追踪相互独立）：配置基础端点（`OTEL_EXPORTER_OTLP_ENDPOINT`）会**自动同时启用** metrics（追加 `/v1/metrics`）；可用 `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT=<完整 URL>` 单独覆盖，或 `STRAGENT_OTEL_METRICS_FILE=<path.jsonl>` 只落文件。指标：`str_agent.tool.calls`（按 tool.name × status，取消≠失败）、`str_agent.tool.duration`、`str_agent.report.calls/duration/tokens`（按 engine.id）；cumulative，series 上限 256/仪表（超限并入 `otel.metric.overflow`），周期导出默认 60s，无数据点不发。头采样 `STRAGENT_OTEL_SAMPLER=<0.0–1.0>`（缺省 1.0 全采）：有上游 traceparent 时遵从其 sampled 标志（parent-based——上游 flags=00 则本服务 span 不上报），新 trace 根按 traceId 确定性比率判定；非法值启动告警并按全采走。
- OTel logs（T-066，可选）：配置基础端点即随 traces/metrics 一起启用；可用 `OTEL_EXPORTER_OTLP_LOGS_ENDPOINT=<完整 URL>` 单独覆盖，或 `STRAGENT_OTEL_LOGS_FILE=<path.jsonl>` 只落文件。桥把既有结构化日志（stderr 的 JSON 行）多路到 OTel——**原 stderr 输出逐字不变**（stdio 客户端零影响），异步攒批导出（满则丢行计数）；severityNumber 按 TRACE/DEBUG/INFO/WARN/ERROR 五档映射，坏行跳过。三信号（traces/metrics/logs）一个 `OTEL_EXPORTER_OTLP_ENDPOINT` 全收。

#### 2.2.1 远程部署升级前检查（T-146，BREAKING）

T-146 起，**远程绑定（非回环）未配 `STRAGENT_OAUTH_ISSUER` 将拒绝启动**——此前是 fail-open：静默回落静态 Bearer token、只在启动日志打一条 warn（OWASP CWE-636「Not Failing Securely」）。这是升级优化路线**唯一的破坏性变更**，升级前逐项核对：

1. **回环部署（默认 `127.0.0.1`）**：无影响，照常启动——本地单用户不把 OAuth 强加给你。
2. **远程部署（如 `0.0.0.0`）且已配 issuer**：无影响，OAuth 资源服务器照常启用。
3. **远程部署且未配 issuer**：升级后**启动失败**——异常信息写明两条出路：配 `STRAGENT_OAUTH_ISSUER`（可选 `STRAGENT_OAUTH_AUDIENCE` / `STRAGENT_OAUTH_SCOPES` / `STRAGENT_OAUTH_JWKS_URI`），或改回回环绑定。**静态 token 不能「就地切换」到 OAuth**：一旦配了 issuer，OAuth 启用后静态 Bearer 即失效，已分发的 token 需改由 IdP 签发。
4. **容器编排**：compose 在编排层也 fail-fast——未设置 `STRAGENT_OAUTH_ISSUER` 时 `docker compose up` 在启动前直接报错退出，不会跑起一个静态 token 的远程服务。
5. **契约有测试钉住**：「远程绑定未配 issuer → 宿主拒绝启动」「回环照常启动」两条断言在 `host` 的 `T146RemoteFailClosedTest`；工厂层断言在 `data` 的 `OAuthResourceServerTest`。

### 2.3 静态检查与文档检查（风险：中）

```bash
python scripts/lint.py                  # 0 Errors 才算通过；含警告预算制（T-072）：基线外新增警告同样 = ERROR
python scripts/check-docs.py            # 八类文档头字段 / 相对链接 / 失效字面量 / D7 状态关键字
python scripts/lint.py --update-baseline  # 清理存量后收窄警告基线（拒绝上调；基线文件即清理清单，按计数降序清）
```

- `lint.py` 的行内白名单是 `// lint:allow <理由>`，贴着违规行；不要恢复行号白名单（改一行就失效）。
- **警告预算制（T-072）**：WARNING 不再只是提示——不在基线（`scripts/lint-baseline.json`）的文件出现任何警告 = ERROR；超出基线计数 = ERROR；基线缺失/非法 fail closed。预算只收不放：清理存量后 `--update-baseline` 收窄，脚本拒绝上调任何计数；初建快照属一次性动作（落库随提交 review）。
- `check-docs.py` 是文档机制的机器门禁：新增/改名文档后必须跑；失败项按提示修文档，不要改脚本放宽。

校对器自身的回归门（改 `core/verify` 后必跑）：

```bash
# 对抗集：6 类扰动各 ≥50 例 + 干净语料 0 误报（含在 :core:test 里）
./gradlew --offline :core:test --tests "com.stragent.core.verify.*"
# 变异测试：26 个源变异体逐个编译+跑测试，杀死率 <80% 退出码 1
JAVA_HOME=<jdk17> python scripts/mutation-verify.py            # 全量（约 30 分钟）
python scripts/mutation-verify.py --list                       # 只做锚点自检
python scripts/mutation-verify.py --only <id1>,<id2>           # 只跑指定变异体
# 报告：build/reports/mutation-verify-<时间戳>.md（存活体附测试输出摘录）
```

- 变异脚本直接改 `VerifyCore.kt` / `VerifyReport.kt`，**不要与其它构建并行跑**；每条变异在 `finally` 里写回原文件，结束时还会做 SHA-256 自检。
- 锚点按「唯一子串」匹配；改实现后先跑 `--list`，锚点失配会在动文件之前中止。
- 变异必须打到行为（分流/求值/授权），只改展示标签的变异是等价变异，不计入分母也不该留在表里。

### 2.4 评测与回归基线（风险：低）

```bash
./gradlew --offline :bench:benchmark
# 评分卡：bench/build/reports/benchmark-*.md（gitignored，需重跑）
# 性能基线：bench/baseline/perf-baseline.json（-Pbench.updateBaseline 由实跑覆盖）
```

bench 13 个自建套件：numeric-accuracy / brief-accuracy / faithfulness / tool-surface / engine-parity / large-data / perf-baseline / writing-quality / concurrency-baseline（T-075：4/16/64 并发 × 快查+长任务 stub 的 P50/P95/错误率/QPS，宽门限 + `bench/baseline/concurrency-baseline.json` 跨提交对比）/ retrieval-latency（T-131）/ text-pipeline（T-096）/ hedge-latency（T-137）/ brief-latency（T-140：brief 构建耗时基准——报告链最重的计算段），外加 3 个**可选外部套件**：`external-sql-bench`（Spider 2.0-Lite SQLite 50 题，T-057）、`external-dab-bench`（T-186 DAB 三维执行正确性）、`external-chartqapro-vision`（T-187 ChartQAPro 视觉抽取，vision 门控）。跨机器有波动，只作趋势不作承诺。

外部套件（T-057，只评 SQL 执行正确性）：

```bash
# 准备数据（约 950MB，不入库；有官方 sqlite.zip 时优先本机解包）
python scripts/fetch-external-bench.py --zip D:/downloads/sqlite.zip   # 校验整包 SHA256 + 逐库校验
python scripts/fetch-external-bench.py --check-only                    # 只校验现有数据
# 运行（数据目录可换：STRAGENT_BENCH_EXTERNAL_DIR）
STRAGENT_BENCH_EXTERNAL_DIR=bench/external/data ./gradlew --offline :bench:externalBench
# 基线（只在零失败时覆盖；退化时 -Pbench.updateBaseline 只告警）
STRAGENT_BENCH_EXTERNAL_DIR=bench/external/data ./gradlew --offline :bench:externalBench -Pbench.updateBaseline
```

- 缺数据 → 显式 `[SKIP]` 退出 0（「没跑」不是「通过」，评分卡不出现通过数）；数据在但 SHA256/字节数不符 → FAIL（坏数据不得伪装成 SKIP）。
- 回归门（`bench/ExternalRegression.kt`）：相对 `bench/external/baseline/external-baseline.json` 下降 **>5% 退出 1**；总题数或 `knownFailures` 集合变化同样失败。基线入库，首跑缺失直接失败。
- 50 题中 `local331` 的官方 gold 自相矛盾，登记为已知失败（不计分）。口径、比较器语义与目录结构见 `bench/external/README.md`。

外部套件（T-187，ChartQAPro 视觉抽取；题面/图片不进仓，vision 门控）：

```bash
# 准备数据（HF test split，约 190MB；出网受限的机器可用 --rows-json 喂已取回的响应）
python scripts/fetch-chartqapro.py --answer-types number,list   # 默认落 bench/external/data/chartqapro
python scripts/fetch-chartqapro.py --check-only                 # 只校验题面与图片哈希
# 运行（进 :bench:benchmark 评分卡；题面空/数据缺/后端未配任一成立即显式 SKIP）
STRAGENT_API_KEY=<key> STRAGENT_VISION_MODEL=<vlm> ./gradlew --offline :bench:benchmark
```

- 门控：题面为空（仓内 stub）/ 数据目录缺 / vision 后端未配（`STRAGENT_API_KEY` + `STRAGENT_VISION_MODEL`）任一成立 → 显式 `[SKIP]` 退出 0；后端不可达 / 清单哈希不一致 / 全题解析失败 → FAIL（负控 10 例钉住）。
- 门禁只判溯源链完整性（`VisionManifest` 三哈希 + `verifyReport` 零未溯源）；gold 命中率是读数不是门禁（单后端单批次，不产出 VLM 质量结论）。

性能回归门（`bench/PerfRegression.kt`）：与 `bench/baseline/perf-baseline.json` 逐指标对比，**WARN ≥1.2×、FAIL ≥1.5×**；WARN 只提示，FAIL 使 `:bench:benchmark` **退出码 1**（与套件硬失败同口径，T-042）。基线只在「本轮无 FAIL 且显式 `-Pbench.updateBaseline`」时覆盖，退化值不会被写成新基线。驻留内存口径 = 解析结束后显式 GC、数据集仍被强引用时的堆增量（未 GC 的读数会把待回收垃圾算进去，D5 TS-023）。
- **分布样本口径（D25 Q1 / P-231）**：基线条目可带 `samplesMs` 与 `samplesMemoryMb` 两个分布样本数组；样本 ≥3 条时判据自动稳健化——**中位数**作基线、**FAIL = max(1.5×中位, P90×1.1)**（超出观测分布才算退化）。`-Pbench.updateBaseline` 刷新基线时**保留并追加**样本窗口（最近 13 条），不会把分布抹成点值。
- **`perf-baseline` 的测量纪律（P-231）**：100K 行解析的耗时与采样峰值都取 **min-of-5**（每轮先 GC，5 轮取最快/最低）——共享 runner 上单次测量噪声实测 ±25%（345–433ms），单次采样会把「机器当时的负载 + 上一个套件 large-data 留下的垃圾」一起量进去；噪声只会让每次更慢，**最小值才是回归检测该用的统计量**（与 brief-latency 同一纪律）。真退化会让 5 轮全部变慢，最小值照样抬头。**不要**把本机实测的 248ms/107MB 当成承诺，跨机器只作趋势对比。

模型替身评测（T-052，**不是真实模型评测**）：

```bash
./gradlew --offline :host:test --tests "com.stragent.host.ModelEvalSubstituteTest"
# 评分卡：host/build/model-eval/scorecard.md（gitignored，每次重跑重生成；冻结副本 docs/D18-模型评测报告.md）
# 评审包重建：python scripts/model-eval-packets.py（匿名 P/Q 编号 + 固定种子；标签在 host/src/test/resources/model-eval/）
```

48 份替身报告走真实经典流水线与双闸；κ 是确定性 rubric 与同族评审标签的一致性，不代表人类一致性。真实 Key 到位后替换语料与评审即可，统计管线不动（D18）。

真实模型后端抽样（T-061，**opt-in；会真实计费**）：

```bash
# Key 只放环境变量，不写文件；默认 :host:test 与 CI 不跑本任务
JAVA_HOME=<JDK 17> STRAGENT_REAL_LLM_KEY=<key> \
STRAGENT_REAL_LLM_TYPES=standard,deepdive \
STRAGENT_REAL_LLM_SCORECARD=batch-a-scorecard.md \
./gradlew --offline :host:realLlmTest --rerun
# 评分卡：host/build/model-eval/real/batch-a-scorecard.md（gitignored；冻结摘要 docs/D20-真实后端抽样报告.md）
# 可选：STRAGENT_REAL_LLM_MODEL（默认 deepseek-flash）、STRAGENT_REAL_LLM_BASE_URL、STRAGENT_REAL_LLM_RUNS（1–3）
```

单份空回/超时记为失败行后继续；鉴权/缺 Key 整批上抛。Gradle 不把环境变量当任务输入，重跑务必带 `--rerun`。

### 2.5 代码生成器（风险：中；规范源与生成器都在本仓，T-058）

```bash
python scripts/gen-report-libs.py --check   # 门禁：三个生成物与规范源逐字节一致（lint.py 也会跑）
python scripts/gen-report-libs.py --write   # 唯一更新路径：重写三个生成文件
```

- 规范源（UTF-8 JSON，随仓入库）：`scripts/reportlib/report-libs.json`（8 报告类型 / 8 风格 / 47 行业）、`report-cases.json`（真实案例）、`industry-match.json`（行业信号词 + 匹配阈值）。
- 生成物：`core/src/main/kotlin/com/stragent/core/report/{ReportLibData,ReportCasesData,IndustryMatchData}.kt`；文件头写明「由生成器生成——勿手改」。
- 文字内容按冻结的 TS 参考实现**逐字保留**（T-058 从既有生成物反向抽取成 JSON，未改一句提示词）；换文案只改 JSON 再 `--write`。
- 校验接线：`python scripts/lint.py` 与 CI build-gate 都执行 `--check`；手改任一生成文件 → ERROR（退出 1，首个差异行会打印出来）。
- 能力契约（`stragent_*`）不走生成器：`data/AbilityContracts.kt` 由本仓直接维护。

### 2.6 金标（已 vendoring，无需外部服务器）

能力契约金标随仓库提交于 `data/src/test/resources/ability-goldens.json`，`AbilityGoldenTest` 逐字段对拍；bench 的 `fixtures/baseline/*.json` 同样入库。禁止手抄/手改金标。

### 2.7 git 提交（风险：低）

每个功能一个 commit，message 写清**改了什么 / 为什么 / 怎么验证**（含测试数，C-05）；提交前 `git status` 核对暂存清单。**禁止 `git add -A`**，按显式路径 stage。

### 2.8 推送 内部 Git 服务（风险：低，但属于新的授权动作）

- 远程：`origin` = `ssh://git@<内网主机>:<port>/<user>/str-agent.git`（私有；SSH 端口 **222**，用户固定 `git`，公钥免交互）。
- 推送：`git push -u origin master`。
- **建仓**（换设备后若目标仓库不存在）：实例未开 push-to-create，须用本机 `git-delivery` 技能的幂等脚本
  `py -3 ~/.reference-harness/skills/git-delivery/scripts/内部 Git 服务_repo_ensure.py <user>/str-agent`；
  令牌按该技能的固定顺序取（环境变量 `INTERNAL_GIT_TOKEN` → `~/.config/example/内部 Git 服务.token`），
  **不要翻凭据管理器**（那里是另一份失效条目，会造成 401 误判）。
- **推送后必须自证**：`git rev-list --count origin/master..master` = 0；`git log --oneline origin/master..HEAD` 为空；
  `git ls-remote origin refs/heads/master` 的哈希 == `git rev-parse master`。
- **推送前先 fetch 记账**：`git fetch origin` 后再看领先/落后，避免替别人发布或把远端新提交覆盖掉。
- **最近一次实跑（2026-10-28，T-036）**：`fetch` 后 ahead 14 / behind 0、工作区干净；`git push origin master` 推进 `061c270..37b48d1`；四项自证全部通过（ahead 0、`git log origin/master..HEAD` 为空、`ls-remote` 哈希 == `rev-parse master`、基线 `94044af` 仍在远端历史）。证据：D4 P-071。

### 2.9 CI（push / PR / 手动全量，自托管 Windows runner；2026-10-29 起实跑）

`.内部 Git 服务/workflows/smoke.yml` 分两个 job，`runs-on: windows`（自托管 CI 执行器，见 §2.11）：

1. **smoke 探针**：工作区结构、Gradle wrapper 与 `gradle/verification-metadata.xml` 必须在位、`distributionSha256Sum=` 已固定、**金标文件检出后必须是 LF**（防 autocrlf 回归，D5 TS-041）。
2. **build-gate**：依次校验 `JAVA_HOME` 为 JDK 17 → `./gradlew --no-daemon test jacocoTestReport -Pcoverage` → `python scripts/coverage-gate.py` → `./gradlew --no-daemon :bench:benchmark`（13 套件，外部无数据显式 SKIP）→ `:bench:externalBench` → `python scripts/gen-report-libs.py --check` → `python scripts/lint.py` + `python scripts/check-docs.py`；超时 30 分钟。checkout 同时支持 PR（`PR_CLONE_URL`/`PR_REF`）与 push（`SERVER_URL`/`REPO`/`REF`）两种 ref 形态。

触发：push `master`/`main`、`pull_request`、`workflow_dispatch`。按需重跑可用 API：`POST /api/v1/repos/<user>/str-agent/actions/runs/{id}/rerun`（201 表示接受，生成新 attempt）。

**整体转绿（run 1599 attempt 2，`c1ed74e`，2026-10-29）**：930 例 0 失败 0 跳过（138 XML）、覆盖率 88.12%（17532/19896）≥ 下限 87.77%、benchmark 879/879 ALL PASS（外部 SKIP）、生成物 `--check` 3 文件一致、`lint.py` 0 Errors / 3750 Warnings（299 文件）、`check-docs.py` 27 文件 0/0；Job 约 7 分钟。JaCoCo 与评测报告的 artifact 上传只是附件（`continue-on-error`），不参与门禁。

**编码修复后的确认**：`JAVA_TOOL_OPTIONS` 让 `java -version` 多出一行 `Picked up …`，run 1600 的 JDK 校验假失败（D5 TS-042）；探针改为按内容匹配后，run 1601（`9f11c9c`）build-gate 6m02s 复跑全绿（测试 4m27s、覆盖率 88.12%、benchmark 879/879、lint 0/3750、docs 0/0）。

**T-059 实跑（run 1604，`bbd1704`，2026-10-29）**：push 后自动触发，smoke 6 步 + build-gate 11 步全部 success；build-gate 7m12s（测试 4m54s）——**935 例 0 失败**（artifact 报告：core 413 / str-agent 71 / data 190 / engine-duckdb 5 / host 226 / bench 30）、覆盖率 **88.11% ≥ 87.77%**、benchmark **879/879 ALL PASS**（外部 SKIP）、lint **0 Errors / 3756 Warnings**（300 文件）、check-docs 27 文件 0/0、生成物 `--check` 一致。

**T-060 实跑（run 1607，`e1274a9`，2026-10-29）**：push 后自动触发，smoke 6/6 + build-gate 11/11 success；build-gate **7m01s**（测试构建 5m）——**937 例 0 失败 0 跳过**（artifact 报告：core 413 / str-agent 71 / data 190 / engine-duckdb 5 / host 228 / bench 30）、覆盖率 **88.11%（17568/19939）≥ 87.77%**、benchmark **879/879 ALL PASS**（1m36s；外部 SKIP，缺 20 个数据库）、lint **0 Errors / 3756 Warnings**（301 文件）、check-docs **28 文件 0/0**、生成物 `--check` 一致。

**T-061 实跑（run 1610，`689dbb7`，2026-10-29）**：push 后自动触发，smoke 6/6 + build-gate 11/11 success；build-gate **5m58s**（测试构建 4m00s）——**937 例 0 失败 0 跳过**（分模块与本地一致：core 413 / str-agent 71 / data 190 / engine-duckdb 5 / host 228 / bench 30）、覆盖率 **88.11%（17568/19939）≥ 87.77%**、benchmark **879/879 ALL PASS**（1m24s；外部 SKIP，缺 20 个数据库）、lint **0 Errors / 3756 Warnings**（302 文件）、check-docs **29 文件 0/0**、生成物 `--check` 一致。真后端测试 `:host:realLlmTest` 需 Key，**不在 CI 内**。

**T-062 实跑（run 1613，`b1446b4`，2026-10-29）**：push 后自动触发，smoke success（4s）+ build-gate success；build-gate **6m44s**（测试 + JaCoCo 4m44s、benchmark 1m37s、lint/docs 9s）——**947 例 0 失败 0 跳过**（artifact 报告与本地一致：core 422 / str-agent 71 / data 191 / engine-duckdb 5 / host 228 / bench 30）、覆盖率 **88.17%（17651/20019）≥ 87.77%**、benchmark **879/879 ALL PASS**（外部 SKIP，缺 20 个数据库）、lint **0 Errors / 3774 Warnings**（303 文件）、check-docs **29 文件 0/0**、生成物 `--check` 一致。`RealBackendEvalTest` 被默认 `:host:test` 排除，CI 不需要 Key。

**CI 不是沙箱**：host 模式按 runner 启动用户的权限直接执行，能读该用户全部文件与 `~/.gradle`；能推分支的人即可在该主机运行任意 `run:` 脚本。仓库与实例保持私有。

### 2.10 数据库工具运维口径（风险：低）

- **只读的硬保证是数据库账号**，不是工具层校验：请给宿主配只读账号（仅 `SELECT`/`WITH` 权限），工具面的拒绝只是纵深防御。`db_connect` / `db_query` 描述与启动横幅均写明这一点。
- 工具层会拒绝：多语句、非 `SELECT`/`WITH` 开头、危险关键字、文件/网络来源函数（`read_*`、`glob`、`httpfs`、`*_scan`、`sqlite_attach`、`readfile` 等）与路径字面量；被拒绝属于**预期行为**，不是驱动故障（错误信息含 `禁止`/`只允许`/`来源`）。
- 每次查询：外层 `LIMIT 50001` 探针 + 最多返回 5 万行（`truncated=true` 表示截断）+ 5s 看门狗取消（超时抛 `SQLTimeoutException`）。超时后用同一 `connectionId` 可继续查询；若驱动不支持 `Statement.cancel()`，超时可能退化为「等查询自然结束」（DuckDB 已实测支持）。
- `connectionId` 形如 `db_<UUID>`；宿主进程重启后连接全部失效，需重新 `db_connect`。

### 2.11 自托管 CI runner（Windows，T-023）

- **位置与身份**：`<本机用户目录>\toolchain\CI 执行器`（仓外目录）；二进制 `内部 Git 服务-runner.exe` **v5.2.4**（CI 执行器 v5 起改名，SHA-256 核对后安装）；注册名 `stragent-win-02`（runner id=4），标签 `windows:host`（内部 Git 服务 API 显示为自定义标签 `windows`）。实例全局与仓库两级清单都要看：`GET /api/v1/admin/actions/runners`、`GET /api/v1/repos/{o}/{r}/actions/runners`。
- **启动**：用 `run-runner.cmd` 启动，而不是直接起 `内部 Git 服务-runner.exe daemon`。启动器显式设置：
  - `JAVA_HOME=<本机用户目录>\toolchain\jdk-17`（JDK 17.0.2）
  - `PATH` 前置 `%JAVA_HOME%\bin`、`<本机用户目录>\AppData\Local\Python\pythoncore-3.14-64` 与其 `Scripts`、`C:\Program Files\Git\{cmd,bin,usr\bin}`
  - `PYTHONIOENCODING=utf-8`、`PYTHONUTF8=1`、`GRADLE_USER_HOME=<本机用户目录>\.gradle`
  - 启动器内 `内部 Git 服务-runner.exe daemon >> daemon.out.log 2>> daemon.err.log`；窗口是否隐藏取决于怎么启动这个 cmd，不是脚本内的设置。
- **为什么必须显式环境**：runner 继承的是启动它的会话环境；首跑时作业被一个 SYSTEM/Session 0 的旧 runner 抢走，PATH 里没有用户级 Python，`python: command not found`（D5 TS-043）。把路径写进启动器后，作业环境与启动会话无关。
- **停止**：任务管理器结束 `内部 Git 服务-runner.exe`（当前无服务化/无自启；主机注销或重启即停）。
- **换机 / 重注册**：先吊销旧注册（`DELETE /admin/actions/runners/{id}` 与仓库级同 id），再 `POST .../actions/runners/registration-token` 取令牌，执行
  `内部 Git 服务-runner.exe register --no-interactive --instance http://<内网主机>:8888 --token <token> --name stragent-win-02 --labels windows:host`。
  注册信息落在同目录 `.runner`（含明文令牌，靠文件 ACL 保护；不要提交、不要贴日志）。
- **能力边界**：host 模式、单 runner 单并发，smoke 与 build-gate 顺序执行；作业以启动用户身份运行，**不是沙箱**；共享该用户 `~/.gradle` 缓存，耗时不代表冷机 CI（D7 T-023 边界）。

## 3. 常用命令清单

| 命令 | 用途 | 风险 |
|---|---|---|
| `./gradlew :core:compileKotlin` | 最小编译验收门 | 低 |
| `./gradlew :str-agent:test` | Agent 内核 / 编辑部 / 插件测试 | 低 |
| `./gradlew :data:test` | 存储 / 解析 / MCP 桥 / 会话并发测试 | 低 |
| `./gradlew :host:test` | 宿主装配 + MCP 端到端 + 工具面测试 | 低 |
| `./gradlew --offline :bench:benchmark` | 量化评测（13 自建套件 + 可选外部套件） | 低 |
| `STRAGENT_BENCH_EXTERNAL_DIR=bench/external/data ./gradlew --offline :bench:externalBench` | 外部 SQL 基准（需约 950MB 数据，缺数据 SKIP） | 低 |
| `python scripts/fetch-external-bench.py --zip <sqlite.zip>` | 拉取/校验外部基准数据（固定 zip SHA256 + 逐库校验） | 中 |
| `./gradlew :core:test :str-agent:test :data:test :engine-duckdb:test :host:test jacocoTestReport -Pcoverage` | 生成覆盖率报告（JaCoCo 必须显式开启） | 低 |
| `python scripts/coverage-gate.py` | 覆盖率门禁（低于基线 0.1pp 退出 1；`--write` 才改基线） | 中 |
| `./gradlew :host:installDist` | 生成 `build/install/str-agent-mcp` | 低 |
| `python scripts/lint.py` | 静态分析（0 Errors 才过） | 中 |
| `python scripts/check-docs.py` | 文档一致性检查 | 低 |
| `python scripts/mutation-verify.py` | 校对器变异测试（杀死率 <80% 退出码 1；独占构建） | 中 |
| `python scripts/gen-report-libs.py --check` | 报告库生成物一致性（`--write` 才是更新路径） | 中 |
| `docker build -t str-agent-mcp:verify .` | 构建镜像（允许联网） | 中 |
| `docker compose up -d --build` | 起容器（HTTP 7787） | 中 |

### 3.1 容器化（D15 T9）

```bash
# 远程部署（容器 = 远程形态）：必须显式声明身份源（T-146 fail-closed）
STRAGENT_OAUTH_ISSUER=https://idp.example.com docker compose up -d --build   # issuer 未设时 up 在启动前直接报错退出
# token 从 issuer（IdP）签发——启用 OAuth 后静态 Bearer token 失效，
# `token` 子命令取到的静态 token 不再被接受（授权发现见 §2.2 OAuth 段）。
docker compose logs -f                          # 看日志
docker compose down                             # 停止（数据卷保留）
```

三条口径：

1. **构建**用 `:host:installDist` 产物（`bin/ + lib/` 含全部运行时依赖），不用 plain jar——普通 jar 缺 kotlinx/duckdb，容器内会 `NoClassDefFoundError`；镜像构建**允许联网**解析依赖，本地开发仍按纪律 `--offline`。两个基础镜像按 **manifest-list digest** 固定（T-057）：`gradle:8.10.2-jdk17@sha256:c2900…`、`eclipse-temurin:17-jre-jammy@sha256:c3579…`；digest 经 docker.1ms.run 与 docker.m.daocloud.io 两个代理交叉核对，升级镜像须同时改 digest 并重建验证；builder 内依赖校验生效，清单缺失会在配置期失败（D5 TS-037）。外部基准数据经 `.dockerignore` 排除，不进行构建上下文。
2. **监听地址**默认回环。容器内必须 `STRAGENT_HTTP_BIND=0.0.0.0`，否则端口映射到的是容器回环、宿主机连不上；**T-146 起远程绑定还必须配 `STRAGENT_OAUTH_ISSUER`（fail-closed，升级前检查见 §2.2.1），compose 在编排层也 fail-fast（未设 issuer 时 `up` 直接报错退出）**。
3. **Web UI（`/ui`）依赖 Alpine.js CDN**，离线不可用；其定位是事件查看器，不渲染报告正文/图表（AD-023）。其余能力（MCP 工具面）完全离线。

**验证记录（2026-10-28）**：单容器路径——`docker build -t str-agent-mcp:verify .` 成功；`docker run --rm ... --capabilities` / `manifest` 正常；映射端口后带 Bearer 调 `initialize` 返回 `serverInfo.version=1.0.0`、`tools/list` = 44。compose 全链（同日，T-038）——`docker compose up -d --build` 后容器数秒内 `healthy`；`exec -T str-agent-mcp /app/bin/str-agent-mcp token` 取到 16 位 token（**T-046 前的形制**；升级后新生成/轮换为 32 hex，旧卷里的 16 hex 首启自动轮换，见 §2.2）；无 Bearer 401，带 Bearer `initialize`/`tools/list` 通过（44 条），中文表导入正常；`down` 后卷 `str-agent_str-agent-data` 保留，重启后 token 不变（轮换标记落盘后同样稳定）。**注意**：在 Windows Git Bash 里直接内联中文 JSON 会被按 GBK 编码（D5 TS-021），请求体请用 `\uXXXX` 转义或 UTF-8 文件 `--data-binary @file`。**未验证**：`STRAGENT_API_KEY` 环境变量注入路径（无可用 Key，T-037）。

> **T-146 注记（2026-11-11）**：上述验证记录是 **T-146 前的历史实测**——「`exec … token` 取静态 Bearer → 带静态 token 调用」的流程已随 fail-closed 失效（compose 远程部署必须配 issuer，启用 OAuth 后静态 Bearer 不被接受）。构建 / healthcheck / 卷保留 / Bearer 强制等其余结论仍有效；OAuth 下的容器全链实测（issuer + JWT 调用）留待有真实 IdP 的环境补测，本机无 IdP，**如实登记为未验证**。

### 3.2 本地 OTel 收集器（Jaeger all-in-one，T-056）

```bash
# 1) 起收集器（OTLP HTTP 4318；UI/API 16686）
docker run -d --rm --name str-agent-jaeger \
  -e COLLECTOR_OTLP_ENABLED=true \
  -p 16686:16686 -p 4318:4318 \
  docker.m.daocloud.io/jaegertracing/all-in-one:1.57

# 2) 跑 env-gated 端到端测试（默认跳过，不设变量时不发任何网络请求）
STRAGENT_OTEL_E2E_ENDPOINT=http://127.0.0.1:4318 \
STRAGENT_OTEL_E2E_UI=http://127.0.0.1:16686 \
JAVA_HOME=<jdk17> ./gradlew --offline :host:test --tests 'com.stragent.host.JaegerOtlpE2ETest'

# 3) 看树：UI http://127.0.0.1:16686 → service=str-agent-e2e；
#    或 API /api/traces?service=str-agent-e2e&limit=20 读 CHILD_OF 关系
docker rm -f str-agent-jaeger
```

验证口径（2026-10-29 实跑）：带 `_meta.traceparent` 调 `tools/call stragent_generate_report`，Jaeger 里能看到
`tools/call stragent_generate_report`（父 = 客户端 span）→ `report.generate` → `report.stage:*` 的完整父子关系；
`gen_ai.operation.name` / `gen_ai.system` / `gen_ai.usage.total_tokens` / `str_agent.engine.id` / `str_agent.cost.*`
与 `service.name` 均到达后端。**边界**：只验证 Jaeger（Tempo 未实测）；Docker 镜像走 daocloud 镜像源，离线机器需预拉。

## 4. 故障排查入口

| 症状 | 先查 |
|---|---|
| 编译 Unresolved reference（agent 类） | D5 TS-010（已关闭） |
| `serverInfo.version` 是 `unspecified` | D5 TS-016（子项目版本继承） |
| `--list-tools` 与 `tools/list` 不一致 | D5 TS-019（工具面唯一事实源） |
| 中文输出重定向后 JSON 解析失败 | D5 TS-017（CLI UTF-8） |
| 数据库工具报只读/注入相关错误 | D5 TS-018 + D3 AD-024 |
| Docker 容器启动 `NoClassDefFoundError` / wrapper 缺失 | D5 TS-020 + D6 §3.1 |
| 与 TS 对拍数值不一致 | D5 TS-004/TS-005 + CONVENTIONS C-04 |
| tier-1 与 tier-2 数字不一致 | bench `engine-parity` 失败明细 + `DuckDbSql` 与 `Csv.parseNumber` 逐条对照 |
| bench 评分异常 | `bench/build/reports/benchmark-*.md` 逐项；baseline 在 `bench/baseline/` |
| 外部基准 `[SKIP]` / 分数异常 | 数据未落盘（`fetch-external-bench.py`）或校验和不符；D5 TS-038 + `bench/external/README.md` |
| 冷构建 `Dependency verification failed` | 校验清单缺产物（热缓存生成漏项）：D5 TS-037，用空 `GRADLE_USER_HOME` 重录 |
| 覆盖率门禁失败 | 先看 `coverage-gate.py` 输出的分模块降幅；确认 `-Pcoverage` 生成了新报告；确属重构导致才 `--write` |
| MCP 客户端连不上 | 端口 7787 被占/未起；token 从 `--token` 取；桥默认只绑 127.0.0.1（容器场景见 §3.1） |
| HTTP 返回 400 并列出协议版本 | 客户端发了不支持的 `MCP-Protocol-Version`；改用 2026-07-28 / 2025-06-18 / 2025-03-26（§2.2） |
| 响应带 `Warning: 299` 或 `initialize._meta.deprecated` | 旧协议弃用提示，不是错误；2027-07-28 后旧版协商将失效（§2.2、AD-037） |
| `tasks/get` 回 `-32602` 或找不到任务 | 任务只在进程内、终态保留 15 分钟；宿主重启或换进程后句柄失效（§2.2） |
| 401 `invalid_token` / 403 `insufficient_scope` | 远程绑定启用了 OAuth：按 `WWW-Authenticate` 的 `resource_metadata` 与 scope 续期；回环不会启用 OAuth（§2.2、D5 TS-036） |
| `stragent_elicit_input` 立即返回 `cancel` / `channelAvailable=false` | 客户端未建立 `GET /mcp` 服务端消息流（HTTP）或未用 stdio；按 cancel 语义继续，不要重试（§2.2） |
| Jaeger/Tempo 里没有 span | 未配置 `OTEL_EXPORTER_OTLP_(TRACES_)ENDPOINT` 或 `STRAGENT_OTEL_FILE`；端点应指向 4318；见 §3.2 的实跑命令 |
| 报告报「没有配置 xxx API Key」 | 设 `STRAGENT_API_KEY`，或写入 `<home>/api-key` |
| 长报告崩溃后没续跑 / 疑似回放旧稿 | D5 TS-029；看 `<home>/checkpoints` 残留与阶段签名；`agent.checkpoint=off` 可关闭断点 |
| 脚本中文/特殊字符报错 | D5 TS-007 + C-09 |
| 换设备后构建失败（JDK 找不到） | §1 首次搭建；检查 `JAVA_HOME`（D5 TS-015） |
| 指标求值报「找不到匹配」「存在歧义」 | §2.2 指标层运维；用 `stragent_get_column_profile` 核对真实列名，再决定改数据还是改指标别名 |
| 报告没有「指标口径」段 / 回执 `metricConflicts` 非空 | §2.2；`stragent_list_metrics` 看 resolved 标注；冲突定义改名或改口径后重定义（内置优先，冲突项被剔除） |
| Parquet 导入报「Parquet 读取失败」 | 文件不是 Parquet、已损坏或用了不支持的压缩编码；错误附「可能原因」，别把其他格式改扩展名（§2.2） |
| JSONL 报「第 N 个非空行不是合法 JSON / 是 JSON 数组」 | 修对应源行；JSONL 要求每行一个 JSON 对象，数组/标量行不支持（§2.2） |
| `s3://` 报 403 / 「凭据不完整」 | 私桶需要成对的 accessKey+secretKey（系统属性或环境变量）；只有一半会直接拒绝（§2.2） |
| `gs://` 报 403 | GCS 只支持匿名公共桶；私有桶改用预签名 `https://` URL（§2.2） |
| 远程对象报「下载中断」/导入后临时目录残留 | D5 TS-040：半截文件会被删除并报中断；检查网络与 Content-Length 是否一致 |
| CI 作业报 `python: command not found`，或工作区在 `systemprofile\.cache\act` 下 | D5 TS-043：作业被旧 runner 抢走 / runner 环境未显式声明（§2.11） |
| CI 金标测试只在 fresh clone 红（差异是 `\r`） | D5 TS-041：autocrlf 改写检出字节；检查 `.gitattributes` 与 clone 参数、跑 smoke 探针 5 |
| CI 日志中文乱码 / `UnicodeEncodeError: 'gbk'` | D5 TS-042：workflow 顶层编码变量缺失；JVM 与 Python 各有一个开关 |
| 文档链接/字段检查失败 | 跑 `python scripts/check-docs.py` 看具体项 |

## 5. 维护窗口与操作禁令

- **禁止修改外部上游仓库 `the upstream host project`**（冻结的 TS 参考实现）；报告库字面数据只经 `scripts/reportlib/*.json` + `python scripts/gen-report-libs.py --write` 更新。
- **禁止手改生成文件**：`ReportLibData.kt` / `ReportCasesData.kt` / `IndustryMatchData.kt` / `AbilityContracts.kt`。
- **禁止引入 Android / GUI / 安装包相关依赖**（AD-020）：本仓纯 JVM；禁止倒回 AGP / Compose / Swing / JavaFX，也禁止重新长出「自带界面」的交付物。
- **禁止依赖方向倒置**（唯一方向 `host → data → str-agent → core`；`bench`/`engine-duckdb` → core 为旁路）。
- **禁止 `core`/`data`/`str-agent` 依赖 `:engine-duckdb`**（原生库会拖慢所有依赖方；tier-2 只由 `bench`/`host` 引用）。
- **禁止升级依赖版本**（Kotlin / serialization / coroutines / DuckDB 版本对齐表在根与各 build.gradle.kts 注释）。
- **禁止明文 API Key 入库或进 `prefs.properties`**；只走环境变量或本机密钥文件。
- **禁止 `git add -A`**；按显式路径 stage，提交前核对。
- **禁止把「语法检查 / buildx --call check」写成「构建已验证」**（D5 TS-020）；发布链只认实构建 + 容器冒烟。
- **禁止把静态工具清单当事实源**（AD-025）；工具面以运行时 `tools/list` 为准。
- **换设备前**：确保项目目录（含 `.git`）已迁移**或**已推送到可达远端；当前 `origin` 已存在，但本地可能领先，先 `git rev-list --count origin/master..master` 现取再决定是否推送（推送需另行授权）。
- **大规模验证前确认工作区静止**：不要在有未提交改动或后台任务时跑全量门禁，否则结果不可归因。
