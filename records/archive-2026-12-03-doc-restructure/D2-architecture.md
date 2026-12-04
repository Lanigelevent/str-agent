# D2 · 架构说明（Architecture）

> 创建：2026-10-25 ｜ 状态：维护中（2026-10-28 按当前形态整体重写）｜ 权威范围：模块组成、依赖方向、数据/控制流、外部接口、部署拓扑、关键约束、架构性局限。旧版见 `memory/archive/docs-2026-10-28/D2-architecture-2026-10-25.md`。

## 1. 系统总体组成与分层

```
str-agent/  (Gradle 多模块；Kotlin 2.0.21 / JDK 17 / Gradle 8.10.2；全模块纯 JVM)
├── core/          纯逻辑内核：分析、统计、报告、提示词、溯源、端口抽象、i18n、日志
├── str-agent/     Agent 引擎与插件本体（包名 com.stragent.agent，依赖 core）
├── data/          适配层：存储、LLM/vision HTTP、解析器、能力契约、MCP 桥、日志与限流
├── engine-duckdb/ tier-2 列式引擎（DuckDB 实现，仅 bench/host 引用）
├── bench/         纯 JVM 评测基座（13 个自建套件 + 1 个可选外部套件，无 LLM 依赖）
└── host/          参考宿主 + 无头 MCP 服务器（装配层 + 对外工具面 + Docker 入口）
```

依赖方向（单向，违反即缺陷）：

```
host → data → str-agent → core
  └────→ engine-duckdb ──┘   （旁路：只有 host/bench 能引用）
bench ────────────────────→ core（旁路）
```

`core` 不知道 agent 存在，`str-agent` 不知道 data 与宿主存在，`data` 不依赖 `str-agent`。Android / GUI / 安装包相关依赖被禁止（AD-020）。

## 2. 模块职责边界

### 2.1 core（纯 Kotlin，零 Android 依赖）

| 包 | 职责 |
|---|---|
| `csv` | `CsvParser`（分隔符探测、引号、类型推断、去重表头、`parseDelimitedFull` 不截断解析）、`CsvSampler`（确定性系统抽样 + SHA-256 指纹 + 行号回链；可指定字符集）、`TableText`（JSON/HTML/MD 粘贴解析与格式识别） |
| `io` | `TextEncoding`：编码探测（BOM → 严格 UTF-8 探针 → GB18030 → ISO-8859-1），判定理由与 BOM 字节数随回包；`reader` 统一剥 BOM（T-058） |
| `jsonl` | `JsonlSampler`：两遍流式扫描（全量键并集 + 数值列判定 + SHA-256 指纹 + 系统抽样），坏行报「第几个非空行」，嵌套值转紧凑 JSON 并标记（T-058） |
| `dataset` | `Dataset`、`summarize`/`aggregateBy`（share 分母纪律）、质量/离群/相关、默认列选择、ID 列识别、`finalizeAggregate`（tier-1/tier-2 共用收尾） |
| `stats` | 同比/环比、分组同比、交叉表、分组走势、极值、序列、下钻、量价归因；`Forecast`、`WhatIf`、`Regression`、`HypothesisTest`；`AnalysisContract`（契约 JSON 与比对的单一事实源） |
| `brief` | `buildDatasetBrief`（跨语言逐字节金标）、`formatNumber`（JS 千分位语义） |
| `report` | 章节规划/分章消息、报告库（47 行业 / 8 类型 / 8 风格，规范源 `scripts/reportlib/*.json` + 生成器 `scripts/gen-report-libs.py`，生成文件禁手改）、`ReportTypeProfiles`（按类型取风格/章节/引导的单一数据源）、结构规则、写作规则、`AnomalyScan`、`Attention`、`TargetLength`、`WritingAudit`、`ReviewerAgent` |
| `verify` | `verifyReport`：数字溯源与算式复核（约 1.3k 行），agent 自检与报告退稿的底座 |
| `ai` | `InsightOrchestrator`（经典流水线）、`Followup`、`InsightPrompt`（提示词栈）、`ChatStep`（截断续写）、`AgentDataTypes`（共享 DTO） |
| `caliber` | 口径信号词抽取与 `<user_caliber>` 注入块（独立于数字白名单） |
| `memory` | 跨会话记忆规则：事实模型、归一/去重键、`memoryBlock` 注入块、条数/字数/预算上限 |
| `semantic` | 跨数据集语义层：`SemanticTerm`、候选抽取、列名匹配、`<semantic_layer>` 注入块、版本门控 |
| `ports` | `LlmClient` / `DatasetStore` / `PrefsStore` / `SearchClient` / `VisionClient` 接口 |
| `engine` | `AnalysisEngine` 抽象、`EngineTier`、`InMemoryEngine`、`EngineRouter`（报告恒 tier-1；超阈值或指名走 tier-2；不可用回落并显式提示） |
| `chart` | `ChartSpec`、8 类图表的 SVG 渲染器、ECharts option 构造、`EChartsOptionReader`（外部 ECharts option → `ChartSpec`，离线导出用） |
| `compute` | 受控表达式求值器（白名单语法、确定性）与 `ComputeProvider`/`ComputeManifest` 契约 |
| `eval` | Agent 执行轨迹评估与失败模式识别（纯规则、确定性） |
| `trace` | 分析 `InsightTrace`、溯源 `ProvenanceManifest`、视觉 `VisionManifest` |
| `i18n` | 中英文消息表（`Messages`），错误与提示统一走此出口 |
| `format` / `observability` | 展示格式化工具；JSON 单行结构化日志 |

### 2.2 str-agent（Agent 引擎与插件本体）

| 文件/包 | 职责 |
|---|---|
| `AgentTool` / `BuiltInTools` / `PluginRegistry` | 工具接口与注册表、16 个策展分析工具（含 `audit_report`）+ 2 个网络工具（仅进程内）；插件 JSON 的加载/校验/内置 id 保护 |
| `AgentLoop` | JSON 文本协议循环：`{thought,tool,args}` / `{tool:"finish"}`；内建 `submit_plan` / `record_finding` / `suggest_chart`（有状态、不缓存）；同参纯工具缓存；修复重试 ≤2；步数预算；取消信号 |
| `EditorialDept` | 编辑部五阶段：主编选题 → 并行记者（声明序合并）→ 主笔（可分章）→ 确定性核查退稿（≤2 轮）→ 终审 |
| `AgentEngine` / `AgentIntegratedOrchestrator` / `AgentReportDelegate` | 引擎选择（classic / 插件 id）与三条报告路径的组装；引擎实现经 `ReportEngine` 接口 + `ReportEngineRegistry` 注册，选择处不再按 `kind` 字符串 switch（T-058 / AD-040）；失败回落 classic，**取消不回落**；取消信号沿报告链透传 |
| `HarnessContract` | 所有插件共享的 harness 系统契约（单 JSON 输出、数字必须来自工具结果、audit 先行、步数预算） |
| `IntentClarifier` | 追问前的确定性澄清闸，命中时注入 `<intent_gate>` |
| `ProgressBus` / `UiEventBroadcaster` | 进度总线双通道：同步链路走线程局部，并行协程走 `ThreadContextElement`（T-048，业务签名零改动）；跨请求 UI 事件广播（SSE `/events`，按会话订阅/隔离） |
| `StepSearchClient` | 阶跃 MCP 搜索客户端（SSE + JSON 双解析） |
| `plugin/` | `HostPlugin` 契约、`StrAgentPluginManifest`（the reference harness 语义 + `toDshManifestJson()`）、`StrAgentPlugin`、`StrAgentHost`（装载/卸载/路由 + `inject` 能力安全校验）、`DshContract` |

### 2.3 data（纯 JVM 适配层）

