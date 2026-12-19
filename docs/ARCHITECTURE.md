# str-agent · 架构与定位

> 权威范围：定位与边界、术语、分层与模块职责、数据流、外部依赖、部署拓扑、硬约束、安全模型、架构性局限。
> 不是权威：命令与环境见 `OPERATIONS.md`；工具参数以运行时 `--list-tools` 为准（读者视图 `USAGE.md`）；决策论证见 `records/archive-2026-12-03-doc-restructure/D3-decisions.md`。
> 合并说明：由 `D1-overview.md`、`D2-architecture.md` 与 `D15-threat-model.md` 合并而成（2026-12-03）。

## 1. 定位与边界

**Str Agent（`str-agent`）** 是一个**纯 agent 插件**（Kotlin/JVM）：把数据分析与中文报告生成打包成一份 MCP 服务器。宿主用自家插件机制接线；本仓不产出应用、界面或安装包。

交付物四项：`core` / `str-agent` / `data` 组成的**插件库**、可替换的**参考宿主** `host`、**无头 MCP 服务器**（stdio / HTTP 双传输）、供外部 harness 发现的**插件清单**（`.zcode-plugin/plugin.json`、`agent.json`、the reference harness 清单）。

核心目标不是再造 BI 工具，而是三件更难被替代的事：

1. **确定性数字溯源**：报告里每个数字都能回溯到原始行、工具调用与参数；生成后可用溯源清单**重放复核**。数字与算式审计是代码（`verifyReport`），不是 LLM 自评（AD-003）。
2. **能力只打包一次**：同一套 MCP 工具面同时服务 stdio 与 HTTP；任何 MCP 客户端无需二次适配（AD-021）。
3. **规模与可信不互斥**：报告路径恒走可逐行回溯的 tier-1 内存引擎；tier-2（DuckDB）只服务探索与中间聚合；两档共用收尾与数值口径，并有逐样本对拍门禁（AD-019）。

形态沿革：项目最初是 Kotlin + Compose 安卓 APK，2026-10-25 转为纯 agent 插件（AD-020），`app/` 整体删除，`host/` 成为参考宿主。

## 2. 适用与不适用

### 2.1 适用

- **表格导入**：CSV / TSV / TXT / JSON / HTML / Markdown 文本与粘贴格式；文件导入 csv / tsv / txt（大文件确定性抽样）、jsonl / ndjson、parquet、xlsx / xls / ods / fods / docx（取最大表）；纯文本 PDF 表格抽取；`s3://` / `gs://` / `https://` 对象只读导入（256MB 上限）；编码探测（BOM / UTF-8 / GB18030 / ISO-8859-1）与 schema 推断理由随回包返回；数据库经 JDBC 只读查询（随包 DuckDB 驱动，其余驱动由宿主提供）。
- **中文分析报告**：8 报告类型 × 8 文风 × 47 行业；经典流水线、编辑部多 Agent、单 Agent 插件三条路径；数字溯源 + 写作审计 + 语义一致性三层确定性门禁。
- **追问与记忆**：报告后追问、跨会话记忆（按数据内容指纹召回）、跨数据集语义层（文本口径 + 可执行 `MetricDef` 指标）、口径修正（caliber：存储、注入块与 MCP 工具面已接线，T-246）。
- **统计与可视化**：描述统计、分组聚合、交叉表、同比/环比、归因分解、相关、分布与异常、预测（forecast）、情景模拟（what-if）、回归、假设检验；8 类图表（bar / line / pie / scatter / heatmap / histogram / boxplot / radar）：4 类（bar/line/pie/scatter）有 SVG 静态渲染，8 类均有 ECharts option；其余 4 类的 SVG 请求显式报不支持。
- **受控计算**：自研表达式求值器与 Python 标准库子集子进程沙箱，两者**默认关闭，需显式授权**；Python 开启即等同 RCE，只应信任调用方时开启。
- **多模态**：OpenAI 兼容 vision 的看图问答与图表反解（CSV 可回灌分析链）。
- **规模数据**：按文件路径交给 tier-2 做大文件聚合/画像，数据不进 JVM 堆；百万行 CSV 走确定性系统抽样进内存（1 万行），报告声明样本口径并提供行号回链与文件指纹；数据集持久化在 `<home>/kv`，重启可取回。
- **交付与集成**：MCP stdio / HTTP 双传输（HTTP 走 Bearer；远程绑定可切 OAuth 2.1 资源服务器）、协议 2026-07-28 无状态核心（Tasks、elicitation、结构化输出，旧版兼容至 2027-07-28）、会话隔离、进度与正文流式通知、可选 OTel 追踪、Docker 镜像、报告导出（见 §5.6）、溯源清单与重放。

### 2.2 明确不适用

