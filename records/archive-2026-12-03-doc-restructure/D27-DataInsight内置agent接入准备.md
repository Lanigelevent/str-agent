# D27 · the upstream host project 内置 agent 接入准备（2026-11-17）

> 创建：2026-11-17 ｜ 状态：准备文档（含差距矩阵与任务登记）
> 回答的问题：把 str-agent 作为 the upstream host project 的**内置 agent**（不只是工具级接入），需要两侧各做什么、
> 哪些设计点要拍板、准备工作怎么拆任务。基于两仓一手代码核验（非转述）。

---

## 一、目标形态（一句话）

用户在 the upstream host project 选数据 → 选智能体 → 开始分析；智能体的大脑是 **str-agent 编排器**
（提示词装配 → 多阶段生成 → 发稿门禁[数字白名单/语义审查/写作审计] → 修订环 → 追问会话），
跑在安卓进程内（`platform/agent/` 既有进程内路径），模型走 the upstream host project 的 Studio 通道（自备 Key / 应用内登录）。
宿主的三步动线与 agents[] 框架不变；变化是智能体执行体从「规则替身」升级为「str-agent 编排器」。

---

## 二、现状盘点（两仓一手核验，2026-11-17）

### the upstream host project（宿主）侧——框架已齐

| 面 | 现状 | 证据 |
|---|---|---|
| agents[] 框架 | **齐备**：id/name/summary/tools（权威白名单）/kind（report/followup/review/editorial）/systemPrompt/model/temperature/maxSteps | `stepx/contract/plugin-manifest.schema.json` |
| 智能体运行时 | 规则替身（`agent-runtime.js`，纯逻辑零 I/O，按 tools 白名单逐条调用）+ 模型路径（宿主执行循环 + Studio 通道） | `stepx/lib/agent-runtime.js`；门禁 `loop-check`/`studio-check`/`studio-login-check`/`model-verify-check` |
| 进程内路径 | **已有**：`analysis.path` 偏好键切换（默认进程内），`platform/agent/` 26 件（AgentHost 156 行，零 Android 件） | `AppViewModel.kt:2415`；SYSTEM.md §5 |
| LlmClient 适配 | **已证明可行**：`StudioLlmClient`/`OpenAiCompatLlmClient`/`UnprovisionedLlmClient` 三个实现已在安卓侧 | `platform/agent/` |
| 凭据 | 自备 Key = `CredentialStore` + AndroidKeyStore（AES-GCM 不可导出） | CW-1 |
| 契约/清单 | 能力经 `/search`+`/exec`；str-agent 样例清单 abilities 声明 6 工具，**agents[] 为空** | `sample-plugin-manifest.str-agent-agent-tools.json` |

### str-agent（本仓）侧——大脑成熟，接入面缺三块

| 面 | 现状 | 差距 |
|---|---|---|
| 编排器 + 门禁 | InsightOrchestrator（多阶段生成 + 发稿门禁 + 修订环）成熟，多语言/用量账本/追问会话齐 | **安卓进程内未接线**：AgentHost 用的是工具级面（askFollowup/verifyReport/buildDatasetBrief + 插件能力 invoke），`InsightOrchestrator`×0、`runReportGate`×0、`UsageLedger`×0（grep 实证） |
| 插件面 | StrAgentPlugin 已包装编排器（classic+agent 双路 + 自动回落，generateInsight/askFollowup 入口） | capability 的 wire 格式与宿主 agents[] 框架的**映射口径未定义**（manifest agents[] ↔ StrAgentPlugin.capabilities()） |
| 声明面 | 无 the upstream host project 形制的 agents[] 声明 | 需产合规清单（过 validate.js + real-plugin-check.js 对接夹具） |
| 模型通道 | LlmClient 注入契约已就绪（StrAgentHostBootstrap.create(home, llm=...)） | 无需 str-agent 侧改动；the upstream host project 侧把 StudioLlmClient 注入即可（其任务） |
| 导出 | docx/pptx/pdf/xlsx/html 五格式（batik 图表内嵌） | **安卓进程内不可用**（batik/PDFBox/POI 都是 java.awt 面）——导出维持「安卓侧 PdfDocument + 引擎侧七格式」分工，如实登记 |
| 引发式提问 | MRTR/直发双通道 | 报告链路无 elicitation 点（门禁全确定性），安卓接入不受影响 |