| 文件 | 职责 |
|---|---|
| `FilePrefs` / `FileDatasetStore` | Properties 原子写；Base64url 键名 KV 与按前缀删除；prefs 在 POSIX 上收紧为 600（Windows ACL 属宿主责任） |
| `DatasetLibrary` / `ProjectStore` | 数据集两层存储（索引 + CSV 本体，读取确定性重建）；turns 截断、报告拆键、体积收敛 |
| `AbilityDatasetStore` | 四条数据契约注册表的 kv 持久化（CSV + 类型 + 抽样口径；32MB/集；启动 `restore()`，`byId` 懒解析） |
| `CaliberStore` / `SessionMemoryStore` / `SemanticStore` | 口径 CRUD；按数据内容指纹的会话记忆；全局键 `semantic.terms` 的语义层（不按指纹失效） |
| `StepfunConfig` / `HttpLlmClient` | 8 服务商配置与模型回退；零依赖 `/chat/completions`（含流式、截断、HTML 错误体处理） |
| `OpenAiCompatibleVisionClient` / `VisionPrompts` | OpenAI 兼容 vision 请求（text + image_url 块）；describe / extract_series 提示与严格解析 |
| `XlsxParser` / `OdfDocxParser` | 零依赖 ZIP+SAX：xlsx/xlsm、ods/fods、docx 表格 |
| `AbilityService` / `AbilityContracts` / `AbilityAgentTools` | 四条冻结数据契约与 Agent 工具适配 |
| `AnalysisToolSession` | 策展分析工具 → MCP 适配；元数据静态、执行按会话当前数据集重建；过滤网络型工具 |
| `McpBridge` / `McpStdio` / `McpFrames` | JSON-RPC 分发（两传输共用）；HTTP Streamable + Bearer（`SecureRandom` 128-bit、常量时间比较、日志只留指纹）+ SSE 渐进响应与 `/events` 会话隔离/连接额度；stdio 换行分隔（读线程就地处理取消 + 单工作线程顺序执行请求）；进度/结果帧同源；协作式取消通知与 -32800 映射；`_meta.task` 走异步任务、`_meta.traceparent` 串 OTel 链（T-056） |
| `McpProtocol` | 协议版本与生命周期：声明 2026-07-28（无状态核心），兼容 2025-06-18 / 2025-03-26 至 2027-07-28；`initialize` 是弃用兼容壳；版本协商只回支持集；错误码语义（-32601 / -32602） |
| `McpTaskStore` | Tasks 扩展的进程内有界任务表（128 条；working 不因 TTL 删除、终态保留 15 分钟）；协作式取消只置标志，不假装成功（T-056） |
| `OAuthResourceServer` | OAuth 2.1 资源服务器（仅远程绑定 + `STRAGENT_OAUTH_ISSUER` 时启用）：RS256 JWT 离线校验、JWKS 缓存与限频刷新、iss/aud/exp/nbf/scope；alg=none/HS256 拒绝；RFC 9728 元数据（T-056） |
| `ElicitationBroker` | elicitation 的进程内 pending 表（随机 id + 会话双重校验）；stdin/stdout（stdio）与 `GET /mcp` 服务端消息流（HTTP）共用；超时/无通道/发送失败/客户端报错一律 cancel + 原因（T-056） |
| `McpTraceContext` | `tools/call` 的 OTel 上下文 ThreadLocal：同步、SSE、异步任务 worker 三条路径共用，工具内可挂子 span（T-056） |
| `SessionRegistry` | 按 `Mcp-Session-Id` 分桶的「当前数据集指针」；具名会话严格隔离，缺省 `default` 回退全局最近导入（无状态核心下会话头只是路由提示，不再是协议前提） |
| `RateLimiter` | 纯 JDK 令牌桶（默认容量 10、1/s），供 HTTP 桥可选启用 |
| `ProvenanceRecorder` / `ProvenanceSanitizer` | 在 `tools/call` 一处留痕，覆盖全部工具；落账前脱敏（凭据 `***`、SQL 只留结构 + 原文哈希），步骤带 `sessionId/sqlHash/sqlMasked` |

### 2.4 host（参考宿主 + 无头 MCP 服务器）

| 文件 | 职责 |
|---|---|
| `StrAgentHostBootstrap` | 装配 core 端口真实实现 → `StrAgentHostContext` → `StrAgentHost.load(StrAgentPlugin())`；数据目录 `<home>/{prefs.properties,kv,plugins,api-key}`（`STRAGENT_HOME` 或 `~/.str-agent`）；按环境变量装配 OTel 导出器（未配置 = null）与 OAuth RS（仅远程绑定）；`close()` 先停桥、再收追踪队列、后释放数据库连接 |
| `HostMain` | 入口：`serve` / `--transport stdio|http` / `--manifest` / `--dsh-manifest` / `--token` / `--capabilities` / `--list-tools`；CLI 输出显式 UTF-8；启动横幅显示真实监听地址 |
| `PluginMcpTools` | 报告/追问/记忆/语义四条插件工具；报告工具把 `_meta.traceparent` 接成根 span、经 `traceSink` 导出并把 `traceId` 写进回执（T-056）；记忆工具仅在宿主接了记忆层时注册 |
| `ElicitationTools` | `stragent_elicit_input`（工具面 47 → 48）：只收平铺原始字段，三条结局（accept/decline/cancel）如实回传；无通道立刻 cancel（T-056） |
| `ImportFileTool` / `ExportTool` | 本地与远程导入：csv/tsv/txt（确定性抽样）、jsonl/ndjson（两遍扫描 + schema 推断）、parquet（DuckDB `read_parquet`）、xlsx/xls/ods/fods/docx、PDF 表格；`s3://` / `gs://` / `https://` 只读拉取到临时目录后按扩展名走同一解析链（T-058）；真 `.xlsx` 多表 / 离线 HTML 导出 |
| `ObjectStorage` | 对象存储只读 GET：S3（匿名或 SigV4，`str-agent.s3.*` / `AWS_*` / `STRAGENT_S3_ENDPOINT`，自定义端点走 path-style）、GCS（仅匿名公共桶）、http(s) 直链；256MB 流式上限、半截文件删除、URI 查询串回包隐去（T-058） |
| `ParquetImport` | Parquet → 内存数据集：DuckDB `DESCRIBE` 取 schema（列名/类型/可空）、`row_number()` 固定线程与保序后系统抽样、`CAST AS VARCHAR` 文本化、同文件重复导入同 datasetId（T-058） |
| `XlsxExporter` | 零依赖 OOXML 写入（ZIP + XML、样式、工作表名清洗、确定性时间戳、32767 字符截断） |
| `HtmlDashboardExporter` / `EChartsOptionReader` | 离线单文件 HTML；ECharts option → `ChartSpec`（仅 bar/line/pie/scatter），其余明示未渲染 |
| `CsvTierRouting` / `LargeCsvAggregateTool` / `LargeCsvProfileTool` | 大文件按规模切档；`engine=auto|memory|columnar`；回落必给截断提示；>64MB 在 tier-1 显式拒绝 |
| `DatabaseTool` | JDBC 连接管理 + 6 条只读工具；单语句 + `SELECT/WITH` + 危险词边界 + 标识符引号化；连接不进出溯源清单 |
| `ChartTool` / `ForecastTool` / `WhatIfTool` / `RegressionTool` / `HypothesisTestTool` / `VisionTool` / `ProvenanceTool` | 统计与可视化工具面 |
| `ComputeTool` / `PythonCompute` | 受控表达式与 Python 标准库子集（同一授权闸、同一清单与重放纪律） |
| `WebUiPage` + `UiDashboardData` | `/ui` 驾驶舱（T-070：总览/数据集/报告/事件四区，正文渲染，零外部资源）+ `/events` SSE；`/ui/data/<name>` 三数据端点鉴权同 /events |
| `JvmKeyStore` | 本机密钥文件（仅属主可读写）；`STRAGENT_API_KEY` 优先且不落盘 |

### 2.5 engine-duckdb

`DuckDbEngine` 实现 `AnalysisEngine`：`fromRows`（对拍）、`fromCsvFile`（规模路径，数据不进 JVM 堆）、聚合与列画像；`DuckDbSql` 的数值解析规则逐条对齐 `Csv.parseNumber`。**独立成模块**的原因：`duckdb_jdbc` 自带各平台原生库，塞进 core/data 会拖慢所有依赖方并放大分发体积。

### 2.6 bench（评测基座）

13 个自建套件：`numeric-accuracy`、`brief-accuracy`、`faithfulness`、`tool-surface`、`engine-parity`、`large-data`、`perf-baseline`、`writing-quality`、`concurrency-baseline`、`retrieval-latency`、`text-pipeline`、`hedge-latency`、`brief-latency`。bench 复用 core/str-agent 能力，不实现分析逻辑；契约比对统一走 `AnalysisContract`。评分卡写 `bench/build/reports/benchmark-*.md`（gitignored，需重跑）。性能回归门（`PerfRegression`）与 `bench/baseline/perf-baseline.json` 对比：WARN ≥1.2×、FAIL ≥1.5×；**FAIL 与套件硬失败同口径使进程退出 1**（T-042），基线只在无 FAIL 且显式更新时覆盖。

**外部套件 `external-sql-bench`（T-057，可选）**：Spider 2.0-Lite SQLite 子集 50 题 / 20 库，只评「给定 SQL → 结果正确」，不经过 Agent/LLM；官方比较器语义移植在 `GoldComparator`，回归门 `ExternalRegression` 相对 `bench/external/baseline/external-baseline.json` 下降 **>5% 退出 1**，题集数或已知失败集合变化同样失败。数据（约 950MB）不入库，缺数据时**显式 SKIP 退出 0**（「没跑」不是「通过」），数据在但校验和不符则 FAIL。准备与基线维护见 `bench/external/README.md`。

### 2.7 app/（已删除）

原 Compose UI + Android Service + Keystore 于 2026-10-25 整体删除（AD-020）；截图资产归档于 `memory/archive/android-ui-screenshots/`。本仓不再有 Android 目标。

## 3. 核心数据流与控制流

### 3.1 装配与请求入口

```
StrAgentHostBootstrap
  → 装配 core 端口（llm / prefs / kv / pluginDir / 可选 search）
  → StrAgentHost.load(StrAgentPlugin())   // 按 inject 必需缝校验，缺失即拒绝
  → McpBridge（HTTP）或 McpStdio（stdio）→ dispatch(method, params)
```