- **自带交互界面 / 安装包**：不做 APK、桌面应用、Web 报表门户（AD-020）。`/ui` 是本机驾驶舱（鉴权同 `/events`），不是对外报表门户；其定位口径存在冲突，见 §11 第 1 条。
- **自然语言转 SQL（NL-to-SQL）**：AD-013 仍生效。数据库工具只执行调用方给出的单条 `SELECT` / `WITH`。
- **任意 Python / pandas**：只交付「标准库子集 + 无第三方包」的子进程沙箱，不是通用执行平台。
- **动态代码插件**：AD-015 仍生效。插件 = JSON manifest（提示词 + 工具白名单 + 预算），不做 dex/js 动态加载。
- **Numbers 专有格式、云数据源连接器**：不做；数据库入口只有 JDBC URL。
- **网络型工具对外暴露**：`web_search` / `web_fetch` 可在进程内 Agent 使用，但**不进 MCP 对外工具面**。
- **机器学习建模**：原「不做预测/模拟」（AD-014）已被 AD-022 取代；forecast / what-if / regression / hypothesis 都是**确定性统计方法**，不做 ML / 自动调参 / 深度学习。
- **多租户 / SaaS / 高可用**：本机优先的单进程插件；MCP 会话隔离是状态隔离，不是身份认证体系。
- **不承诺真实模型下的报告质量**：无模型 Key 时只能验证接线与确定性门禁；bench 是回归评分卡，不是 LLM 质量评测。

## 3. 用户角色

| 角色 | 使用方式 |
|---|---|
| 宿主开发者 | 用 `core` 端口自建装配并 `StrAgentHost.load(StrAgentPlugin())`，或直接使用 `host` 装配层；只需提供 llm / prefs / kv / pluginDir（可选 search / vision / progress / body 监听） |
| MCP 客户端 / 最终用户 | 经 stdio 由宿主拉起，或连 HTTP `127.0.0.1:7787`（Bearer）；用 `stragent_*` 工具完成导入→分析→报告→追问→导出 |
| Agent / 插件开发者 | 在 `str-agent` 模块单独开发工具、条线、报告插件；插件是 JSON manifest，可导入导出，内置 id 不可覆盖 |
| 部署 / 运维者 | `:host:installDist` 产物或 Docker 镜像；管理 `STRAGENT_HOME`、API Key、绑定地址、限流与日志 |

## 4. 术语表

| 术语 | 定义 |
|---|---|
| tier-1 | Kotlin 内存分析引擎：≤ 10,000 行、可逐行回溯，**报告路径恒走此档** |
| tier-2 | DuckDB 列式引擎：按 CSV 文件路径直接读，数据不进 JVM 堆；只服务探索与中间聚合，不生成报告 |
| 数据契约 | 四条冻结的 `stragent_*` 工具（import / column_profile / group_aggregate / list_rows），由跨语言金标逐字段对拍 |
| MCP 工具面 | 运行时注册表注册 61 条（按部署形态下发：默认 52 条；`db_*` 6 条经授权才出现，受控计算 2 条与视觉 1 条按授权/就绪裁剪）；全部 `stragent_` 规范名；唯一事实源是代码，`tools/list` 现取 |
| OTel 追踪 | 可选标准追踪出口：`InsightTrace` 输出 `report.generate` + 阶段 span，`_meta.traceparent` 串起客户端调用；OTLP/HTTP 或 JSONL，未配置零成本 |
| brief | 数据统计摘要（`buildDatasetBrief`），跨语言逐字节金标；报告提示词的数据底座 |
| allowed_numbers | brief 抽出的数字白名单（自然值口径：`50.6%` → `0.506`、`24.1 万元` → `241000`）；白名单外的数字被判「未溯源」 |
| 经典流水线（classic） | 程序规划章节 + 单发/分章撰写的原始路径，恒为默认与回落（AD-008） |
| 编辑部（editorial） | 多 Agent 分工：主编选题 → 并行记者 → 主笔（可分章）→ 确定性核查 → 终审 |
| 单 Agent 插件 | `AgentLoop` 驱动：默认 JSON 文本协议，prefs `llm.nativeTools=on` 时走原生 function calling（400 自动回落纯文本）；执行状态按阶段落盘，可续跑 |
| harness | 装载插件、提供端口、路由能力的薄内核（本仓 `StrAgentHost`） |
| the reference harness | DeepSeek Harness 插件模型：`pluginType` / `inject` / `contributes`，先声明后用 |
| verifyReport | 数字溯源与算式复核器（纯代码）：中文/百分比/金额自然值互认，`+ - × ÷` 链式算式与优先级；结果仅在「验算通过且操作数有依据」时授权 |
| WritingAudit | 写作质量审计：套话黑名单、结构块覆盖、篇幅偏离；硬伤退稿、软伤进 qualityNotes |
| ReviewerAgent | 语义一致性审校：发现覆盖、矛盾主张、结论溯源；硬伤退稿、软伤记录 |
| 溯源清单（manifest） | 每次工具调用留痕（参数 + 结果哈希 + 调用时数据集哈希），可当场重放复核 |
| 语义层 | 跨数据集两层：文本术语（全局唯一键，不按数据指纹失效）与可执行指标 `MetricDef`（表达式 + 聚合 + 维度 + 粒度 + 自检 + 版本 + 属主） |
| 会话记忆 | 同一数据集内容指纹下的报告要点与追问结论；换数据即召不回，旧记忆不删 |
| 口径记忆（caliber） | 用户确认过的口径修正；独立 `<user_caliber>` 块注入，不进数字白名单（T-246 已接线：报告路径生成前按数据集召回并注入） |
| 意图澄清闸 | 追问前的确定性启发式：悬空指代 / 复合请求 / 泛问 / 过短时注入 `<intent_gate>` |
| 受控表达式 | 自研白名单表达式求值（算术 / 比较 / 列引用 / 聚合函数），默认关闭 |
| Python 子集沙箱 | `python -I -X utf8` 子进程 + 一次性目录 + 超时杀进程树；仅标准库；导入白名单 / 禁网络 / 受限 builtins / stderr 上限 |
| 视觉清单 | 图像哈希 + 提示词哈希 + 输出哈希 + 模型；图里抽出的数同样可溯源 |
| 门 A/B/C/D | 跨语言验收金标：A 分析基线、B brief 逐字节、C verifyReport 行为、D 编排 |
| 金标 | 可重新执行获取的对拍基准；随仓 vendoring 于 `fixtures/`，禁止手抄数值 |
| 代码生成器 | 规范源 `scripts/reportlib/*.json` + `scripts/gen-report-libs.py`（`--check` 门禁 / `--write` 唯一更新路径）；生成文件禁手改 |

