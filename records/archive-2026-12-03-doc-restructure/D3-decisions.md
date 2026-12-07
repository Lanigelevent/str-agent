# D3 · 关键决策记录（Decisions）

> 创建：2026-10-25 ｜ 状态：维护中 ｜ 权威范围：不可逆/高成本决策的背景、备选、理由、代价。旧决策被推翻时不删除，仅改状态并链向新决策。

---

<!-- ADR-INDEX:BEGIN（由 scripts/gen-adr-index.py --write 生成；禁手改，手改会被 --check 判漂移） -->

## ADR 索引（由脚本生成，禁手改）

| 编号 | 日期 | 标题 | 状态 |
|---|---|---|---|
| AD-001 | 2026-10 | 弃 WebUI 全面迁移 Kotlin + Compose | 「弃 WebUI、全量移植到 Kotlin」部分生效 |
| AD-002 |  | Agent 采用 JSON 文本协议，不用原生 function-calling | 生效中 |
| AD-003 |  | 审计是确定性代码（verifyReport），不是 LLM-as-judge | 生效中 |
| AD-004 |  | 表格解析零依赖（ZIP + JDK SAX），不引 POI | 生效中 |
| AD-005 |  | 编辑部记者并行，日志按条线声明序合并 | 生效中 |
| AD-006 |  | 插件 = JSON manifest，不做动态代码加载 | 生效中 |
| AD-007 |  | MCP 桥默认只绑 127.0.0.1 + Bearer token | 生效中（边界见 D2 §6、D15 威胁模型） |
| AD-008 |  | 经典流水线恒为默认与回落，永不删 | 生效中 |
| AD-009 |  | 数据集本体落盘 CSV 文本，读取重新解析 | 生效中 |
| AD-010 |  | 断点续传签名七段式（与 TS chapterDraftSignature 逐字对齐） | 生效中 |
| AD-011 | 2026-10-25 | Agent 拆分为独立 Gradle 模块 str-agent | 已完成（T-001 已关闭 |
| AD-012 |  | UI 走 iOS 极简设计令牌（tokens.css 1:1） | 已被 AD-020 取代（2026-10-25 起 `app/` 与 UI 整体删除 |
| AD-016 | 2026-10-25 | 阶段 0 评测基座（bench 模块，可离线量化） | 生效中，套件已扩展 |
| AD-017 | 2026-10-25 | 对齐 DeepSeek Harness 插件模型（纯插件即插即用） | 生效中（见 D13） |
| AD-018 | 2026-10-25 | 设备可移植性（换设备可继续开发） | 生效中 |
| AD-019 | 2026-10-25 | 双轨数据层：报告恒 tier-1，tier-2 独立成模块 | 生效中（第一落地见 D14，路由已接进 host 工具面） |
| AD-020 | 2026-10-25 | 产品形态 = 纯 agent 插件（删除 APK / 桌面应用相关内容） | 生效中（落地记录见 D4 P-020 |
| AD-021 | 2026-10-25 | 按 dev-agent 契约对齐（能力打包一次 = MCP 服务器） | 生效中（落地记录见 D4 P-021 |
| AD-022 | 2026-10-28 | 以确定性统计替代「不做预测/模拟」 | 生效中 |
| AD-023 | 2026-10-28 | Web UI 只做事件查看器，不做报告渲染 | 生效中 |
| AD-024 | 2026-10-28 | 数据库工具：只读由 SQL 校验保证，不做 NL-to-SQL | 生效中（安全细节见 D15 威胁模型） |
| AD-025 | 2026-10-28 | MCP 工具面的唯一事实源是运行时注册表 | 生效中（T-034 / D4 P-057） |
| AD-026 | 2026-10-28 | 文档与记忆作为强制维护制度（八类 + 四类） | 生效中（本轮落地记录见 D4 P-064） |
| AD-027 | 2026-10-28 | MCP 取消采用协作式令牌，取消不回落经典 | 生效中（测试与边界见 D4 P-066~P-068、D2 §3.8/§7） |
| AD-028 | 2026-10-28 | 确定性门禁与引擎解耦：所有报告出口必须过门禁 | 已落地（T-044，2026-10-28）——`core/report/ReportGate.kt` 统一管线覆盖 classic/agent/editorial/追问 |
| AD-029 | 2026-10-28 | 传输层默认安全：鉴权前不限流、事件流必须隔离 | 主体落地（T-045 + T-046，2026-10-28）——`/events` 强制 Bearer（header 或 `?token=`）、事件按会话过滤、连接额度 8（超出 429）、每连接有界队列丢帧计数 |
| AD-030 | 2026-10-28 | 评测外部效度：同源 bench 不得单独作质量证据 | 生效中（T-052 已按 AD-036 的替身条件落地流程、盲评与 κ |
| AD-031 | 2026-10-28 | 语义层升级：口径从文本备忘变为可执行指标 | 生效中（T-055 / D4 P-084 |
| AD-032 | 2026-10-28 | 持久化执行采用「文件断点 + 完成态回放」，不引入外部工作流平台 | 生效中（T-050 / D4 P-080） |
| AD-033 | 2026-10-29 | MCP 对外命名与契约字段统一在边界层，内部工具名不动 | 生效中（T-053 / D4 P-082 / D5 TS-032） |
| AD-034 | 2026-10-29 | 大文件报告走「确定性抽样 + 行号回链」，导出用真格式，数据落 kv | 生效中（T-054 / D4 P-083 / D5 TS-033、TS-034） |
| AD-035 | 2026-10-29 | 指标层编译复用受控求值器，口径冲突在写入时挡，指标值进摘要白名单 | 生效中（T-055 / D4 P-084 / D5 TS-035） |
| AD-036 | 2026-10-29 | 无 Key 时的真实模型评测：替身 factorial + 匿名盲评 + 确定性 judge，证据分级 | 生效中（T-052 / D4 P-085 / D18） |
| AD-037 | 2026-10-29 | 协议升级采用「声明 2026-07-28 + 无状态核心 + 12 个月弃用窗口」，不等待官方一致性套件 | 生效中（T-056 第 1 批 / D4 P-086 / D5 TS-036） |
| AD-038 | 2026-10-29 | OTel 追踪自写最小内核：追踪是增强不是依赖，未配置零成本 | 生效中（T-056 第 5 批 / D4 P-086） |
| AD-039 | 2026-10-29 | 外部基准选可离线复算的 Spider 子集；门禁一律「相对基线 + 显式 SKIP」；供应链用校验元数据而非锁文件 | 生效中（T-057 / D4 P-087 / D5 TS-037、TS-038） |
| AD-040 | 2026-10-29 | 报告引擎走 `ReportEngine` SPI + 注册表，报告库走仓内 JSON 代码生成；新连接器复用既有引擎而非引入新 SDK | 生效中（T-058 / D4 P-088 / D5 TS-039） |
| AD-041 | 2026-11-11 | 远程绑定 fail-closed：未配 OAuth issuer 的远程部署拒绝启动，不静默回落静态 token | 生效中（T-146 / D4 P-186 / D6 §2.2.1） |
| AD-042 | 2026-11-14 | 依赖治理：Renovate 自动化承载 + pdfbox 设为唯一允许例外升级的依赖- **背景**：DX 审查（D25）确认三件事——①renovate.json 有无效配置键与 automerge 冲突（已修：删 `vulnerability` 键、关 patch/test-libs automerge——automerge 的版本 bump 会因 `gradle/verification-metadata.xml` 缺新产物哈希把 build-gate 打红）；②Renovate 本身疑似**从未在私有 内部 Git 服务 上跑过**（无 runner 证据，配置是摆设）；③依赖线整体停 1-2 年，**pdfbox 是全栈唯一解析不可信文档（导入 PDF）的第三方库**，历史有 DoS 类修补记录。用户裁决（2026-11-14 选项）：「跑起来 + pdfbox 例外」。 | 生效中（工作流脚手架 `.内部 Git 服务/workflows/renovate.yml` 随本 ADR 落仓 |
| AD-043 | 2026-11-16 | 输出交付内嵌图：引入 Apache Batik 做 SVG→PNG 栅格化（零依赖纪律的第二次破例） | 生效中（D4 P-224 |
| AD-044 | 2026-12-03 | 算式容差统一到分档口径——但小值加相对上限（S1.4） | 生效中（S1.4 |
| AD-045 | 2026-12-03 | OTel 属性名跟 semconv v1.37.0；token 拆分不编造（S2.3） | 生效中（S2.3 |
| AD-046 | 2026-12-04 | 语义层以文件为真相源，存储为派生缓存（S3.7） | 生效中（S3.7 决策 |
| AD-047 | 2026-12-07 | 构建链升级：Kotlin 2.4.21 + Gradle 9.7.1（工具链仍 17）；DuckDB 2.0.1.0 | 生效中（T-264/T-267 |

<!-- ADR-INDEX:END -->

---