两条传输共用同一份 `dispatch`：`tools/list`、`tools/call` 与 `--list-tools` 看到的工具面逐字一致。
`tools/call` 有 id 时登记取消令牌（会话 + JSON-RPC id）；取消通知由 HTTP 的另一条连接送达，工具在可停点自查（见 §3.8）。

工具面契约（T-053 / AD-025 / T-068）：对外名字一律 `stragent_` 前缀——16 个会话内分析工具的内部裸名在 `McpToolNames.CANONICAL_NAMES` 里映射为规范名（内部 `AgentTool.name` 不动），旧裸名的兼容别名已于 1.1.0 退役（旧名调用 -32602 并附规范名指引）每条工具下发 `annotations`（title + `readOnlyHint`/`destructiveHint`/
`idempotentHint`/`openWorldHint`），但 hints 是**不可信元数据**，真正的边界仍是 `AnalysisToolSession` 白名单与参数校验。
结构稳定的 14 条工具额外声明 `outputSchema`，调用时双发 `structuredContent` 与 text；其余保持宽松对象 schema。
schema 声明 `integer`/`number` 的参数必须用数值读取器（`args.int`/`args.double`），否则合法数字会被静默当未传。

协议与传输扩展（T-056）：默认协议 **2026-07-28**，无状态核心——`tools/list`/`tools/call` 不再依赖 `initialize` 与
`Mcp-Session-Id`；旧版（2025-06-18 / 2025-03-26）在 2027-07-28 前仍可协商，`initialize` 是带弃用提示的兼容壳。
HTTP 每请求接受/回显 `MCP-Protocol-Version`，未知版本 400 并列出支持集。长任务在 `_meta.task` 出现时走异步分支：
先回任务句柄，客户端用 `tasks/get|update|cancel` 轮询/取消，执行与同步路径共用 `executeTool + toolCallEnvelope`。
远程绑定且配置 `STRAGENT_OAUTH_ISSUER` 时启用 OAuth 2.1 资源服务器（JWT 校验、401/403 与 RFC 9728 元数据），
回环仍用静态 Bearer。`stragent_elicit_input` 通过 stdio 或 `GET /mcp` 服务端消息流向人提问，无通道立即 cancel。
追踪可选：`tools/call` 解析 `_meta.traceparent` 建 SERVER span，报告根 span 下挂各阶段；未配置导出器时不建 span，
但上下文照传（见 §3.14）。

### 3.2 导入与分析

```
外部调用方 → stragent_import_table / stragent_import_file / stragent_import_pdf / stragent_db_*
  → 解析为 CSV 文本 → 生成内容指纹 datasetId（幂等）→ 会话当前数据集指针
  → 16 条会话内分析工具按「显式 datasetId → 会话指针 → 全局最近导入」解析目标
```

`tools/list` 的元数据是静态的；`tools/call` 时才按当前会话数据集重建工具实例（部分工具在构造时预解析默认列）。

**大文件导入（T-054）**：`stragent_import_table` 的入参是表格文本（≤10,000 行，超出即截断）；百万行级文件走
`stragent_import_file`——按路径流式扫描两遍（数行 + SHA-256 指纹 → 确定性系统抽样），JVM 堆里只放 1 万行样本，
回执如实给出「源文件行数 / 分析行数 / 步长 / 指纹」，`truncated=true`。样本的每一行都能经 `stragent_list_rows`
的 `sourceRow` 回到源文件数据行；报告 brief 里写明样本口径、指纹与行号换算公式。

**数据集持久化（T-054）**：四条数据契约注册表（`AbilityDatasets`）经 `AbilityDatasetStore` 落 kv
（键 `ability-dataset.<id>`，存 CSV 本体 + 列类型 + 抽样口径），启动时 `restore()` 回灌——重启后同一 datasetId
仍可取回。落盘的是**会话里实际分析的那份**（大文件为抽样样本），不是源文件；单数据集 32MB 上限，超限只降级为
「本次会话可用」，不阻塞导入。`byId` 懒加载：注册表启动只读索引，真正取数时才解析 CSV。

### 3.3 报告生成（三层确定性门禁）

```
stragent_generate_report(datasetId, useWeb?)
  → 召回会话记忆 + 匹配语义层术语（只注入相关项）
  → 指标目录合流（内置 10 + 用户定义；冲突项剔除并留痕）
  → 引擎选择：classic（默认/回落）| editorial | 单 agent 插件
       classic：planChapters → 单次或分章 + 断点续传 → 拼接
       editorial：主编选题 → 并行记者 → 主笔（可分章）→ 核查退稿（≤2）→ 终审
       agent：AgentLoop JSON 协议 → finish.report
  → 数字门禁 verifyReport（硬伤必退稿：未溯源数字 / 算式错误）
  → 写作门禁 WritingAudit（硬伤：套话命中 ≥3；软伤：结构块 / 篇幅 → qualityNotes）
  → 语义门禁 ReviewerAgent（硬伤：矛盾主张；软伤：发现未覆盖 / 结论未溯源）
  → 打码后的报告正文 + qualityNotes + memoryFactsUsed + metricsAvailable
```

三层门禁都是**确定性代码**，没有 LLM-as-judge（AD-003）。报告路径恒走 tier-1，数字可回溯到内存原始行。
指标口径段（§3.13）在 brief 内、样本明细之前生成，指标值因此成为可引用统计；表达式与测试边界数字**不**进摘要。

数字门禁（T-051 起）按**自然值**比对：`50.6%` 存成 `0.506`、`24.1 万元` 存成 `241000`，因此 `0.5%` 不会被摘要里的 `50.0%` 背书；中文数字（`十四万四千六百`、`百分之五十`）与阿拉伯数字同一口径。结构性数字按类别豁免——带时间词的年份、章节/序数编号（`第 15 章`、`第 3 季度`）、0/1 的排序与量词语境——豁免只作用于该数字本身，同一行的数据主张照旧逐个溯源，公式行里的序数不豁免。算式验算覆盖 `+ - × ÷` 与多项链式（先乘除后加减），操作数可以是裸数、百分比、中文数字或金额；**只有算式正确且每个操作数都能在摘要/已授权值里找到依据，结果才会被授权**——自洽算式不能替编造操作数洗白。对抗回归由 `AdversarialVerifyTest`（6 类扰动各 ≥50 例、干净语料 327 例 0 误报）与 `scripts/mutation-verify.py`（核心校验器变异杀死率门槛 80%）共同守卫。

### 3.4 追问

```
stragent_ask_followup(datasetId, question)
  → 召回会话记忆（内容指纹一致才召得回）+ 注入全部语义术语
  → IntentClarifier：模糊问题注入 <intent_gate>（声明解读、备选、假设与代价）
  → classic 进 system prompt / agent 进 task（两条路径都不失忆）
  → 回答 + memoryFactsUsed；追问后自动抽取语义候选入库
  → 取消：入口与截断续写轮均自查（见 §3.8）；agent 路径取消不回落经典
```

### 3.5 大文件与 tier-2

```
stragent_aggregate_csv / stragent_profile_csv(csvPath, engine=auto|memory|columnar)
  → auto：≤10,000 行走 tier-1；超出走 tier-2；tier-2 不可用回落 tier-1 并显式回报 truncationNotice
  → >64MB 在 tier-1 通道显式拒绝（不冒 OOM）
  → 决策依据（请求档位 / 行数 / 阈值 / 可用性 / 所选档位）随结果回传
```

这两条是「按路径探索大文件」的路；**报告**走的是另一条：`stragent_import_file` 对 csv/tsv/txt 做确定性系统抽样
（每 ⌈总行数 / 10,000⌉ 行取 1 行，起点第 1 个数据行）后进内存，报告与追问都吃这份样本——所以报告数字是
**样本口径**，brief 里必须带步长、源文件行数与文件指纹（T-054）。

### 3.6 计算、视觉与溯源

- 计算：`stragent_compute`（受控表达式）与 `stragent_compute_python`（子进程标准库子集）默认关闭；授权后可执行，产物写入同一份溯源清单并可重放。T-054 起 Python 沙箱有四道纵深防御（导入白名单 / 禁网络 / 受限 builtins / 封进程入口），stderr 64KB 上限、超时杀整个进程树；工具描述与宿主启动横幅都会明示「开启即等同允许执行任意代码（RCE）」。
- 导出：`stragent_export_report` 的 `excel` 是真 OOXML `.xlsx`（零依赖手写 ZIP + XML：首表「报告概要」，每章一张工作表；同一输入产出同一份字节），`html` 是离线单文件（不引 CDN/JS，图表内联 SVG，只有柱/线/饼/散点可静态渲染，其余明示「未渲染」并附原始 option）。不提供 PDF/PPT 格式——不支持就不出现在 enum 里，不用 CSV 冒名 Excel。
- 视觉：`stragent_analyze_image` 的请求/响应与图像哈希进入 `VisionManifest`；`extract_series` 产出的 CSV 可回灌导入链，走同一条分析/溯源流水线。
- 溯源：`ProvenanceRecorder` 在 `tools/call` 统一留痕；`stragent_provenance` 当场重放每步并比对结果哈希；数据集哈希在**调用时**捕获，事后换数据会被判为不可复核。审计卫生：凭据不落盘（`***`），SQL 只存脱敏语句与原文哈希，步骤带会话 id（T-046）。追问归因（T-073）：步骤带**数值面**（入参/结果中出现的去重归一数字 token，上限 64），`stragent_ask_followup` 回执带 `provenanceRef`（引用数字命中的步骤下标 + 命中数字）与诚实说明（未接线/无留痕/未命中三种如实区分）；下标即 `stragent_provenance` steps 数组位置，重放覆盖同一数组。