## 5. 分层与模块职责

### 5.1 组成与依赖方向

```text
core/          纯逻辑内核：分析、统计、报告、提示词、溯源、端口抽象、i18n、日志（纯 Kotlin，零三方依赖）
str-agent/     Agent 引擎与插件本体（包名 com.stragent.agent，依赖 core）
data/          适配层：存储、LLM/vision HTTP、解析器、能力契约、MCP 桥、日志与限流
engine-duckdb/ tier-2 列式引擎（DuckDB 实现，仅 bench/host 引用）
bench/         纯 JVM 评测基座（13 个自建套件 + 3 个可选外部套件，无 LLM 依赖）
host/          参考宿主 + 无头 MCP 服务器（装配层 + 对外工具面 + Docker 入口）
```

依赖方向（单向，违反即缺陷）：`host → data → str-agent → core`；`bench` / `engine-duckdb → core` 为旁路。`core` 不知道 agent 存在，`str-agent` 不知道 data 与宿主存在，`data` 不依赖 `str-agent`。Android / GUI / 安装包相关依赖被禁止（AD-020）。

### 5.2 core

`csv`（分隔符探测、类型推断、确定性系统抽样 + SHA-256 指纹）、`io`（编码探测与 BOM）、`jsonl`（两遍流式扫描）、`dataset`（摘要/聚合/质量，`finalizeAggregate` 为两档共用收尾）、`review`（审阅模型、7 段报告、数字溯源、公式求值、规范条款、图表/合并/隐藏/批注修订检查）、`interaction`（四类意图路由、一次提示词强化、低置信澄清、手机/语音呈现约束）、`stats`（同比/环比/交叉表/归因/Forecast/WhatIf/Regression/HypothesisTest，`AnalysisContract` 为契约单一事实源）、`brief`（逐字节金标）、`report`（章节规划、报告库、`WritingAudit`、`ReviewerAgent`、结构规则）、`verify`（`verifyReport`）、`ai`（`InsightOrchestrator` 经典流水线、`Followup`、提示词栈、截断续写）、`caliber`、`memory`、`semantic`（语义层与 `MetricDef`）、`ports`（`LlmClient` / `DatasetStore` / `PrefsStore` / `SearchClient` / `VisionClient`）、`engine`（`AnalysisEngine` + `EngineRouter`）、`chart`（4 类 SVG 渲染 + 8 类 ECharts option）、`compute`（受控表达式）、`eval`、`trace`（`InsightTrace` / `ProvenanceManifest` / `VisionManifest`）、`i18n`、`format` / `observability`。

### 5.3 str-agent

- `AgentTool` / `BuiltInTools` / `PluginRegistry`：工具接口与注册表、策展分析工具（含 `audit_report`）+ 2 个网络工具（仅进程内）；插件 JSON 加载/校验/内置 id 保护。
- `AgentLoop`：JSON 文本协议循环（`{thought,tool,args}` / `{tool:"finish"}`）；同参纯工具缓存；修复重试 ≤2；步数预算；取消信号。
- `EditorialDept`：五阶段编辑部（主编 → 并行记者 → 主笔 → 确定性核查退稿（≤2 轮）→ 终审）。
- `AgentEngine` / `AgentIntegratedOrchestrator` / `AgentReportDelegate`：引擎选择（classic / 插件 id）与三条报告路径；引擎经 `ReportEngine` + `ReportEngineRegistry` 注册，失败回落 classic，**取消不回落**。
- `HarnessContract`、`IntentClarifier`、`ProgressBus` / `UiEventBroadcaster`（进度双通道：线程局部 + `ThreadContextElement`）、`StepSearchClient`、`plugin/`（`HostPlugin` 契约、`StrAgentPlugin`、`StrAgentHost`、the reference harness 清单）。