---

## 三、关键设计决策点（建议已给出，待你拍板）

### D27-D1 · 智能体循环归属（核心决策）｜ ✅ 已拍板（2026-11-17 用户裁决：编排器即智能体）

- **建议：编排器即智能体（A）**——宿主 agents[] 框架照常展示档案（名称/摘要/工具数），
  执行体走 str-agent 编排器（经插件能力 `stragent_generate_report`/`ask_followup` 入口），
  宿主的通用执行循环对内置 agent **不启用**（宿主循环 vs 编排器循环并跑会产生双门禁口径）。
  规则替身保留为无 Key 场景的缺省执行体（诚实降级，不冒充模型）。
- 备选 B（宿主循环驱动 str-agent 工具）：宿主 LLM 循环调 str-agent 的分析工具、宿主负责汇总——
  str-agent 的门禁只在 generate_report 一点生效，语义审查/修订环全部丢失。**不推荐**。
- **拍板点**：是否接受「内置 agent 的执行体 = str-agent 编排器（宿主循环不启用）」。

### D27-D2 · 档案拆分口径｜ ✅ 已拍板（2026-11-17：按 kind 拆；诚实收窄=先声明 2 个可派发档案，review/editorial 待 T-179 补 dispatch——见 contracts/datainsight/README.md）

- **建议：按 kind 拆 4 档案**（report/followup/review/editorial 各一，tools 白名单 =
  编排器实际消费的能力面），systemPrompt 与 str-agent 既有提示词装配**同源**（单一权威源，
  不复制文案——清单里放指引，运行时读 core）。
- **拍板点**：4 档案 vs 1 个 report 档案起步。

### D27-D3 · 进程内接线面｜ ✅ 已拍板（2026-11-17：直连插件能力，transport=local）

- **建议：宿主 AgentHost 直连 `StrAgentPlugin`**（既有插件能力 invoke 已达编排器），
  str-agent 侧需要的是**接线面盘点与补齐**（能力 wire 格式 ↔ 宿主 agents[] 框架映射口径、
  进度/取消/用量块的穿透面），不是新抽象层。
- **拍板点**：是否接受「直连插件能力，不加新抽象」。

### D27-D4 · 导出分工｜ ✅ 已拍板（2026-11-17：维持分工）

- **建议：维持分工**（进程内 agent 出报告文本/结构化块；导出走引擎侧七格式 + 安卓侧 PdfDocument；
  docx/pptx/pdf 的 batik/PDFBox 实现留在桌面/引擎 JVM）。
- ** batik/PDFBox 的 java.awt 面在 Android 不跑**（core+batik 组合构建已实证 minSdk 26 组合可用
  = core 零 android 件；batik 是新增面，未验证，不冒称可用）。

---

## 四、准备任务（登记入 D7）

| 任务 | 内容 | 仓 |
|---|---|---|
| **T-176** | the upstream host project 形制插件清单（agents[] 声明 4 档案，tools 白名单=编排器实消费面），过 validate.js + real-plugin-check.js 对接夹具 | str-agent |
| **T-177** | 进程内接线面盘点与补齐：StrAgentPlugin 能力 wire ↔ 宿主 agents[] 映射口径、进度/取消/用量块穿透面清单 | str-agent |
| **T-178** | 接入验收夹具：给 the upstream host project 的 agent-check/real-plugin-check 供给确定性夹具（假模型 + 确定性门禁） | str-agent |
| （宿主侧） | StudioLlmClient 注入进程内路径、agents[] 展示面接线、安卓导出分工确认 | the upstream host project（其 ROADMAP 登记） |

---

## 五、边界（诚实）

- 本文档是**准备**，不是实施——实施以拍板后的任务执行为准；两仓纪律各自独立收口。
- 「内置 agent」的执行体升级**不改变** the upstream host project 的产品边界（本地单机、无云端、模型后端显式开启）。
- 安卓进程内的导出分工、batik 不可用性是**当前事实**，若后续要改需先做安卓组合构建验证（不冒称）。
- 网络资料零依赖：全部结论来自两仓一手代码与文档核验（2026-11-17）。