### 3.7 流式输出

- stdio：请求带 `_meta.progressToken` 即订阅 `notifications/progress`。
- HTTP：除 token 外还需 `Accept: text/event-stream`，走 SSE 渐进响应（进度帧… + 结果帧），帧形制与 stdio 同源 `McpFrames`。
- 两类帧：阶段进度（analyzing / chapter N/M / tool…）与报告正文 token 级增量（`LlmClient.streamChat` → `BodyThrottle` ≥120 字或 ≥400ms 一帧）。
- 纪律：片段拼接 == 最终正文；未收到 DONE 且无 finish_reason 判中断；`attempt` 是「本章正在重写」的唯一可靠信号。

### 3.8 协作式取消（MCP `notifications/cancelled`）

```
客户端：通知帧 {"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":<原请求 id>}}
  → HTTP：McpBridge 按「Mcp-Session-Id + requestId」置令牌（回 204，不回响应体）
  → stdio：读线程识别出取消帧就地置令牌（不排进请求队列，否则会排在原请求后面）
  → 在途 tools/call 在下一个可停点自查：报告入口 / 检索前 / 单次成文后 / 章批与章间 /
    追问入口 / 截断续写轮（首轮与每轮续写前）
  → 抛 GenerationCancelled（classic / 追问）或 AgentCancelled（agent）→ 统一映射 JSON-RPC -32800
```

- 取消是**协作式**：令牌只置标志，不中断线程；正在进行的那次同步 LLM HTTP 调用会跑完。
- **取消不回落**：agent 路径被取消后直接交还调用方，绝不借「回落 classic」再生成一遍（报告与追问同口径）。
- 分章路径取消前先落盘已写章（断点续传语义：取消不是失败）。
- **截断续写也是停点**：`chatStep` 在首轮与每轮续写前查信号——续写是追加计费的模型调用，取消后不得再发。
- **取消异常不得被通用 catch 吞**：分章重试、web 检索降级等 `catch (Exception)` 之前先重抛 `GenerationCancelled`。
- 通知回执按 RFC 9110 走 `204 + 空 body`（不再写 `{}`）。
- **stdio 线程模型**：读线程只读 stdin 并把请求投进队列，`notifications/cancelled` **就地处理**；单工作线程按序执行请求并写 stdout（唯一写者，响应与进度帧无需加锁）。通知若也排队，就会排在它要取消的请求后面——这正是旧实现「stdio 取消不可用」的根因（T-041）。
- 边界：正在进行的同步模型调用无法中断（两种传输同）；stdio 的取消只对「已读入并开始执行」的请求生效，请求尚未出队时到达的取消不命中。

### 3.9 执行模型与进度传播（T-048）

- **传输仍是线程模型**：JDK 17 无虚拟线程，`com.sun.net.httpserver` 只有服务器级执行器。`/mcp` 用「核心 4 / 上限 64」弹性池 + `SynchronousQueue`（T-045），SSE 另有 8 条连接额度；不把传输改写成协程——收益主要是形式，风险是全链路回归。
- **进度双通道**：同步链路用线程局部（`ProgressBus.with`，与一次调用对齐）；编辑部 6 条记者条线起协程时挂 `ProgressBus.asContextElement()`（`ThreadContextElement`），协程每切换到一个 `Dispatchers.IO` 线程就把处理器写入该线程的 ThreadLocal、退出时恢复——此前 IO 线程上没有调用线程的 ThreadLocal，并行段的 `onStep`/阶段进度会**静默丢失**（D5 TS-027）。不同协程各挂各的元素，互不串台。
- **背压口径**：MCP 渐进响应（`serveStreamed`）在**请求自己的 SSE 流上同步写**——慢客户端只堵自己那条流，断开后只丢后续帧（工具照常执行、溯源照常记录）；不设全局进度队列，因为每个请求一条流天然隔离。`/events`（UI 观察面）是共享广播，每连接 256 条有界队列 + 非阻塞 `offer`，满则丢帧，连接结束把本连接丢弃数汇总到 `McpBridge.droppedSseFrames()` 并打警告（`SseEventQueue`）——丢弃**可观测**，但绝不阻塞生成主链。
- **并发验收**：4 条慢 `tools/call` 占满核心线程时，`initialize` 由弹性线程即时服务（`data/McpConcurrencyTest` 用闸门而非 sleep：慢调用全部进入工具体后才发短请求）；2 条 SSE 下 `/mcp` p95=1ms（T-045）。超过 64 条同时执行的长任务时，新连接会被关闭（`SynchronousQueue` 无缓冲、JDK 服务器捕获执行器拒绝后只关该连接），不排队、不拖垮存量连接——有界并发的代价。
- 边界：stdio 仍是单工作线程顺序执行（顺序是它的语义，不是瓶颈）；限流仍是全局令牌桶。

### 3.10 模型协议与错误语义（T-049）

- **双协议**：默认仍是文本 JSON 协议（每轮一个 JSON + 解析修复）；prefs `llm.nativeTools=on` 时 `LlmClient.supportsNativeTools` 为真，`AgentLoop` 走原生 function calling——请求体带 `tools` / `tool_choice` / 可选 `response_format`，assistant 的 `tool_calls` 与 `role:"tool"` 结果按 `tool_call_id` 对账。原生循环与文本循环共用同一套工具目录、状态工具、参数校验、同参缓存、步数预算与取消检查点，差别只在「模型怎么表达调用」。
- **回落纪律**：端点以 400 拒绝 tools（或首轮返回 `native=false`）时，客户端剥掉 `role="tool"` 与带 `tool_calls` 的消息、去掉工具字段，重打一次纯文本通道；首轮已付费的回复与 token 作为 primed 输入交给文本循环，**不重打、不漏账**。同一会话中途变卦按 `unsupported` 抛错，不静默降级。
- **错误分类**（`StepError.retryable` / `retryAfterMs`）：401/403 → `auth`；400 → `bad-request`；429 → `quota`（可重试，`Retry-After` 优先）；5xx → `server`（可重试）；连接超时与网络异常（`ConnectException`/`SocketException`/`EOFException`/`UnknownHostException`）可重试；**读超时（180s）不重试**——已经等满一次超时，再打一次更贵且可能重复计费。
- **退避节奏**：最多 2 次重试（总 3 次尝试），默认 500ms、1.5s；`Retry-After` 以秒解析、封顶 10s。连接超时 15s、读超时 180s（T-062 起；T-049 时为 60s，对「长报告 + 推理模型」过短——真实抽样里一份标准报告就用了 120s）。单次请求、流式首包、模型列表拉取共用 `withRetry`。
- **token 记账**：截断续写轮逐轮累加 `totalTokens`（`ChatStep`），原生回落的 primed token 计入文本循环（`AgentLoop.runText`）——两处以前都会漏成「只记末轮」。
- 边界：原生协议默认关闭，等真实模型抽样（T-052 的替身条件未覆盖这一项）后才考虑改默认；原生通道非流式（报告在 `finish` 时出现），流式正文仍走 `streamChat`；`supportsNativeTools` 是全局开关而非按模型探测。

### 3.11 持久化执行与部分成功（T-050）