### 5.4 data

`FilePrefs` / `FileDatasetStore`（原子写、Base64url KV、POSIX 600）、`DatasetLibrary` / `ProjectStore`、`AbilityDatasetStore`（四条数据契约持久化，单集 32MB，启动 `restore()`）、`CaliberStore` / `SessionMemoryStore` / `SemanticStore`、`StepfunConfig` / `HttpLlmClient`（8 服务商配置与回退）、`OpenAiCompatibleVisionClient`、`XlsxParser` / `OdfDocxParser`（零依赖 ZIP+SAX）、`review/`（docx/xlsx/pptx 审阅解析：图表、公式、合并、隐藏、批注、修订）、`AbilityService` / `AbilityContracts` / `AbilityAgentTools`、`AnalysisToolSession`（工具面适配与网络工具过滤）、`McpBridge` / `McpStdio` / `McpFrames`（JSON-RPC 分发、Bearer、SSE、取消、进度）、`McpProtocol`（版本与生命周期）、`McpTaskStore`（Tasks 进程内有界）、`OAuthResourceServer`（RS256 JWT、JWKS、RFC 9728）、`ElicitationBroker`、`McpTraceContext`、`SessionRegistry`（按 `Mcp-Session-Id` 分桶的当前数据集指针）、`RateLimiter`、`ProvenanceRecorder` / `ProvenanceSanitizer`。

### 5.5 host

`StrAgentHostBootstrap`（装配 core 端口 → `StrAgentHostContext` → 装载插件；按环境装配 OTel 与 OAuth RS）、`HostMain`（`serve` / `--transport stdio|http` / `--manifest` / `--dsh-manifest` / `--token` / `--capabilities` / `--list-tools` / `kv-export` / `kv-import`）、`PluginMcpTools`、`ElicitationTools`、`ImportFileTool` / `ExportTool`、`ObjectStorage`（只读 GET、256MB、半截文件删除）、`ParquetImport`、`XlsxExporter` / `DocxExporter` / `PdfExporter` / `PptxExporter` / `HtmlDashboardExporter` / `LandingPageExporter`（内嵌图同源 SVG → PNG）、`CsvTierRouting` / `LargeCsvAggregateTool` / `LargeCsvProfileTool`、`DatabaseTool`（6 条只读工具）、`ChartTool` / `ForecastTool` / `WhatIfTool` / `RegressionTool` / `HypothesisTestTool` / `VisionTool` / `ReviewTool`（审阅入口 + PDF/链接/图片适配）/ `RouteIntentTool` / `ProvenanceTool`、`ComputeTool` / `PythonCompute`、`WebUiPage` + `UiDashboardData`（`/ui` 驾驶舱与 `/events` SSE）、`JvmKeyStore`、`SsrfGuard`。

### 5.6 engine-duckdb 与 bench

`DuckDbEngine` 实现 `AnalysisEngine`：`fromRows`（对拍）、`fromCsvFile`（规模路径）、聚合与列画像；`DuckDbSql` 数值解析逐条对齐 `Csv.parseNumber`。独立成模块是因为 `duckdb_jdbc` 自带各平台原生库。

bench 复用 core / str-agent 能力，不实现分析逻辑；13 个自建套件与 3 个可选外部套件见 `TESTING.md` §3。评分卡写 `bench/build/reports/benchmark-*.md`（gitignored）。

## 6. 关键数据流与控制流

### 6.1 装配与请求入口

```text
StrAgentHostBootstrap → 装配 core 端口 → StrAgentHost.load(StrAgentPlugin())
  → McpBridge（HTTP）或 McpStdio（stdio）→ dispatch(method, params)
```

两条传输共用同一份 `dispatch`：`tools/list`、`tools/call` 与 `--list-tools` 看到的工具面逐字一致。`tools/call` 带 id 时登记取消令牌；取消通知由独立通道送达，工具在可停点自查。

工具面契约：对外名字一律 `stragent_` 前缀（内部裸名在边界映射）；每条工具下发 `annotations`（`readOnlyHint` / `destructiveHint` / `idempotentHint` / `openWorldHint`，hints 是**不可信元数据**，边界仍是白名单与参数校验）；全部工具下发宽松对象 `outputSchema` 并双发 `structuredContent` 与 text；schema 声明数值的参数必须用数值读取器（`args.int` / `args.double`）。16 个历史裸名别名的兼容别名已于 1.1.0 退役（旧名调用 -32602 并附迁移指引）。