### AD-001 · 2026-10 ｜ 弃 WebUI 全面迁移 Kotlin + Compose
- **背景**：React 19 + WebView 壳方案在移动端体验与维护上受限；用户要求"彻底放弃 webui"。
- **备选**：①保留 React 壳继续演进 ②Flutter ③Kotlin + Jetpack Compose。
- **决策**：③独立 APK（minSdk 26 / target 36，真机 Android 16）。
- **理由**：原生性能与生命周期；用户明确指示；TS 逻辑可逐行移植并有金标验收。
- **代价**：~12.6k 行 TS 需全量移植；UI 需重写。
- **状态**：**「弃 WebUI、全量移植到 Kotlin」部分生效**；但**「Compose UI + 独立 APK」这一打包形态已被 [AD-020](#ad-020--2026-10-25--产品形态--纯-agent-插件删除-apk--桌面应用相关内容) 取代**（2026-10-25）：UI 与 APK 整体移除，交付形态改为纯 agent 插件。

### AD-002 · Agent 采用 JSON 文本协议，不用原生 function-calling
- **背景**：8 家 OpenAI 兼容服务商的 tools/tool_calls 实现差异大，老模型不支持。
- **备选**：①原生 tool_calls ②模型输出 JSON 指令文本自行解析。
- **决策**：②`{thought,tool,args}` / `{tool:"finish"}`；结果以 `<tool_result>` user 消息回填。
- **理由**：LlmClient 端口零改动；任意兼容服务商可用；与 chatStep 截断续写兼容。
- **代价**：解析需护栏（修复重试 ≤2 + 预算强推 finish + 失败回落 classic）。状态：**生效中**。

### AD-003 · 审计是确定性代码（verifyReport），不是 LLM-as-judge
- **背景**：调研（Splunk 自纠错盲区 / judge 偏差研究）显示 agent 抓不出自己的错、LLM 评审有偏。
- **备选**：①第二个 LLM 评审 ②复用已移植的 1291 行 verifyReport 做循环内 audit_report 工具。
- **决策**：②数字溯源/算式复核全为代码；硬伤清单回填 agent 修完再 finish。
- **理由**：零偏差、可复现、本项目独有优势。状态：**生效中**。

### AD-004 · 表格解析零依赖（ZIP + JDK SAX），不引 POI
- **备选**：①Apache POI ②自写 SAX。POI XSSF 依赖 Android 上不存在的 javax.xml.stream（StAX），需捆 8MB+。
- **决策**：②xlsx/ods/fods/docx 全走 ZIP+SAX（XlsxParser / OdfDocxParser）。
- **代价**：公式只取缓存值；Numbers 专有格式不支持。状态：**生效中**。

### AD-005 · 编辑部记者并行，日志按条线声明序合并
- **备选**：①串行 ②并行按完成序合并。②违反确定性纪律（同数据两次运行顺序不同）。
- **决策**：coroutines 并行执行 + 声明序合并；单条线失败只丢该 beat（缺口进 `<editorial_gaps>`），全部失败才回落 classic（T-050 / AD-032 修订）。状态：**生效中**。

### AD-006 · 插件 = JSON manifest，不做动态代码加载
- **备选**：①dex/js 动态加载。Android 安全与兼容成本高。
- **决策**：插件=提示词包+工具白名单+预算（PluginManifest）；用户可导入导出 JSON；内置 id 不可覆盖。状态：**生效中**。

### AD-007 · MCP 桥默认只绑 127.0.0.1 + Bearer token
- **备选**：①默认 0.0.0.0 局域网开放 ②默认仅 localhost。①有同网段未授权访问风险。
- **决策**：默认 `127.0.0.1:7787` + 随机 Bearer token；工具面全为查询/统计。
- **后续扩展（2026-10-26 ~ 10-28）**：①绑定地址可配（`STRAGENT_HTTP_BIND`），容器必须显式设 `0.0.0.0` 才能被宿主机访问，Bearer 仍强制；②可选令牌桶限流（`RateLimiter`，默认容量 10、1/s，未启用时不限流）；③stdio 传输**不做** Bearer —— 进程边界即信任边界（AD-021）。状态：**生效中**（边界见 D2 §6、D15 威胁模型）。

### AD-008 · 经典流水线恒为默认与回落，永不删
- **理由**：agent 失败/取消/被删时用户无感降级；130+ 经典测试是回归基线。状态：**生效中**。

### AD-009 · 数据集本体落盘 CSV 文本，读取重新解析
- **备选**：①序列化整个 Dataset 对象。②CSV 文本 + 确定性重建。
- **决策**：②解析确定 → 重解析与首存一致，无二次序列化损失；统一导入链路口径。状态：**生效中**。

### AD-010 · 断点续传签名七段式（与 TS chapterDraftSignature 逐字对齐）
- datasetId§typeId§styleId§industryId§targetChars§web|local§title@chars。状态：**生效中**。

### AD-011 · 2026-10-25 ｜ Agent 拆分为独立 Gradle 模块 str-agent
- **背景**：用户要求 agent 部分独立成文件夹便于单独针对性开发（桌面 "str agent" 空 Folder 为命名提示），原项目保留接口。
- **备选**：①仅目录分拆不分模块 ②独立 Gradle 模块 + 包名 com.stragent.agent。
- **决策**：②依赖方向 host→data→str-agent→core 单向；共享 DTO（AgentFindingCard/AgentChartCard）下沉 core/ai；胶水层 AgentIntegratedOrchestrator 在 str-agent；core 的 InsightOrchestrator/Followup 剥离 agent 分发。
- **代价**：拆分初期曾出现编译中间态（旧前缀死引用，D5 TS-010），当时标注为「进行中」。
- 状态：**已完成**（T-001 已关闭；全量构建与测试绿，后续模块边界沿用至今）。

### AD-012 · UI 走 iOS 极简设计令牌（tokens.css 1:1）
- 用户明确要求；五档字阶/发丝线/无边框卡；色值唯一来源 StrAgentTheme.kt。
- 状态：**已被 AD-020 取代**（2026-10-25 起 `app/` 与 UI 整体删除；约定 C-10 同步作废，若将来重出 UI 则自动恢复）。

### AD-013~015 · 明确不做
- NL-to-SQL（AD-013）：**仍生效**。数据库工具只执行调用方给出的单条只读 SQL，不替用户生成 SQL（见 AD-024）。
- 预测/模拟（AD-014）：**已被 AD-022 取代**。现在提供 forecast / what-if / regression / hypothesis，但限定为确定性统计方法。
- 动态代码插件（AD-015）：**仍生效**。插件 = JSON manifest，不做 dex/js 动态加载；T-026/T-031 的沙箱是**受控计算**，不是插件加载机制。

### AD-016 · 2026-10-25 ｜ 阶段 0 评测基座（bench 模块，可离线量化）
- **背景**：D10 路线要求可量化对标行业 SOTA，但原项目只有「测试」无「评分卡」，无法证明确定性壁垒的真实水位。
- **备选**：①仅靠现有门禁测试 ②引入 LLM judge 打分 ③新建纯 JVM 评测模块（复用 core/str-agent 既有能力 + fixtures/baseline 金标，无 LLM 依赖）。
- **决策**：③`bench/` 模块（4 套件：numeric-accuracy / brief-accuracy / faithfulness / tool-surface），输出可重跑的 `benchmark-*.md` 评分卡。
- **理由**：零 LLM 偏差、可离线、可纳入 CI；faithfulness 直接复用 `verifyReport` 代码校验器（与 AD-003 同源壁垒）。
- **代价**：需把门禁比对逻辑抽为单一事实源 `core/.../stats/AnalysisContract.kt`（防测试/bench 漂移，D5 TS-011）。
- **状态**：**生效中，套件已扩展**。2026-10-26 起新增 `engine-parity` / `large-data` / `perf-baseline`，2026-10-27 新增 `writing-quality`，后续再增 `concurrency-baseline`（T-075）/ `retrieval-latency`（T-131）/ `text-pipeline`（T-096）/ `hedge-latency`（T-137），共 **12 个自建套件**；2026-10-29 起再加 1 个**可选外部套件** `external-sql-bench`（数据缺省时显式 SKIP，见 AD-039）。现值以 `./gradlew --offline :bench:benchmark` 的 `benchmark-*.md` 为准（D8 §4），不写死分数。

### AD-017 · 2026-10-25 ｜ 对齐 DeepSeek Harness 插件模型（纯插件即插即用）
- **背景**：用户明确「本项目为纯插件类 agent，本身不具备独立运行条件，需参考 the reference harness 文档做到各种环境下即插即用」。原插件契约是自创形态，未对齐业界标准，难被通用 harness 直接装载。
- **备选**：①维持自创契约 ②改写成 the reference harness 的 Cordis 插件（TS 子项目，深耦合 the reference harness Node 运行时）③Kotlin 侧对齐 the reference harness 清单语义（pluginType/inject/contributes）+ 保留既有 MCP 桥作为通用即插即用通道（不引 TS 子项目）。
- **决策**：③。新增 `DshContract.kt`（插件类型枚举 + Seam 能力缝三角色）；`StrAgentPluginManifest` 对齐 the reference harness 并导出 `toDshManifestJson()`；`StrAgentHost.load` 按 `inject` 必需缝做能力安全校验。物理通道复用已有 `data` 模块 MCP 桥（localhost:7787 Bearer）。
- **理由**：零新增依赖、不绑死 the reference harness 运行时；任何 MCP 客户端（the reference harness / Claude Desktop / Cursor / 自研 UI）经 7787 即可即插即用；若未来要更深一层 Cordis 插件，TS 侧可直接消费 `toDshManifestJson()` 导出物。
- **代价**：需同步修正既有测试断言（`mcp-service`→`mcp-bridge` 等 the reference harness 规范 id）。状态：**生效中**（见 D13）。

### AD-018 · 2026-10-25 ｜ 设备可移植性（换设备可继续开发）
- **背景**：用户将更换开发设备；原仓库无 gradle wrapper、且 `gradle.properties` 写死本机 JDK 绝对路径、且当时无 git 远程（全部提交仅本地）。
- **决策**：①生成 Gradle Wrapper（锁 8.10.2）入库；②从提交版 `gradle.properties` 移除硬编码 `org.gradle.java.home`（改由 `JAVA_HOME` 决定，注释说明）；③文档化「换设备前必做清单」（整体拷贝含 `.git` 或先 push）于 D8 顶部与 D6 §1。
- **理由**：wrapper 使新设备无需预装 Gradle；去硬编码避免新设备构建直接失败；清单防止提交丢失。
- **后续（2026-10-25）**：已建立 `origin = ssh://git@<内网主机>:<port>/<user>/str-agent.git` 并完成推送，清单第 ① 项已闭环；本地是否领先远端以 `git rev-list --count origin/master..master` 现取。
- **代价**：无。状态：**生效中**。

### AD-019 · 2026-10-25 ｜ 双轨数据层：报告恒 tier-1，tier-2 独立成模块
- **背景**：10K 硬截断是「规模·大数据」维度最低分（D10 差距矩阵 1.5/5）的根因；D10 §阶段1 要求引 DuckDB 做 tier-1 可溯源分析层。但 tier-1（Kotlin 内存）与 tier-2（DuckDB 列式）是两套实现，最大风险是**同一个问题给出两个数**；且 duckdb_jdbc 自带桌面原生库，塞进通用模块会拖慢所有依赖方。
- **决策**：①引擎抽象放 `core/engine`（纯 Kotlin 零依赖），DuckDB 实现独立成 `engine-duckdb` 模块（**只有 `bench`/`host` 引用，`core`/`data`/`str-agent` 不引用**）；②**报告路径恒走 tier-1**，tier-2 只服务探索与中间聚合；③两档聚合收尾共用 `core/dataset/finalizeAggregate`（单一事实源），数值解析规则逐条对齐 `Csv.parseNumber`；④先建口径一致的门禁（bench `engine-parity` 逐样本对拍 + `large-data` 规模门禁），再谈更大规模；⑤分组数超上限宁可抛错也不静默截断。
- **理由**：口径漂移是「数字可溯源」壁垒最隐蔽的击穿方式（界面上完全看不出来）；把 DuckDB 塞进 core/data 会污染模块边界并拖慢所有依赖方。分档 + 同源收尾 + 对拍门禁，是让「规模」与「可信」不互斥的唯一办法。
- **代价**：tier-2 需自建一套 SQL 口径映射，规则变更要两处同步（由 `engine-parity` 兜底）。**超高基数维度**已由 T-018 解（topN 与「其他 N 项」下沉 SQL）。状态：**生效中**（第一落地见 D14，路由已接进 host 工具面）。

### AD-020 · 2026-10-25 ｜ 产品形态 = 纯 agent 插件（删除 APK / 桌面应用相关内容）
- **背景**：用户明确要求「参考 dev-agent 做纯 agent 插件，去除所有与打包为 APK 或桌面端应用的内容」。此前仓库形态是「Kotlin + Compose 安卓 APK + 独立 App 逻辑」，与插件定位重复且互相拖累：UI/Service/Keystore 三个 Android 概念占掉 6078 行，还把「真机验证」「截图回归」「APK 出包」写进了每一道验收门。
- **备选**：①保留 App 作为参考宿主，只在发布时去掉 ②App 源码移出构建、归档备查 ③整体删除 App，交付 JVM 插件库 + 无头宿主。
- **决策**：**③**。①`app/` 模块整体删除（Compose UI、Android Service 壳、Keystore 加密一并移除），连带根构建脚本移除 AGP / Compose 插件、`gradle.properties` 移除 `android.useAndroidX`、`.gitignore` 移除签名与 `local.properties` 条目；②新增 `host/` 纯 JVM 模块作为**参考宿主 + 无头 MCP 桥进程**（`StrAgentHostBootstrap` 装配 core 端口 → 装载 `StrAgentPlugin` → 起 MCP 桥），对外只暴露 MCP 与声明式 `plugin.invoke()`；③MCP 工具面补上插件能力（`stragent_generate_report` / `stragent_ask_followup`），避免「去掉 UI 后核心能力对外断裂」；④API Key 改由本机密钥文件（仅属主可读写）+ `STRAGENT_API_KEY` 环境变量承担；⑤截图资产归档到 `memory/archive/android-ui-screenshots/`，UI 截图回归（C-06）与真机验证（T-009）随之作废。
- **理由**：插件的价值在**能力面与可装载性**，不在皮；把「宿主」与「插件」混在一个仓库的同一个产物里，会让宿主强加依赖（Android）传导到插件使用者。拆开后：`core/str-agent` 对任何 JVM 宿主零负担，`host` 只是可替换的参考实现。
- **代价**：①仓库不再自带交互界面 —— 终端用户交互由宿主或 MCP 客户端承担；②无系统级密钥库（用文件权限 / 环境变量近似）；③桌面/JVM 侧无「开箱即用的应用」，分发形态改为 jar + MCP 服务。状态：**生效中**（落地记录见 D4 P-020；dev-agent 契约对齐见 [AD-021](#ad-021--2026-10-25--按-dev-agent-契约对齐能力打包一次--mcp-服务器)）。

### AD-021 · 2026-10-25 ｜ 按 dev-agent 契约对齐（能力打包一次 = MCP 服务器）
- **背景**：用户要求「参考 dev-agent 做纯 agent 插件」并选定**按 dev-agent 契约对齐**。参照物是本机的同族项目 `dev-agent`（`<本机用户目录>\Desktop\agent\dev-agent`），其插件形态有三件套：①`.zcode-plugin/plugin.json`（ZCode 插件清单：name/version/description/author/skills/commands/mcpServers）；②`agent.json`（agent 身份与参数）；③`skills/<name>/SKILL.md` + `commands/<name>.md`（带 frontmatter 的能力说明与命令入口）；外加 `interop/the reference harness/`（Cordis 声明式接入 + 官方 MCP 桥接插件）。其核心主张是：**能力只打包一次（MCP 服务器），宿主各自用自家插件机制接线**。
- **决策**：①str-agent 补齐同款三件套：`.zcode-plugin/plugin.json` + `agent.json` + `skills/str-agent-analysis/SKILL.md` + `commands/str-agent-report.md`；②**新增 MCP stdio 传输**（`data/McpStdio.kt`）——原先只有 HTTP（127.0.0.1:7787 + Bearer），要求用户先手动起服务再抄 token，谈不上「即插即用」；stdio 由宿主一条命令拉起、进程随宿主生死，与 dev-agent 同款；③两种传输**共用 `McpBridge.dispatch` 一份 JSON-RPC 分发实现**，保证能力面与语义逐字一致（测试断言两条接线暴露同样工具集）；④`interop/the reference harness/` 给出 cordis.yml.example + README（the reference harness 经官方 `@deepseek-ai/dsh-mcp-client` 以 stdio 接入）。
- **理由**：插件的价值在「装得上、用得顺」——契约不统一，等于每个宿主都要单独适配一遍；把接线能力下沉到传输层（stdio）与清单层（plugin.json），宿主只需声明一次即可复用。
- **代价**：①stdio 传输不做 Bearer 校验（进程边界即信任边界，需在文档里写明）；②`plugin.json` 指向 `host/build/install/...` 的 classpath，发布前需先跑 `:host:installDist`（打包步骤要写进发布流程）；③agent.json 的 args 是声明值，与代码常量一一对应，改动需双同步。状态：**生效中**（落地记录见 D4 P-021；the reference harness 原生 TS 插件变体仍属可选，见 D7 T-014）。

### AD-022 · 2026-10-28 ｜ 以确定性统计替代「不做预测/模拟」
- **背景**：AD-014 曾以「无需求支撑」为由明确不做预测/模拟；但 D11 v3 批次实际交付了 forecast / what-if / regression / hypothesis 四组能力，旧决策与代码直接矛盾，必须重裁。
- **备选**：①坚持 AD-014，删除这四组工具 ②引入机器学习/自动建模框架（更多依赖、不可确定复现） ③限定为**确定性统计方法**：指数平滑预测、分组情景对比、一元线性回归、独立样本 t 检验与卡方检验，假定与局限显式写进回包。
- **决策**：**③**。不引入 ML/自动调参；所有结果可复算、可进入溯源清单；方法选择与假设（如 Holt-Winters 的季节长度、t 检验的独立性假设）必须在结果里可见。
- **理由**：用户真实需要的是「在数据上做有依据的外推与对比」，不是「训练模型」；统计方法足以覆盖，且与「数字可溯源」的壁垒同向。
- **代价**：①方法覆盖窄（只有 SES/Holt/Holt-Winters、一元线性回归、t 检验、卡方）；②外推质量依赖数据质量，工具会给出但**不承诺**预测准确率；③AD-014 作废，D1 不适用清单同步改写。状态：**生效中**。

### AD-023 · 2026-10-28 ｜ Web UI 只做事件查看器，不做报告渲染
- **背景**：D11 v3 曾把 `/ui` 描述为「报告渲染 UI」，但实现只提供 `/ui` 页面与 `/events` SSE，`sections` 恒空，报告正文与图表未接线；Alpine.js 还走 CDN，离线不可用。继续冒称会误导使用者与后续开发。
- **备选**：①补齐报告渲染（引入前端构建链与图表运行时） ②删除 Web UI ③保留为事件查看器并把边界写进代码注释、README 与运维文档。
- **决策**：**③**。定位为「看进度/事件的可视窗」，不承担报告展示；正式展示由宿主或 MCP 客户端负责。
- **理由**：本仓是插件，不应长出第二套前端交付物（AD-020）；事件查看器对调试有真实价值，成本低。
- **代价**：`/ui` 离线不可用、功能有限；用户若需要报告门户，需宿主自行实现。状态：**生效中**。

### AD-024 · 2026-10-28 ｜ 数据库工具：只读由 SQL 校验保证，不做 NL-to-SQL
- **背景**：D11 v3 的数据库工具曾把 `autoCommit=false` 注释成「只读模式」，而 DuckDB JDBC 的 `setReadOnly(true)` 直接抛 `SQLFeatureNotSupportedException`；同时存在多语句与标识符注入面。
- **备选**：①依赖 JDBC 连接级只读 ②在工具层做严格 SQL 校验 + 标识符白名单 ③只允许调用方提供 SQL 并交给只读数据库账号（工具不设防）。
- **决策**：**②+③**。工具层校验单语句、`SELECT`/`WITH` 开头、危险关键字词边界；表名/列名过正则并加引号；仍**建议**宿主使用只读账号作为第二道防线。不做 NL-to-SQL（重申 AD-013）：SQL 必须由调用方给出。
- **理由**：连接级只读在目标驱动上不可用；NL-to-SQL 会把「数字可溯源」变成「SQL 由模型编」，与产品壁垒冲突。
- **代价**：①危险词出现在字符串字面量中也会被拒（宁可保守）；②SQLite/H2/MySQL/PostgreSQL 驱动不随包，离线环境不可用；③连接本身仍可写，绕过工具即可写。状态：**生效中**（安全细节见 D15 威胁模型）。
- **补充（2026-10-28 / T-047）**：决策不变，防线加厚为三层——①危险关键字 + 文件/网络来源函数（`read_*`/`glob`/`httpfs` 等）与路径字面量在同一入口拒绝（非 SQL 解析器，注释/字符串内的命中同样拒绝，保守优先）；②外层 `LIMIT 50001` 探针 + 5 万行读上限 + 5s 看门狗 `Statement.cancel()`（DuckDB 忽略 `setQueryTimeout`/`setMaxRows`，不能只靠 JDBC 标准参数）；③工具描述、启动横幅明示「硬保证请用只读数据库账号」，连接 id 改 UUID 防猜测。验收证据 T-047 / D4 P-077。

### AD-025 · 2026-10-28 ｜ MCP 工具面的唯一事实源是运行时注册表
- **背景**：`--list-tools` 曾读取静态资源 `mcp-tools.json`（39 条，含从未注册的 `web_search`/`web_fetch` 与过期参数），与运行时 `tools/list` 漂移；bench 的 ToolSurface 套件还把只做命名检查的工具算进分母，产出假红。
- **备选**：①继续维护静态快照并加同步检查 ②删除快照，`--list-tools` 走与客户端相同的 `tools/list` 分发 ③只在文档里手写工具清单。
- **决策**：**②**。`--list-tools`、HTTP `tools/list`、stdio `tools/list` 三者共用 `dispatch`；`docs/mcp-tool-surface.md` 仅是运行时快照，冲突以运行时为准。bench 分母只算真正做了元数据校验的工具。
- **理由**：快照必然漂移；「能列出来」必须等于「真能调用」，否则工具目录会成为第二个事实源。
- **代价**：文档需要重跑生成；离线环境下仍可运行（不依赖网络）。状态：**生效中**（T-034 / D4 P-057）。

### AD-026 · 2026-10-28 ｜ 文档与记忆作为强制维护制度（八类 + 四类）
- **背景**：此前 D1/D2/D8 停留在 2026-10-25 的旧形态，D3 存在失效决策与自相矛盾，D6 写「无远程」而实际已有 origin，MEMORY 仍称「Python 子集未做」。文档腐化已经开始误导开发。
- **备选**：①只保留 README + 代码注释 ②每次大改后临时补文档 ③建立八类权威文档（D1–D8）+ 四类记忆（M1 技术上下文 / M2 排查 / M3 约定 / M4 变更历史）并规定同步点。
- **决策**：**③**。单一权威源、归档非删除、日志只增不改、数值现取、双向验证；会话开始读 D8/M1，结束刷新；结构变更整体重写 D2，决策变更追加 D3 并改状态；新增 `scripts/check-docs.py` 做机器可查的一致性门禁。
- **理由**：项目已进入「多轮接手」阶段，靠人脑记不住；文档腐化的代价会以「按旧文档开发」的形式重复支付。
- **代价**：每轮有固定文档开销；D8/M1 必须保持精简，否则会变成第二份 D4。状态：**生效中**（本轮落地记录见 D4 P-064）。

### AD-027 · 2026-10-28 ｜ MCP 取消采用协作式令牌，取消不回落经典
- **背景**：长报告要几十秒到几分钟，客户端取消/超时后服务端仍把整份报告跑完并计费；同时 `cancelSignal` 参数长期「收了信号不执行」——`core` 经典路径从未检查它，而 agent 路径抛出 `AgentCancelled` 后又被 `runCatching` 当成普通失败、回落 classic 再跑一遍。MCP 规范本身提供 `notifications/cancelled`，此前未实现。
- **备选**：①不实现，靠客户端断开连接 ②`Thread.interrupt` / 掐线程 ③协作式令牌：通知置标志，长任务在章/步边界自查，退出时回 JSON-RPC `-32800`。
- **决策**：**③**，并补三条纪律：①取消**不回落**经典（取消是用户意图，不是失败；报告与追问两条路径同口径）；②取消异常（`GenerationCancelled` / `AgentCancelled`）在 MCP 层统一映射 `-32800`，不得与普通失败混在一起，也不得被重试/降级用的通用 catch 吞掉；③**通知通道必须独立于请求执行线程**——stdio 的取消通知由读线程就地处理、请求交给单工作线程顺序执行（旧单线程实现里取消永远排在原请求后面，不可用）。host 的 `stragent_generate_report` 与 `stragent_ask_followup` 都接入 `McpRequestCancellation.signal()`；`chatStep` 的截断续写轮同样在每轮前自查（续写是追加计费调用）。
- **理由**：引擎是同步调用，正在进行的那次 LLM HTTP 调用无法安全中断；强杀线程会破坏连接池/会话状态（`Thread.stop` 早已废弃）。协作式与 MCP 规范定位一致，且能在「章间」「续写轮」这类真实开销边界立刻止损。stdio 拆出读线程后，宿主中止长任务不再受「单线程顺序处理」限制；单工作线程仍保证请求顺序与 stdout 唯一写者。
- **代价**：①正在进行的模型调用会跑完（可能仍产生一次计费）；②stdio 的取消只对已读入并开始执行的请求生效（取消早于请求出队时不命中），且需要一个常驻读线程；③客户端必须带同一 `Mcp-Session-Id` 与原始 requestId，否则取消不命中；④通知回执改为 `204 + 空 body`，依赖 body 的私有客户端需改读状态码。状态：**生效中**（测试与边界见 D4 P-066~P-068、D2 §3.8/§7）。

### AD-028 · 2026-10-28 ｜ 确定性门禁与引擎解耦：所有报告出口必须过门禁
- **背景**：D17 审查发现 `verifyReport` 全仓只在编辑部路径（`EditorialDept.kt:250`）与 `audit_report`（`BuiltInTools.kt:64`）被调用；默认引擎是 `classic`（`AgentEngine.kt:14`），经典入口 `AgentIntegratedOrchestrator.kt:109` 不过任何确定性门禁。产品核心承诺「每个数字可回溯」在默认配置下不成立。
- **备选**：①只在编辑部路径保留（现状） ②把门禁复制进三条路径 ③做引擎无关的后置管线，统一包住所有 `InsightResult` 出口。
- **决策**：**③**。顺序为 `verify → revise(≤2) → WritingAudit → ReviewerAgent`；硬问题未清零时报告标记 `gateFailed` 并返回结构化问题清单，不静默放行；编辑部内部退稿循环保留（避免双重计入）。
- **理由**：可信是产品支点，不能取决于用户选了哪个引擎；后置管线也让未来新增引擎自动继承门禁。
- **代价**：经典路径首次引入误报风险，需要灰度期（先记录后阻断）与阈值校准；报告生成 p95 增加（目标 <50ms）。状态：**已落地（T-044，2026-10-28）**——`core/report/ReportGate.kt` 统一管线覆盖 classic/agent/editorial/追问；编辑部外层 `maxRevisions=0` 只评估；实测 30k 字稳态中位数 22.1ms；证据 D4 P-074、D7 T-044。

### AD-029 · 2026-10-28 ｜ 传输层默认安全：鉴权前不限流、事件流必须隔离
- **背景**：`/events` 完全不校验 token（`McpBridge.kt:263-299`），全局广播进度；每连接占用固定 4 线程池（`:113`），4 条 SSE 即可饿死 `/mcp`；限流器默认 `null`（`:63`）且检查在鉴权（`:142`）之前；token 为 16 hex、`kotlin.random.Random`、启动打印（`HostMain.kt:112`）。
- **备选**：①保持「仅回环可接受」的口头假设 ②给 `/events` 加鉴权与隔离、限流移到鉴权后并默认开启 ③只改文档警告。
- **决策**：**②**。远程绑定（`0.0.0.0`）默认开启鉴权后限流；`/events` 强制 Bearer、按会话过滤、独立执行器 + 连接上限；token 改 CSPRNG 且不打印全文。
- **理由**：compose 已支持绑 `0.0.0.0`（`docker-compose.yml:21`），「仅本机」前提在真实部署中不成立；OWASP LLM03/LLM06 与 MCP 远程部署基线一致要求最小权限与资源边界。
- **代价**：事件查看器需一次性 token 迁移；本地单用户多一步配置。状态：**主体落地（T-045 + T-046，2026-10-28）**——`/events` 强制 Bearer（header 或 `?token=`）、事件按会话过滤、连接额度 8（超出 429）、每连接有界队列丢帧计数；限流移到鉴权后，远程绑定默认 `10 req/s、burst 20`（回环默认关）；2 条 SSE 下 `/mcp initialize` p95=1ms。凭据侧：token 改 `SecureRandom` 128-bit（旧 16 hex 一次性轮换）、常量时间比较、启动横幅只留指纹；溯源落账脱敏（密码/SQL 字面量不落盘），存 `sqlHash/sqlMasked/sessionId`；prefs POSIX 600。剩余：限流按 session/IP 分桶随 T-048；TLS 未做（远程建议反代）；`?token=` 的 URL 可见性未消除。证据 D7 T-045/T-046、D4 P-075/P-076。

### AD-030 · 2026-10-28 ｜ 评测外部效度：同源 bench 不得单独作质量证据
- **背景**：bench 多数用例的期望与被测实现同源（faithfulness 样本取自 `VerifyGateTest`，writing-quality 合规样本按审计关键字构造，brief 金标是 TS 移植对拍且 TS 源不在仓）；无真实模型评测、无校准 judge、无变异/性质测试。
- **备选**：①继续扩 bench 数量 ②只做真实模型人工评分 ③「同源 bench 守回归 + 真实模型/校准 judge 守效度」双层。
- **决策**：**③**。任何对外「质量」结论必须带真实模型样本 + 双人独立标注 + judge 校准（Cohen's κ≥0.6）；同源 bench 只作回归门禁，不作质量证明。
- **理由**：避免「自己考自己」的假绿；与行业 LLM-as-judge 校准实践一致，同时保留 AD-003（数字由确定性校验器裁决，judge 只做语义审查）。
- **代价**：评测成本与周期上升；无 Key 时只能先跑流程校准。状态：**生效中**（T-052 已按 AD-036 的替身条件落地流程、盲评与 κ；真实模型与人类 κ 仍为外部阻塞）。

### AD-031 · 2026-10-28 ｜ 语义层升级：口径从文本备忘变为可执行指标
- **背景**：当前 `SemanticTerm` 是文本定义 + 正则抽取（`SemanticTerm.kt:31-49,95-114`），数字每次直接对 CSV 列现算；无表达式、维度、时间粒度、测试、血缘，口径不可校验、不可复用。行业顶尖（dbt MetricFlow/Cube/LookML）均以可执行语义层前置口径。
- **备选**：①维持术语表 ②直接引入外部语义层 ③项目内最小 `MetricDef`（expr/agg/dimensions/grain/tests/version/owner），编译到现有引擎。
- **决策**：**③**。只建报告所需的最小指标层，不接管 dbt 工程、不做建模 IDE；数字仍由确定性引擎计算并过 `verifyReport`。
- **理由**：语义层是「可信」从单次校验升级为跨报告一致的关键；引入外部产品会破坏本地优先与离线约束。
- **代价**：需要指标编辑/迁移与跨数据集一致性测试；短期看不到 UI 收益。状态：**生效中**（T-055 / D4 P-084；实现取舍见 AD-035）。

### AD-032 · 2026-10-28 ｜ 持久化执行采用「文件断点 + 完成态回放」，不引入外部工作流平台
- **背景**：`AgentLoop` 的 messages/steps/plan/findings/trace 全在内存，进程重启或崩溃即整段重跑；编辑部单条记者线失败会让整社回落经典（D17 G-08）。行业 durable execution（Temporal/Restate/DBOS）证明「每步落盘 + 幂等续跑」是长任务可靠性的必要条件，但本仓是插件，不能要求宿主额外部署编排服务。
- **备选**：①引入 Temporal/DBOS 等外部编排（状态在进程外）②把整条报告流水线改写成可重放的事件溯源 ③在 agent 循环与编辑部阶段两级做文件断点（`state.json`），完成态回放、成功交付后清理。
- **决策**：**③**。断点按 `<sha256(runKey)[:32]>/<sha256(stage)[:32]>.json` 布局；`runKey` 由数据集**内容** + 插件清单 + 报告类型 + 目标篇幅派生；阶段签名覆盖模型/提示词/工具/温度/步数/harness 契约/任务文本；续跑沿用已落盘的协议模式；写入为临时文件 + 原子 rename + POSIX 0600；`keepOnFinish=true` 的阶段完成后写完成态，重跑直接回放（不重复计费），整次任务成功过门禁或回落经典后统一清理；取消保留状态；单条记者线失败只丢该 beat，缺口以 `<editorial_gaps>` 与 `[coverage]` 诚实透传。
- **理由**：文件断点在单机、本地优先、无外部服务的约束下最贴合（进程重启后仍可续）；内容级幂等键 + 阶段签名把「接错任务」变成不可能；完成态回放对编辑部这种多阶段流水线是最大的计费收益；不把引擎绑定到某家工作流平台（AD-020 的插件定位）。
- **代价**：①断点是单进程独占假设，无文件锁，同机两个进程跑同一任务会互相覆盖；②没有按时间/容量的过期清理，孤儿断点留到下一次同键任务清理；③失败条线已花的 token 不进回执，token 账是「可交付运行」的累计而非完整账单；④POSIX 0600 在 Windows 不生效，依赖宿主 ACL；⑤原生/文本协议状态不可相互迁移，端点变卦时旧状态作废；⑥断点只保证「已完成的轮次不重跑」，不保证工具副作用幂等（工具本身必须无副作用，这是既有工具契约）。状态：**生效中**（T-050 / D4 P-080）。

### AD-033 · 2026-10-29 ｜ MCP 对外命名与契约字段统一在边界层，内部工具名不动
- **背景**：工具面有 28 条 `stragent_*` 与 16 条历史裸名双轨；`AgentTool.outputSchema` 已定义却不下发，既无 annotations 也无 structuredContent；`whatif`/`forecast`/`chart` 的 schema 声明数值参数，实现却按 JSON 字符串读（D17 G-11）。
- **备选**：①把 16 个 `AgentTool.name` 原地改成规范名 ②只在文档里声明规范名，代码继续双轨 ③在 MCP 边界做一次名字映射；契约字段（outputSchema/annotations/structuredContent）也只在边界组装。
- **决策**：**③**。`McpToolNames` 负责「旧裸名 ↔ 规范名」；`tools/list` 只公布规范名，`tools/call` 与重放按 `matches` 接受两种拼写，溯源统一写规范名。`AgentTool` 增 `readOnly`/`destructive`/`openWorld` 与 `annotations` 默认值，工具按真实行为覆写；12 条结构稳定的工具声明 `outputSchema` 并双发 `structuredContent`；schema 声明 integer/number 的工具必须用 `args.int`/`args.double`。
- **理由**：`AgentTool.name` 同时是进程内白名单键、断点签名的一段与提示词引用——原地改名会让旧断点失效、牵动一大片测试与提示词；对外名字是边界契约，本来就该在边界映射。结构化输出只给稳定结构，避免把临时字段固化成对外承诺。
- **代价**：①别名只保留一版，旧客户端必须在下一版前改用规范名；②35 条工具没有 outputSchema，返回结构仍以 text 为准；③annotations 是不可信提示（MCP 规范），不构成安全边界，真正的边界仍是工具面白名单与参数校验；④结构化双发使大结果响应体积近似翻倍；⑤`title` 暂时等于工具名，不是人类可读标题。状态：**生效中**（T-053 / D4 P-082 / D5 TS-032）。

### AD-034 · 2026-10-29 ｜ 大文件报告走「确定性抽样 + 行号回链」，导出用真格式，数据落 kv

- **背景**：报告/追问只吃内存数据集（>10,000 行进不来）；「Excel 导出」实际是 CSV 改名，扩展名与内容不符；数据集重启即失；Python 沙箱直接 `exec` 任意代码，开启即 RCE 却无告警、也无任何导入/网络约束（D17 G-12/G-13）。
- **备选**：①报告改走 tier-2（DuckDB 直接出数）②随机抽样进内存 ③分块出报告 + 合并 ④确定性系统抽样进内存，报告声明样本口径并给行号回链。导出：A. 继续 CSV 冒名 B. 引入 POI 等重依赖写真 XLSX C. 零依赖按 OOXML 手写 ZIP+XML。持久化：a. 不落盘 b. 落 SQLite/DuckDB 数据库 c. 复用现有 kv 文件存储（CSV 本体 + 类型 + 抽样口径）。
- **决策**：报告选 **④**（每 ⌈总行数/10,000⌉ 行取 1 行，起点第 1 个数据行；SHA-256 文件指纹；`sourceRow` 回链；brief 写样本口径与换算公式）；导出选 **C**（真 `.xlsx` 多工作表，零依赖，可被自家 `XlsxParser` 回读；HTML 去 CDN、内联 SVG）；持久化选 **c**（`AbilityDatasetStore` 复用 kv，单集 32MB 上限，启动 `restore()`）。Python 沙箱在运行时叠四道纵深防御（导入白名单 / 禁 socket+ssl / 受限 builtins / 封进程入口），stderr 64KB 上限，超时杀 `ProcessHandle.descendants()`，并在工具描述与宿主启动横幅明示「开启即允许执行任意代码（RCE）」。
- **理由**：①tier-2 出数要重做整条数字门禁与报告 brief（两套口径），而抽样只改数据入口、报告链路一行不动就拿到一致的 `verifyReport` 与回链；确定性抽样让「同一文件两次导入 = 同一份报告底稿」，随机抽样做不到；②PPTX/PDF 没有可信的零依赖写出路径，与其改名冒充，不如只提供能真写对的格式——「不支持就不出现在 enum 里」；③kv 已是既有存储（原子写、Base64url 键名），为持久化引入 DuckDB 文件会把 tier-2 的体量带进每条数据契约；④Python 层的白名单挡不住刻意逃逸，因此必须同时给出**明确告警**与**进程级兜底**（一次性目录、杀进程树、确定性重放），不能假装它是系统沙箱。
- **代价**：①报告数字是样本口径，极端值/长尾可能不在样本里——brief 与回执都写明，读者可用 `sourceRow` 回源核对；②抽样的「每 N 行取 1 行」对周期性数据（如按 7 轮换的维度）可能放大偏差，这是系统抽样的固有性质，不是实现缺陷；③XLSX 全量在内存构建（未流式），大报告受 JVM 堆约束；④HTML 只静态渲染柱/线/饼/散点，其余图表明示未渲染；⑤持久化落的是**分析用的那份**（大文件为样本），不是源文件，换 home 目录或超 32MB 即取不回；⑥Python 沙箱仍是同进程运行时拦截，刻意逃逸（ctypes/CPython 漏洞）可突破，硬边界仍是授权闸 + 只读账号式的部署隔离。状态：**生效中**（T-054 / D4 P-083 / D5 TS-033、TS-034）。

### AD-035 · 2026-10-29 ｜ 指标层编译复用受控求值器，口径冲突在写入时挡，指标值进摘要白名单
- **背景**：AD-031 已决定做项目内最小 `MetricDef`，但落地方式有若干会决定「可信性」的岔路：表达式要不要新写解析器/引 DuckDB；跨数据集一致靠什么；冲突在何时检测；指标数值如何被 `verifyReport` 接受而不把定义里的常量混进白名单。
- **备选**：①新写指标 DSL 与求值器（或直接把表达式下推 DuckDB）②复用 `ExpressionEvaluator`，字段先解析为规范名再投影求值 ③只把指标结果当普通文本注入提示词，不改 brief。冲突检测：A. 出报告时发现就跳过 B. 写入时拒绝 + 目录合并时兜底。白名单：a. 把表达式与测试边界一并写进 brief b. 只写「名称：值 单位」。
- **决策**：**② + B + b**。`MetricEngine.resolve` 把标识符解析为「规范字段 → 真实列」，在只含所需列的投影视图上交给现有 `ExpressionEvaluator`；裸表达式按 `agg` 包装，完整聚合表达式原样使用。`MetricStore.upsert` 在写入时校验静态合法性与口径冲突（对内置与其它用户定义），`resolveCatalog` 合并时再兜底一次（内置优先、冲突定义不生效并留痕）。brief 只写「名称：值 单位」，指标段置于样本明细之前，使指标值进入 `allowed_numbers`；求值失败或自检未通过的指标不进摘要，只在末尾汇总原因。
- **理由**：①新求值器会带来第二套数值口径与第二套重放语义（与 AD-003「数字由确定性校验器裁决」冲突），而复用受控求值器天然确定性、可重放、白名单聚合已收敛；规范名投影让「换一份数据的列名/列序」不影响结果，这是跨数据集一致的唯一现实路径。②冲突等到出报告才发现，等于让同一指标的两个数都进过报告——写入时报错虽然打断流程，但错误发生在还能改的时候；合并兜底保护旧数据与手改 kv。③把表达式与测试边界写进 brief 会把 `* 100`、`-100~100` 这类与数据无关的常量放行成可引用数字，等于自己给自己发授权；只给名称/值/单位，报告就只能引用算出来的事实。
- **代价**：①字段解析是启发式的（声明别名 + 归一精确/包含），列名与业务概念差得远时只能显式声明 `fields`；②时间粒度复用「第一个可解析年月的文本列」，多日期列时可能选错；③用户指标上限 50 条、进摘要上限 12 条，超出只截断不报错；④冲突拦截会让「同名但单位不同」的重复定义被拒，用户需要改用同一 id 修改；⑤指标值进入白名单后，模型引用它时若改口径（如把「毛利率」写成除法算式）仍会被 `verifyReport` 的算式检查拦住，但「指标名张冠李戴」（把销售额写成销量）只能靠提示词约束，校验器不理解语义；⑥不接管 dbt 工程、不做建模 IDE、不做血缘与调度。状态：**生效中**（T-055 / D4 P-084 / D5 TS-035）。

### AD-036 · 2026-10-29 ｜ 无 Key 时的真实模型评测：替身 factorial + 匿名盲评 + 确定性 judge，证据分级
- **背景**：AD-030 已要求「真实模型样本 + 双人独立标注 + judge 校准（κ≥0.6）」才能作质量证明。T-052 依赖第三方模型 Key 与真人评审，环境两样都没有。等 Key 意味着盲评纪律、偏差测试与统计管线永远不跑；把替身数据直接叫「真实模型评测」则是假绿。
- **备选**：①等 Key，T-052 保持待办 ②只内部演练流程，不产出可审计数字 ③替身 factorial（3 质量档 × 2 轮）+ 匿名盲评 + 确定性 rubric，冻结评分卡并把不可外推项写死。
- **决策**：**③**。语料、回放、标签与评分卡全部入库；「3 档 ≠ 3 个厂商模型、2 轮 ≠ 温度、评审 ≠ 人类评审、rubric ≠ LLM-as-judge」四条边界写在评分卡首页与 D18 第 1 节。judge 用 30 个匿名锚点校准，κ≥0.6 才可用；与评审的 6 处分歧不调参抹平，逐条记录为「rubric 不判语义」的证据。
- **理由**：①评测可信度来自负控（位置交换、注水、3 seed 排序），不是模型数量；替身条件下这些负控同样能证伪「评分器偏爱长度/位置/档位」。②匿名编号是盲评底线：编号带档位等于伪盲评，第一轮因此整轮作废。③把边界写死可防止下游把 κ=0.706 当成人类一致性；真实 Key 到位后只需换语料与评审，统计管线不动。
- **代价**：①不能证明真实厂商模型的质量、成本、延迟、拒答率；②不能证明人类评审一致性——评审是同族模型的独立上下文，可能共享偏好；③rubric 不判语义（分母、比率求和、指标名错配），30 锚点里 6 处「评审 4 分 vs judge 判高」即为此；④报告是 40–660 字短稿，结构化篇幅比 0.01–0.17，不能外推真实篇幅下的表现；⑤token 记账与延迟是占位/本机回放值，不是账单与网络延迟。状态：**生效中**（T-052 / D4 P-085 / D18）；真实模型与人类 κ 仍为外部阻塞。

### AD-037 · 2026-10-29 ｜ 协议升级采用「声明 2026-07-28 + 无状态核心 + 12 个月弃用窗口」，不等待官方一致性套件
- **背景**：D17 G-15 指出协议停在 2025-03-26：客户端必须先 `initialize`、再带 `Mcp-Session-Id`，输出契约只覆盖少数工具；Tasks、OAuth 2.1 资源服务器与 elicitation 均缺失。官方 2026-07-28 一致性套件在本环境不可用（无套件可拉取/运行），若等套件则整个协议升级无法落地。
- **备选**：①继续 2025-03-26，只补 `outputSchema` ②升协议但保留 `initialize` 为必需前置 ③声明 2026-07-28：无状态为默认语义，`initialize` 退化为兼容壳，旧版协商保留 12 个月并显式弃用。输出契约：A. 只给结构稳定的工具声明 `outputSchema`，其余 text-only B. 全部工具下发宽松对象 schema，调用时一律双发 `structuredContent`。
- **决策**：**③ + B**。`McpProtocol.LATEST = 2026-07-28`，支持 `2026-07-28 / 2025-06-18 / 2025-03-26` 至 `2027-07-28`；不带握手/会话头也能 `tools/list`、`tools/call`、`tasks/*`。旧版响应带 `Warning: 299` 与 `initialize._meta.deprecated`（写明移除时间与替代方式），但不掐连接。HTTP 接受/回显 `MCP-Protocol-Version`，未知版本回 400 并列出支持集；错误码按 JSON-RPC 语义归位（未知方法 -32601、未知工具/参数 -32602）。48/48 工具下发 `outputSchema`（默认宽松对象，`additionalProperties=true`），`tools/call` 一律双发 `structuredContent`；结构稳定的 14 条使用严格逐字段 schema。
- **理由**：①无状态核心是 MCP 2026 的方向，也是「一份工具面同时服务多客户端」的前提——会话头只该承载「当前数据集指针」，不该是协议门槛；②旧版兼容必须有**可执行的终点**（`COMPAT_UNTIL`），否则「保留兼容」会变成永久双轨；③宽松 schema 先让所有工具可被结构化消费，严格 schema 随结构稳定逐条升级——反过来（先严格后放宽）会把临时字段固化成契约；④错误码归位让客户端能区分「改参数」与「服务端故障」，是重试策略的前提。
- **代价**：①未跑官方一致性套件，验收口径是「声明版本 + 自建 MUST 项测试」，不是认证；②无状态默认下 `initialize` 只是兼容壳，部分严格客户端仍会先握手，行为需同时维护两条路径；③48 条宽松 schema 对大结果近乎翻倍响应体积，且 `additionalProperties=true` 不能帮客户端做字段级校验；④严格 schema 仅 14 条，其余字段变更不算契约变更；⑤旧版兼容窗口到 2027-07-28，到期前需再评估是否直接失败。状态：**生效中**（T-056 第 1 批 / D4 P-086 / D5 TS-036）。

### AD-038 · 2026-10-29 ｜ OTel 追踪自写最小内核：追踪是增强不是依赖，未配置零成本
- **背景**：D17 G-16 要求 `InsightTrace` 输出标准 OTel span（`gen_ai.*`、token/cost、MCP `_meta` trace），一次报告能在 Jaeger/Tempo 看到完整树。现有 trace 是自定义 JSON，宿主无法回答「慢在哪一段、花了多少、是否同一条链」。引入官方 OTel SDK 会打破「core 零传输依赖」并引入版本/体积负担。
- **备选**：①引入 OpenTelemetry Java SDK + OTLP exporter ②自写最小 OTLP/HTTP JSON 编码与异步导出队列 ③只保留自定义 JSON trace，不接标准后端。
- **决策**：**②**。`core/observability` 自带 W3C `traceparent` 解析/生成、`OtelSpan`（父子/属性归一/状态/幂等 end）与 `OtelTraces`（有界异步队列，满则丢批计数、绝不阻塞业务）。导出走 OTLP/HTTP JSON 1.3（64 位字段用字符串、属性 tagged union、空属性不写），另提供文件 JSONL 与测试收集器。装配全部走环境变量（`OTEL_EXPORTER_OTLP_(TRACES_)ENDPOINT` / `STRAGENT_OTEL_FILE` / `OTEL_EXPORTER_OTLP_HEADERS` / `OTEL_SERVICE_NAME` / `STRAGENT_COST_PER_1K_TOKENS`），**一个都没配 = null，零成本零日志噪声**。`McpBridge` 解析 `_meta.traceparent`，为每次 `tools/call` 建 SERVER span 并把上下文沿 `McpTraceContext` 传给工具；报告根 span `report.generate` 下挂各阶段 `report.stage:<stage>`。成本只在配置单价且 token>0 时写，标注「configured price per 1K tokens」。
- **理由**：①追踪的第一价值是**排障**，不是指标平台——最小内核足以让 Jaeger/Tempo 看见完整树，不必为一条链路引入整套 SDK；②「未配置零成本」保证生产/测试不受追踪影响，异步有界队列保证收集器挂掉也不拖慢报告；③上下文在未配置导出器时照传，trace id 仍能跨客户端/服务端一致（先串链，后接收集器）；④不编造成本：没有 input/output token 拆分就不写，没有单价就不算，避免「看起来精确的假账」。
- **代价**：①只覆盖 traces，不含 metrics/logs，也不做采样（默认全采）与批量重试；②OTLP JSON 编码与 `gen_ai.*` 只覆盖本项目产物，未与所有后端/语义约定版本联调；③Jaeger 端到端是 Docker 手工验证（env-gated 测试，CI 默认跳过），Tempo 未实测；④span 属性只做字符串/数字/布尔归一，不支持嵌套对象与 span events/links；⑤成本是单价估算，不是供应商账单。状态：**生效中**（T-056 第 5 批 / D4 P-086）。

### AD-039 · 2026-10-29 ｜ 外部基准选可离线复算的 Spider 子集；门禁一律「相对基线 + 显式 SKIP」；供应链用校验元数据而非锁文件
- **背景**：D17 G-17/G-20 指出三件事同时缺失：评测只有自建套件（没有外部参照系）、CI 只在 PR 跑 test（bench/覆盖率/digest/checksum 都不在流水线里）、供应链不可验证（依赖仅靠仓库哈希、Docker 用浮动 tag）。DABstep 与 Spider 2.0-DB 都在判据里候选；覆盖率没有历史基线；Gradle 的依赖锁定有多种做法。
- **备选**：外部基准 A. DABstep B. Spider 2.0-Lite 的 SQLite 子集（50 题 / 20 库，官方 gold 与快照可离线复算）。覆盖率门 a. 定一个绝对阈值（如 80%）b. 以本轮实测为基线、只拦退化。供应链 甲. Gradle dependency locking 乙. `verification-metadata.xml` 全产物 SHA-256 + wrapper `distributionSha256Sum` + 镜像 manifest-list digest。CI Ⅰ. 仅 PR 跑全量 Ⅱ. push 主分支与 PR 同跑全量。
- **决策**：**B + b + 乙 + Ⅱ**。外部套件 `external-sql-bench` 只评「给定 SQL → 结果正确」，官方比较器语义逐条移植；通过率相对基线下降 **>5% 退出 1**（比「告警」严格）；总题数或 `knownFailures` 集合变化同样失败；基线只在「本轮零失败 + 显式 `-Pbench.updateBaseline`」时覆盖。数据约 950MB 不入库，由脚本按固定 zip SHA-256 拉取并逐库校验；**无数据显式 SKIP 退出 0**，数据在但校验和不符则 FAIL。覆盖率门统计 core/str-agent/data/engine-duckdb/host 五模块合并 LINE，与 `bench/baseline/coverage-baseline.json` 比，容差 0.1pp，bench 不计入，`--write` 是唯一改基线方式。供应链用 Gradle 原生 `verification-metadata.xml`（生成必须冷 `GRADLE_USER_HOME`，否则漏掉只在冷构建解析的产物）+ wrapper SHA-256 + 两阶段镜像 digest 固定（经两个镜像代理交叉核对）。CI 删除 build-gate 的 `if: pull_request`，push master/main 与 PR 都跑：测试 + JaCoCo + 覆盖率门 + bench（含外部 SKIP）+ lint + 文档检查。
- **理由**：①外部基准的价值是**可复算**：SQLite 快照与 gold CSV 都在本地，任何一次运行都能独立验证，不受网络/服务商漂移影响；只测 SQL 执行，不把 Agent/报告质量混进同一个分数。②绝对覆盖率阈值会奖励「写无意义测试」并随模块结构变化失真；相对基线只回答「这次改动是否让覆盖变差」，和性能回归门同一哲学。③Gradle 锁文件锁的是**版本**，不校验**字节**；校验元数据直接对每个产物做 SHA-256，且能覆盖插件 classpath，这才是「下载到的不是被换过的东西」的证据。④digest 固定比 tag 固定多一层：tag 可被重推指向新镜像，manifest digest 不会。⑤「没数据 = SKIP」而不是「通过」是本仓反复强调的诚实口径（同 D2 §7）；把 SKIP 写成 pass 等于用空跑冒充外部验证。
- **代价**：①数据集不进仓，CI 无数据时只证明 SKIP 语义，外部分数需要本机数据；②`local331` 官方三份 gold 互相矛盾，只能登记为已知失败（不计分、不伪造）；③49 题下 5% 约等于 1–2 题，阈值粒度粗；换题/换库必须重建基线。④覆盖率不含 bench（评测基座，测它等于测测试），且 JaCoCo 需 `-Pcoverage` 显式开启；基线随模块重构会漂移，需要显式 `--write`。⑤checksum 保证「依赖产物与记录一致」，不保证「构建逐字节可复现」——脚本插件解析顺序、时间戳等仍会引入差异；镜像 digest 固定 manifest list，不固定每层字节。⑥CI 已全量定义，但当时 内部 Git 服务 实例无 CI 执行器（T-023），流水线未真实执行、本轮未 push；**2026-10-29 T-023 收口后已实跑全绿**（自托管 runner，run 1599，D4 P-089），push 主分支触发路径已在真实流水线验证。状态：**生效中**（T-057 / D4 P-087 / D5 TS-037、TS-038）。

### AD-040 · 2026-10-29 ｜ 报告引擎走 `ReportEngine` SPI + 注册表，报告库走仓内 JSON 代码生成；新连接器复用既有引擎而非引入新 SDK
- **背景**：D17 G-19 指出引擎分发是 `kind` 字符串、报告类型在多个分发点靠字符串 switch，新增一种类型/引擎要改多处；报告库字面数据（类型/风格/行业/案例/匹配阈值）原先手工维护在 Kotlin 源里，上游 TS 生成器依赖 Node 22（本仓 JDK-only 环境不装）。D17 G-18 指出导入只有 CSV/Excel/PDF/JDBC，缺 Parquet/JSONL 与对象存储，schema/编码推断不可解释。若按「每个新格式引一个专属 SDK」推进，会一次性引入 POI、parquet-mr/hadoop 与 AWS/GCS SDK 三类重依赖，与「零 UI、纯 JVM、离线可跑」的基线冲突。
- **备选**：报告分发 A. 保留 `kind` 字符串，在各处 switch 里加分支 B. `ReportEngine` 接口 + 内置实现了的注册表（id 查表、缺失即启动期失败）C. 通用 DI/SPI 动态加载（ServiceLoader）。报告库 A. 继续手改 Kotlin 字面量 B. 规范源 JSON 入库 + 仓内 Python 生成器（`--check` 门禁、`--write` 唯一更新路径），生成物禁手改 C. 运行时读 JSON。连接器 甲. 引入各格式官方 SDK 乙. Parquet 复用已在依赖内的 DuckDB（`read_parquet`）；JSONL 自写两遍流式抽样；对象存储自写最小 SigV4 GET（`s3://` / `gs://` / `https://`）。
- **决策**：**B + B + 乙**。`str-agent/ReportEngine.kt` 定义 `kind`/`gateRevisionBudget`/`generate` 的最小接口与 `ReportEngineRegistry`，随包引擎（单 agent `report` / 编辑部 `editorial`）在组合根一次性注册，`AgentEngine` 只做选择与回落（classic 不是注册引擎，它永远是可用的回落路径）；报告类型经 `ReportTypeRegistry` + `ReportTypeProfiles` 提供，新增类型只改数据与注册表，不再改分发点。报告库规范源为 `scripts/reportlib/{report-libs,report-cases,industry-match}.json`，`scripts/gen-report-libs.py` 生成 `core/report/{ReportLibData,ReportCasesData,IndustryMatchData}.kt`；`--check` 逐字节比对并接进 `lint.py` 与 CI，`--write` 是唯一更新路径。导入侧：Parquet 由 DuckDB `read_parquet` + `DESCRIBE`（自描述 schema）读取，采样用 `row_number() OVER ()` 且固定 `threads=1`、`preserve_insertion_order=true`；JSONL 两遍扫描（全量键并集 + 数值全列判定），行号 = 第 N 个非空 JSON 行；编码探测按 BOM → 严格 UTF-8 1MB 探针 → GB18030 → ISO-8859-1 的顺序，判定理由随回包返回；对象存储只读 GET（S3 匿名/签名、GCS 仅匿名公共桶、直链 https），落临时目录后删，URI 查询串在回包隐去。
- **理由**：①注册表把「新增」从「改分发点」变成「加一条注册」，且 id 缺失在启动时暴露，而不是运行到某个用户请求才发现；ServiceLoader 会让「装了什么就有什么」不可审计，本仓要的是确定性工具面。②生成式报告库解决的是「同一份数据两处维护」：规范源入库、生成物入库、`--check` 进 CI，任何手改都会立刻变红；仓内 Python 生成器不引入 Node 运行时，保持离线可复现。③Parquet 用 DuckDB 读有三重收益：schema 来自文件本身（`DESCRIBE` 可解释）、不用把 parquet-mr/hadoop 拖进依赖、与 tier-2 同一引擎口径；限制线程与保序后，`row_number()` 才能给出稳定的源行号。④JSONL 没有自描述 schema，只有**全量扫描**才能回答「后面出现的字段」与「整列是否数值」，只看前 N 行会把后出现的键漏成空列。⑤编码探测必须给理由：同一份 GBK 文件按 UTF-8 强行解码不报错、只产生替换字符，静默乱码比报错更坏。⑥对象存储自写最小 GET 而不是引 SDK：只需要「读一个对象到临时文件」，SDK 的凭据链、重试、分片上传都用不上；SigV4 用 AWS 文档向量做已知答案测试即可独立验证。
- **代价**：①`ReportEngine` 是**最小接口**（id/kind/generate），不覆盖流式、取消、预算等横切能力，这些仍由外层 orchestrator 持有；ServiceLoader 动态插件、按请求切引擎、引擎级配置都不支持。②生成器使 CI/本地多一个 Python 前置，且规范源 JSON 的结构（字段顺序、转义）成为新的兼容面；生成物与 JSON 的逐字节一致性依赖生成器自身正确，`--check` 只能证明「没漂移」，不能证明「内容对」。③Parquet 路径把 host 榜上 DuckDB（engine-duckdb 依赖），嵌套/列表列一律 `CAST(... AS VARCHAR)` 成文本，不保留结构；采样后只进 tier-1，行数口径与源文件一致但类型细节可能被字符串化。④JSONL 只支持「每行一个 JSON 对象」，数组/标量行直接报错；嵌套对象/数组转紧凑 JSON 文本并标 `nested=true`，不展开成多列；全量扫描对超大数据是 O(n) 两遍 IO（上限 256MB）。⑤对象存储只做单次 GET：无分片、无重试、无 STS/实例角色/凭据文件链，S3 只有 `system property → 环境变量` 两级凭据，GCS 私有桶明确不支持（提示改用预签名 https）；临时文件在导入后删除，超 256MB 或空文件直接拒绝。⑥`kind` 字符串在**协议边界**仍存在（MCP 参数与插件清单），SPI 只消灭内部的分发 switch，不等于对外契约去掉字符串。状态：**生效中**（T-058 / D4 P-088 / D5 TS-039）。

### AD-041 · 2026-11-11 ｜ 远程绑定 fail-closed：未配 OAuth issuer 的远程部署拒绝启动，不静默回落静态 token
- **背景**：AD-007 的口径是「默认只绑回环，远程要显式配 `STRAGENT_HTTP_BIND`」；T-056 又加了 OAuth 2.1 资源服务器，但保留了 fail-open 后门：远程绑定未配 issuer 时**静默回落静态 Bearer token**、只在启动日志打一条 warn。深度审查（D23 §6.5 Wave 4）把这条登记为整改项：静态 token **无过期、无 audience、无 scope**，一旦监听地址暴露到网络，等于把「一个永不过期的万能钥匙」挂在公网上；而 warn 日志救不了——没人盯启动日志。OWASP **CWE-636「Not Failing Securely」** 说的正是这种形态：安全配置缺失时系统继续运行。
- **备选**：A. 保持 fail-open、只强化警告（不改变行为，不解决「没人盯日志」）；B. **fail-closed**：远程未配 issuer → 启动即抛 `IllegalStateException`；C. 折中——远程未配 issuer 时禁用写类工具（半安全降级面）。
- **决策**：**B**。`OAuthResourceServer.fromEnvironment`：远程绑定未配 issuer → 抛 `IllegalStateException`（错误信息写明两条出路：配 issuer——可选 audience/scopes/JWKS_URI——或改回回环绑定）；宿主装配层（`StrAgentHostBootstrap`）构造即失败 → **启动失败**。compose 在编排层也 fail-fast（`${VAR:?err}` 插值）：未设 issuer 时 `up` 在启动前报错退出。**回环绑定不受影响**——AD-007「本地单用户不把 OAuth 强加给你」的精神不变。
- **理由**：①CWE-636 的要求是「安全配置缺失时不要继续运行」——半配置的远程部署不该有「跑起来再说」的形态；②静态 token 远程暴露 = 永不过期的万能钥匙（53 条工具面含写文件、查数据库、跑沙箱），降级授权（备选 C）需要维护 53 条工具的读写分类，且「读」面本身也泄数据（查库、读文件）——**降级授权不是授权**，配置错误不该有「半安全」形态；③compose 层 fail-fast 与进程层 fail-closed 同构，两层都把「半配置」形态在结构上排除；④契约用测试钉住：`T146RemoteFailClosedTest`（宿主层「拒绝启动 / 回环照常」）+ `OAuthResourceServerTest`（工厂层「远程未配 issuer → 抛」），并把可测性做实——`StrAgentHostBootstrap.create` 增可注入 `httpBind` 参数（此前监听地址只从 env 读，这条安全契约在测试里根本无法执行）。
- **代价**：①**BREAKING**——未配 issuer 的远程部署升级后**启动失败**；升级前检查写进 D6 §2.2.1，compose 也在编排层 fail-fast；②compose demo 的静态 token 流程失效（OAuth 启用后静态 Bearer 不被接受）——README / QUICKSTART / D6 §3.1 的容器路线已改写为 issuer 必配口径；③OAuth 下的容器全链实测依赖真实 IdP，本机无 IdP——**如实登记为未验证**（D6 §3.1 注记）；④`StrAgentHostBootstrap` 公开属性 `httpBind` 更名 `httpBindAddress`（构造参数同名注入所致）——host/data 不在 binary-compatibility-validator 覆盖内（D3 AD-041 注记，见根构建脚本 `apiValidation.ignoredProjects`），无 dump 更新负担；⑤回环部署与已配 issuer 的远程部署零影响。
- **状态**：**生效中**（T-146 / D4 P-186 / D6 §2.2.1）。

### AD-042 · 2026-11-14 ｜ 依赖治理：Renovate 自动化承载 + pdfbox 设为唯一允许例外升级的依赖- **背景**：DX 审查（D25）确认三件事——①renovate.json 有无效配置键与 automerge 冲突（已修：删 `vulnerability` 键、关 patch/test-libs automerge——automerge 的版本 bump 会因 `gradle/verification-metadata.xml` 缺新产物哈希把 build-gate 打红）；②Renovate 本身疑似**从未在私有 内部 Git 服务 上跑过**（无 runner 证据，配置是摆设）；③依赖线整体停 1-2 年，**pdfbox 是全栈唯一解析不可信文档（导入 PDF）的第三方库**，历史有 DoS 类修补记录。用户裁决（2026-11-14 选项）：「跑起来 + pdfbox 例外」。
- **决策**：①Renovate 经 内部 Git 服务 Actions 的**定时工作流**承载（cron 周 relese 检查），CLI 容器化运行，token 经 `RENOVATE_TOKEN` secret 注入（ops-pending：secret 由运维配置，工作流脚手架先行落仓）；②**pdfbox 为唯一允许例外升级的依赖**——新 patch/minor 版本发布即升级（跳过依赖冻结纪律），其余依赖维持冻结 + osvVulnerabilityAlerts 告警面；③升级 pdfbox 必须同步更新 verification-metadata（提交内含哈希更新）。
- **理由**：①「配置存在但从未运行」比「没有配置」更糟——它制造已治理的假象；②依赖冻结纪律（AD-004 族）的立意是**可复现与供应链可控**，不是「永远不升级」；唯一解析不可信输入的库是风险面与纪律意图冲突的唯一例外，给它开例外是纪律的精确化而非破坏；③automerge 关闭与例外升级并存：例外升级走**人工 review 的 PR**（Renovate 只开 PR 不自动合），verification-metadata 同步是人工步骤的一部分。
- **代价**：①RENOVATE_TOKEN secret 未配置前定时工作流会失败——脚手架落仓后 ops 侧必须配 secret（或先禁用工作流）；②pdfbox 升级可能带行为变更——导入链全量测试 + PDF 抽样回执核对是每次升级的必过门禁；③其余依赖的 CVE 面靠 osv 告警的被动监测（主动扫描留后续）。
- **状态**：**生效中**（工作流脚手架 `.内部 Git 服务/workflows/renovate.yml` 随本 ADR 落仓；D4 P-210）。
- **2026-11-16 补充**：batik 引入（AD-043）是**冻结依赖**（不享受 AD-042 的例外升级待遇——自动升级只给 pdfbox）；pdfbox 仍是唯一可自动升级的依赖。

### AD-043 · 2026-11-16 ｜ 输出交付内嵌图：引入 Apache Batik 做 SVG→PNG 栅格化（零依赖纪律的第二次破例）
- **背景**：D26 评审把「输出交付」列为落后维；用户拍板补 docx / pptx / pdf 三种交付格式（推翻 T-014 的「不做」裁定，T-167/T-168/T-169 已落地）。三种格式要**内嵌图表**就得有位图，而仓内图表的事实源是 `core/chart/SvgChartRenderer` 产出的 SVG 文本 → 需要 SVG→PNG 栅格化。用户选项（2026-11-15）：「全部格式引 batik（允许一个三方依赖）」｜「仅 pptx 走原生图表部件」｜「不做（维持如实注明）」→ **选第一项**。
- **决策**：引入 `org.apache.xmlgraphics:batik-transcoder` + `batik-codec` 1.17（Apache-2.0），**仅限 `host` 模块**（导出器所在处）——core / str-agent（插件本体与契约面）仍是零三方运行时依赖；栅格化输入是**同一个** SVG 渲染器的输出——文档里嵌的图与 HTML 仪表盘里的图**同源同形**，不是另写一套绘图逻辑；依赖校验元数据（`gradle/verification-metadata.xml`）同步更新（逐字节对拍，CI 门禁）。
- **理由**：①「单一事实源」优先于「少一个依赖」——另写一套 Java2D 绘图逻辑会产生两套视觉真相（仪表盘与文档不一致），那比多 20 个 jar 更难治；②batik 是 SVG 的事实标准实现（Apache 顶级项目），比自研栅格化器可靠得多；③依赖面被限制在 host（参考宿主/导出层），插件本体与核心契约面不受影响。
- **代价**：①**依赖面显著变大**——batik-transcoder 拖入 batik 全家（anim / bridge / css / dom / ext / gvt / parser / script / svg-dom / svggen / xml + xml-apis + commons-io），实测 **+25 个构件**；这是零依赖纪律的**第二次**破例（第一次是 PDFBox，见 AD-042）；②**含图表的导出件不再字节级确定**——栅格化依赖系统字体，不同机器字体集不同则 PNG 字节不同（**不含图表的仍确定**）；③无 CJK 字体的精简容器里中文标签会缺字形；④batik 依赖 AWT，无头环境需 `java.awt.headless=true`（JVM 默认即为 true）。
- **状态**：**生效中**（D4 P-224；batik 为**冻结依赖**，不适用 AD-042 的自动升级例外）。

### AD-044 · 2026-12-03 ｜ 算式容差统一到分档口径——但小值加相对上限（S1.4）

- **背景**：正文比对用分档容差（<100：0.5% 且绝对底 0.05；<10000：0.1%；其余 0.05%），算式复核用固定 `max(&#124;v&#124;×0.5%, 0.0005)`——同一份报告不同位置判定不一致（升级手册 S1.4 要求统一）。手册建议直接改为 `tolerance(expected)`。
- **决策**：统一到 `tolerance(expected)`，但取 `min(分档容差, &#124;expected&#124;×0.5%)`。理由：`tolerance` 在 &#124;v&#124;<10 时由 0.05 绝对底托住——那是为跨源比较的「均值约 230」这类四舍五入设计的；算式是同一式子算出的数，0.05 的绝对底会放过占比类 5–15% 的相对误差（实测 `1 ÷ 3 = 0.38` 相对差 14%）。取 min 后大数档位与正文一致（0.1%/0.05%，更严），小值不宽于原 0.5% 相对口径。
- **代价**：①小值与正文仍不同口径（算式更严）——方向是「不放宽」，编造数不会借容差逃逸；②大数档位收紧（0.5%→0.1%/0.05%）可能让「四舍五入后偏差略大」的存量报告新增命中——bench 944/944 实测零新增。
- **状态**：**生效中**（S1.4；负控见 `AdversarialVerifyTest`「S1-4 负控 小值占比不得被绝对底放宽」与「S1-4 算式容差与正文同口径」）。

### AD-045 · 2026-12-03 ｜ OTel 属性名跟 semconv v1.37.0；token 拆分不编造（S2.3）

- **背景**：升级手册 S2.3 要求 `gen_ai.system` → `gen_ai.provider.name`（semconv v1.37.0 改名），并「额外写 INPUT_TOKENS / OUTPUT_TOKENS」。
- **决策**：
  ① 改名照做：`GenAiAttrs` 加 `PROVIDER_NAME`，埋点**直接替换**为写新名（`SYSTEM` 常量保留在映射层带 `@Deprecated`，供将来双写/迁移对照）。**双写的触发条件**：若观测端（Jaeger/Tempo 查询面或下游消费者）只认旧名 `gen_ai.system`，则埋点补回 `SYSTEM` 双写一个版本周期后删除——删除窗口自双写起算一个版本周期。
  ② token 拆分**不执行**：`LlmClient`/`ChatResult` 契约只有 `totalTokens`，无输入/输出拆分——写 `input_tokens`/`output_tokens` 只能编造（把 total 劈成两半或按比例猜），与「不编数」纪律冲突（InsightTraceTest 既有负控已锁：`attrs` 不得含这两键）。`INPUT_TOKENS`/`OUTPUT_TOKENS` 常量先入映射层，契约扩展出拆分后埋点。
- **代价**：①若观测端只认旧名，迁移窗口内需补双写（触发条件见决策 ①）；②token 拆分缺标准必需属性——观测端按 semconv 严格校验时会缺这两键，缺口根源在 LlmClient 契约（待扩展），不在埋点。
- **状态**：**生效中**（S2.3；属性锁见 `InsightTraceTest`「根 span 携带 gen_ai 语义与 token」——断言 `gen_ai.provider.name` 在场且旧名双写）。

### AD-046 · 2026-12-04 ｜ 语义层以文件为真相源，存储为派生缓存（S3.7）

- **背景**：语义术语与指标现存在 kv（`SemanticStore` 的 store），口径变更不可 review、不可回滚——改一个术语口径只能改 kv，git 历史里没有「谁在什么时候把口径从 X 改成 Y」的记录；口径冲突只能在写入时挡（AD-035），事后无法审计「这份报告当时用的是哪版口径」。升级手册 S3.7 要求把语义层文件化。
- **备选**：A. 维持 kv 单源（现状）——不可 review/回滚，与「口径可审计」冲突；B. 文件为真相源、kv 为派生缓存（双读过渡）——口径进 git 可 diff 可回滚，代价是读取路径多一次分支；C. 文件为真相源、彻底删 kv（一步切单读）——迁移期无回落，出错即事故。
- **决策**：**B**。`semantic.json` 为真相源（schema 见 `docs/semantic-file-schema.md`，导出器 `SemanticFileCodec`、导入工具 `stragent_semantic_import`、CI 校验 `stragent_semantic_check` + `scripts/semantic-check.py` 已落 S3.4/S3.5）；kv 为派生缓存。迁移期**双读**：文件优先，缺失回落 kv；持续两个版本后切单读（S3.8 落地双读路径）。
- **理由**：①口径进 git 是「可 review、可回滚」的唯一形态——文件 diff 即口径变更审计，kv 做不到；②双读过渡保证迁移期零事故（文件缺失/损坏时 kv 仍在服务），一步切单读把迁移风险前置；③导出/导入/校验三件套（S3.4/S3.5）已把「文件↔运行时」的同口径比对做实（canonicalHash 双哈希对拍），双读的优先级判定有确定性依据；④弃用链进文件（S3.6 `includeDeprecated=true` 导出），历史口径不丢、报告引用弃用口径有 `deprecated_term` 软门禁显式标记。
- **代价**：①读取路径多一次分支（文件存在→解析→用；缺失→回落 kv），延迟增加一次文件读（毫秒级，语义层非热路径）；②需处理「文件与 kv 同时存在但不同」的优先级——裁定为**文件优先**，以 `stragent_semantic_check` 的 canonicalHash 比对暴露漂移；③导入是写操作（`stragent_semantic_import` readOnly=false），文件真相源意味着写面扩大，需 fail-fast（id 重复/schemaVersion 非法拒绝，S3.4 已锁）；④双读期两个载体可能漂移——过渡窗口内以 check 工具 + CI 门禁兜底，切单读后 kv 降级为纯缓存可删。
- **回滚**：ADR 决策层回滚 = 恢复 kv 单源（`SemanticStore.listTerms` 回到不过滤文件分支）；已落盘的 `semantic.json` 与导入记录保留，不影响运行；双读切单读的窗口未到，回滚零成本。
- **状态**：**生效中**（S3.7 决策；双读实现见 S3.8，导出/导入/校验三件套见 S3.4/S3.5，弃用链见 S3.6）。

### AD-047 · 2026-12-07 ｜ 构建链升级：Kotlin 2.4.21 + Gradle 9.7.1（工具链仍 17）；DuckDB 2.0.1.0

- **背景**：仓库停在 Kotlin 2.0.21 / Gradle 8.10.2。用户从「日后可选项」中选批 Kotlin 2.4 + Gradle 9，并授权属性测试基座、core.api 再收窄、DuckDB 2.0 影子评估（T-264~T-267）。
- **备选**：A. 继续冻结（现状）——安全补丁与新工具链能力都拿不到；B. 升 Kotlin 2.4.21 + Gradle 9.7.1（Kotlin 2.4 官方测到 9.7），工具链维持 17——CI/Docker 零改动；C. 同时升 JDK 21 工具链——类文件 65.0，需同步 Docker 运行镜像与只装 17 的 CI runner。
- **决策**：**B**。DuckDB 走影子对拍后留用 2.0.1.0（LTS）。
- **理由**：①Gradle 9.7.1 是 Kotlin 2.4.20 发布说明里明确测试的上限（KT-87992/87994），9.9.3 超出测试范围；②C 的收益（JVM 21 运行时）在本项目无对应需求，代价却是容器与 runner 的同步升级，超出本批授权——记为独立后续项；③DuckDB 2.0 在 engine-parity 568/568 与全量 1697 用例上无差异，且 2.0 是 LTS。
- **代价**：①foojay-resolver 必须 1.0.0（0.8 在 Gradle 9 下初始化失败）；②detekt 基线条目随 `internal` 收窄做签名重生成；③Gradle 输出保留「与 Gradle 10 不兼容」的插件弃用提示。
- **状态**：**生效中**（T-264/T-267；证据见 D4 P-284/P-287）。