- **两级断点**：`AgentLoop` 的每一轮把可续状态写成一份 JSON（协议模式、下一步、修复计数、累计 token、messages、步骤、计划、发现、图表、轨迹、同参缓存）；编辑部在阶段级再包一层——`chief-plan`、`beat-i`、`writer-chN`、`writer-rN`、`chief-review`、`writer-chiefrev` 各自独立断点。单 agent 路径用 stage `report`。
- **任务级幂等键**：`runKey` 哈希「数据集内容（列名/类型/逐单元格）+ 插件清单 + 报告类型 + 目标篇幅」，**不含导入时间**——同一份 CSV 重新导入仍可续；任一输入变化即换代，绝不把上一份任务的中间状态接过来。目录与文件名都用 SHA-256 前缀，避免章节号/条线名带非法字符，也避免把任务内容暴露在路径里。
- **签名与协议模式**：阶段签名覆盖模型、插件 id/kind、系统提示词、工具白名单、温度、步数、harness 契约与任务文本；签名不符或状态版本不符时旧状态删除并从头开始。上次是文本协议时，即使端点现在支持 tools 也按文本续跑——两套消息序列不可混用；上次是原生协议但端点已不支持 tools 时状态作废，重新走文本。
- **完成态回放**：`keepOnFinish=true` 的阶段在 `finish` 后写 `completed` 状态；同一签名重跑直接解码上次的 `AgentOutcome`，不再调用模型（编辑部崩溃重跑时，选题会与已完成的记者线零调用）。`keepOnFinish=false`（默认）在完成时删除状态。
- **清理与取消**：整次任务成功过门禁后 `scope.clearAll()`；回落经典前也清理；取消在清理之前抛出 `AgentCancelled`，状态保留供下次续跑。协议失败/预算耗尽删除半截状态（续跑只会把失败再演一遍）。
- **写入纪律**：临时文件 + `ATOMIC_MOVE`（失败退回普通 move），POSIX 平台尽量收紧 0600，损坏 JSON 删除并视为没有状态。**checkpoint 是增强不是依赖**：落盘失败返回 false、不打断报告生成；目录不可写等价于退回 T-050 之前的纯内存执行。
- **部分成功合并**：单条记者线失败只丢该条线；失败条线名写进 `<editorial_gaps>` 交给主笔（要求在「数据与局限」如实交代），并以 `[coverage]` 注记回传宿主；全部条线失败才返回 null 走经典回落。
- 边界：断点无文件锁（单进程独占假设）、无 TTL/容量清理、POSIX 0600 在 Windows 不生效；失败条线的已花 token 不进回执；工具副作用不因断点而幂等（工具必须本身无副作用）。

### 3.12 大文件报告、导出与数据持久化（T-054）

```
stragent_import_file(csvPath)
  → 流式两遍：数逻辑行 + SHA-256 指纹 → 确定性系统抽样（step = ⌈total / 10,000⌉）
  → 内存数据集只含 1 万行样本，SamplingInfo 记 step/totalRows/fingerprint/rowNumbers
  → datasetId = hash(fingerprint | systematic | targetRows)（同文件同参数幂等）
  → stragent_list_rows: row → sourceRow = (row − 1) × step + 1
  → stragent_generate_report: brief 带「抽样口径 + 指纹 + 行号换算」，回执带 sampling 块
  → 数据集经 AbilityDatasetStore 落 kv，重启 restore() 回灌
```

- **抽样是确定性系统抽样不是随机抽样**：同一文件同一目标行数，取到的样本行永远一致——报告可复核、可重放；文件改一个字节指纹就变，旧报告的行号映射自然失效。
- **回执三处同口径**：导入、明细、报告都回 `sampling`（method/step/targetRows/totalRows/fingerprint），指纹带 `sha256:` 前缀；三处互相可核对。
- **导出**：Excel 为真 OOXML（ZIP 内各 XML 用 SAX 可回读，`XlsxParser` 在测试里回读校验）；工作表名清洗到 Excel 限制（≤31 字符、非法字符替换、重名加序号）；固定 ZIP 时间戳保证同输入同字节。HTML 为离线单文件，图表内联 SVG，不支持的 ECharts 类型明示未渲染。
- **持久化边界**：落盘的是会话里实际分析的那份（大文件为样本）；单集 32MB 上限，超限只影响「下次还能不能取回」，不影响本次分析；kv 是文件存储，不是数据库——没有并发写事务，按宿主单进程使用。
- **诚实边界**：Excel 全量在内存构建（未流式，受堆约束）；不支持 PDF/PPT（不出现在格式 enum 里）；HTML 不渲染交互图表；抽样后的报告数字是样本口径，不是全量口径。

### 3.13 指标语义层（T-055）

```
MetricCatalog.BUILTINS（10 个核心指标：表达式 + 聚合 + 单位 + 维度 + 粒度 + 自检）
  → stragent_define_metric：写入 kv semantic.metrics（静态校验 + 冲突挡回 + 版本门控）
  → MetricEngine.resolve：表达式标识符 → 规范字段 → 真实列（精确/去装饰/包含，歧义不猜）
  → MetricEngine.evaluate / evaluateGrouped：投影视图 → ExpressionEvaluator（确定性求值）
  → metricLayerBlock：可解析且自检通过 → brief「指标口径」段（进 allowed_numbers）
  → stragent_generate_report：模型按「指标名：值 单位」引用，不得改写口径
  → stragent_evaluate_metric：总值 / 维度分组 / month|quarter|year 分时（只读、可重放）
```

- **不新增计算引擎**：`MetricDef` 编译到现有 `ExpressionEvaluator`——裸表达式按 `agg` 包成 `sum(...)`，完整聚合表达式原样使用；聚合白名单与求值器同一份（`sum/avg/min/max/count/median/p25/p75/distinct`），结果必然确定、可重放。
- **字段解析先声明后猜**：表达式里的标识符先按定义声明的规范字段 + 别名找列（归一精确，含 `销售额（元）` 这类括号/单位装饰），找不到才做包含匹配（别名 ≥3 字符，避开「率/占比」后缀与「目标/计划」前缀）；多个候选并列 → 返回未匹配，**绝不挑一个相近列**。换一份中英混写、列序不同、带附加列的数据，同一指标仍落到同一逻辑列，这是「跨数据集结果一致」的实现方式。
- **冲突在写入时挡**：口径签名 = 编译后表达式（去空白）+ 聚合 + 单位 + 粒度；与内置或其它用户定义同名/别名相交时，同签名 → 拒收「已存在同口径」，不同签名 → 拒收「口径冲突」并给出两条表达式。`resolveCatalog` 再做一次合并兜底：内置优先、冲突用户定义不生效并进 `conflicts`。旧数据/手改 kv 也挡得住「同一指标两个数」。
- **报告引用指标名**：brief 的指标段只写「名称：数值 单位」，**不写表达式与测试边界**——那些常量会随 brief 进入 `<allowed_numbers>`，等于凭空授权与数据无关的数字。求值失败或自检未通过的指标不进摘要，只在末尾汇总原因（字段未匹配 / 求值失败 / 自检未通过），不静默引用。
- **边界（诚实）**：①维度是「允许分组」不是任意列，内置维度只有地区/产品/渠道/门店四类；②时间粒度复用 `findMonthIndex`（第一个能解析年月的文本列），多日期列时可能不是业务想要的那一列；③字段解析是启发式（别名表 + 归一包含），列名与语义相差很远时只能显式声明 `fields`；④用户指标上限 50 条、进摘要上限 12 条；⑤不做 dbt 式的模型/血缘/调度，也没有建模 UI——定义只通过 MCP 工具与代码维护。

### 3.14 协议扩展与 OTel 追踪（T-056）

```
客户端 tools/call（可带 _meta.traceparent / _meta.task / _meta.progressToken）
  → McpBridge.dispatch
      ├─ 同步：McpTraceContext.with(remoteParent or toolSpan) → executeTool → text + structuredContent
      ├─ 异步（_meta.task）：McpTaskStore 建句柄 → daemon worker 执行同一 executeTool
      └─ 追踪：otel 已配置 → SERVER span「tools/call <name>」（gen_ai.operation.name=execute_tool）
                → 工具内 report.generate（InsightTrace 根）→ report.stage:<stage> 子 span
                → OtelTraces 有界异步队列 → OTLP/HTTP JSON 或本地 JSONL
  → tasks/get|update|cancel 轮询句柄；notifications/cancelled 取消在途调用
  → stragent_elicit_input：ElicitationBroker → GET /mcp 流（HTTP）或 stdout（stdio）→ 客户端回包
```