协议与传输：默认 **2026-07-28** 无状态核心（`tools/list` / `tools/call` 不依赖 `initialize` 与 `Mcp-Session-Id`）；旧版 2025-06-18 / 2025-03-26 可协商至 2027-07-28；HTTP 接受/回显 `MCP-Protocol-Version`，未知版本 400 并列出支持集；长任务在 `_meta.task` 出现时走异步分支（`tasks/get|update|cancel`）；远程绑定且配置 `STRAGENT_OAUTH_ISSUER` 时启用 OAuth 2.1 RS；`stragent_elicit_input` 经 stdio 或 `GET /mcp` 消息流向人提问；追踪可选（`_meta.traceparent` 建 SERVER span，未配置不建 span 但上下文照传）。

### 6.2 导入与分析

```text
调用方 → stragent_import_table / import_file / import_pdf / import_text / db_*
  → 解析为 CSV 文本 → 内容指纹 datasetId（幂等）→ 会话当前数据集指针
  → 会话内分析工具按「显式 datasetId → 会话指针 → 全局最近导入」解析目标
```

`tools/list` 元数据静态；`tools/call` 时按会话当前数据集重建工具实例。大文件走 `stragent_import_file`：流式两遍（数行 + 指纹 → 确定性系统抽样），堆里只放 1 万行样本，回执给出「源文件行数 / 分析行数 / 步长 / 指纹」，`sourceRow` 可回链源文件数据行。数据集持久化在 kv（`ability-dataset.<id>`，CSV 本体 + 类型 + 抽样口径），重启 `restore()` 回灌；落盘的是分析用的那份（大文件为样本），单集 32MB 上限。

### 6.3 报告生成（三层确定性门禁）

```text
stragent_generate_report(datasetId)
  → 召回会话记忆 + 匹配语义层术语（只注入相关项）
  → 指标目录合流（内置 10 + 用户定义；冲突剔除并留痕）
  → 引擎选择：classic（默认/回落）| editorial | 单 agent 插件
  → 数字门禁 verifyReport → 写作门禁 WritingAudit → 语义门禁 ReviewerAgent
  → 报告正文 + qualityNotes + memoryFactsUsed + metricsAvailable
```

三层门禁都是确定性代码（无 LLM-as-judge）。硬伤未清零时报告标 `gateFailed` 并返回结构化问题清单，不静默放行；硬伤修订 ≤2 轮。

数字门禁按**自然值**比对（百分比 / 金额 / 中文数字互认）；结构性数字（带时间词的年份、章节序数、0/1 排序语境）按类别豁免，豁免只作用于该数字本身。算式验算覆盖 `+ - × ÷` 与多项链式；只有算式正确且每个操作数都有依据，结果才被授权。对抗语料（6 类扰动各 ≥50 例 + 干净语料）与变异测试（杀死率门槛 80%）守卫该校验器。

### 6.4 追问

```text
stragent_ask_followup(datasetId, question)
  → 召回会话记忆（内容指纹一致才召得回）+ 注入语义术语
  → IntentClarifier（模糊问题注入 <intent_gate>）→ classic / agent 两条路径
  → 回答 + memoryFactsUsed + provenanceRef（数值面归因）
```

### 6.5 大文件与 tier-2

`stragent_aggregate_csv` / `stragent_profile_csv` 按 `engine=auto|memory|columnar` 选档：≤10,000 行走 tier-1；超出走 tier-2；tier-2 不可用回落 tier-1 并显式回报截断提示；>64MB 在 tier-1 通道显式拒绝。决策依据（请求档位 / 行数 / 阈值 / 可用性 / 所选档位）随结果回传。报告走的是另一条路（§6.2 抽样进内存），因此报告数字是**样本口径**。

### 6.6 计算、视觉、导出与溯源

- **计算**：`stragent_compute`（受控表达式）与 `stragent_compute_python`（子进程标准库子集）默认关闭；授权后产物写入同一份溯源清单并可重放。Python 沙箱有四道纵深防御，超时杀整个进程树；工具描述与启动横幅明示「开启即等同允许执行任意代码（RCE）」。
- **导出**：`stragent_export_report` 的 `format` 枚举为 `excel`（真 OOXML `.xlsx`，多工作表）/ `docx` / `pdf` / `pptx` / `html`（离线单文件仪表盘）/ `landing`（离线落地页）。docx/pdf/pptx 可内嵌图表经 SVG→PNG 栅格化，图表与仪表盘同源；不可渲染的图注明未嵌入。
- **视觉**：`stragent_analyze_image` 的请求/响应与图像哈希进入 `VisionManifest`；`extract_series` 产出的 CSV 可回灌导入链。
- **溯源**：`ProvenanceRecorder` 在 `tools/call` 统一留痕；`stragent_provenance` 当场重放每步并比对结果哈希；数据集哈希在调用时捕获，事后换数据即判不可复核。凭据不落盘（`***`），SQL 只存脱敏语句与原文哈希；步骤带会话 id 与 `datasetAsOf`（时效标注，非有效性判断）。

### 6.7 流式与取消

