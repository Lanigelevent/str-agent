# D1 · 项目概述（Overview）

> 创建：2026-10-25 ｜ 状态：维护中（2026-10-28 按当前形态整体重写）｜ 权威范围：项目定位、适用范围/不适用、用户角色、术语表、文档导航。模块职责归 D2，历史归 D4，待办归 D7。

## 1. 项目定位与核心目标

**Str Agent（`str-agent`）** 是一个**纯 agent 插件**（Kotlin/JVM）：把数据分析与中文报告生成能力打包成一份 MCP 服务器，宿主用自家插件机制接线，本仓不产出应用、界面或安装包。

交付物有四项：`core`/`str-agent`/`data` 组成的**插件库**、可替换的**参考宿主** `host`、**无头 MCP 服务器**（stdio / HTTP 双传输）、以及供外部 harness 发现的**插件清单**（`.zcode-plugin/plugin.json`、`agent.json`、the reference harness 清单）。

核心目标不是「再做一个 BI 工具」，而是三件更难被替代的事：

1. **确定性数字溯源**：报告里的每个数字都能回溯到原始行、工具调用与参数；生成后可用溯源清单**重放复核**。数字与算式审计是代码（`verifyReport`），不是 LLM 自评。
2. **能力只打包一次**：同一套 MCP 工具面同时服务 stdio 与 HTTP；任何 MCP 客户端（ZCode / the reference harness / Claude Desktop / Cursor / 自研宿主）无需二次适配。
3. **规模与可信不互斥**：报告路径恒走可逐行回溯的 tier-1 内存引擎；tier-2（DuckDB）只服务探索与中间聚合，两档用同一套收尾与数值解析口径，并有逐样本对拍门禁。