- **无状态核心**：请求只依赖方法 + 参数；版本协商按 `MCP-Protocol-Version`（缺失按最新版），会话头只用于数据集指针路由。旧版 `initialize` 保留一整个弃用窗口（至 2027-07-28），响应带 `Warning: 299`，不静默阉割旧客户端。
- **任务语义**：Tasks 是「先回句柄、后轮询」，执行仍走同一条 `executeTool`，结果、进度、溯源与同步调用逐字一致；取消是协作式的，工具不理会取消自己跑完则如实记 completed。
- **追踪语义**：`traceparent` 只做串链，不做鉴权；解析失败一律当无父 span（坏 header 不阻断调用）。未配置导出器时不建 span、不产生 I/O，但 `McpTraceContext` 照传上游上下文。token 只写 `gen_ai.usage.total_tokens`（不编造 input/output 拆分）；成本仅在配置单价且 token > 0 时写，并标注口径。
- **logs 信号（T-066）**：`OtelLogBridge` 把 `StructuredLogger` 的 JSON 行多路到 OTel logs——原 stderr/宿主 sink **逐字不变**，每行异步投 `OtelLogs`（有界队列攒批，满则丢行计数）；severityNumber 按五档映射、坏行跳过；OTLP/HTTP JSON 到 `/v1/logs`。日志是增强不是依赖：桥的任何异常不影响原日志输出，stdio 的 stdout 纯净性天然保持。
- **数据面注入检测（T-067）**：`PromptInjectionHeuristics` 8 类双语规则扫数据集列名/样本/记忆/语义术语，命中格在简报入口全局替换为 `[已过滤:Rn]` 占位符（样本/画像/质量段零泄漏，统计零改动，零命中逐字节门 B）；导入回执恒输出 `injectionScan`、报告/追问回执恒输出 `injectionSignals`——命中 ≠ 拦截，防线仍是数字白名单 + 三闸。
- **metrics 与采样（T-065）**：`OtelMetrics` 注册表（counter/histogram，cumulative，series 上限 256/仪表 + `otel.metric.overflow` 溢出合并）周期导出 OTLP JSON 到 `/v1/metrics`；埋点两处——`McpBridge.tracedTool`（`str_agent.tool.calls` 按 tool.name×status、`tool.duration`；取消≠失败分桶）与报告 traceSink（`report.calls/duration/tokens` 按 engine.id），**与 traces 相互独立**（只配 metrics 也记）。头采样 ParentBased(root=traceidratio)：有上游遵从其 sampled 标志，新根按 traceId 确定性哈希对比率（`STRAGENT_OTEL_SAMPLER`，0.0–1.0，缺省 1.0 全采）；未采样 span 本地创建、导出时统一过滤，同一条 trace 的决定在根上做一次（`spanContext`/`child`/`InsightTrace` 沿链继承）。
- **边界（诚实）**：一致性验收是自建 MUST 项测试，不是官方认证；Tasks 是进程内表（重启/跨进程不保留）；OAuth 只验 RS256 且无 introspection/DPoP；HTTP elicitation 需要客户端先建 `GET /mcp` 流；OTel 三信号齐备（traces + metrics + logs，T-065/T-066）；采样只作用于 span（metrics/logs 全量上报），无导出重试。

### 3.15 新导入源与报告引擎接口（T-058）

```
stragent_import_file(filePath)
  ├─ 远程（s3:// / gs:// / https://）→ ObjectStorage.fetch → 临时目录（256MB 上限，导入后删除）
  └─ 扩展名分派（远程与本地同一条链）
      ├─ csv / tsv / txt → TextEncoding.detect → CsvSampler.sampleFile(charset) → tier-1
      ├─ jsonl / ndjson  → TextEncoding.detect → JsonlSampler（两遍：全量键并集 + 抽样）
      ├─ parquet         → ParquetImport（DuckDB DESCRIBE + row_number 抽样）
      └─ xlsx/ods/fods/docx/pdf → 既有零依赖解析器
  → 回包：datasetId（指纹+方法+目标行数）/ rows / analyzedRows / encoding / schema / sampling

报告生成
  AgentEngine → ReportEngineRegistry（kind → ReportEngine）
                 ├─ report（单 agent：AgentLoop 自主查数 + finish）
                 └─ editorial（编辑部五阶段）
              未承接 / 返回 null / 失败 → 回落 classic；取消 → 不回落
  报告类型形态 → ReportTypeRegistry（结构化/短体/篇幅与 brief 系数/章节模板）
  报告库字面数据 → 生成文件 ReportLibData / ReportCasesData / IndustryMatchData（禁手改）
```

- **导入语义**：三条新源与既有源共用「数据集注册表 + 内容指纹幂等」；抽样仍是确定性系统抽样（步长由源行数决定），回执 `sampling.rowNumbers` 与 `stragent_list_rows.sourceRow` 一一对应。编码探测与 schema 推断的**理由**随回包返回（`encoding.name/reason/bomBytes`、`schema.inferredBy/columns`），不是让用户猜。
- **Parquet 语义**：schema 来自文件本身（DuckDB `DESCRIBE`）；读取前 `SET threads=1`、`SET preserve_insertion_order=true`、`SET memory_limit='512MB'`，抽样由 `row_number() OVER ()` 的 1 基序号按步长取，故同一文件重复导入得到同一 datasetId、同一指纹、同一批单元格。列类型按 DuckDB 类型映射（INT*/DECIMAL/FLOAT/DOUBLE/REAL → number，其余 text）；重名列直接拒绝。
- **JSONL 语义**：每行必须是 JSON 对象（数组/标量报错并给行号与行首）；列顺序 = 全量扫描的首次出现顺序；某列所有非空值都能按 `Csv.parseNumber` 解析才判 number；嵌套对象/数组转紧凑 JSON 文本并标 `nested=true`；空行计数与 `replacementChars` 进回执。
- **存储语义**：S3 有完整凭据时发 SigV4（`UNSIGNED-PAYLOAD`、host/x-amz-content-sha256/x-amz-date），无凭据则匿名 GET；仅一级 GET，无分片/重试/STS。GCS 只支持匿名公共桶，私有桶报错并提示改用预签名 https。所有远程源落临时目录、流式 256MB 上限、非 200 按 401/403/404/其他分类解释，URI 查询串在回包与错误里隐去。
- **边界（诚实）**：Parquet 嵌套列被字符串化、不支持写回；JSONL 全量扫描是 O(n) 两遍 IO；S3 凭据只走系统属性/环境变量；GCS 无 OAuth；`kind` 字符串仍存在于 MCP 参数与插件清单（SPI 只替换内部 switch）；报告类型新增仍需重新生成数据文件并跑 `--check`。

## 4. 外部依赖与接口

- **三方库**：kotlinx-serialization-json 1.7.3（core/data/str-agent）、kotlinx-coroutines-core 1.9.0（str-agent）、DuckDB JDBC 1.4.5.0（engine-duckdb）。禁止升级版本（C-02）。构建期插件：binary-compatibility-validator 0.17.0（T-071：core/str-agent 公开 API dump 入库，apiCheck 进 CI——宿主集成契约的签名变更必须显式过 dump）。
- **模型接口**：OpenAI 兼容 `/chat/completions`（8 服务商配置、自定义 baseUrl/model）；原生 `tools`/`tool_choice`/`response_format` 支持但默认关闭（prefs `llm.nativeTools=on`，T-049）；OpenAI 兼容 vision（text + image_url）。Key 走 `STRAGENT_API_KEY` 或本机密钥文件，不进 `prefs.properties` 明文。
- **MCP**：stdio（宿主拉起，进程边界即信任边界）与 Streamable HTTP（默认 `127.0.0.1:7787`，Bearer 必过；`Mcp-Session-Id` 分桶会话；限流在鉴权后，回环默认关、远程绑定默认 `10 req/s、burst 20`，`/events` 另有 8 条连接额度）。协议默认 **2026-07-28**（无状态核心，兼容 2025-06-18 / 2025-03-26 至 2027-07-28）；Tasks 进程内轮询；远程绑定可切 OAuth 2.1 RS（`STRAGENT_OAUTH_ISSUER` 等环境变量）；elicitation 走 stdio 或 `GET /mcp` 服务端消息流；OTel 导出走 `OTEL_EXPORTER_OTLP_(TRACES_)ENDPOINT` 或 `STRAGENT_OTEL_FILE`；metrics 走 `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT` / 基础端点（追加 `/v1/metrics`）/ `STRAGENT_OTEL_METRICS_FILE`，头采样 `STRAGENT_OTEL_SAMPLER`（0.0–1.0，缺省全采）；logs 走 `OTEL_EXPORTER_OTLP_LOGS_ENDPOINT` / 基础端点（追加 `/v1/logs`）/ `STRAGENT_OTEL_LOGS_FILE`——配置基础端点即三信号全启用（均未配置零成本）。
- **搜索**：阶跃 MCP（仅进程内 Agent 使用，不进对外工具面）。
- **数据库**：JDBC URL；随包可用 DuckDB 驱动；SQLite/H2/MySQL/PostgreSQL 驱动需宿主自行引入。
- **对象存储（只读，T-058）**：`s3://bucket/key`（匿名或 SigV4）、`gs://bucket/key`（仅匿名公共桶）、`https://`/`http://` 直链。S3 凭据与端点按「系统属性优先、环境变量兜底」读取：`str-agent.s3.endpoint/accessKey/secretKey/sessionToken/region` 或 `STRAGENT_S3_ENDPOINT` / `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` / `AWS_SESSION_TOKEN` / `AWS_REGION`；不读凭据文件、不接 STS。所有远程对象落临时目录、256MB 上限、导入后删除。
- **插件清单**：`.zcode-plugin/plugin.json`、`agent.json`、`skills/`、`commands/`、`interop/the reference harness/`、随包 `str-agent.plugin.json` 与 the reference harness 清单。

## 5. 部署与运行拓扑

四种运行形态（均不产安装包）：

```
① 同进程宿主：第三方 JVM 宿主 → StrAgentHost.load(StrAgentPlugin()) → 直接调 generateInsight / askFollowup
② 无头 HTTP：gradlew :host:run → 127.0.0.1:7787（Bearer）→ 任意 MCP 客户端
③ stdio：宿主一条命令拉起（--transport stdio）→ 进程随宿主生死
④ 容器：docker compose up -d --build → HTTP 传输，STRAGENT_HTTP_BIND=0.0.0.0，数据卷 /data
```