- 进度：请求带 `_meta.progressToken` 订阅 `notifications/progress`；HTTP 另需 `Accept: text/event-stream` 走 SSE 渐进响应；帧由 `McpFrames` 同源生成，片段拼接等于最终正文。
- 取消：客户端对同一 `Mcp-Session-Id` 发 `notifications/cancelled`（回 204）；stdin 读线程就地处理（stdio），HTTP 按会话 + requestId 置令牌；工具在章/步边界退出，原请求回 `-32800`。取消**不回落** classic；取消异常不得被通用 catch 吞掉。正在进行的同步 LLM 调用会跑完。

### 6.8 执行状态与持久化

单 Agent 与编辑部按阶段落盘断点（`<home>/checkpoints/<runKey 前 32 位>/<stage 哈希>.json`，原子 rename，POSIX 600）；同数据 + 同插件/报告类型/篇幅重跑从最后完成轮续跑，完成态回放不重复计费；改数据、模型、提示词、工具白名单、温度或步数即换代；`agent.checkpoint=off` 可整体关闭。任务句柄可选落盘 `<home>/tasks.jsonl`（best-effort）：重启后终态任务在 TTL 内可取回，**非终态如实转 failed（不续跑）**。

## 7. 外部依赖与集成点

- **三方运行时库**：kotlinx-serialization-json 1.9.0、kotlinx-coroutines-core 1.10.2、DuckDB JDBC 2.0.1.0；宿主模块另含 PDFBox 与 Batik（导出/栅格化）。禁止升级版本（AD-042 只给 pdfbox 例外）。构建期插件：binary-compatibility-validator 0.18.2（`apiCheck` 进 CI）。
- **模型接口**：OpenAI 兼容 `/chat/completions`（8 服务商配置、自定义 baseUrl/model）；原生 `tools` / `tool_choice` 默认关闭（`llm.nativeTools=on`）；OpenAI 兼容 vision。Key 走 `STRAGENT_API_KEY` 或本机密钥文件，不进 `prefs.properties` 明文。
- **MCP**：stdio 与 Streamable HTTP（默认 `127.0.0.1:7787`，Bearer；`Mcp-Session-Id` 分桶；限流在鉴权后，回环默认关、远程绑定默认 10 req/s（burst 20），`/events` 另有 8 条连接额度）。
- **搜索**：阶跃 MCP（仅进程内 Agent 使用，不进对外工具面）。
- **数据库**：JDBC URL；随包 DuckDB 驱动；SQLite / H2 / MySQL / PostgreSQL 需宿主引入驱动。
- **对象存储（只读）**：`s3://`（匿名或 SigV4）、`gs://`（仅匿名公共桶）、`https://` 直链；凭据按「系统属性优先、环境变量兜底」；不读凭据文件、不接 STS；远程对象落临时目录、256MB 上限、导入后删除。
- **插件清单**：`.zcode-plugin/plugin.json`、`agent.json`、`skills/str-agent-analysis/`、`commands/str-agent-report.md`、`interop/the reference harness/`。
- **单端目录**：`contracts/datainsight/`（宿主接入契约）只存在于 内部 Git 服务 端，公开镜像无此目录。

## 8. 部署与运行拓扑

```text
① 同进程宿主：第三方 JVM 宿主 → StrAgentHost.load(StrAgentPlugin()) → 直接调 generateInsight / askFollowup
② 无头 HTTP：host 进程 → 127.0.0.1:7787（Bearer）→ 任意 MCP 客户端
③ stdio：宿主一条命令拉起（--transport stdio）→ 进程随宿主生死
④ 容器：docker compose up -d --build → HTTP 传输，容器内 STRAGENT_HTTP_BIND=0.0.0.0，数据卷 /data
```

- **数据目录**：默认 `~/.str-agent`（`STRAGENT_HOME` 覆盖），含 prefs、kv、plugins、api-key、checkpoints、logs、tasks.jsonl；容器内 `/data`。
- **分发**：`:host:installDist` → `host/build/install/str-agent-mcp/{bin,lib}`（体积以 `du -sh` 现取；DuckDB 原生库占大部分）。
- **Docker**：多阶段基础镜像按 manifest-list digest 固定；非 root，端口 7787，Bearer 强制；远程形态必须配 `STRAGENT_OAUTH_ISSUER`（fail-closed）。
- **版本**：单一事实源为根 `build.gradle.kts` 的 `version`；`BuildInfo` 由 Gradle 生成，MCP `serverInfo.version` 读同一值。

## 9. 安全模型

威胁建模基于 4 个攻击面（`records/archive-2026-12-03-doc-restructure/D15-threat-model.md`，2026-10-28 快照；后续加固见下）。所有缓解的权威是代码与测试；下表是读者视图。