评测与交付侧另有两条外部约束：bench 除 13 个自建套件外提供**可选外部 SQL 基准**（Spider 2.0-Lite SQLite 子集，只测「SQL → 结果」正确性，缺数据显式 SKIP）；CI（push 主分支与 PR 同跑）包含**覆盖率基线门**与**供应链校验**（依赖校验元数据、wrapper SHA-256、镜像 manifest digest）。见 [D2 §2.6](D2-architecture.md#26-bench评测基座)、[AD-039](D3-decisions.md)。

> **形态沿革**：项目最初是 Kotlin + Compose 的安卓 APK，2026-10-25 按用户要求转为纯 agent 插件（[AD-020](D3-decisions.md#ad-020--2026-10-25--产品形态--纯-agent-插件删除-apk--桌面应用相关内容)），`app/` 整体删除，`host/` 成为参考宿主。随后按 `dev-agent` 契约补齐 stdio 与插件三件套（[AD-021](D3-decisions.md#ad-021--2026-10-25--按-dev-agent-契约对齐能力打包一次--mcp-服务器)）。

## 2. 适用范围与明确不适用范围

### 2.1 适用

- **表格导入**：CSV / TSV / TXT / JSON / HTML / Markdown 文本与五种粘贴格式；文件导入 csv / tsv / txt（大文件确定性抽样）、jsonl / ndjson、parquet、xlsx / xls / ods / fods / docx（取最大表）；纯文本 PDF 表格抽取；`s3://` / `gs://` / `https://` 对象只读导入（S3 匿名或签名、GCS 公共桶、256MB 上限）；编码探测（BOM / UTF-8 / GB18030 / ISO-8859-1）与 schema 推断理由随回包返回；数据库经 JDBC 只读查询（随包可用 DuckDB 驱动，SQLite / H2 / MySQL / PostgreSQL 需宿主自行提供驱动）。
- **中文分析报告**：8 报告类型 × 8 文风 × 47 行业；经典流水线、编辑部多 Agent、单 Agent 插件三条路径；数字溯源 + 写作审计 + 语义一致性三层确定性门禁。
- **追问与记忆**：报告后追问、跨会话记忆（按数据内容指纹召回）、跨数据集语义层（文本口径与业务约束 + 可执行 `MetricDef` 指标，T-055）、口径修正（caliber）。
- **统计与可视化**：描述统计、分组聚合、交叉表、同比/环比、归因分解、相关、分布与异常、预测（forecast）、情景模拟（what-if）、回归、假设检验；8 类图表（bar / line / pie / scatter / heatmap / histogram / boxplot / radar），SVG + ECharts option 双输出。
- **受控计算**：自研表达式求值器（零依赖、确定性）与 Python 标准库子集子进程沙箱，二者**默认关闭，需宿主显式授权**；Python 开启即等同允许执行任意代码（RCE），只应信任调用方时开启。
- **多模态**：OpenAI 兼容 vision 接口的看图问答，以及把图表反解为数据序列（CSV 可回灌分析链）。
- **规模数据**：按文件路径直接交给 tier-2 引擎做大文件聚合/画像，数据不进 JVM 堆；百万行 CSV 走确定性系统抽样进内存（1 万行），报告声明样本口径并提供行号回链与文件指纹；数据集持久化在 `<home>/kv`，重启可取回。
- **交付与集成**：MCP stdio / HTTP 双传输（HTTP 走 Bearer 鉴权；远程绑定可切 OAuth 2.1 资源服务器）、协议 2026-07-28 无状态核心（Tasks 轮询/取消、elicitation、结构化输出，旧版兼容至 2027-07-28）、会话隔离、进度与正文流式通知、可选 OTel 追踪（OTLP / JSONL，`_meta.traceparent` 串链）、Docker 镜像、真 `.xlsx` 多工作表 / 离线单文件 HTML 导出、溯源清单与重放。

### 2.2 明确不适用（含已废止的旧约束）

- **自带交互界面 / 安装包**：不做 APK、桌面应用、Web 报表门户（AD-020）。`/ui` 只是**事件查看器**，不渲染报告正文或图表，且依赖 CDN，离线不可用。
- **自然语言转 SQL（NL-to-SQL）**：AD-013 仍生效。数据库工具只执行调用方给出的单条 `SELECT`/`WITH`，不替用户生成 SQL。
- **任意 Python / pandas**：T-031 只交付「标准库子集 + 无第三方包」的子进程沙箱；不是通用代码执行平台。
- **动态代码插件**：AD-015 仍生效。插件 = JSON manifest（提示词 + 工具白名单 + 预算），不做 dex/js 动态加载。
- **Numbers 专有格式、云数据源连接器**：不做；数据库入口只有 JDBC URL。
- **网络型工具对外暴露**：`web_search` / `web_fetch` 仍可在进程内 Agent 使用，但**不进 MCP 对外工具面**（只读边界）。
- **原「不做预测/模拟」（AD-014）已被 AD-022 取代**：现在的 forecast / what-if / regression / hypothesis 是**确定性统计方法**，不做机器学习建模、自动调参或深度学习。
- **多租户 / SaaS / 高可用服务**：定位是本机优先的单进程插件；MCP 会话隔离是状态隔离，不是身份认证体系。
- **不承诺真实模型下的报告质量**：无模型 Key 时只能验证接线与确定性门禁；bench 是回归评分卡，不是 LLM 质量评测。T-052 的模型替身评测（D18）只校准流程、盲评与 rubric；T-061 的真实端点抽样（D20）只有 8 类型、单一厂商，产出率与失败模式可参考，质量结论仍需人类双标注与多模型对照。

## 3. 主要用户角色

| 角色 | 使用方式 |
|---|---|
| 宿主开发者 | 用 `core` 端口自建装配并 `StrAgentHost.load(StrAgentPlugin())`，或直接嵌入 `host` 的装配层；只需提供 llm / prefs / kv / pluginDir（可选 search / vision / progress / body 监听） |
| MCP 客户端 / 最终用户 | 经 stdio 由宿主拉起，或连 HTTP `127.0.0.1:7787`（Bearer）；用 48 条 `stragent_*` 工具完成导入→分析→报告→追问→导出 |
| Agent / 插件开发者 | 在 `str-agent` 模块单独开发工具、条线、报告插件；插件是 JSON manifest，可导入导出，内置 id 不可覆盖 |
| 部署 / 运维者 | `:host:installDist` 产物或 Docker 镜像；管理 `STRAGENT_HOME`、API Key、绑定地址、限流与日志 |

## 4. 术语表

| 术语 | 定义 |
|---|---|
| tier-1 | Kotlin 内存分析引擎：≤10,000 行、可逐行回溯，**报告路径恒走此档** |
| tier-2 | DuckDB 列式引擎：按 CSV 文件路径直接读，数据不进 JVM 堆；只服务探索与中间聚合，不生成报告 |
| 数据契约 | 四条冻结的 `stragent_*` 工具（import / column_profile / group_aggregate / list_rows），由跨语言金标逐字段对拍 |
| MCP 工具面 | 运行时注册表注册 53 条（`tools/list` 按部署形态下发：默认形态 50 条，T-155 裁剪——沙箱未开的受控计算两档 + 视觉未就绪的 analyze_image），全部 `stragent_` 规范名；唯一事实源是代码，`docs/mcp-tool-surface.md` 只是快照。16 个历史裸名保留一版调用别名；**全部**工具带 annotations、outputSchema/structuredContent（T-053、T-055、T-056） |
| OTel 追踪 | 可选的标准追踪出口：`InsightTrace` 输出 `report.generate` + 阶段 span，`_meta.traceparent` 串起客户端调用；OTLP/HTTP 或 JSONL，未配置零成本（T-056） |
| brief | 数据统计摘要（`buildDatasetBrief`），跨语言逐字节金标；报告提示词的数据底座 |
| allowed_numbers | brief 抽出的数字白名单（自然值口径：`50.6%` → `0.506`、`24.1 万元` → `241000`）；报告里出现白名单外的数字即被 `verifyReport` 判为未溯源 |
| 经典流水线（classic） | 程序规划章节 + 单发/分章撰写的原始路径，恒为默认与回落（AD-008） |
| 编辑部（editorial） | 多 Agent 分工：主编选题 → 并行记者 → 主笔（可分章）→ 确定性核查 → 终审 |
| 单 Agent 插件 | `AgentLoop` 驱动：默认 JSON 文本协议，prefs `llm.nativeTools=on` 时走原生 function calling（400 自动回落纯文本）；插件 manifest 决定工具白名单与预算；执行状态按阶段落盘，崩溃/重启可续跑（T-050） |
| harness | 装载插件、提供端口、路由能力的薄内核（本仓 `StrAgentHost`） |
| the reference harness | DeepSeek Harness 插件模型：`pluginType` / `inject` / `contributes`，先声明后用 |
| verifyReport | 数字溯源与算式复核器（纯代码）：中文/百分比/金额自然值互认，`+ - × ÷` 链式算式与优先级，算式结果仅在「验算通过且操作数有依据」时授权；对抗语料 + 变异测试守卫（T-051） |
| WritingAudit | 写作质量审计：套话黑名单、结构块覆盖、篇幅偏离；硬伤退稿、软伤进 qualityNotes |
| ReviewerAgent | 语义一致性审校：发现覆盖、矛盾主张、结论溯源；硬伤退稿、软伤记录 |
| 溯源清单（manifest） | 每次工具调用留痕（参数 + 结果哈希 + 调用时数据集哈希），可当场重放复核 |
| 语义层 | 跨数据集的两层：文本术语（指标定义 / 字段口径 / 业务约束，全局唯一键，不按数据指纹失效）；可执行指标 `MetricDef`（表达式 + 聚合 + 维度 + 时间粒度 + 自检 + 版本 + 属主，编译到既有求值器，T-055） |
| 会话记忆 | 同一数据集内容指纹下的报告要点与追问结论；换数据即召不回，旧记忆不删 |
| 口径记忆（caliber） | 用户确认过的口径修正；独立 `<user_caliber>` 块注入，不进数字白名单 |
| 意图澄清闸 | 追问前的确定性启发式：悬空指代 / 复合请求 / 泛问 / 过短时注入 `<intent_gate>` |
| 受控表达式 | 自研白名单表达式求值（算术 / 比较 / 列引用 / 9 个聚合函数），默认关闭 |
| Python 子集沙箱 | `python -I -X utf8` 子进程 + 一次性目录 + 超时杀进程树；仅标准库；导入白名单 / 禁网络 / 受限 builtins / stderr 64KB 上限（T-054） |
| 视觉清单 | 图像哈希 + 提示词哈希 + 输出哈希 + 模型；图里抽出的数同样可溯源 |
| 门 A/B/C/D | 跨语言验收金标：A 分析基线、B brief 逐字节、C verifyReport 行为、D 编排 |
| 金标 | 可重新执行获取的对拍基准；随仓 vendoring 于 `fixtures/`，禁止手抄数值 |
| 代码生成器 | 规范源 `scripts/reportlib/*.json` + 生成器 `scripts/gen-report-libs.py`（`--check` 门禁 / `--write` 唯一更新路径）；生成文件禁手改（T-058） |

## 5. 文档导航索引

**八类主干**（本体系的核心）：

| 文档 | 权威范围 |
|---|---|
| [D1 项目概述](D1-overview.md) | 定位、范围、角色、术语、导航 |
| [D2 架构说明](D2-architecture.md) | 模块、数据流、部署拓扑、约束、架构局限 |
| [D3 关键决策](D3-decisions.md) | 决策背景、备选、理由、代价、状态（AD-xxx） |
| `D4 进度日志` | 按时间序的完成项 / 进行中 / 阻塞 / 下一步（只增不改） |
| [D5 问题排查](D5-troubleshooting.md) | 现象 → 根因 → 修复 → 预防 → 验证 → 失败方案（TS-xxx） |
| [D6 开发运维](D6-operations.md) | 环境搭建、工作流、命令、故障入口、操作禁令 |
| `D7 任务清单` | **全项目唯一待办事实源**（T-xxx） |
| `D8 记忆索引` | 新会话入口：高频上下文、指针、约定速查、数值获取方式 |

**专题支撑**（决策与执行的展开，不替代八类主干）：

| 文档 | 权威范围 |
|---|---|
| [D9 行业对标审查](D9-行业对标审查.md) | 12 维度评分与差距 |
| [D10 技术升级路线](D10-技术升级路线.md) | 六阶段升级路线 |
| [D11 成熟方案复用评估](D11-成熟方案复用评估.md) | 可复用成熟方案矩阵 |
| [D12 阶段 0 执行报告](D12-阶段0执行报告.md) | 评测基座落地记录 |
| [D13 插件契约与 the reference harness 对齐](D13-插件契约与DSH对齐.md) | 插件清单与能力缝细节 |
| [D14 阶段 1 执行报告](D14-阶段1执行报告.md) | 双轨数据层落地与口径纪律 |
| [D15 升级报告](D15-upgrade-report.md) / [验证报告](D15-verification-report.md) / [安全](D15-threat-model.md) / [覆盖率](D15-coverage-baseline.md) | D15 批次的范围、证据、威胁模型与覆盖率基线 |
| [D16 模型替代抽样](D16-模型替代抽样报告.md) | 8 类型回放、双闸结果、人工评分卡与覆盖边界 |
| [D17 深度审查与优化路线](D17-全项目深度审查与优化路线.md) | 八维评分、行业对标、P0/P1/P2 差距、0–12 个月路线（本文与 D9 冲突处以 D17 为准） |
| [D18 模型评测（替身条件）](D18-模型评测报告.md) | 48 份替身报告、匿名盲评、rubric 校准 κ、偏差/稳定性与不可外推边界 |
| [D19 助手模型后端评测](D19-助手模型后端评测.md) | 生产 `HttpLlmClient` 打本地 OpenAI 兼容回放端点：48/48 过双闸、96 次调用、缺/错 Key 负控与不可外推边界 |
| [D20 真实后端抽样报告](D20-真实后端抽样报告.md) | 真实 DeepSeek 端点下 8 类型抽样的产出率、双闸、失败模式；推理模型门禁缺陷与 T-062 复验 |
| [MCP 工具面规范](mcp-tool-surface.md) | 工具面运行时快照（默认形态 50 条；以运行时注册表为准） |

**记忆与归档**：

| 位置 | 权威范围 |
|---|---|
| `memory/MEMORY.md` | M1 长期记忆主文件（高频上下文详版） |
| `memory/CONVENTIONS.md` | M3 约定唯一权威源（C-xx） |
| `memory/logs/` | 会话日志（只增不改） |
| `memory/archive/` | 归档（含 2026-10-25 交接快照与 2026-10-28 文档旧版） |

## 6. 与外部项目的关系

- **`the upstream host project`**：冻结的 TypeScript 参考实现（前端/分析内核源头）。Str Agent 已是独立仓库，夹具与金标随仓入库，**开发不再要求同级目录**；`the upstream host project` 只作为上游字面对齐与生成器来源，禁止修改。
- **`dev-agent`**：同族纯 agent 插件参考物。本仓按其三件套（plugin.json / agent.json / skills+commands）与 stdio 形态对齐（AD-021）。
- **DeepSeek Harness**：插件语义（pluginType / inject / contributes）对齐，经官方 MCP 桥以 stdio 接入；原生 Cordis TS 插件变体为可选待办（T-014）。