- **数据目录**：默认 `~/.str-agent`（`STRAGENT_HOME` 覆盖），含 prefs、kv、plugins、api-key；容器内 `/data`。
- **分发**：`gradlew :host:installDist` → `host/build/install/str-agent-mcp/{bin,lib}`（体积以 `du -sh` 现取为准，DuckDB 原生库占绝大部分；不带 tier-2 的宿主可只依赖 core/str-agent/data）。
- **Docker**：多阶段基础镜像按 **manifest-list digest** 固定——`gradle:8.10.2-jdk17@sha256:c2900…` → `eclipse-temurin:17-jre-jammy@sha256:c3579…`（T-057；digest 经两个独立镜像代理交叉核对，升级需同时改 digest 并重建验证）；非 root，端口 7787，Bearer 强制；镜像构建允许联网解析依赖（builder 内带依赖校验元数据），本地开发仍按纪律 `--offline`；外部基准数据经 `.dockerignore` 排除。
- **Web UI（T-070 驾驶舱）**：`/ui` 四区单页（总览/数据集/报告/事件），vanilla JS 单文件**零外部资源**（CDN 已移除，离线完整可用）；数据经 `GET /ui/data/overview|datasets|reports`（鉴权同 /events：Bearer 或 `?token=`）；报告正文先转义再渲染（防注入）；事件走 `/events` SSE（断线呼吸灯 + 自动重连）；打开方式 `/ui?token=<MCP token>`。
- **版本**：单一事实源为根 `build.gradle.kts` 的 `version`（子项目继承），`BuildInfo` 由 Gradle 生成，MCP `serverInfo.version` 读同一值。

## 6. 关键设计约束

- **模块边界**：唯一方向 `host → data → str-agent → core`；`bench`/`engine-duckdb` → core 为旁路；`core`/`data`/`str-agent` 禁止依赖 `engine-duckdb`。
- **双轨纪律**：报告恒 tier-1；tier-2 只做探索与中间聚合；两档共用 `finalizeAggregate` 与数值解析口径；`engine-parity` 逐样本对拍兜底。
- **截断必须显式**：tier-1 10,000 行上限；tier-2 回落或拒绝必须回报，不许静默降级。
- **数字纪律**：报告数字必须来自 brief 的 `allowed_numbers` 或工具结果；`verifyReport` 硬伤即退稿；记忆/语义/口径都是独立注入块，**不得**并进数字白名单。指标值（T-055）是唯一例外：它是确定性引擎算出的统计，写在 brief 内、指标段先于样本明细，因此进入白名单并被要求以「指标名 + 数值 + 单位」引用。
- **确定性**：审计、写作、语义检查全为代码；热路径不引 LLM-judge；编辑部并行但按声明序合并日志。
- **MCP 安全**：默认只绑回环；Bearer 必过（远程绑定且配了 issuer 时只认 JWT，静态 token 失效）；对外工具面只读/受控、无网络型工具；会话状态按 `Mcp-Session-Id` 隔离。
- **协议兼容纪律**：只回自己支持的版本（未知版本 400 并列出支持集）；旧版保留 12 个月弃用窗口（`COMPAT_UNTIL=2027-07-28`），弃用提示走 `Warning: 299` 与 `initialize._meta.deprecated`，不掐连接；错误码按 JSON-RPC 语义（-32601 未知方法 / -32602 参数与未知工具 / -32603 内部错误）。
- **追踪纪律**：OTel 是增强不是依赖——未配置导出器时不建 span、不写文件、不产生日志噪声，但上下文照传；导出队列有界（256），满则丢批并计数，绝不阻塞业务；只写已测得的 token，成本只在配置单价且 token > 0 时写并标注估算口径。
- **数据库安全**：单语句 + `SELECT`/`WITH` + 危险关键字与文件/网络来源函数（`read_*`/`glob`/`httpfs` 等，含路径字面量）词边界拒绝；标识符必须过正则并加引号；连接级只读不可用（DuckDB `setReadOnly` 抛异常），防线是 SQL 校验 + 外层 `LIMIT 50001` 探针与 5 万行上限 + 5s 看门狗 `Statement.cancel()` + 只读账号建议；连接 id 为 UUID。
- **计算沙箱**：默认关闭，宿主显式授权；表达式白名单；Python 用 `-I -X utf8`、一次性目录、10s 超时、stdout 32MB / stderr 64KB 上限、无第三方包；Python 层再叠导入白名单、禁 socket/ssl、受限 builtins、封进程入口，超时杀进程树。**开启即 RCE**，告警写入工具描述与宿主启动横幅。
- **数据与密钥**：数据集落 kv（CSV 本体 + 类型 + 抽样口径，重启回灌，单集 32MB 上限）、读取确定性重建；大文件持久化的是抽样样本而非源文件；API Key 不进 prefs 明文；清除本机数据保留既有偏好。
- **流式纪律**：片段拼接等于最终正文；进度是增强不是依赖；无 token 不多发帧。
- **取消纪律**：只置令牌不掐线程；每个长任务只在章/步边界退出；取消不回落经典；取消异常必须与普通失败分开（不得被通用 catch 吞掉）；截断续写轮同样要查信号；204 回执不带 body。
- **门禁**：提交前全量测试（含 `:bench:test`）+ bench 全过（C-03）；性能回归 FAIL 与套件硬失败同口径（退出码 1）；改代码后 UP-TO-DATE 不等于跑过（D6）。CI（push 主分支与 PR 同跑）额外加：覆盖率门禁（5 个产品模块 LINE ≥ `bench/baseline/coverage-baseline.json`，容差 0.1pp，bench 不计入）、外部基准回归门（无数据显式 SKIP）、依赖校验元数据与 wrapper SHA-256（T-057）。
- **供应链**：`gradle/verification-metadata.xml` 对所有 Maven 产物做 SHA-256 校验（生成必须用全新 `GRADLE_USER_HOME` 冷构建，否则漏掉只在冷构建解析的产物）；wrapper 固定 `distributionSha256Sum`；基础镜像固定 manifest-list digest。checksum 固定的是**依赖产物**，不等于逐字节可复现构建。

## 7. 已知的架构性局限（诚实记录）