| 攻击面 | 最高风险项（建模时） | 现有缓解 | 残余风险 |
|---|---|---|---|
| A. MCP HTTP 端点 | DoS（线程池耗尽） | 弹性池（核心 4 / 上限 64）+ 限流在**鉴权后**；远程绑定默认 10 req/s（burst 20）；SSE 连接额度 8（超出 429） | 回环默认不限流（单机自用的显式选择）；限流是全局令牌桶，未按会话/IP 分桶 |
| B. API Key 存储 | Key 明文落盘 | `STRAGENT_API_KEY` 优先且不落盘；密钥文件仅属主可读写；prefs 禁止明文 key | Windows 上依赖宿主 ACL；无 at-rest 加密 |
| C. 数据库工具 | SQL 注入 / 越权读 | 单语句 + `SELECT`/`WITH` + 危险关键字与文件/网络来源函数拒绝 + 标识符引号化 + `LIMIT 50001` 探针 + 5 万行上限 + 5s 看门狗；连接 id 为 UUID；结果回流面注入扫描（可见性非拦截） | 连接本身仍可写；硬保证是只读数据库账号；校验非完整 SQL parser |
| D. SSE 事件流 | 大量连接耗尽线程 | `/events` 强制 Bearer（header / `?token=`）、事件按会话隔离、连接额度 8、每连接有界队列丢帧计数 | token 可能出现在浏览器地址栏；远程建议 TLS 反代 |

补充加固（建模之后落地，均为代码事实）：

- **远程绑定 fail-closed**：非回环绑定未配 `STRAGENT_OAUTH_ISSUER` 拒绝启动（AD-041），compose 在编排层同样 fail-fast；启用 OAuth 后静态 Bearer 失效，`token` 子命令拒绝（exit 2）。
- **鉴权与凭据**：token 为 CSPRNG 128-bit（32 hex）、常量时间比较、日志只留 8 hex 指纹；旧 16 hex 一次性轮换。
- **写盘与解析**：写盘受白名单与 `STRAGENT_HOME` 约束；xlsx/ods/docx 解压总量上限 256MB（疑似压缩炸弹即失败）；远程对象 256MB 流式上限；`POST /mcp` 请求体上限 8MB（超限 413）。对象存储有 SSRF 私网黑名单（`SsrfGuard`）。
- **计算沙箱**：默认关闭；开启即 RCE 授权（显式告警），纵深防御不是 OS 级隔离。
- **隐私**：出站 LLM 流量可选 PII 盾（`STRAGENT_PII_SHIELD=1`，四类 PII + 密钥/高熵 token）；溯源密码字段 `***`、SQL 只留结构与哈希。
- **供应链**：依赖校验元数据（逐构件 SHA-256，冷 `GRADLE_USER_HOME` 生成）+ wrapper `distributionSha256Sum` + 镜像 manifest digest；secrets 全历史扫描进 CI。
- **CI 不是沙箱**：作业以 runner 用户权限执行，能读该用户全部文件；仓库与实例保持私有。

## 10. 关键设计约束（硬约束）

- **模块边界**：唯一方向 `host → data → str-agent → core`；`bench` / `engine-duckdb → core` 为旁路；`core` / `data` / `str-agent` 禁止依赖 `engine-duckdb`。
- **双轨纪律**：报告恒 tier-1；tier-2 只做探索与中间聚合；两档共用收尾与数值口径；`engine-parity` 逐样本对拍兜底。
- **截断必须显式**：tier-1 10,000 行上限；tier-2 回落或拒绝必须回报，不许静默降级。
- **数字纪律**：报告数字必须来自 brief 的 `allowed_numbers` 或工具结果；`verifyReport` 硬伤即退稿；记忆/语义/口径是独立注入块，不得并进数字白名单（指标值是唯一例外：确定性引擎算出、写在 brief 内）。
- **确定性**：审计、写作、语义检查全为代码；热路径不引 LLM-judge；编辑部并行但按声明序合并日志。
- **MCP 安全**：默认只绑回环；Bearer 必过；对外工具面只读/受控、无网络型工具；会话状态按 `Mcp-Session-Id` 隔离。
- **协议兼容纪律**：只回自己支持的版本（未知版本 400 并列支持集）；弃用窗口 `COMPAT_UNTIL=2027-07-28`，提示走 `Warning: 299` 与 `initialize._meta.deprecated`；错误码按 JSON-RPC 语义（-32601 / -32602 / -32603）。
- **追踪纪律**：OTel 是增强不是依赖——未配置不建 span、不写文件；导出队列有界（256），满则丢批计数；成本只在配置单价且 token > 0 时写并标估算口径。
- **数据库安全**：单语句 + `SELECT` / `WITH` + 危险词与来源函数拒绝；标识符加引号；只读账号是硬保证。
- **计算沙箱**：默认关闭，显式授权；表达式白名单；Python `-I -X utf8` + 一次性目录 + 10s 超时 + stdout 32MB / stderr 64KB 上限 + 无第三方包。
- **数据与密钥**：数据集落 kv（单集 32MB），读取确定性重建；API Key 不进 prefs 明文。
- **流式纪律**：片段拼接等于最终正文；进度是增强不是依赖。
- **取消纪律**：只置令牌不掐线程；取消不回落；取消异常与普通失败分开；204 回执不带 body。
- **门禁**：提交前全量测试（含 `:bench:test`）+ bench 全过；改代码后 UP-TO-DATE 不等于跑过；CI 另加覆盖率、外部基准、依赖校验与 secrets 扫描。