- **自带轻量驾驶舱**：`/ui` 四区驾驶舱（T-070，正文渲染/统计/事件，零外部资源）；复杂交互仍由宿主或 MCP 客户端承担（MCP Apps 跟踪中）。
- **HTTP 并发有界**：`/mcp` 是核心 4 / 上限 64 的弹性池 + `SynchronousQueue`（不排队），SSE 另有 8 条连接额度；超过 64 条同时执行的长任务时新连接被关闭而不是排队。限流仍是全局令牌桶，未按会话/IP 分桶。
- **同步 LLM 客户端**：`LlmClient` 同步阻塞，流式回调在调用线程上同步触发；`EditorialDept` 用 `runBlocking` 包并行，不是全异步架构。
- **Python 沙箱不是 OS 级隔离**：无 seccomp/namespace；导入白名单与受限 builtins 都在**同一 Python 进程内**的运行时拦截，刻意逃逸（ctypes、协议层绕过、CPython 漏洞）仍可能突破；防线 = 授权闸 + 数据不落盘 + 一次性目录 + 杀进程树 + 确定性重放；Windows 下强杀进程树依赖 `ProcessHandle.descendants()`，用户代码若经未拦截的系统调用另起脱离进程仍可能残留。
- **数据库驱动不全**：随包只有 DuckDB 驱动；SQLite/H2/MySQL/PostgreSQL 需宿主自行提供，离线环境无法临时安装。
- **数据库只读是语义约束**：连接层仍可写，只有 MCP 工具入口被 `validateReadOnly` 与查询护栏限制；绕过工具直接拿 `Connection` 即可写；校验非 SQL 解析器，只读账号仍是硬保证。
- **DuckDB 体积**：分发目录以原生库为主；不想要体量的宿主需自行裁剪。
- **真实模型质量未验证**：无 Key 时只能验证接线与确定性门禁；bench 是回归评分卡，不是 LLM 质量评测。
- **数字门禁是模式匹配不是语义理解**：对抗集是合成语料（同形换值、精度拔高、算式洗白、算术算错、中文/百分比造假、豁免伪装），能证明已知扰动类型不漏，不等于覆盖真实模型的全部胡编形态；干净语料只覆盖摘要统计句与常见结论句，真实报告的误报率仍待 T-052 用真实输出测（T-051 已把本方语料收紧为 0 误报）。
- **CI 已实跑（T-023）**：workflow 覆盖 push/PR 全量（测试 + 覆盖率门禁 + bench + 外部基准 + lint + 文档检查，T-057）；2026-10-29 起自托管 Windows CI 执行器（`stragent-win-02`）上线，run 1599 在真实 runner 上全绿（D4 P-089），host 模式非沙箱、单并发、无自启（D6 §2.9/§2.11）。
- **外部基准只测 SQL 执行**：Spider 2.0-Lite 子集 50 题（49 计分）、只验证「SQL → 结果」正确性，不含 Agent 选题/改写/报告质量；数据约 950MB 不入库，无数据时显式 SKIP，CI 无数据只证明 SKIP 语义；5% 是相对基线门禁，49 题下约等于 1–2 题的粒度；`local331` 因官方 gold 自相矛盾登记为已知失败（T-057）。
- **覆盖率口径有限**：只统计 core/str-agent/data/engine-duckdb/host 五模块合并 LINE 覆盖率，bench 作为评测基座不计入；JaCoCo 需 `-Pcoverage` 显式开启；基线 87.87%，容差 0.1pp（T-057）。
- **编辑部记者间无直接通信**：仅共享日志间接协作；单条记者线失败只丢该 beat（缺口写进 `<editorial_gaps>` 并回传 `[coverage]`），全部条线失败才回落 classic（T-050 / AD-032）。
- **模型协议默认仍是文本 JSON**：原生 function calling 已实现但默认关闭（`llm.nativeTools=on` 开启），解析靠修复重试与预算护栏；原生通道非流式，且未与真实供应商联调（协议形状由本地桩验证）。模型不遵循协议时只能回落 classic。
- **记忆与语义的边界**：会话记忆按内容指纹失效（换数据即召不回，旧数据不删）；语义层全局共享、需人工维护，错误定义会跨数据集扩散。
- **指标解析是启发式的**：`MetricDef` 的字段映射靠声明别名 + 归一精确/包含匹配，列名与业务概念相差很远时只能显式写 `fields`；时间粒度只认第一个可解析年月的文本列；不接管 dbt 的模型/血缘/调度，也没有建模 UI（T-055）。
- **视觉依赖外部模型**：需要用户自备 OpenAI 兼容 vision 服务；抽取值质量受模型影响，但有清单可追溯。
- **取消是协作式的**：无法中断正在进行的同步 LLM 调用（取消最多省掉后续步骤）；stdio 的取消只对已开始执行的请求生效（读线程与工作线程分离，见 §3.8）。
- **一致性验收是自建套件**：2026-07-28 的 MUST 项由 `McpConformanceTest` / `McpTaskTest` / `OAuthResourceServerTest` / `ElicitationTest` 覆盖，官方外部套件在本环境不可用、未跑；「通过一致性测试」不等于官方认证（AD-037）。
- **Tasks 只在进程内**：任务表有界 128 条、终态保留 15 分钟，重启或换进程即丢；不持久化、不跨副本调度；capacity 满时先清过期再淘汰最老终态。
- **OAuth 只覆盖 RS256 离线校验**：无 token introspection、无 DPoP、无动态客户端注册；远程绑定未配 issuer 时退回静态 Bearer（启动时打警告）；无真实 IdP 互操作证据。
- **HTTP elicitation 依赖客户端先建流**：未建 `GET /mcp` 服务端消息流时立即 cancel（不阻塞）；只支持平铺原始字段，嵌套对象/数组客户端无法渲染；stdio 的发送器在 `serve()` 期间才注册。
- **追踪只有 traces**：无 metrics/logs、无采样器（默认全采）、无批量重试与本地落盘重放；OTLP JSON 编码只按本项目产出验证，Tempo 未实测；成本是配置单价估算而非供应商账单。

## 8. 结构性变更记录

- 2026-10-25：删除 `app/`，新增 `host/`；MCP 工具面补插件能力（AD-020）。
- 2026-10-25：新增 stdio 传输与插件三件套（AD-021）。
- 2026-10-26：新增 `engine-duckdb` 与 `bench` 双轨门禁（AD-016/AD-019）。
- 2026-10-27：新增语义层、Python 子集沙箱、写作审计/ReviewerAgent、D11 v3 工具面（D4 P-042 起）。
- 2026-10-28：D11 v3 + D15 收敛（44 工具、Docker、版本单一事实源、Web UI 诚实化），并对本文件做整体重写。
- 2026-10-28：新增 MCP 协作式取消（`notifications/cancelled` → -32800），取消信号打通 core → str-agent → host（T-039）；随后补齐追问路径、`chatStep` 截断续写轮与 204 空回执（T-040）；stdio 改为读线程 + 单工作线程，在途取消在两种传输都成立（T-041）；bench 性能回归门 FAIL 接入退出码，驻留内存改为 GC 后测量并重标定基线（T-042）。
- 2026-10-29：数字门禁升级为自然值口径（百分比/数量级/中文数字互认）与链式算式验算，算式结果授权收紧为「验算通过且操作数有依据」；新增对抗语料、负控与变异测试脚本；白名单收紧后补上序数类结构性豁免（T-051 / D5 TS-030、TS-031）。
- 2026-10-29：MCP 工具面契约统一——44 条工具对外一律 `stragent_` 规范名（旧裸名兼容别名 1.1.0 起退役，内部 `AgentTool.name` 不动），
  44/44 下发 annotations，12 条结构稳定工具声明 `outputSchema` 并双发 `structuredContent`；修复 `whatif`/`forecast`/`chart` 的
  schema 与实现类型不一致（T-053 / AD-033 / D5 TS-032）。
- 2026-10-29：大文件进入报告链——`stragent_import_file` 确定性系统抽样（指纹 + 行号回链），
  `stragent_list_rows` 加 `sourceRow`，报告 brief/回执带 `sampling`；`ExcelExporter`（CSV 冒充）替换为
  真 OOXML `XlsxExporter`（多工作表、可回读、字节确定）；HTML 仪表盘去 CDN（ECharts option → 内联 SVG）；
  `AbilityDatasetStore` 让数据集重启可恢复；Python 沙箱补导入白名单/禁网络/受限 builtins/封进程入口/stderr 上限/杀进程树，
  并把「开启即 RCE」写进工具描述与启动横幅（T-054 / AD-034 / D5 TS-033、TS-034）。
- 2026-10-29：语义层从文本备忘升级为可编译指标——`MetricDef`（表达式/聚合/单位/维度/粒度/测试/版本/负责人）
  编译到现有 `ExpressionEvaluator`，内置 10 个销售/财务指标；`MetricStore` 持久化用户定义并在写入时挡口径冲突；
  报告 brief 注入「指标口径」段（只给名称/值/单位，表达式常量不进白名单）；新增 3 条 MCP 工具
  `stragent_list_metrics` / `stragent_define_metric` / `stragent_evaluate_metric`，工具面 44 → 47（T-055 / AD-031、AD-035 / D5 TS-035）。
- 2026-10-29：MCP 协议升级到 **2026-07-28** 无状态核心（`initialize` 降为弃用兼容壳，旧版兼容至 2027-07-28，
  未知版本 400、错误码按 JSON-RPC 归位）；**全部**工具下发 `outputSchema`（宽松对象）并双发 `structuredContent`；
  新增 Tasks 扩展（`tasks/get|update|cancel`，进程内 128 条有界、协作式取消）、OAuth 2.1 资源服务器（仅远程绑定，
  RS256 + RFC 9728）、elicitation 双向通道（stdio + `GET /mcp` 流，工具面 47 → 48），并修正 HTTP 头不得含非 ASCII
  （T-056 / AD-037 / D5 TS-036）。同时新增 OTel 追踪：`InsightTrace` 输出 `report.generate` + 阶段 span，
  `_meta.traceparent` 串起客户端与 `tools/call`，OTLP/HTTP JSON 或 JSONL 导出，未配置零成本；Jaeger 端到端可见完整树
  （T-056 / AD-038）。
- 2026-10-29：bench 增加**可选外部套件** `external-sql-bench`（Spider 2.0-Lite SQLite 50 题、官方比较器语义移植、
  >5% 相对下降退出 1、无数据显式 SKIP）；新增覆盖率门禁（5 模块 LINE 基线 87.87%，0.1pp 容差）；
  供应链补齐依赖校验元数据（70 组件 / 130 产物，冷 `GRADLE_USER_HOME` 生成）与 wrapper SHA-256；
  Docker 两阶段基础镜像改按 manifest-list digest 固定；CI 改为 push 主分支与 PR 同跑全量
  （T-057 / AD-039 / D5 TS-037、TS-038）。
- 2026-10-29：引擎分发从 `kind` 字符串改为 `ReportEngine` 接口 + `ReportEngineRegistry`（新增引擎只注册、不改分发点），
  报告类型数据收敛到 `ReportTypeProfiles`；报告库改为「规范源 JSON + `scripts/gen-report-libs.py` 生成」，
  `--check` 进 lint 与 CI，生成文件禁手改（T-058 / AD-040）。
  导入面新增 **JSONL/NDJSON**（两遍扫描、全量键并集、坏行定位、嵌套值标记）、**Parquet**（DuckDB `DESCRIBE` +
  保序系统抽样）、**对象存储只读**（S3 匿名/SigV4、GCS 公共桶、https 直链；临时目录 + 256MB 上限 + 半截文件删除），
  并补编码探测（BOM/UTF-8/GB18030/ISO-8859-1）与可解释 schema 回执（T-058 / D5 TS-039、TS-040）。