## 11. 已知架构性局限（诚实记录）

- **`/ui` 定位存在两处口径**：AD-023 记「只做事件查看器，不渲染报告」；T-070 与 D2 §5 记「四区驾驶舱（总览/数据集/报告正文/事件），零外部资源」。⚠ 待确认：代码现状为四区单页（`host/src/main/resources/web/index.html`，vanilla JS，无 CDN 引用），AD-023 未标取代。
- **HTTP 并发有界**：`/mcp` 是核心 4 / 上限 64 的弹性池 + `SynchronousQueue`（不排队），SSE 另有 8 条连接额度；超过后新连接被关闭而非排队。
- **同步 LLM 客户端**：`LlmClient` 同步阻塞，流式回调在调用线程同步触发；编辑部用 `runBlocking` 包并行，不是全异步架构。
- **Python 沙箱不是 OS 级隔离**：无 seccomp / namespace；刻意逃逸（ctypes、CPython 漏洞）仍可能突破；Windows 下强杀进程树依赖 `ProcessHandle.descendants()`。
- **数据库驱动不全**：随包只有 DuckDB；离线环境无法临时安装其他驱动。
- **数据库只读是语义约束**：绕过工具直接拿 `Connection` 即可写。
- **DuckDB 体积**：分发目录以原生库为主；裁剪需宿主自行处理。
- **数字门禁是模式匹配不是语义理解**：对抗集是合成语料，不等于覆盖真实模型全部胡编形态；真实报告误报率以真实输出为准。
- **真实模型质量证据是单批次**：会话模型批次（κ=0.748）与 DeepSeek 厂商批次（8/8 高档、rubric 7.75）均在案，但结论按批次归属，不跨模型外推；人类双标注/多模型对照仍缺。
- **CI 非沙箱、单 runner 单并发**：host 模式无沙箱、无自启；共享 `~/.gradle`，耗时不代表冷机 CI。
- **外部基准只测 SQL / 三维执行**：Spider 2.0-Lite 子集 50 题（49 计分）、只验证「SQL → 结果」；数据不入库，缺数据显式 SKIP；5% 相对门在 49 题上约 1–2 题粒度；`local331` 官方 gold 自相矛盾，登记为已知失败。
- **覆盖率口径有限**：只统计 core / str-agent / data / engine-duckdb / host 五模块合并 LINE，bench 不计入；JaCoCo 需 `-Pcoverage` 显式开启。
- **编辑部记者间无直接通信**：仅共享日志间接协作；单条线失败只丢该 beat，全部失败才回落 classic。
- **模型协议默认仍是文本 JSON**：原生 function calling 默认关，原生通道非流式，未与真实供应商联调。
- **记忆与语义边界**：会话记忆按内容指纹失效；语义层全局共享、需人工维护，错误定义会跨数据集扩散。
- **指标解析是启发式的**：字段映射靠声明别名 + 归一精确/包含；时间粒度只认第一个可解析年月的文本列；不接管 dbt 的血缘/调度。
- **视觉依赖外部模型**：需自备 OpenAI 兼容 vision 服务；抽取值质量受模型影响，但有清单可追溯。
- **取消是协作式的**：无法中断正在进行的同步 LLM 调用；stdio 取消只对已开始执行的请求生效。
- **一致性验收是自建套件**：2026-07-28 的 MUST 项由 `McpConformanceTest` / `McpTaskTest` / `OAuthResourceServerTest` / `ElicitationTest` 覆盖；官方外部套件未跑，「通过一致性测试」不等于官方认证（AD-037）。
- **Tasks 只在进程内**：任务表有界 128 条、终态保留 15 分钟；重启或换进程即丢（终态句柄可经 `<home>/tasks.jsonl` 恢复，非终态转 failed）。
- **OAuth 只覆盖 RS256 离线校验**：无 token introspection、无 DPoP、无动态客户端注册；无真实 IdP 互操作证据。
- **HTTP elicitation 依赖客户端先建流**：未建 `GET /mcp` 消息流时立即 cancel；只支持平铺字段。
- **OTel 覆盖面**：traces / metrics / logs 三信号已接通；采样为头采样；OTLP JSON 编码只按本项目产出验证，Tempo 未实测。

## 12. 与外部项目的关系

- **`the upstream host project`**：冻结的 TypeScript 参考实现（分析内核与字面对齐源头）。本仓已是独立仓库，金标随仓入库，开发不再要求同级目录；禁止修改上游。
- **`dev-agent`**：同族纯 agent 插件参考物。本仓按其三件套（plugin.json / agent.json / skills+commands）与 stdio 形态对齐（AD-021）。
- **DeepSeek Harness**：插件语义（pluginType / inject / contributes）对齐，经官方 MCP 桥以 stdio 接入；原生 Cordis TS 插件变体为可选待办。
- **公开镜像**：GitHub 公开仓由 `scripts/export-public.py` 从本仓导出（`export/` 为公开专属手维资产）；两端文档树不同，跨端引用一律用纯文本路径。