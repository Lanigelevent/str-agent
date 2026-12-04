# D5 · 问题排查记录（Troubleshooting）

> 创建：2026-10-25 ｜ 状态：维护中 ｜ 权威范围：踩坑记录（现象/根因/修复/预防/验证/失败方案）。**预防机制落地前不得标记已关闭**。新记录追加在顶部。

---

> **2026-10-25 归档说明（AD-020 · 产品形态改为纯 agent 插件）**：`app/` 模块已整体删除，下列与 Android/UI 相关的记录
> （TS-009 模拟器、TS-006 Robolectric、TS-001/002/003 UI 渲染）**不再是待办项，仅留作历史**；
> 截图资产已归档至 `memory/archive/android-ui-screenshots/`。新的踩坑请追加在下方，
> 但**不必再出现「模拟器 / 真机 / 截图 / 出包」类条目** —— 本仓无 UI、无安装包。
>
> **记录口径（2026-10-28 起）**：新增条目必须七项齐全 —— 编号/日期/严重级别、现象、根因、修复位置、
> 预防机制、验证方法、**已试过但失败的方案**。旧条目按当时格式保留，不追溯编造第 7 项。

### TS-054 · 共享 runner 下性能基线点值假红（三连红）｜ 中（门禁口径与环境噪声）｜ 2026-12-02 ｜ **已关闭**
- **现象**：内部 Git 服务 run 222/223/224 的 build-gate 连续在「评测基座」步骤红：`perf-baseline-tier1-parse` 基线 239ms → 当前 366ms（1.53×），`brief-latency-10000x20` 基线 748ms → 当前 1167ms（1.83×），另一次 1000x20 基线 70ms → 当前 119ms（1.70×）。run 225 自 2026-12-01 04:17 起始终 queued。
- **根因**：①性能基线 `bench/baseline/perf-baseline.json` 中 parse 与 1000x20 仍是**点值**（无 `samplesMs`），判据=1.5×点值，机器状态一变即假红；②10000x20 虽有 13 条样本（中位 637、P90 820 → FAIL 阈值 955），但 1167ms 超出观测分布；③全局 runner `CI 执行器-win-01` 单并发、同时承接多个仓库的 CI，噪声是结构性的，不是本仓代码退化。最近代码提交 `db223a5` 是纯文档，不含任何性能路径变更。
- **修复位置**：不降阈值、不跳过 bench。按 D25/P-231 既定机制给所有时间指标补**分布样本窗口**（`-Pbench.updateBaseline` 在安静窗口实跑刷新，保留最近 13 条）；runner 侧排队问题属运维，不在本仓改判据。
- **预防机制**：性能基线必须带分布样本；新指标若无样本须在 PR 中说明为何点值足够；跨机/共享 runner 的读数是环境观测而非产品承诺（bench 报告已带环境指纹）。
- **验证方法**：本地 JDK 17 跑 `:bench:benchmark` 记录真实分布；刷新基线后连续多次跑 bench 不出现 FAIL；内部 Git 服务 run 重跑 build-gate 全绿才算关闭。**实测**：刷新后 `:bench:benchmark` `BUILD SUCCESSFUL`，10000x20=1131ms（新 FAIL 阈值 1594ms）、零 WARN/FAIL；推送后 内部 Git 服务 run 226（3619）build-gate **15/15 全绿**，评测基座步骤 success，CI 复验闭环。
- **已试过但失败的方案**：把 FAIL 倍率从 1.5 放宽、把 perf-baseline 从 CI 摘除、按单次重跑结果直接覆盖点值基线——三者都在削弱门禁鉴别力（与 D5 TS-050 同族），不采用。

### TS-053 · 机器满载时 OAuthResourceServerTest「篡改签名」用例一例抖动红 ｜ 中（安全面测试稳定性观察）｜ 2026-11-13 ｜ **观察中**
- **现象**：T-157 首轮全量中「拒绝矩阵——过期 nbf iss aud 算法 篡改 垃圾格式全部 401」一例报 `篡改签名 必须拒绝：Authorized(subject=user-1, scopes=[mcp])`——篡改签名的 JWT 被**授权**（应为 401）。**单次发生**，当时本机正并行跑 Gradle 构建/apiDump（满载）；单独重跑即绿；T-148 轮 cleanTest、T-152 变异门（篡改签名变异体确定性全灭）、复跑全量均绿。
- **根因**：**未定位**——篡改签名被授权在确定性代码路径上不该发生（验签失败→401 是 fail-closed），单次满载现象无法复现，不排除 stub IdP/端口在资源竞争下的未观察行为。不轻下「纯抖动」结论，也不在无复现时改产品代码。
- **修复位置**：无产品代码改动（无复现不动代码）；处置 = 单红重跑 + 观察复现。
- **预防机制**：①**满载不轻信安全面单红**——安全关键用例出现一次满载红时先重跑并核对同期并行负载（本条即先例）；②**确定性证据不受单次抖动影响**——变异门对「签名反转」变异体的杀死是独立构建的确定性证据，与该用例的偶发红互不采信抵消。
- **验证方法**：单独重跑 `:data:test --tests OAuthResourceServerTest` 即绿（已实证）；后续全量若复现 → 用 `-Dstragent.oauth.rs.debug`（不存在则先补日志）抓 stub 交互帧后再定位。
- **已试过但失败的方案**：暂无（未到改代码阶段；复现优先）。

### TS-052 · 改 XML 解析时顺手开 namespace-aware → Excel 工作簿报「前缀 r 未绑定」 ｜ 高（把无关的行为变更混进安全修复）｜ 2026-11-11 ｜ **已关闭**
- **现象**：XXE 防护（T-141）落地后，`XlsxParserTest` **3 例红**，报错是 `SAXParseException: 与元素类型"sheet"相关联的属性"r:id"的前缀 "r" 未绑定`——**与 XXE 毫无关系**。
- **根因**：`SAXParserFactory` 的 `isNamespaceAware` **默认值是 `false`**，而 `SafeXml` 初版把它设成了 `true`。仓内的解析器一律用 `qName` 判元素名（`w:tbl` / `w:tr` / `sheet`），**不走 namespace 语义**；一旦开启 namespace-aware，解析器会**额外校验前缀绑定**，于是「声明不全但实际合法」的 OOXML 文件（Excel 的 `r:id` 属性）直接解析失败。**这是画蛇添足引入的行为变更**，不是防护的副作用。
- **教训（可复用的判断）**：**安全修复只改「与威胁相关的那一项」**。XML 解析器的配置项是一串（namespace-aware / XInclude / 外部实体 / 外部 DTD / 实体膨胀上限 / secure-processing），每加一项都是在改行为——本轮同时改了「禁外部实体」和「开 namespace-aware」两项，于是**回归被归因到了错误的原因**（差点以为兼容档误伤了真实 xlsx）。正确做法：**一次只改一项**，每项改完立刻跑既有测试。
- **修复**：`SafeXml` 里 `isNamespaceAware = false`（保持与原实现一致），并在代码注释里写明「为什么必须关」+「实测踩过什么」，防后人「顺手优化」再踩。
- **验证**：改回后 `XlsxParserTest` + `XxeRegressionTest` 全绿；全量 1,346 例 0 失败。
- **已试过但失败的方案**：①**改成 namespace-aware 并给解析器补 namespace 绑定**（在 handler 里手工补 `xmlns:r`）——那是为了一次无谓的变更给全仓加复杂度；②**只在 xlsx 解析器上单独关 namespace**——那等于承认「安全入口不统一」，与收口的目的相反（裸调用会回流）。

### TS-051 · 跨平台实测暴露：门禁在无夹具机器上假红 + 断言绑死中文宿主 ｜ 高（门禁对所有非中文/无夹具机器失真）｜ 2026-11-11 ｜ **已关闭**
- **现象**：首次在 Linux（Ubuntu 22.04 容器，locale=en_US）实跑全量门禁 → **21 例失败**，而同样代码在 Windows（locale=zh_CN）全绿。分两类：①**夹具类**：真实 PDF/docx 在仓库外（开发机桌面），用到它们的 9 个用例里只有 2 个做了「缺失 → 显式跳过」，其余 7 个**硬失败**（实测：把 `AB_REAL_PDF` 指向不存在路径 → 9 例中 7 例红）；②**locale 类**：17 例断言写死中文关键词，而生产侧 `Messages.get(key)` 按**系统 locale** 选表（i18n 表中英**齐全**，各 42 键——T13 的明确设计，D4 P-271「按系统 locale 自动选择」），英文宿主下文案变英文 → 断言必红。
- **根因**：①**「缺夹具 = 环境没配」被当成了「代码坏了」**——硬失败让门禁对所有没装夹具的机器（CI runner、Linux/macOS 容器、新同事机器）变红，**信号失真**（与「假绿」同族，反向而已）；②**测试隐含了「宿主是中文环境」这一前提**，而生产侧是双语跟随 locale —— 测试与生产**口径不一致**。
- **修复位置**：①新增 `host/src/test/.../RealMaterialFixture.kt` 统一守卫（9 个用例共用，默认路径只定义一次），缺夹具 → **显式跳过**（JUnit assumption → `skipped`），跳过理由写明「设哪个 env 可启用」；②17 例断言改为**与生产同源取文案**（`Messages.get(key)` 跟随当前 locale），部分改为**等值比 contains 更严**（顺带锁住占位符回填）；③另修两处**测试自身缺陷**：`PythonComputeToolTest` 的「无 Python 兜底分支」漏造数据集（在任何无 Python 的机器上该分支永远红——先炸在「尚无数据集」，到不了解释器检查）；`FollowupProvenanceTest` 的「要点名 brief 来源」改为**中英两表都要点名**（比原来只查中文表更严，非弱化）。
- **预防机制**：①**断言与生产同源**：凡断言用户面文案，取 `Messages.get(key)` 而非硬编码中文（双语表的 key 文案互不相同 → 族判错仍红，鉴别力不减）；②**缺夹具一律显式跳过**，且跳过理由写明怎么补；③**跨平台要真的跑**——本仓主力环境是中文 Windows，locale 回归与夹具依赖**在 Windows 上永远看不见**。
- **验证方法**：①本机把 `AB_REAL_PDF`/`AB_REAL_DOCX` 指向不存在路径 → `BUILD SUCCESSFUL`（skipped 而非 failed）；有夹具 → skipped=0 真跑；②Linux 容器实跑全量 **1,340 例 0 失败 9 跳过**、apiCheck 绿；③Windows 全量 **1,340 例 0 失败 1 跳过**。
- **已试过但失败的方案**：①**把生产侧 `Messages.get` 默认 locale 改成 zh 固定**（让断言不用改）——违背 T13 的双语设计（`messages_en` 是**全量** 42 键，不是「仅框架性键」），且会让英文用户拿不到英文文案；②**在断言里同时接受中英两种关键词**（`contains(中文) || contains(英文)`）——鉴别力下降（族判错到另一族时可能两条都命中），属用宽松换绿（C-03）；③**把夹具 vendored 进仓**——真实工程材料是客户资产，不进仓库（代价：无夹具机器上这些用例不产生验证信号，已登记）。

### TS-050 · 替身报告含材料里没有的数字 → 零编造门禁判 unsourced_number（门禁生效的正例，不是误报）｜ 中（误判为「门禁坏了」而放宽断言）｜ 2026-11-11 ｜ **已关闭**
- **现象**：T-135 的适配链用**文本材料**（管廊监测，数字 21.6 mm / 15 mm / 6.6 mm）撰写的报告正文，去喂**表格数据集**（CSV 电商数据）的报告链 → 门禁红：`unsourced_number` 数字 21.6 无法溯源。
- **根因**：**材料与正文不同源**。报告链的零编造门禁按**本次数据的统计摘要**核对每个数字；管廊的数字在 CSV 摘要里根本不存在 → 判为无法溯源。这不是门禁的错，是**我写的正文不属于这份材料**。
- **修复位置**：`T135EndpointChainTest` 的适配链改用 **T-052 语料里已过硬闸的报告正文**（与 CSV 样本一一对应）——不另写一份；另在 `T135ChainSamples` 里写明「适配链不用本文件的样本」的原因。
- **预防机制**：①**报告正文必须与材料同源**——数字要能从**该份材料**推出，段号/字段要对应；②本条进 D5：看到 `unsourced_number` 先问「正文与材料是否同源」，**不要**去放宽门禁断言（C-03 禁弱化断言换绿）。
- **验证方法**：`./gradlew :host:test --tests "com.stragent.host.T135EndpointChainTest"` 3 例绿；负控：把正文换成管廊数字 → 门禁如期转红（**证明拦截是真的**）。
- **已试过但失败的方案**：①**放宽断言/把 `unsourced_number` 排除出失败判据**——那是拿门禁换绿灯（假绿），本仓最忌讳；②**给适配链另造一份「数字都属于 CSV」的报告**——CSV 的数字是公式算出来的，预知全部取值成本高于复用已过硬闸的语料。

### TS-049 · 替身端点的「声明式路由」用 ThreadLocal → 声明完全没生效 ｜ 中（排查时误判为「路由判据写错了」）｜ 2026-11-11 ｜ **已关闭**
- **现象**：T-135 的替身端点支持「调用方声明接下来 N 个请求属于哪条链」（报告链会复用「文本分析员」「数据分析师」等角色提示词，纯内容路由不可靠）。声明用 `ThreadLocal` 存 → **实测完全没生效**：报告链的请求仍按内容路由跑偏，报告正文被判成审查链，报告只剩 13 字的 `{"issues":[]}`。
- **根因**：**HTTP 处理跑在服务端的工作线程上**，与发起调用的线程**不是同一个** → `ThreadLocal` 传不过去（跨线程不可见）。而声明必须是**全局**的（端点是单例，所有链共用）。
- **修复位置**：`MultiChainBackendStub` 改用 `AtomicReference` 存声明 + 计数递减（跨线程可见）。
- **预防机制**：①**凡是需要跨线程生效的状态，一律不用 `ThreadLocal`**——端点/服务端的共享状态天然跨线程；②本仓已有的 `McpSessionContext` / `McpTraceContext` 用 ThreadLocal 是**另一个场景**（请求上下文在**调用线程**内传递），别把两者的适用条件混起来。
- **验证方法**：`T135EndpointChainTest` 的适配链报告正文 791 字（不是 13 字的片段）。
- **已试过但失败的方案**：①**把声明写进请求体**（让端点从 body 里读）——污染了生产协议形态（真实端点不会收到自定义字段），违背「端点级」验证的前提；②**继续调内容路由的判据**——报告链内部复用了多种角色提示词，且**「数据分析师」prompt 也会命中审查判据 `issues`**（实测），内容路由在那里**原理上**不可靠。

### TS-048 · 替身端点按「裸 issues」判审查 → 报告链的「数据分析师」prompt 被误判为审查 ｜ 中（报告只剩 13 字 / 误判为链路坏了）｜ 2026-11-11 ｜ **已关闭**
- **现象**：T-135 替身端点沿用 T-060 的审查判据（请求体含 `issues` 即判为语义审查）→ 报告链的**「资深数据分析师」prompt 同样含 `issues` 字样** → 报告的章节生成请求被判成审查 → 章节拿到 `{"issues":[]}` → 报告正文只剩 13 字。
- **根因**：判据**过宽**。「数据分析师」prompt 里出现 `issues` 是**词面巧合**（它在讲数据口径问题），不是「这是审查请求」。真实端点看的是**请求意图**，不是关键词。
- **修复位置**：`MultiChainBackendStub.isReviewRequest` 改用审查模板的**特征串** `"issues":[{"kind"`（审查专有：kind/quote/why 三字段）。
- **预防机制**：①**判据要用请求形态的唯一特征，不要用裸关键词**（关键词会被别的 prompt 巧合命中）；②端点支持**声明模式**（[expect]）作为报告链这类「一链多 prompt」场景的可靠分流。
- **验证方法**：适配链报告 791 字、检索链 245 字，均非片段；`explainRoute` 保留为诊断入口（排查时看命中了哪条判据）。
- **已试过但失败的方案**：①**把审查判据换成更长的关键词串**——仍是词面匹配，换个巧合照样误判；②**让报告链的所有请求都返回同一份正文**（不分审查）——审查请求拿到正文会解析失败（`issues` 数组缺失）→ 假失败。

### TS-046 · 对冲的「取消败者」是假的：CompletableFuture.cancel(true) 不中断运行中的任务 ｜ 高（花了的钱没账 / 静默烧算力）｜ 2026-11-10 ｜ **已关闭**
- **现象**：T-137 对冲机制落地时，「败者副本用 `cancel(true)` 取消掉、别让它继续烧钱」这步**看起来做完了，实测是假的**：败者任务照常跑完整个 sleep（实测取消后 863ms 仍在跑，2 秒后 `completed-normally`），即**取消只标记了 future，没打断线程**。若不查，这一版的成本上界就是假的：败者会一直烧供应商侧的算力，而本仓最忌讳的正是「花的钱没账」。
- **根因**：`CompletableFuture.cancel(true)` 的 `mayInterruptIfRunning` 对 CompletableFuture **无效**（JDK 文档明写），而 `Future.cancel(true)`（`ExecutorService.submit` 的返回值）**会**中断工作线程——两者同名不同义，凭直觉必踩。另有一层：**取消信号的送达是异步的**（中断标志置位后，被中断的线程要到下一个检查点才抛 `InterruptedException`），故光「取消」也不够确定——要真停掉在途 HTTP 读，得**直接打断工作线程**（实测：中断能让 `HttpClient.send` 在 408ms 内抛 `InterruptedException`，而服务端要 5 秒才应答）。
- **修复位置**：`core/ai/HedgedCall.kt` —— 改用 `ExecutorService.submit` + `Future.cancel(true)`，并**额外**记录工作线程引用直接 `interrupt()`；败者停不掉就不算「先到先用」的收尾。
- **预防机制**：①`HedgeBudgetTest` 第 ⑧ 例**把这条实测钉成断言**（「败者真被中断」：败者的阻塞点必须提前解除 + 总耗时应远小于败者自然跑完的时间），不靠注释靠断言；②`HedgedCall` 的类注释写明两种取消的差别（**别凭直觉改**）。
- **验证方法**：`./gradlew :core:test --tests "com.stragent.core.ai.HedgeBudgetTest"` 9 例绿（含第 ⑧ 例）；负控：把 `interrupt()` 去掉 → 该例转红。
- **已试过但失败的方案**：①**只靠 `CompletableFuture.supplyAsync` + `cancel(true)`**——即本条目描述的假取消，实测任务照常跑完；②**改用 `anyOf` 竞速但不复位异常**——先到的那份若失败，异常会把整次调用带偏；现改为「先到者失败则仍取主副本结果」（报主因，不把副本的偶发错误当成本次失败）。

### TS-047 · 对冲的测试桩把副本请求也拖慢：httpserver 的默认 dispatcher 是单线程 ｜ 中（测出来的「无收益」是桩的假象）｜ 2026-11-10 ｜ **已关闭**
- **现象**：T-137 端到端用例断言「副本救回尾延迟」，实测耗时 **3011ms** ≈ 等慢副本跑完 3 秒——即**副本根本没帮上忙**。按常理这该判「对冲无效」，但同一份代码在 bench 套件里却测出了 613ms 的尾延迟改善——**两个地方结论矛盾**，说明有一边的模型错了。
- **根因**：`com.sun.net.httpserver.HttpServer` 的**默认 dispatcher 是单线程**：慢请求占住它后，后到的副本请求只能**排队**，实测副本被拖到慢请求结束（3 秒）才到达 → 「副本救回尾延迟」根本无从发生。真实服务端并发处理请求，不会被单个慢请求串行阻塞——**这是桩的缺陷，不是产品的**。用它当替身时，「对冲无效」是替身造出来的假象。
- **修复位置**：`data/src/test/.../HedgeBudgetEndToEndTest.kt` —— 桩改用**多线程 dispatcher**（`server.executor = newCachedThreadPool`），并把它写进桩的 KDoc（**别默认它是并发的**）。
- **预防机制**：①桩的 KDoc 写明 dispatcher 语义；②**同一机制在两处（端到端用例 + bench 套件）用不同断言交叉验证**——正是这处矛盾把桩的缺陷暴露出来，单处断言不会发现；③**反例钉住**：另有一例专门测「端点整体慢时对冲无效」，把「收益只来自偶发尾延迟」写成断言而非留给读者推断。
- **验证方法**：`./gradlew :data:test --tests "com.stragent.data.HedgeBudgetEndToEndTest"` 4 例绿（尾延迟救回那例耗时从 3011ms 降到 <2000ms）。
- **已试过但失败的方案**：①**把慢请求改成「每个请求都慢」来测收益**——副本同样慢 → 收益不存在，测的是「端点整体慢」而非「偶发尾延迟」；现改为「每 N 个请求里第 1 个慢」，并**另设一例**测整体慢的情形（两者是不同的机制，必须分开测）。

### TS-045 · 流式用例用错替身把整个构建挂死：close() 不打断已阻塞的 read() ｜ 高（构建卡死 / 无报错 / 最难查的一类）｜ 2026-11-10 ｜ **已关闭**
- **现象**：`./gradlew :data:test` **永不返回**——Gradle daemon 一直占着，`--no-daemon` 下进程不退出；无任何失败用例、无报错栈。jstack 才看得到端倪：测试线程停在 `PipedInputStream.read()` 的 `wait(1000)` 循环里，**永远出不来**。上一轮实测：构建卡在 `:data:test` 直到被强杀。
- **根因**：看门狗（`WatchedInputStream`）的全部价值建立在一条契约上——**「关掉响应流会打断已经阻塞的读」**。它是**传输层实现的性质，不是所有 InputStream 都有的**：`java.net.http` 的响应体 close() 3ms 内抛 `IOException: closed`（实测），而 `PipedInputStream.close()` **只置标志位**（`closedByReader`），阻塞中的读线程**永远挂着**（JDK 源码：阻塞循环只检查 `closedByWriter`）。替身选错 → 看门狗是哑的 → 流永远挂着 → 症状是「卡住」而非「报错」。
- **修复位置**：①替身换成**真实 `java.net.http` 响应体**（`data/src/test/.../StreamWatchdogTest.kt`：本地 socket 桩发完响应头即沉默，与生产同款）；②新增 `data/src/test/.../StreamCloseContractTest.kt` 把这条契约**独立成件**（双向记录：HTTP 响应体 ✅ 满足 / `PipedInputStream` ❌ 不满足，且反例断言刻意钉住——JDK 哪天改了语义该断言会红，禁令即可撤销）。
- **预防机制**：①`StreamCloseContractTest` ② 反例断言钉住 `PipedInputStream` 的不满足行为，新人拿它当看门狗替身前会先撞红；②本条目进 D5（挂死类故障的排查路径：先 jstack 看线程停在谁的 `read()` 里，再对照 `StreamCloseContractTest` 的正/反例）。
- **验证方法**：`./gradlew :data:test --tests "com.stragent.data.StreamCloseContractTest"` 3 例绿；`StreamWatchdogTest` 5 例绿且**秒级**返回（不再挂死）；全量 1,321 例 0 失败。
- **已试过但失败的方案**：①**沿用 `PipedInputStream` 替身 + 给测试加超时**——超时只能让构建「红得慢一点」，读线程照样挂着，且掩盖了「替身选错」这个真因（超时掩盖 ≠ 修复）；②**改用「阻塞写 + 主动 close 写端」制造 EOF**——能唤醒读，但测的是 EOF 语义、不是「关流打断阻塞读」，与看门狗依赖的契约无关（且 `PipedInputStream` 的 EOF 路径恰好掩盖了它不满足契约的事实）。

### TS-044 · 覆盖率门禁假跌 7 个百分点：过滤测试的脏 exec 数据被 `jacocoTestReport` 捡走 ｜ 中（门禁假红 / 误判代码质量倒退）｜ 2026-10-30 ｜ **已关闭**
- **现象**：T-065 会话内，全量 `test` 全绿后单独跑 `jacocoTestReport -Pcoverage`，`coverage-gate.py` 报 **80.98%（16498/20374）**——比基线低 7 个百分点，covered 行数反而比上一批**少** 1,159 行。加的只有 ~350 行新代码，不可能倒退这么多。
- **根因**：此前跑过 `--tests "com.stragent.core.observability.*"` 这类**过滤用例**，Gradle 把过滤窗口的部分覆盖写进了 `.exec`；之后单独调 `jacocoTestReport` 时部分模块的 test 任务判定 UP-TO-DATE，报告任务捡走的是**过滤窗口的脏 exec**，而不是全量执行的。
- **修复位置**：无代码改动——门禁命令按 CI 原样**单次调用**：`gradlew test jacocoTestReport -Pcoverage`（`.内部 Git 服务/workflows/smoke.yml` build-gate 本来就是这么写的）。单调用下 test 与报告在同一执行计划里，exec 数据必然来自全量执行；复测得 88.29%（17989/20374）PASSED。
- **预防机制**：门禁命令一律复制 CI workflow 的原样命令，不在本地拆步跑；覆盖率数字要对照「covered 行数 ≥ 上一批」常识校验，covered 反向大跌 = 数据脏而不是代码烂。
- **验证方法**：同工作区先跑过滤用例、再拆步跑覆盖率，稳定复现假跌；单调用重跑恢复 88.29%。
- **已试过但失败的方案**：单独重跑 `jacocoTestReport`（不重跑 test）——UP-TO-DATE 判定让脏数据原样进报告；`cleanTest` 会修复但把全量测试重跑一遍（5 分钟），单调用方式零额外成本，取后者。

### TS-043 · 作业被「另一个同名标签的旧 runner」抢走：SYSTEM 上下文没有用户 Python，`python: command not found` ｜ 高（CI 假失败 / 环境不可控）｜ 2026-10-29 ｜ **已关闭**
- **现象**：run 1598 的 smoke 在探针 5 失败，日志 `C:/WINDOWS/system32/config/systemprofile/.cache/act/.../workflow/5.sh: line 4: python: command not found`（exit 127）。本机 Python 装在用户目录（`<本机用户目录>\AppData\Local\Python\pythoncore-3.14-64`，3.14.6），而该作业的工作区却在 **SYSTEM 账户的 profile** 下。
- **根因**：实例里同时存在两个 `windows` 标签的 runner——`win-<user>`（id=1，Session 0/SYSTEM 启动，当前用户无权结束）与新注册的 `stragent-win-02`（id=3）。调度器把作业派给先轮询到的 id=1；SYSTEM 的 PATH 只有机器级条目（Git 在），用户级 Python 不在。此前只查了仓库级 runner 清单，没有查全局清单，误以为「只有一个 runner」。
- **修复位置**：用管理员令牌查 `GET /api/v1/admin/actions/runners` 看到双注册 → `DELETE /admin/actions/runners/1` 与仓库级 `runners/3` 吊销旧令牌 → 重新注册 id=4，并用仓外启动器 `run-runner.cmd` 显式设置 `JAVA_HOME`、Python/Git 绝对目录与编码变量后启动；此后作业工作区变为 `<本机用户目录>\.cache\act\<job-hash>`。
- **预防机制**：①注册 runner 前先盘点**全局 + 仓库两级**清单，同标签的旧 runner 必须吊销而不是「放着不管」；②runner 环境必须由启动器显式声明绝对路径，不依赖启动会话继承；③判断作业实际落在哪台 runner 要看 job 的 `runner_name` 与工作区路径，而不是本机进程列表；④杀不掉旧进程时吊销注册令牌即可——「进程还在但领不到活」是可接受收口；⑤`taskkill` 对 Session 0/SYSTEM 进程返回 Access denied，别把「杀不掉」当成「它不会再干活」。
- **验证方法**：run 1599 attempt 2 的 `runner_name=stragent-win-02`、工作区在用户 profile，smoke 探针 5（Python）通过；`GET /admin/actions/runners` 只剩 id=4；build-gate 11 步全绿。
- **已试过但失败的方案**：①`taskkill /F /PID 11608`——SYSTEM 进程拒绝访问；②只删仓库级 runner id=3——id=1 是全局注册，仓库 API 看不到也删不掉，作业仍被抢；③给新 runner 换标签（如 `windows-python`）并改 workflow——能绕开，但把「环境缺 Python」伪装成「标签选择」，换主机仍会踩；④在 workflow 里写死 `<本机用户目录>\...\python.exe`——换用户/换机即失效，还把个人路径带进仓库。

### TS-042 · Windows ANSI 代码页把 CI 日志变成乱码或直接报错：Python `✔` 触发 UnicodeEncodeError，JVM 中文变 `?` ｜ 中（步骤假失败 / 日志不可读）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①run 1597 的 smoke 探针 5 逻辑已通过，却在对 `✔` 执行 `print` 时抛 `UnicodeEncodeError: 'gbk' codec can't encode character '\u2714'`，步骤 exit 1；②run 1599 全绿，但 build-gate 日志里 benchmark 的中文明细显示为 `? SKIP?Ŀ¼ ... ȱ? 20 ?ݿ?`，而 Python 脚本输出的中文完全正常。
- **根因**：Windows 上 Python 未配置时 stdout 用 ANSI 代码页（GBK），无法编码的字符直接抛异常；JDK 17 的 `file.encoding` 同样默认 ANSI（JEP 400 到 Java 18 才默认 UTF-8），JVM 写出的中文按 GBK 落盘，而 内部 Git 服务 日志按 UTF-8 解码 → 乱码。两个运行时各有各的开关，修一个不等于修另一个。
- **修复位置**：`.内部 Git 服务/workflows/smoke.yml` 顶层 env 增加 `PYTHONIOENCODING=utf-8`、`PYTHONUTF8=1`、`JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8`；探针 5 的通过标记由 `✔` 改为 ASCII `[OK]`（不依赖环境也能过）。启用 `JAVA_TOOL_OPTIONS` 后又发现 `java -version` 的 stderr 会先打印 `Picked up JAVA_TOOL_OPTIONS: ...`，JDK 探针原先取首行导致 run 1600 假失败，改为 `grep 'version "'` 再取首行。
- **预防机制**：①CI 脚本的「通过/失败」标记只用 ASCII，装饰性字符一律可有可无；②任何会打印中文的运行时都在 workflow 顶层显式声明编码（Python 两个变量、JVM 一个变量），不要指望 runner 的 locale；③看门禁不能只看绿：日志乱码是缺陷，排障时等于没有日志；④`JAVA_TOOL_OPTIONS` 会作用于**所有** JVM（含测试 worker），还会污染 `-version` 之类的输出，任何探测脚本都必须按内容匹配而不是按行号取；⑤入库前用同一变量在本地跑全量测试。
- **验证方法**：run 1599 smoke 探针 5 通过、UnicodeEncodeError 消失；本地 `JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8 ./gradlew --offline :bench:benchmark` 879/879、全量 `test` `BUILD SUCCESSFUL in 4m6s`；修复 JDK 探针后 run 1601 复跑（见 D4 P-089）。
- **已试过但失败的方案**：①只在探针里 `sys.stdout.reconfigure`——其他步骤/脚本还要各写一遍，漏一处又红；②把 `-Dfile.encoding=UTF-8` 只写进 `:bench:benchmark` 的 jvmArgs——Gradle 自身与测试 worker 仍按 GBK 输出，日志一半乱码；③对日志做事后转码——内部 Git 服务 是流式日志，没有「上传前转码」的钩子；④不管乱码——门禁结论 ASCII 可读，但明细（缺哪 20 个库、哪条 perf WARN）不可读；⑤JDK 探针继续 `head -1`——`JAVA_TOOL_OPTIONS` 的 `Picked up` 行会让它 100% 假失败。

### TS-041 · 金标只在 fresh clone 变红：Windows autocrlf 把 LF 换成 CRLF ｜ 高（同一提交本地绿 / CI 红，字节级门禁失真）｜ 2026-10-29 ｜ **已关闭**
- **现象**：CI 首跑 run 1595 的 `:core:test` 有 3 例失败（`BriefBaselineGate`、`CsvParserAlignmentTest`、`AnalysisBaselineGate`），同一提交在本机全绿。克隆后检查 `fixtures/baseline/*.json` 与 `fixtures/sample/*.csv`，全部带 CRLF；本机工作区自建仓起从未重新 checkout，所以仍是 LF。
- **根因**：Windows Git 默认 `core.autocrlf=true`，checkout 时把仓库里的 LF 文本转成 CRLF；字节级门禁比较的是工作区字节，不是仓库 blob。「本地一直绿」只是因为工作区是手工写入的 LF，从未经过 autocrlf 转换——同一提交在两种检出路径下字节不同。
- **修复位置**：新增 `.gitattributes`（`* text=auto eol=lf`；`*.bat/*.cmd/*.ps1` 例外 CRLF；二进制显式 `binary`）；`smoke.yml` 两处 checkout 改 `git -c core.autocrlf=false clone`；smoke 新增探针 5 扫描 `fixtures/sample`/`fixtures/baseline`，出现 `\r\n` 直接 ERROR。
- **预防机制**：①字节级金标必须由仓库层行尾策略保证，不能靠「本机工作区恰好是 LF」；②CI 要有独立探针直接检查检出字节——测试红只说明比较失败，不告诉你为什么；③本地验收字节级夹具要跑 fresh clone（本轮用 `build/tmp/sim2` 复现：修复前 3 例红、修复后 52s 全绿）；④`.gitattributes` 只影响之后的 checkout，老工作区需要重新检出才能暴露问题；⑤`git ls-files --eol` 可快速核对索引与工作区行尾。
- **验证方法**：`build/tmp/sim2` 用 `-c core.autocrlf=false` 重新克隆后 0 个夹具文件含 CRLF，3 例转绿（`BUILD SUCCESSFUL in 52s`）；CI run 1599 smoke 探针 5 通过、core 413 例全绿；`git ls-files --eol` 核对索引与工作区一致。
- **已试过但失败的方案**：①在测试里把期望值也做 CRLF 归一——等于放宽门禁，真实字节漂移再也抓不到；②CI 里先 `git config core.autocrlf false` 再 `git checkout .`——已检出文件不会自动重写，测试仍红；③把夹具标成二进制——diff/合并不可读，且不解决文本转换；④只改 CI 不改仓库——本地 fresh clone 仍会复现，属于把缺陷留给下一个人。

### TS-040 · 远程对象下载在「读到一半」断流时裸抛 IOException，半截文件还留在临时目录 ｜ 中（不完整数据被当全量解析）｜ 2026-10-29 ｜ **已关闭**
- **现象**：实现 `ObjectStorage.download` 后审查发现两处不对称：`client.send(...)` 的 `IOException` 被翻译成「连接/超时」，但 `response.body().use { body.read(...) }` 阶段的 `IOException` 会以裸异常逃出工具边界；同时已写入临时目录的部分文件没有删除，调用方若自行 catch 会拿到半截 CSV。用本地 `HttpServer` 声明 `Content-Length: 1000` 只写 16 字节复现：不处理时要么抛裸 `IOException`，要么（不同实现）静默 EOF。
- **根因**：HTTP 响应体是**流**，`send()` 只等到响应头；长度不足或连接中断发生在读取阶段。原实现的 try/catch 只包了发送，且把「声明长度」只用于预检过大，没有核对读满。
- **修复位置**：`host/ObjectStorage.kt` 的 `download`——写文件循环整体包 `try/catch (IOException)`：删除未完成的临时文件并抛 `IllegalArgumentException("…下载中断（原因），不完整文件已丢弃（URI）")`；循环结束后再核对 `written != declared`（声明了长度却没读满），同样按中断处理并删文件。
- **预防机制**：①凡是「先声明长度、后流式读」的下载，必须同时处理「读抛异常」与「读没抛但没读满」两条路径；②不完整文件必须删除，绝不把部分内容交给解析器；③下载类测试要造「短响应」，只测 404/超时/正常 200 不够；④工具边界只允许 `IllegalArgumentException` 这类可解释错误，不允许传输层异常裸奔。
- **验证方法**：`NewFormatImportTest` 新增「下载中断——半截文件被删除，错误可解释」：stub 服务对 `/truncated.csv` 声明 1000 字节只写 16 字节，断言错误含「下载中断」且临时目录 `listFiles()` 为空；同一套件内 404/离线/S3 匿名与签名路径同跑。
- **已试过但失败的方案**：①只包 `client.send`（最初的实现）——读阶段异常裸抛，工具回包变成栈追踪；②只用 `Content-Length` 预检——只能挡「过大」，挡不了「过小/断流」；③相信所有 HTTP 实现对短响应都会抛 `IOException`——收尾行为随实现不同，可能静默 EOF 返回 -1，必须自己核对字节数。

### TS-039 · JSONL/编码回执三处静默：空行统计恒 0、BOM 未剥离、同键 notice 互相覆盖 ｜ 中（回执说谎）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①`JsonlSampler` 的 `blankLines` 在测试里恒为 0，而夹具明确含 3 个空行；②UTF-16LE（带 BOM）文件经 `TextEncoding.reader` 解码后，首列名变成 `\uFEFFid`，按列名取数全部落空；③JSONL 导入回执只剩「样本口径」一条 notice，编码探测与抽样说明被第二次 `put("notice", …)` 覆盖。
- **根因**：①空行在 `scan()` 回调之前就被跳过，负责累加 `blankLines` 的分支永远走不到（统计字段放错了层）；②`InputStreamReader` 不会自动剥 BOM，BOM 只是被当成普通字符交给上层；③`buildJsonObject` 同键后写覆盖先写，两段说明各写各的。
- **修复位置**：`core/jsonl/JsonlSampler.kt` 让 `scan()` 返回 `ScanStats(rows, blankLines)` 并删掉死变量；`core/io/TextEncoding.kt` 在 `bomBytes > 0` 时 `mark(1)/read()/reset()` 跳过 BOM；`host/ImportFileTool.kt` 把编码、抽样与坏行提示合并成一个 `jsonlNote` 再写入。
- **预防机制**：①回执里的统计字段必须在夹具上做**非零断言**（0 既可能是真值也可能是 bug）；②BOM/编码类测试要断言「首列名」而不是只断言「能读出来」，乱码/前缀只有在结构断言下才暴露；③同一个 JSON 对象的一类说明只写一次，多来源先合并——顺序救不了覆盖；④「解释性回包」的每个字段都要有一条测试证明它会出现在最终回包，而不是证明它被计算过。
- **验证方法**：`JsonlSamplerTest` 9 例（含空行 3 且 `rowNumbers=[1,3]`）、`core/TextEncodingTest` 6 例（UTF-16LE BOM 且首列名正确）、`host/NewFormatImportTest` 的 JSONL 大文件例断言 `encoding.name/reason` 与 `schema.columns` 同时在场；全量 `:core:test`/`:host:test` 绿。
- **已试过但失败的方案**：①在 CSV 解析层统一剥 BOM——JSONL 走的是另一条读取链路，且 BOM 是字节层事实，越晚处理越容易漏；②在 `scan()` 的回调里累加空行——回调根本收不到空行，统计仍是 0；③让两处 notice 靠调用顺序「最后一条赢」——被覆盖的恰恰是更重要的口径说明；④把 BOM 当普通字符再在列名上 trim——会把合法列名里的零宽字符误删，且只修了列名、没修首行内容。

### TS-038 · 官方 gold CSV 不能喂给自家 `Csv`：trim、列类型与 `condition_cols` 三处口径都不同 ｜ 中（外部基准假失败/假通过）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①Spider 子集的文本列带尾随空格时，用核心 `Csv` 读 gold 与预测会先把空格吃掉，`"North "` 与 `"North"` 被判相等，而官方比较器判不等；②全整数列被读成浮点后打印成 `12.0`，与 gold 的 `12` 逐字比较失败；③带引号的空串 `""` 与缺失列在官方口径里都算 NaN，自家读入器却一个当地字符串、一个当缺少列；④`condition_cols` 写成「只比较某几列」的直觉实现后，多 gold 的题全部误判。
- **根因**：核心 `Csv` 是**产品导入解析器**，trim 与宽松类型化是给报告链路用的；官方 gold 由 pandas `read_csv` 生成，口径是「保留空格、按列推断 dtype、`""`→NaN」；官方 `compare_pandas_table` 的 `condition_cols` 语义是「这份 gold 的每列去匹配预测的某一列（0 基、空=全列）」而不是「只取预测的这几列」，`ignore_order` 还要求按官方排序键先排序再比。
- **修复位置**：`bench/src/main/kotlin/.../GoldComparator.kt` 内自带最小读入器（**不 trim**、引号空串→NaN、全整数列→Int、含小数或缺失→Double、混合→文本、空行跳过），比较逻辑逐条移植官方 `compare_multi`：每份 gold 的每列按 `condition_cols` 找预测列、等长、NaN 归一 0、数值 `isclose(1e-9, 1e-2)`、整数严格相等、文本逐字、`ignore_order` 按官方排序键；manifest 逐题记录 `condition_cols`/`ignore_order`/多 gold。
- **预防机制**：①移植外部评分器前先读官方实现并写「口径清单」，不要用「看起来一样」的自家组件；②凡是与外部 gold 比对的路径，读入器必须独立于产品解析器——**产品口径可以为用户宽松，评分口径必须与官方一致**；③测试必须覆盖尾随空格、`""` vs 缺失、整数与浮点、多 gold 与逐 gold 条件列；④换题/换数据先跑单题探针，别等整套再猜哪条口径错了。
- **验证方法**：`GoldComparatorTest` **10 例**（浮点容差 / 整数严格 / 缺失 vs 空串 / 多余预测列 / `condition_cols` / `ignore_order` / 多 gold + 逐 gold 条件列 / pandas 列类型 / 尾随空格 / 长度不符）；有数据实跑 `:bench:externalBench` **49/49 PASS**。
- **已试过但失败的方案**：①给核心 `Csv` 加 `trim=false` 开关——会改动产品导入语义，影响所有报告链路的既有行为，风险外溢；②在 bench 里用 Python/pandas 调官方脚本——bench 要求纯 JVM、离线可跑，且等于用另一个进程自证；③把 gold CSV 预清洗成自家格式——改了官方 gold 就不再是「官方基准」，分数失去可比性。

### TS-037 · 依赖校验元数据在「热缓存」里生成，Docker 冷构建当场失败 ｜ 高（构建假绿 / 供应链门禁漏产物）｜ 2026-10-29 ｜ **已关闭**
- **现象**：`verification-metadata.xml` 用 `--write-verification-metadata sha256` 生成后，本地 `--offline` 全量测试、`:bench:test`、`:host:installDist` 全部绿；同仓 Docker 构建（builder 阶段空 `GRADLE_USER_HOME`，依赖校验开启）在配置期失败：`Dependency verification failed for configuration ':classpath' — One artifact failed verification: kotlinx-coroutines-bom-1.6.4.pom`。
- **根因**：元数据在**已预热**的 `GRADLE_USER_HOME` 上生成——Gradle 脚本编译（buildscript classpath）所需的 `kotlinx-coroutines-bom:1.6.4` 早已在缓存里、不会触发「新下载」，`--write` 只记录本次实际解析/下载的产物；冷环境第一次解析它时校验清单里没有，直接拒绝。温缓存构建的成功恰恰**证明不了**清单完整。
- **修复位置**：`gradle/verification-metadata.xml` 用全新 `GRADLE_USER_HOME`（临时目录）直接调用发行版 `gradle` 重新生成，再补跑 `-Pcoverage jacocoTestReport` 记录 JaCoCo 0.8.12 与 org.ow2.asm 全链；最终 **70 组件 / 130 产物**，新增恰好是 1.6.4 BOM。之后 Docker 冷缓存构建通过。
- **预防机制**：①校验清单必须在**与 CI/镜像同等的冷环境**生成（空 `GRADLE_USER_HOME`，或干脆在 Docker builder 里生成）；②新增插件、可选工具链（如 `-Pcoverage` 的 JaCoCo agent）后必须重录，并至少跑一次冷构建验收；③「本地全绿」不是供应链门禁的验收标准——**空缓存能构建**才是；④把冷构建纳入发布前检查，而不是等镜像构建失败才发现。
- **验证方法**：Docker 多阶段构建在空 Gradle 缓存 + 依赖校验开启下成功（builder 内 `gradle --no-daemon :host:installDist`），镜像 manifest list 记录在案；本地 `./gradlew --offline :bench:test :host:installDist` 21 tasks 成功；`./gradlew --offline :core:test --rerun-tasks -Pcoverage` 在元数据生效下通过。
- **已试过但失败的方案**：①只重跑本地构建再 `--write` 一次——温缓存永远解析不到那条 BOM，重复多少次都漏；②手工往 XML 里抄 BOM 的 SHA-256——不知道它还会带哪些传递产物与 classifier，手抄等于赌；③把校验策略设为 `lenient` 或关闭——门禁形同虚设，且不会有人再回来看清单缺了什么。

### TS-036 · JWT 鉴权三连坑：`exp/nbf` 单位、算法混淆、`WWW-Authenticate` 里的中文 ｜ 高（鉴权假阳 / 客户端无法续期）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①桩 AS 签发 `exp` 为秒级时间戳，资源服务器用毫秒比较，合法 token 一律判「已过期」；把比较改成毫秒后，手工构造的秒级 token 又变成「永不过期」。②客户端收到 401 后不知道要带什么 scope：响应头里的 `WWW-Authenticate` 只剩 `Bearer error="invalid_token"`，后面的 `scope="reports:read"` 与 `resource_metadata` 都被吞掉。③用非对称公钥验签时，攻击者把 `alg` 改成 `HS256` 并把公钥当 HMAC 密钥即可伪造；改成 `none` 则完全跳过签名。
- **根因**：①RFC 7519 的 `exp/nbf/iat` 是 **NumericDate（秒）**，而 JVM 的 `System.currentTimeMillis()` 是毫秒——两个单位混用不会报错，只会让判断整体偏移 1000 倍；②HTTP 头按 ISO-8859-1 传输，中文原因（「令牌已过期」）被截断后把后续 ASCII 参数一起吞掉；③只验签名不限制算法，等于让令牌自己声明用哪种算法验证。
- **修复位置**：`data/OAuthResourceServer.kt` 统一把 `exp/nbf/iat` 当秒并与 `epochSecond` 比较，允许 60s 时钟偏移；签名验证先固定 `RS256` 白名单，`alg=none`/`HS256`/未知算法直接拒绝，`kid` 未知时限频刷新 JWKS（5 分钟缓存 + 15 秒最小刷新间隔）；`data/McpBridge.kt` 的 `WWW-Authenticate` 只放 ASCII 的 `error`/`scope`/`resource_metadata`，中文原因移入 JSON body。
- **预防机制**：①所有时间声明在**入口**换成统一单位（秒），比较前不做隐式换算；②HTTP 头只允许 ASCII，任何给人看的原因都进 body——这条对 `Warning`、`Retry-After` 之外的扩展头同样适用；③验签函数必须显式接收「允许的算法集合」，不接受令牌自报算法；④401 响应必须同时能让客户端知道「怎么续期」（scope + 元数据地址），否则重试只是重复失败。
- **验证方法**：`OAuthResourceServerTest` 7 例——真 RSA-2048 桩 AS 签真 JWT；11 项拒绝矩阵（过期 / `nbf` 未生效 / iss 不符 / aud 不符 / 缺 aud / 缺 exp / `alg=none` / `HS256` / 未知 kid / 篡改载荷 / 垃圾串）；作用域不足 403；JWKS 缓存与限频刷新计数；部署策略三分支（回环不启用 / 远程未配回退静态 token / 远程配了启用）；HTTP 端到端 401 challenge、元数据公开、静态 token 失效、合法 JWT 可用、`/events` 不放宽。
- **已试过但失败的方案**：①在 `WWW-Authenticate` 里写中文原因——HTTP 客户端直接丢弃后续参数，等于把 scope 也一起删了；②只把 `exp` 当「大于当前时间即可」而不校验 `nbf/iat`——重放窗口与预签发攻击都挡不住；③用 JWKS 每次请求现拉——无网/IdP 抖动时全体 401，且给 IdP 造成无谓压力；固定 5 分钟缓存 + 未知 kid 限频刷新才同时满足可用性与密钥轮换。

### TS-035 · 指标口径三连坑：裸表达式与聚合写法被判成两个口径；指标值放错位置就不算数；定义里的常量会混进数字白名单 ｜ 中（错误拒收 / 门禁假阳 / 白名单膨胀）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①内置「销售额」写作裸表达式 `销售额` + `sum`，用户定义 `sum(销售额)`，两者语义相同，但 `MetricStore.upsert` 报「口径冲突」拒收；②把指标口径段放在 brief 的 `<allowed_numbers>` 之后或样本明细之后，`MetricEngineTest` 里指标值能写进摘要，但报告引用时 `verifyReport` 仍判未溯源；③直接把 `MetricDef.expression` 与自检边界写进 brief 后，`100`、`-100`、`1000` 这类定义常量出现在 `<allowed_numbers>` 里，模型可以凭空引用与数据无关的数字。
- **根因**：①口径签名最初直接用定义里的原文表达式比较，`销售额` 与 `sum(销售额)` 字面不同；②`verifyReport` 的白名单是从 brief 中 `前 N 行样本：` 之前的文本正则提取的，写在其后的数字不算「摘要里有」；③数字白名单不区分「统计结果」与「定义文字」，凡是 brief 里的数字都会授权。
- **修复位置**：`core/semantic/MetricEngine.kt` 的 `signature` 先按 `agg` 把裸表达式包装成完整聚合式再比较（`销售额`+`sum` 与 `sum(销售额)` 同签名）；`core/brief/DatasetBrief.kt` 把 `metricLayerBlock` 插在 `statsText` 生成之后、`allowedNumbersBlock` 与样本明细之前；`core/brief/MetricBrief.kt` 只输出「指标名：数值 单位」，不输出表达式、定义、测试边界与跳过原因里的数字。
- **预防机制**：①口径比较必须用**编译后**的形式，而不是用户写法；凡是「多入口可写同一语义」的模型，比较键要在规范化之后生成；②新增数字进入 brief 时先问「它在样本明细之前吗、它会被白名单扫到吗」，再用「引用它报告能否过闸」的测试兜底；③往摘要注入任何定义性文本前，先列出其中的数字会不会被当成数据授权——**定义是给人看的，数字是给校验器看的，两者不能混流**。
- **验证方法**：`core/MetricEngineTest` 19 例（含同名同口径重复定义被忽略、指标值在 `<allowed_numbers>` 中被放行、无指标时 brief 逐字节不变）；`data/MetricStoreTest` 9 例（同签名拒收为「已存在同口径」而非「口径冲突」）；`host/MetricToolsTest` 9 例（报告提示词含「销售额：2,900 元」且指标段在样本明细之前、非销售数据不出现空块）。
- **已试过但失败的方案**：①按原始表达式比较口径，再为裸表达式单独写一套等价判断（等价判断本身就要实现聚合包装逻辑，等于把编译器写两遍）；②把指标值放进 `<semantic_layer>` 注入块（该块在 brief 之外，数字永远不进白名单，报告引用必被门禁退稿）；③把表达式写进摘要让模型「理解口径」（模型会复述公式，公式里的 `*100` 被当作可引用数字，白名单失去意义）。

### TS-034 · Python 沙箱「加固后仍漏」：用户 `print` 污染协议 stdout；stderr 上限把首块整块丢掉 ｜ 中（协议解析失败 / 错误信息为空）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①给 runner 加导入白名单后，`print('噪声')` 的用户代码把文字写进 stdout，宿主按单行 JSON 解析直接失败；②新增的 `OutputCapture` 上限测试：`cap=16`、输入 100 字节，`overflow=true` 但 `text()` 为空——真实场景下 Python traceback 首块就超限时，宿主拿到的错误信息是空的。
- **根因**：①`exec` 里的 `print` 写的是进程级 `sys.stdout`，与 runner 最后写结果用的是同一个流；②`drain` 用「累计量 ≤ cap 才整块写」判断，单次 `read` 返回的块大于剩余额度时整块被丢弃。
- **修复位置**：`data/src/main/resources/sandbox/safe_runner.py` 在 `exec` 期间把 `sys.stdout` 指向 `sys.stderr`，结束后恢复并只把结果 JSON 写到真实 stdout；`host/PythonCompute.kt` 的 `OutputCapture.drain` 改为按剩余额度 `minOf(n, remaining)` **部分写入**，只有超出部分标记 `overflow`。
- **预防机制**：①「代码执行」类子进程的 stdout 是**协议通道**，用户输出必须改道——不能假设用户不会 print；②有界收集器要按字节额度部分保留，不能按块整取整弃；③错误信息也是产物：截断要保留可诊断的前缀，而不是保留零字节。
- **验证方法**：`host/PythonComputeToolTest` ⑨（print 噪声 + result=42 仍解析成功）、⑩（`OutputCapture(16)` 保留 16 字节且 overflow=true）；全量 `:host:test` 绿。
- **已试过但失败的方案**：①只在宿主侧取 stderr 的最后 N 字节（流式读取时无法回头，且大输出仍占内存）；②让 runner 捕获 `print` 并重定向到内存缓冲（用户仍可直接写 `sys.__stdout__`，且缓冲无上限）；③提高 cap 上限（把「有界」变成「更大但有界」，OOM 风险不变）。

### TS-033 · 「真 XLSX」的三个隐性坑：工作表名 / 首行宽度 / ZIP 时间戳 ｜ 中（导出不可用或不可复核）｜ 2026-10-29 ｜ **已关闭**
- **现象**：①直接拿章节标题当工作表名时，含 `[ ] : * ? / \` 或超过 31 字符的名字会让 Excel 报文件损坏；②导出的「报告概要」表用自家 `XlsxParser` 回读只剩一列（标题行只有 1 个单元格，正文行有 3 个）；③同一输入两次导出字节不一致，确定性测试失败。
- **根因**：①Excel 对 sheet 名有硬限制且大小写不敏感重名；②`XlsxParser` 以**首个非空行**为表头并以其宽度定义表宽，标题行只有 1 格时正文被截断；③`ZipEntry` 默认写入当前时间戳。
- **修复位置**：`host/XlsxExporter.kt`：`uniqueSheetName` 替换非法字符、去首尾撇号、截到 31 字符、大小写不敏感去重加 `(2)`；概要页标题行补齐到 3 个单元格（与表头同宽）；`writeEntry` 固定 `entry.time = 315532800000L`（1980-01-01）。`data/XlsxParser.kt` 的 sheet 文件排序改为按数字（`sheet10` 不再排到 `sheet2` 前面）。
- **预防机制**：①写 OOXML 前先把「Excel 的硬限制」列成清单（sheet 名、单元格 32767 字符、非法控制字符），逐项在写入层处理；②**自写自读**是最便宜的验收：用自家 parser 回读导出的每一张表，宽/列/行都要对得上；③确定性产物的时间戳、随机 id、map 序都要显式固定，测试要断言「两次导出字节相等」。
- **验证方法**：`host/ExportToolTest` 的 XLSX 用例——ZIP 条目齐全、每个 XML 可被 `DocumentBuilder` 解析、`parseXlsx` 回读「区域销售」列/行、多表名单与文本表回读、100 字符表名去重、两次 `exportToBytes` 逐字节相等；全量 `:host:test` 绿。
- **已试过但失败的方案**：①只靠 `sheet1.xml` 名字不写 `workbook.xml`（Excel 打开时无表名，LibreOffice 也报错）；②改 `XlsxParser` 为「按最大行宽定表宽」（会改变所有既有 xlsx 导入行为，超出本任务范围，留作后续解析器升级）；③用 Apache POI（Android 运行时缺 StAX，且为一个 ZIP+XML 的活引入 8MB 依赖，见 `XlsxParser` 文件头）。

### TS-032 · 给 AgentTool 接口加默认属性后，5 条既有工具运行期 `AbstractMethodError` ｜ 高（契约层崩溃）｜ 2026-10-29 ｜ **已关闭**
- **现象**：T-053 给 `AgentTool` 增加 `readOnly`/`destructive`/`openWorld`/`annotations` 默认属性后，`McpToolContractTest` 8 例中 6 例在 `toolsCatalog` 处抛 `java.lang.AbstractMethodError: Receiver class com.stragent.host.LargeCsvAggregateToolKt$largeCsvAggregateTool$1 does not define or inherit an implementation of the resolved method 'abstract JsonObject getAnnotations()'`。`javap` 确认接口有抽象 getter，实现类没有对应方法。
- **根因**：JVM default 模式关闭时（本项目 Kotlin 配置），接口里带方法体的属性会编译成「抽象 getter + `DefaultImpls` 静态实现」；实现类在编译时生成桥接 getter。增量构建只重编了变化的 `str-agent` 与被改动的 host 文件，`LargeCsvAggregateTool` 等**未改动**的实现类仍沿用旧字节码——Gradle 报 `:host:compileKotlin UP-TO-DATE`，问题被掩盖到运行期。
- **修复位置**：`./gradlew --offline :host:compileKotlin --rerun-tasks` 全量重编 host（`javap` 复核实现类已有 `getAnnotations()`）；不改接口设计，也不把默认值复制到每个实现。
- **预防机制**：①**给跨模块接口加带方法体的成员后，必须全量重编所有实现方模块**（`--rerun-tasks` 或 `clean`），不能相信 `UP-TO-DATE`；②新增接口成员的验收包括「运行期调用」而不只是「编译通过」——契约测试正是这样暴露的；③接口默认实现适合做元数据默认值，但要知道它依赖桥接方法，二进制兼容性不是自动的。
- **验证方法**：`:host:test --tests "com.stragent.host.McpToolContractTest"` 8/8 绿；随后全量 `:host:test` 194 例 0 失败；`javap -p` 逐个抽查工具实现类含 `getAnnotations()`/`getReadOnly()` 桥接。
- **已试过但失败的方案**：①只重跑 `:host:test`（测试任务依赖的 compile 仍 UP-TO-DATE，错误照旧）；②删掉接口默认体、要求每个实现显式覆写（44 条工具×4 个属性，样板代码爆炸且新工具容易漏）；③把 `annotations` 改成扩展函数在目录层计算（无法按工具覆写 `openWorld`/`destructive`，失去逐工具语义）。

### TS-031 · 白名单收紧后，「第 15 章」的章节号变成未溯源数字，门禁多花一次修订 ｜ 中（门禁假阳）｜ 2026-10-29 ｜ **已关闭**
- **现象**：T-051 把摘要白名单改为「自然值」口径后，`OrchestrationTest` 的分章用例从 17 次 LLM 调用变成 18 次——门禁对 16 章假稿判出硬伤、触发一轮修订。逐句探针定位到唯一被报的数字是 `第15章内容。` 里的 15；`第2章`、`第3季度`、`第15章` 里的其它序号都不报。干净语料与 6 类对抗集全绿，只有这一处。
- **根因**：旧白名单把摘要里的 `15%` 存成裸数 15，于是「第 15 章」的 15 被**偶然**背书；T-051 改为自然值（`15%` → 0.15）后，这层假背书消失，暴露出结构性豁免的真实缺口——旧 `isStructural` 只给 0/1 开了「第」前缀豁免，2 以上的序数一律当数据主张。
- **修复位置**：`core/verify/VerifyCore.kt` 的 `isStructural`：非公式行里，数字紧跟在「第」之后即视为序数定位（`第 15 章` / `第 3 季度` / `第 2 名`）直接豁免；公式行沿用 0/1 的规矩不豁免（操作数必须各自有依据）。
- **预防机制**：①豁免要按**语义类别**（序数/年份/编号）立项，不是给某个具体数字打补丁；②删掉一层「偶然背书」后必须重跑门禁链路，假阳性会在远端消费一次受限资源（这里是修订调用）；③序数豁免只放行序数本身——同一行的数据主张照旧逐个溯源，且不得扩成「量词后缀全豁免」（`888 行` 会借机逃逸）。
- **验证方法**：`AdversarialVerifyTest` 新增负控「序数豁免只放行序数本身」（`第 3 名…888,888 元` 只报 888,888、不报 3；`见第 15 章` 全绿；`isStructural("3", 公式行, true)` 为 false）；干净语料追加 `见第 15 章` / `第 3 季度` / `第 2 名`；`OrchestrationTest` 分章用例恢复「每章一次 + 一次语义审查」的调用数断言；`scripts/mutation-verify.py` 从 24 个变异体扩到 **26 个**（新增「公式行序数也豁免」「序数不再豁免」两项），全量杀死率见 D4 P-081。
- **已试过但失败的方案**：①把「第」前缀豁免继续约束在 0/1（`第15章` 仍触发修订，真实报告里「第 3 季度」这类常用表述同样会误报）；②顺手把「后面跟量词」对全部整数放开（`East 有 888 行` 变成结构性数字，编造行数直接逃逸）；③改测试的假输出去掉数字（把真实误报藏起来，门禁的调用计数断言失去意义）；④恢复旧百分比白名单让 15 重新被 `15%` 背书（`0.5%` 借 `50.0%` 洗白的同类串档问题会一起回来）。

### TS-030 · 算式校验扩到加减乘后，「正确算式反被判错」与「精确阈值放行系统性回归」 ｜ 高（门禁假阳/假阴）｜ 2026-10-29 ｜ **已关闭**
- **现象**：三处连锁症状。①`A + B + C = D` 这类正确链式算式被判「算不通」——旧实现用相邻两数的除法正则，把 `B + C` 当成独立算式再与 `A` 无关；②`0.5%` 被摘要里的 `50.0%` 放行（两者裸数都是 0.5 / 50，白名单按裸数比）；③干净语料突然出现 15/272 假阳性，全部是「算式结果未溯源」，原因是等号后文本以空格开头、`^($EXPR)` 解析不到结果，导致正确结果永远不被授权。另有变异测试暴露：干净语料按 ≤2% 门槛放行了「中文数字解析错位」造成的 5 例系统性误报（1.6%），测试显示全绿。
- **根因**：①按「相邻运算符」切分而不是按位置解析操作数/运算符交替；②白名单存的是裸数，没有「百分比按实际值」的语义；③算式结果的解析从 `^` 起锚但没吃掉前导空白；④验收门槛（≤2%）被误用成「允许接近上限」——对**手工核对过的干净语料**，任何系统性误报都是实现缺陷，不是噪声。
- **修复位置**：`core/verify/VerifyCore.kt`——`CHAIN_LHS`（多操作数链式）+ `parseChain`（位置推进）+ `evaluateChain`（先乘除后加减）+ `EXPR_HEAD = "^\\s*($EXPR)"`；`extractNaturalNumbers` 先收中文百分比/金额再收阿拉伯数字并做区间去重；`core/verify/VerifyReport.kt`——`briefNatural` 只按自然值建白名单（`50.6%` → `0.506`），`hitsBriefToken` 走自然值，算式结果仅在算式正确且操作数全部有依据时授权。
- **预防机制**：①`0.5%` 与 `50.0%` 是两个值，白名单不做「裸数互认」；②链式解析必须有正确算式与错误算式两侧负控（只测错不测对，会把「永远报错」当能力）；③每个豁免（0/1、格式词、假设句、结构性数字）都要有正反两侧负控；④干净语料的断言写 0 误报，不写「≤2%」——2% 是任务验收上限，不是实现可接受的水平；⑤变异测试的锚点必须唯一、可编译，且变异要打到**行为**（`formula`/`unsourced` 分流）而不是只改标签。
- **验证方法**：`AdversarialVerifyTest` 15 例——6 类扰动各 ≥50 例（同形换值 / 精度拔高 / 算式洗白 / 算术算错 / 中文数字与百分比造假 / 豁免伪装），召回阈值 95%；干净语料 312 例 0 误报；8 个负控（加减乘、链式优先级、中文与百分比互认、百分比不串档、算式不洗白、0/1 语境、格式词、假设句）。`scripts/mutation-verify.py` 24 个变异体（TS-031 后扩为 16 例 / 327 例 / 9 负控 / 26 变异体；杀死率见 D4 P-081）。
- **已试过但失败的方案**：①把容差放宽到「两位小数」让链式算式过——错值也被放行；②把 `0.5%` 同时按 0.5 和 50 两个方向加白名单——串档更严重；③用 `EXPR` 对整行 `findAll` 再两两配对——把等号右侧的结果当成操作数重复计入；④中文数字用逐字符 `toIntOrNull` 拼——十/百/万/亿 全失效；⑤用 `--tests` 只看「有没有红」而不看「哪些用例红」——5 例集中在同一语法形态时，2% 门槛会整批放行。

### TS-029 · 断点「续上了旧任务」：只按文件/阶段名续跑会把上一份数据接过来 ｜ 高（数据串台）｜ 2026-10-28 ｜ **已关闭**
- **现象**：长报告跑到一半进程重启，此前所有轮次（消息、发现、计划、token）全部丢失，只能从头再付一遍；编辑部单条记者线失败会让整社回落经典，已完成的采访白做。给断点加「按 stage 文件名读取」的最初设想更危险：同名 stage 会在换数据/换模型/改提示词后继续用旧状态，报告把上一份数据的发现当成本次证据。
- **根因**：执行状态全在内存，没有可续载体；同时断点的**身份**不能由文件名或时间决定——它必须由「这次任务是什么」决定。原生与文本两套消息序列不可互换，续跑若按当前端点能力重选协议，会把半截文本会话塞进 `tool_calls` 历史（或反之）。
- **修复位置**：新增 `str-agent/AgentCheckpoint.kt`（`AgentCheckpointStore` / `AgentRunCheckpoints` / `AgentCheckpoint` / `AgentCheckpointCodec`）：`runKey` 哈希数据集**内容**（列名/类型/逐单元格，**不含 `importedAt`**）+ 插件清单 + 报告类型 + 目标篇幅；阶段文件用 `sha256(stage)[:32].json`；`AgentLoop.run` 校验阶段签名（模型/插件/提示词/工具/温度/步数/harness 契约/任务文本）且**沿用已落盘的协议模式**；`EditorialDept` 各阶段独立断点并 `keepOnFinish=true`；`AgentIntegratedOrchestrator` 成功过门禁或回落经典后 `clearAll()`，取消保留状态。
- **预防机制**：①幂等键用内容哈希，不用路径/时间/自增 id；②续跑前必须校验「这次任务是否还是上次那个任务」，签名不符就作废并删除；③协议模式跟着落盘状态走，不按当前开关重新猜；④完成态与未完成态分开编码，完成态回放不重打模型；⑤交付成功必须清理，否则改规则后会回放旧稿（这是断点机制最容易留下的隐患）；⑥断点是增强不是依赖——落盘失败不得打断报告。
- **验证方法**：`AgentCheckpointTest` 10 例（原子写/损坏删除/runKey 稳定性与换代/新 store 实例续跑不重打模型也不重跑工具/完成态回放零调用/签名不符从头开始/取消保留状态/文本状态不被原生协议抢走/原生 `tool_calls` 续跑/端点不再支持 tools 时状态作废）；`EditorialDeptCheckpointTest` 2 例（单 beat 失败仍出稿且 gaps/coverage 在场；主笔失败后重跑，选题会与记者线回放零调用）；`AgentCheckpointWiringTest` 1 例（门禁期间断点在场，`generateInsight` 返回后目录清空）。
- **已试过但失败的方案**：①只序列化 `messages`（plan/findings/charts/缓存/token 全丢，续跑会重跑工具或写出缺发现的报告）；②只在 `finish` 时落盘（崩溃发生在 finish 前，等于没有断点）；③按「数据集名 + 报告类型」做键（同名不同内容的 CSV 会串台；改提示词/模型也不会换代）；④用 stage 原名当文件名（章节号/条线名可能含非法字符，且把任务内容暴露在路径里）；⑤取消时清理断点（取消是用户意图，不是失败；清理会让下次重启从头付费）；⑥完成态永久保留（模型/规则变化后回放旧稿，且磁盘无界增长；改为签名校验 + 交付后统一清理）。

### TS-028 · 原生 tools 回落时留下 `role:"tool"` 历史：第二次请求继续 400，整份报告失败 ｜ 中（回落路径假绿）｜ 2026-10-28 ｜ **已关闭**
- **现象**：桩测试复现的回落陷阱——若只删 `tools` 字段、保留原生历史，第二次纯文本请求会因消息形状非法继续 400；只看「已回落」标志会以为救回来了，实际报告直接失败。首轮没有工具历史时这条路径不会暴露，一旦未来在会话中途回落就会踩中。
- **根因**：`tools` / `tool_choice` / assistant 的 `tool_calls` / `role:"tool"` + `tool_call_id` 是**同一组协议契约**：剥掉一半（只删 `tools` 字段），剩下的消息形状对纯文本端点非法。文本循环本来就不消费这些消息——它们只属于原生协议。
- **修复位置**：`data/HttpLlmClient.kt` 的 `chatTools` 回落分支 `messages.filter { it.role != "tool" && it.toolCalls.isEmpty() }`；`str-agent/AgentLoop.kt` 收到 `native=false` 后把首轮纯文本回复与 token **primed** 进 `runText`，此后只使用纯文本历史，不重打首轮。
- **预防机制**：①回落按「协议契约」整体剥离，不是只删报文字段；②回落必须有端到端测试（断言第二次请求的消息形状），不能只断言异常被捕获；③回落成本显式记录（可能多付一次调用），并在文档里写清「只在首轮回落」。
- **验证方法**：`data/HttpLlmClientToolsTest` ②/②b（两次请求；第二次无 `tools`/`tool_choice`/`response_format`，且带 `role:"tool"`/`tool_calls` 的历史被整条剥离、`native=false`、token 为首轮+回落之和）；`str-agent/AgentNativeLoopTest` 回落用例（不额外调用、primed 回复进入文本修复提示、token 25 = 20+5）。
- **已试过但失败的方案**：①只删 `tools` 字段（消息仍带 `role:"tool"`，继续 400）；②把 tool 消息改写成 `user` 文本（伪造成用户发言，模型会把工具结果当用户主张，破坏「数字来自工具结果」的溯源语义）；③回落时整段对话从头重发（丢掉已付费首轮回复，多付一次且可能得到不同答案）；④端点 400 就整份报告失败（工具是增强，不该让报告失败）。

### TS-027 · 编辑部并行后进度「静默消失」：ThreadLocal 不跟着协程走 ｜ 高（可观测性假绿）｜ 2026-10-28 ｜ **已关闭**
- **现象**：classic 单线生成时 MCP 客户端能收到阶段/步骤进度；切到 editorial 后，主编选题会阶段还有进度，进入「记者并行采访」后客户端长时间无更新，直到最终结果帧。单测里 `ProgressBus.emit` 有订阅者、`with` 也包住了整次调用，代码看不出问题。
- **根因**：`ProgressBus` 用 ThreadLocal 保存处理器；`EditorialDept` 把 6 条记者条线 `async(Dispatchers.IO)` 到别的线程，那些线程的 ThreadLocal 是空的——`emit` 静默空转。「进度是增强」的纪律把它变成了「丢了也不报错」，而 p95 测试只测 `initialize`，覆盖不到这条路径。
- **修复位置**：`str-agent/ProgressBus.kt` 增 `Element : ThreadContextElement` 与 `asContextElement()`/`current()`；`EditorialDept.kt` 记者协程改 `async(Dispatchers.IO + ProgressBus.asContextElement())`。同步链路仍走 `with()`，旧路径保留可回滚。
- **预防机制**：①跨线程/协程传递「调用作用域」的状态不能用裸 ThreadLocal——要么显式传参，要么协程上下文元素；②「增强」通道必须有送达率测试，否则静默丢失永远发现不了；③负控必测（不挂元素送达 0 条，挂元素 100 条全达）。
- **验证方法**：`str-agent/ProgressBusContextTest` 4 例（100 条跨线程全送达、负控 0 条、`with` 嵌套恢复、双协程各挂各的元素不串台）；`EditorialDeptTest` +1 例（6 条线并行，`record_finding` 进度 6/6 送达且来自非调用线程）。
- **已试过但失败的方案**：①只在 `emit` 里加丢弃日志（看得到丢，但进度仍到不了客户端）；②给 `EditorialDept` 逐层传 `onStep` 参数（要穿透 `AgentLoop` 到工具层，签名污染大，引擎深处仍会丢）；③用全局单例订阅者替代 ThreadLocal（并发请求的进度会串台，重走 T-045 会话隔离的老路）；④把 `Dispatchers.IO` 换成同线程串行（修了进度、毁了并行，编辑部耗时翻倍）。

### TS-026 · DuckDB JDBC 的 `setQueryTimeout` / `setMaxRows` 是空实现：设了参数不等于有护栏 ｜ 高（防护假绿）｜ 2026-10-28 ｜ **已关闭**
- **现象**：按 JDBC 标准在 `Statement` 上设 5s 超时与 5 万行上限后，`range(100000000) CROSS JOIN range(1000)` 仍跑几十秒不返回；`SELECT * FROM range(120000)` 仍返回 12 万行。参数读回来「已设置」，单看代码会以为 T-047 已完成。
- **根因**：`duckdb_jdbc 1.4.5.0` 的 `setQueryTimeout` 只把值存进字段、不参与执行；`setMaxRows`/`setLargeMaxRows` 在执行时不被应用（javap 反编译 + 运行探针双重确认）。JDBC 标准允许驱动「尽力而为」，不能把标准接口当成护栏证据。
- **修复位置**：`host/DatabaseTool.kt` 的 `DatabaseMetadataScanner.executeQuery` 改为三层——① SQL 包成 `SELECT * FROM (\n…\n) stragent_bounded LIMIT 50001`（多取 1 行作截断探针）；② 读取循环最多 `maxRows` 行，命中探针即 `truncated=true`；③ `withQueryGuard` 设参数的同时起守护线程（daemon `stragent-sql-timeout`），到点 `Statement.cancel()`，把取消异常翻译为本地化 `SQLTimeoutException`；`sampleTable` 走同一护栏。
- **预防机制**：①**防护必须用「恶意输入真的被拦住」验收**，不是「参数已设置」；②驱动兼容性以运行探针为准，标准 API 语义不能想当然；③包装 SQL 时在子查询两侧留换行，避免行尾 `--` 注释吞掉右括号；④超时用 `cancel()` 而非 `Thread.interrupt`，实测 cancel 后连接仍可继续使用。
- **验证方法**：`SqlDefenseTest` 用 JDBC 动态代理捕获真实下发的 SQL 与参数（外层 LIMIT/maxRows/queryTimeout 逐项断言，含结尾 `-- comment` 变体）；真实 DuckDB `range(120000)` 截断为 50000 + `truncated=true` 且 <5s；`range(100000000) CROSS JOIN range(1000)` 以 1s 阈值抛 `SQLTimeoutException`（900ms–10s），随后同一连接查询正常；`FuzzTest` 轰炸后连接仍可用。
- **已试过但失败的方案**：①只设 `setQueryTimeout(5)`（DuckDB 完全忽略，查询跑到底）；②只设 `setMaxRows(50000)`（返回全量，堆照样爆）；③想用 `Thread.interrupt` 代替 `cancel()`（同步 JDBC 调用不响应中断）；④在原 SQL 结尾直接拼 `LIMIT n`（已有 LIMIT/ORDER BY/结尾注释时语义错或语法错，必须包外层子查询）；⑤去掉换行直接拼接（`-- comment` 吞掉右括号，语法错误）；⑥依赖 `setReadOnly`（DuckDB 抛 `SQLFeatureNotSupportedException`，AD-024 已记录）。

### TS-025 · 升级后旧客户端突然 401：弱 token 被一次性轮换，但没有任何迁移提示 ｜ 中（升级断连）｜ 2026-10-28 ｜ **已关闭**
- **现象**：从旧版本升级到 T-046 后，之前保存的 16 hex token 立即失效，客户端（含浏览器 `/ui?token=` 书签、脚本里写死的 Bearer）全部 401；而启动横幅只显示指纹，用户不知道发生了什么，容易误判为鉴权逻辑坏了。
- **根因**：T-046 把 token 源从 `kotlin.random.Random`（16 hex，弱随机）换成 `SecureRandom`（32 hex），并刻意让旧 token **一次性轮换**——否则弱 token 会长期有效，换随机源等于没换。轮换标记 `mcp.token.version=2` 保证之后不再动用户 token，但「什么情况下会轮换、怎么重取」只在代码里，没有面向使用者的提示。
- **修复位置**：`data/McpBridge.currentToken()` 只在「已存 token 是 16 hex 且版本标记不是 2」时轮换，轮换后写入新 token 与版本标记；`host/HostMain.kt` 启动横幅改为「鉴权已开启（指纹 xxxxxxxx；完整值用 `--token` 查看）」，不再打印全文；D6 补 `--token` 与 token 形制说明；本条记录升级后的正确动作。
- **预防机制**：①**凭据轮换必须可解释**——启动时只暴露指纹，但文档必须写清「何时会轮换、从哪取新值」；②版本标记落盘，轮换只发生一次，不允许每次启动都生成新 token（那会把「轮换」变成「随机失效」）；③客户端排障口径统一为「先跑 `--token` 对照指纹」，不先怀疑鉴权实现。
- **验证方法**：`data/CredentialHygieneTest` 覆盖「旧 16 hex → 首次调用轮换为 32 hex → 再次调用保持稳定」；`host/BannerSecurityTest` 源码级断言横幅只含 `tokenFingerprint`、`println` 不得插 token 变量；`McpBridgeTest` token 断言改为 32 hex。
- **已试过但失败的方案**：①保留旧 token 不轮换（弱随机源长期有效，等于没修 G-05）；②每次启动都重新生成（客户端每次重启全失效，比轮换更糟）；③启动横幅打印完整 token（应保留的排障便利，但泄露到日志/终端历史，与「日志不出现 token 全文」判据冲突）；④在 401 响应里回显「你该用新 token」（把凭据提示变成探测面，且 401 不能泄露任何有效信息）。

### TS-024 · brief 样本行数字「真实存在却判未溯源」；「千分位三位一组」拆分会制造更大的假数 ｜ 中（假阳性 / 假授权）｜ 2026-10-28 ｜ **已关闭**
- **现象**：T-037 回放时，s2 的 188 / 206、s4 的 22 / 11 都是 brief 样本 CSV 里真实存在的单值，却被 `verifyReport` 判为「未溯源」。
- **根因**：`extractNumbers` 的正则 `\d[\d,]*` 把整行裸 CSV（`460,3950,790,188,1120`）吞成一个巨大 token，单值不在 briefSet；同时 brief 的 `<allowed_numbers>` 只收统计文本，样本段本就是「看形态/样式」，逐值授权从来不是契约——门禁与提示词的放行范围不一致。
- **修复位置**：`core/verify/VerifyCore.kt` 新增 `citableBriefText`（在 `前 N 行样本：` 处截断）；`verifyReport` 与 `core/report/ReviewerAgent.buildAllowedNumbers` 共用；`extractNumbers` 保持旧口径；brief 文案未改（`BriefBaselineGate` 与 TS 基线做字节级对比，改文案即失败）。
- **预防机制**：①验证器的放行范围必须与提示词里的白名单措辞一致（单一契约）；②不要用「看起来更聪明」的 token 化修补契约问题；③改 brief 文案前先跑基线门，字节级基线不允许顺手改。
- **验证方法**：新增 `core/verify/CitableBriefTest` 4 例（样本段被排除、统计值放行、无样本段行为不变、审稿白名单同口径）；`ModelSubstituteSamplingTest` 8 份报告仍全过；全量 **630 例 0 失败**（96 XML）、bench **879/879 ALL PASS**。
- **已试过但失败的方案**：①把逗号改成 `(?:,\d{3}(?!\d))*` 拆千分位——`333,305,270` 这类全三位 CSV 行会被并成 333305270，比旧口径更危险，实测推演后撤销；②在 brief 样本段加「单值不得引用」文案——`BriefBaselineGate` 与 TS 基线字节级对比失败；③按段长混合（4 位/3 位）判断 CSV——全三位行如 `460,790,188` 仍与千分位同形；④只改 `verifyReport` 不改审稿白名单——同一份 brief 出现两套放行口径。

### TS-023 · 性能回归门「打印了 FAIL 却放行」；驻留内存口径混入待回收垃圾 ｜ 高（门禁假绿）｜ 2026-10-28 ｜ **已关闭**
- **现象**：`PerfRegression` 能算出 FAIL 并打印「性能回归 FAIL」横幅，但 `:bench:benchmark` 退出码仍是 0——CI 与「全过」的直觉都会被骗过。另一侧，`perf-baseline` 的驻留内存在同一台机器上两次实测 222MB / 277MB（基线 85MB），报出 2.61× / 3.26× 单调「阶跃退化」，看起来像真回归。
- **根因**：①`BenchMain` 的退出码只看评分卡 `card.ok`，`perfResult.ok` 算了但没接进 `System.exit`；②驻留内存是「读一次已用堆」的口径，解析结束后立刻量，量到的是**尚未回收的解析期垃圾**（`full` 仍强引用，不会被 GC），数值随 GC 时机抖动。
- **修复位置**：`bench/BenchMain.kt` 抽出 `internal fun shouldFail(scorecardOk, perfOk)` 并接入退出码（KDoc 注明「打印 FAIL 却放行比不检查更危险」）；`bench/suites/PerfBaseline.kt` 在读取驻留前显式 `gc()`（三轮 `System.gc()` + 短等待），口径变为「数据仍强引用、垃圾已回收后的堆增量」；`bench/baseline/perf-baseline.json` 按新口径重标定（369ms / 25MB / 289MB）；新增 `bench/GateExitTest` 4 例钉住退出码口径。
- **预防机制**：①门禁的「红」必须由**退出码**证明，不能只看日志——每个门禁配一次负向对照（故意造 FAIL，确认 exit 1）；②内存类指标先写清口径（何时 GC、谁还被强引用），再谈阈值；③基线只能在「无 FAIL」且显式请求更新时覆盖，禁止把退化值写成新基线。
- **验证方法**：负向对照——把基线耗时改成 1ms（当前约 369ms，ratio 远超 1.5）→ `:bench:benchmark` exit **1** 并打印 FAIL 横幅；恢复基线后 exit **0**、无 FAIL。`bench/GateExitTest` 4/4（perf 单独 FAIL、套件单独失败、两者皆失败、全过）、`PerfRegressionTest` 7/7；全量 624 例 0 失败（含 `:bench:test` 11 例）；bench 879/879；修复后驻留稳定在 25MB 量级（原口径 222/277MB）。
- **已试过但失败的方案**：①只打印 FAIL 横幅、不接退出码（就是本条的假绿）；②不 GC 直接读已用堆（量的是垃圾，两次差 55MB）；③用「多次采样的均值/最大值」替代 GC 后驻留（仍是垃圾口径，只是把抖动平均掉）；④直接把阈值放宽到能吃下 277MB（掩盖口径错误，还会放过真退化）。

### TS-022 · 取消信号「收了不执行」：经典/追问路径不检查、取消被当失败、截断续写照旧计费 ｜ 高（客户端无法止损、白计费）｜ 2026-10-28 ｜ **已关闭**
- **现象**：客户端按 MCP 规范发 `notifications/cancelled` 后，服务端毫无反应；更隐蔽的是 agent 引擎路径——取消已经让 `AgentLoop` 抛了 `AgentCancelled`，最终却仍产出完整报告（耗时与计费照旧）。`generateInsight(..., cancelSignal)` 的签名看起来「已支持取消」，读代码/写测试的人都容易误判。追问路径与截断续写轮同样「看起来接了、实际没停」。
- **根因**：①`core/InsightOrchestrator` 经典路径**从未调用** `cancelSignal()`，参数只是被一路透传；②`AgentIntegratedOrchestrator` 用 `runCatching { agent 路径 }.getOrNull()` 把取消当普通失败，随后按回落纪律走 classic，等于「取消后重跑」；③MCP 层没有 `notifications/cancelled` 入口，也没有把取消映射成 JSON-RPC 错误码；④取消检查若放在会 `catch (Exception)` 的 try 内会被吞（本轮写 web 检索检查时真实踩到）；⑤跟进补齐时同样两处：追问链完全不收信号，`chatStep` 的截断续写循环在取消后仍会继续最多 3 轮计费调用；⑥分章重试的 `catch (_: Exception)` 会把 `GenerationCancelled` 当成「这一章失败」再试一次，检索降级 catch 则把取消吞成「检索失败」继续生成；⑦stdio 单线程顺序处理——取消通知排在它要取消的请求**后面**，读到的永远是处理完的旧行，等于不可用。
- **修复位置**：`data/McpRequestCancellation.kt`（会话+id 令牌、跨线程信号、清理）；`McpBridge` / `McpStdio` 的通知处理与 `-32800` 映射（HTTP 204 回执不写 body；stdio 读线程就地处理取消 + 单工作线程顺序执行请求）；`core/InsightOrchestrator` 的入口/检索前/成文后/章批与章间检查（章间先 `persist()`）、单次/分章/检索词三处 `chatStep` 下传信号、取消异常先于通用 catch 重抛；`core/ChatStep` 首轮与每轮续写前检查；`core/Followup` 入口检查并下传；`AgentIntegratedOrchestrator` 增加「取消不回落」（报告与追问两条路径）；`StrAgentPlugin`、`AgentLoop` 与 `host/PluginMcpTools`（报告 + 追问工具）接入信号。
- **预防机制**：①信号类参数必须配「真的会执行」的测试——入口即取消（零模型调用）、中途取消（不再多花调用）、正常路径不受影响；②取消异常必须与普通失败分开，通用 `runCatching`/`catch (Exception)` 不得吞掉；③可停点不得放进会吞 `Exception` 的 try；④**截断续写也是计费调用**，共享 `chatStep` 就必须在每轮续写前查信号；⑤**通知通道必须独立于请求执行线程**——把取消和请求放进同一条队列，取消就永远迟到；⑥传输层边界写进 D2 §3.8/§7，不靠口头约定。
- **验证方法**：`data/McpRequestCancellationTest` **8 例**（含真 HTTP 在途取消 → -32800、真管道 stdio 在途取消 → -32800、SSE 取消帧、异会话不命中、204 空 body）+ `core/CancellationTest` 6 例（入口零调用、成文后不再审查、章间取消且落盘、追问入口零调用、追问/单次成文续写轮取消）+ `host/HostCancellationTest` 2 例（报告与追问工具的接线）；全量 **624 例 0 失败**（93 个 XML，含 `:bench:test` 11 例）、bench 879/879、lint 224 文件 0 Errors / 2949 Warnings、`check-docs.py` 23 文件 0/0（D4 P-066~P-068）。stdio 测试做过变异验证：把取消改回队列处理，该用例转红。
- **已试过但失败的方案**：①`Thread.interrupt` 掐线程（同步 LLM HTTP 调用不可中断，且会污染固定线程池里的线程状态）；②只在 agent 路径检查（classic 回落照跑，等于没取消）；③把检索前的检查写在 `try` 内（被 `catch (_: Exception)` 吞成「检索失败降级」，取消静默失效）；④只在入口查一次（长报告取消后仍把全部章跑完）；⑤只让 `chatStep` 的调用方查信号（续写轮在 `chatStep` 内部发起，调用方管不到）；⑥把取消异常混进重试计数（重试一次照样是计费调用）；⑦让 stdio 的取消也走请求队列（排在原请求后面，永远不命中）。

### TS-020 · Docker 构建「看起来能构建」：plain jar、镜像内离线、.dockerignore 误排 ｜ 高（发布链失效）｜ 2026-10-28 ｜ **已关闭**
- **现象**：`Dockerfile` 能通过语法检查，但真构建后容器启动 `NoClassDefFoundError`；镜像内 `./gradlew --offline` 顶着空缓存必然失败；`.dockerignore` 把 `gradle-wrapper.jar` 与 `safe_runner.py` 一并排除，wrapper 与 Python 沙箱在镜像里都不存在。
- **根因**：①只拷 plain jar，运行时依赖（kotlinx / duckdb）没进镜像；②把「本地离线纪律」照搬到镜像构建（镜像构建允许联网，本地开发才要求 `--offline`）；③`.dockerignore` 的 `*.jar` / `*.py` 规则没有为必需文件留例外；④用 `docker buildx --call check` 充当验证，它只做语法/前端检查，不证明能构建。
- **修复位置**：`Dockerfile` 改为 `:host:installDist` 产物 + `eclipse-temurin:17-jre-jammy` + 非 root；builder 用 `gradle:8.10.2-jdk17`；`.dockerignore` 为 wrapper jar 与 `src/main/resources/**/*.py` 加例外；`docker-compose.yml` 补 `STRAGENT_HTTP_BIND=0.0.0.0` 与 TCP healthcheck。
- **预防机制**：发布链只认**实构建 + 容器内冒烟**；`docker buildx --call check` 只能作为前置检查，不得写进验收结论；镜像构建与本地构建的网络纪律分开写（D6 §3.1）。
- **验证方法**：`docker build -t str-agent-mcp:verify .` 成功；容器内 `manifest` / `--capabilities` 正常；`-p 17787:7787 -e STRAGENT_HTTP_BIND=0.0.0.0` 后带 Bearer 调 `initialize` / `tools/list` 返回 44 条（D4 P-063）。
- **已试过但失败的方案**：①plain jar + 手写 classpath（缺依赖）；②镜像内 `./gradlew --offline`（缓存为空）；③只改 `.dockerignore` 放行 wrapper jar 但漏掉 Python runner（沙箱工具在镜像里不可用）；④以 `buildx --call check` 通过作为「构建已验证」（假绿）。

### TS-021 · Windows Git Bash 内联中文进 `curl` 请求体被按 GBK 编码，MCP 收到替换符 ｜ 低（只影响手工冒烟）｜ 2026-10-28 ｜ **已关闭**
- **现象**：compose 冒烟时 `stragent_import_table` 返回的列名是 `\ufffd` 开头的乱码（`门店` / `销售额` 全坏），而同一工具在 JVM 测试与 stdio 下中文正常；`name` 字段用 ASCII 时也正常，容易误判为服务端 UTF-8 缺陷。
- **根因**：Git Bash 创建 `curl` 进程时把命令行参数按 Windows ANSI 代码页（中文系统为 GBK）编码；请求体字节从源头就不是 UTF-8，服务端按 UTF-8 解码时非法序列变 U+FFFD。`Content-Type: ...; charset=utf-8` 只是声明，不会改字节。
- **修复位置**：无服务端改动（对照实验证明服务端正确）。冒烟命令改为把 JSON 写成 UTF-8 无 BOM 文件后 `curl --data-binary @payload.json`，或请求体用 `\uXXXX` 转义（纯 ASCII）；口径写进 D6 §3.1 容器验证记录。
- **预防机制**：**冒烟/运维脚本不内联中文请求体**；需要中文 payload 时统一走 UTF-8 文件或转义；出现「只有中文坏、ASCII 正常」时先查客户端字节，不先改服务端解码。
- **验证方法**：同一 CSV 用 `\u95e8\u5e97,\u9500\u552e\u989d` 转义体重发 → 返回 `门店` / `销售额` 完全正确（datasetId `ds_da593f7f42ed`）；容器内 `/data` 无残留影响（数据集只在内存）。
- **已试过但失败的方案**：无试错过程——用「同一请求的 ASCII 转义体一次通过」做对照即定位到客户端编码；若按经验去改服务端 reader 字符集，会把正确的实现改坏。

### TS-019 · 工具面静态快照漂移，`--list-tools` 列出从未注册的工具 ｜ 中（能力面失真）｜ 2026-10-28 ｜ **已关闭**
- **现象**：`--list-tools` 输出 39 条，含 `web_search` / `web_fetch` 与过期参数；真实 `tools/list` 只有运行时注册的那些。bench `tool-surface` 同时报 17/30 假红。
- **根因**：工具面存在**两个事实源**——静态资源 `host/src/main/resources/mcp-tools.json` 与代码注册表；快照在 D11 v3 加工具后没有同步。bench 分母还把只做命名检查的 D11 工具算进「做过元数据校验」的集合。
- **修复位置**：`HostMain --list-tools` 改走与 MCP 客户端**完全相同**的 `McpBridge.dispatch("tools/list")`；删除 `mcp-tools.json`；`ToolSurface` 分母改为「真正做了元数据校验」的工具；`docs/mcp-tool-surface.md` 按实跑重建。
- **预防机制**：工具面唯一事实源 = 运行时注册表（AD-025）；任何「工具清单」文档必须由实跑生成并标注快照日期；bench 不允许把「命名规范检查」算成「元数据校验」。
- **验证方法**：`gradlew :host:run --args="--list-tools"` 与 HTTP/stdio 的 `tools/list` 逐条一致（44 条）；bench `tool-surface` 17/17；文档快照日期与运行时一致。
- **已试过但失败的方案**：①继续维护静态 JSON 并加「同步提醒」注释（仍会漂移）；②在 bench 里加一份 D11 工具名单做自证（名单本身也会漂移，且 `stragent_regression_analysis` 根本不存在）。

### TS-018 · 数据库「只读」是假象：setReadOnly 抛异常、autoCommit=false 被误标、SQL 可注入 ｜ 严重（安全）｜ 2026-10-28 ｜ **已关闭**
- **现象**：代码注释宣称连接处于只读模式，实际 DuckDB JDBC 的 `setReadOnly(true)` 直接抛 `SQLFeatureNotSupportedException`；`SELECT 1; SELECT 2` 可通过校验；`FOR\nUPDATE` / `FOR\tUPDATE` / `UNION SELECT 1 INTO` 借空白绕过关键字匹配；表名/列名直接拼 SQL，`users"; DROP TABLE users --` 可注入。
- **根因**：把「连接级开关」当成安全边界，而目标驱动不支持；只读校验只做 `startsWith` + 子串匹配，没有语句数、词边界与标识符约束。
- **修复位置**：`host/DatabaseTool.kt` 的 `validateReadOnly`（去尾分号后仍含 `;` 即拒；`SELECT`/`WITH` 开头；危险词 `\b` 边界）+ `requireIdentifier`/`quoteIdentifier`；`executeQuery`/`sampleTable` 全部 `use` 收口；`StrAgentHostBootstrap.close()` 调 `closeAll()`。
- **预防机制**：**不依赖 JDBC 连接级只读**（AD-024）；任何拼接进 SQL 的标识符必须过正则并加引号；新增危险关键字或语句形态时，先补 `DatabaseToolTest` 与 `FuzzTest` 的 oracle，再改实现。
- **验证方法**：`DatabaseToolTest` 多语句 / 尾分号合法 / 空白绕过变体 / 标识符注入 4 例；`FuzzTest` oracle 与实现同口径；`host` 连接释放回归例；容器内 `stragent_db_*` 冒烟。
- **已试过但失败的方案**：①`conn.isReadOnly = true`（驱动抛 `SQLFeatureNotSupportedException`）；②`autoCommit=false` 当只读（只是不起事务，连接仍可写，还会挂快照）；③纯关键字黑名单（换行/制表符绕过）；④只校验 SQL 不校验标识符（仍可注入）。

### TS-017 · 中文 Windows 下 CLI 重定向输出 GBK，JSON 解析失败 ｜ 中 ｜ 2026-10-28 ｜ **已关闭**
- **现象**：`--list-tools` / `--manifest` 在中文 Windows 重定向到文件后是 GBK 字节，按 UTF-8 读取的调用方（脚本 / 外部 harness）解析失败；终端里看起来正常。
- **根因**：JVM 默认 `file.encoding` 跟随系统代码页（GBK），`println` 走默认字符集；重定向改变的是接收端，不是编码。
- **修复位置**：`HostMain` 的 `manifest` / `dsh-manifest` / `list-tools` 显式用 UTF-8 `PrintStream`/writer 写出；启动横幅同步。
- **预防机制**：**所有面向程序的输出显式指定 UTF-8**，不依赖平台默认；新增 CLI 子命令时在测试里同时断言 UTF-8 字节与 JSON 可解析。
- **验证方法**：中文 Windows 下重定向到文件后用 UTF-8 读取并 `json` 解析成功；`HostMainTest` 覆盖。
- **已试过但失败的方案**：①在终端 `chcp 65001` 后再重定向（Gradle 守护进程沿用启动代码页，仍可能 GBK）；②设置 `JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8`（对已启动的守护进程无效，且污染全局环境）；③只在文档里提醒「用 UTF-8 打开」（把问题丢给调用方）。

### TS-016 · MCP `serverInfo.version` 回成 `"unspecified"`：子项目不继承根版本 ｜ 中（对外回执失真）｜ 2026-10-28 ｜ **已关闭**
- **现象**：容器冒烟时 `initialize` 回执的 `serverInfo.version` 是 `"unspecified"`，而文档宣称 `1.0.0`；本地单元测试未覆盖该字段。
- **根因**：`BuildInfo` 虽改为由 Gradle 从 `project.version` 生成，但根项目设的 `version` 不会被**子项目**自动继承；子项目生成时拿到 Gradle 默认值 `unspecified`。
- **修复位置**：根 `build.gradle.kts` 增加 `subprojects { version = rootProject.version; group = rootProject.group }`；`gradle.properties` 删除重复的 `project.version`（版本单一事实源 = 根构建脚本）；`McpBridgeTest` 增加「`serverInfo.version` == `BuildInfo.version` 且 ≠ `unspecified`」的回归断言。
- **预防机制**：版本只允许在根 `build.gradle.kts` 定义一次；任何「由构建生成」的值必须有运行时断言，不能只靠文档声明。
- **验证方法**：本地 stdio `initialize` 与重建容器内 `initialize` 均返回 `1.0.0`；`McpBridgeTest` 断言落地。
- **已试过但失败的方案**：①只在 `gradle.properties` 写 `project.version=1.0.0`（子项目仍不继承，且与根脚本重复）；②只改 `BuildInfo` 生成任务模板（输入仍是 `unspecified`）；③只改文档不补断言（同类问题会再次复发）。


### TS-012 · 流式回落写在流式 try 内部，4xx 也重打一次请求 ｜ 高（会双倍计费）｜ 2026-10-26 ｜ **已关闭**
- **现象**：`HttpLlmClient.streamChat` 遇到 401/400 时，除了抛出中文错误外还**又发了一次** `/chat/completions`（回落单次通道）；源码注释明明写着「4xx 不回落」。测试 `HttpLlmClientStreamTest` ⑥ 断言「只发一个请求」当场转红。
- **根因**：回落判定 `if (!emitted) return chat(...)` 与「写请求 + 读响应状态码」在**同一个 try**里，而 `mapHttpFailure` 抛的 `StepError` 被外层 `catch (e: Exception)` 吞成「网络异常」→ 走了回落分支。这是把「一个 try 管两件事」的代价写进了注释却没写进结构。
- **修复**：拆成两段 try——①写请求 + 读状态码单独 try，4xx 直接 `throw mapHttpFailure(...)`，不落到流式分支；②流式解析单独 try，只在 `!emitted` 时回落，且回落**必须把整段正文交给 `onToken`**（否则订阅者看到的片段拼接 ≠ 最终正文）。
- **预防**：「回落 / 降级」这类分支的入口条件必须是**结构性的**（独立的 try / 独立的早退），不能只靠注释约束；每条回落纪律配一个反向断言（④ 中断只发一次请求、⑥ 4xx 不回落、③ 回落仍送达片段）。
- **验证**：`HttpLlmClientStreamTest` 7 例全绿；变异体「删掉 4xx 不回落的结构」被 ⑥ 转红。

### TS-013 · SSE 测试桩用三引号原始串拼 JSON，括号少一个 → 4/7 例报「无法解析的内容」 ｜ 中 ｜ 2026-10-26 ｜ **已关闭**
- **现象**：新建的 `HttpLlmClientStreamTest` 里 4 例失败，报错统一是客户端的兜底文案「模型服务返回了无法解析的内容」；桩看起来「发出了帧」。
- **根因**：Kotlin 三引号原始串里逐字数 `}` 极易少一个右括号（原始串不做转义也不报错），产出的每帧都是**非法 JSON**；而客户端按 `runCatching{...}.getOrNull() ?: continue` 静默跳过非法帧 → 一个字都没发 → 走到兜底分支。桩与客户端各错一半，报错点却在客户端。
- **修复**：桩的帧构造改用**转义字符串**（`"{\"choices\":[{\"index\":0,\"delta\":$delta,...}]}"`），并用一个能显式失败的断言先证明「客户端确实收到了帧」再断言内容。
- **预防**：测试桩产出 JSON 时优先用可校验的构造（JsonObject / 转义串），不用手数字括号的多行原始串；解析侧的「跳过坏帧」策略必须配一条「收到 N 帧」的正向断言，否则坏桩会伪装成网络问题。
- **验证**：改后 7/7 绿；期间用变异体确认解析侧的守卫本身没被削弱。

### TS-014 · Kotlin 反引号测试名里的 `[` `]` `/` 是非法方法名 ｜ 低（但卡编译）｜ 2026-10-26 ｜ **已关闭**
- **现象**：`:core:compileTestKotlin` 报 `Name contains illegal characters: []` / `[/`，两处反引号测试名（`没发 [DONE]`、`整份正文按第 1/1 章流出`）编译失败。
- **根因**：反引号只放宽 Kotlin 语法层，JVM 方法名不允许 `.` `; `/` `[` `]` `#` `\` —— 方括号与斜杠在描述性测试名里太常见，写的时候毫无感觉。
- **修复**：改写成不含非法字符的说法（`没发 DONE 哨兵` / `整份正文按第一章流出`）。
- **预防**：测试名要引用协议字面量（`[DONE]`、`1/1`、`text/event-stream`）时，把字面量放进**断言消息或注释**，方法名用中文口述形式。
- **验证**：全模块 `compileTestKotlin` 通过，243 例全绿。

### TS-015 · `./gradlew` 报 "JAVA_HOME is not set"：工具链不在 PATH 上 ｜ 中 ｜ 2026-10-26 ｜ **已关闭（持续预防）**
- **现象**：本机直接 `./gradlew` 起步即失败，`java -version` 也找不到可用 JVM；一度像「仓库坏了」。
- **根因**：换设备后 JDK 由工具链目录提供（D6 §1），**没有**写进系统 PATH；Gradle 只认 `JAVA_HOME`（或 PATH 上的 java）。
- **修复/预防**：所有 gradle 命令前显式 `export JAVA_HOME=<JDK 根>`（本机实值见 D6 §1）；找不到时**先定位再假设**：`find ~ /c/Users -maxdepth 4 -name "jdk*" -type d` 一类枚举比猜路径快。环境类失败要在结论里标成环境错，不许转写成「代码回归」。
- **验证**：设置后 `:core:test … :host:test` 与 `:bench:benchmark` 均可跑（2026-10-26 收官复跑：五模块 243 例 0 失败 0 跳过 + bench 818/818 ALL PASS）；本条与 dev-agent 的「解释器必须选 .venv」是同一类假警报，两侧文档互指。

### TS-010 · 重构脚本行过滤漏旧前缀，core 残留死引用 ｜ 严重级：阻塞 ｜ 2026-10-25 ｜ **已关闭**
- **现象**：`:core:compileKotlin` 失败，InsightOrchestrator.kt / Followup.kt 报 `Unresolved reference 'PluginRegistry'/'AgentLoop'/...`。
- **根因**：拆分脚本（refactor-agent.cjs）对 core 文件先替换 `com.stragent.agent.`→占位符再按行过滤；但 core 文件里实际是**旧前缀** `com.stragent.core.agent.`，替换未命中 → 引用行未被过滤删除。
- **修复**：手工清理两个文件（精确行号表在 D7 T-001 附表）：InsightOrchestrator 删 agent 分发块/runReportAgent/plugins 参数、InsightResult 三字段改用 core/ai 同包 DTO；Followup 删 plugins 参数/分发块/askFollowupByAgent。
- **预防**：批量文本重构后必须以编译为验收门（本条即为执行该门时发现）；跨包移动类时用**全限定名双向**（旧+新前缀）做替换。
- **验证**：T-001 收尾提交后 `gradle :core:compileKotlin :str-agent:compileKotlin :data:compileKotlin :app:compileDebugKotlin` 全绿 + 全量测试绿 + assembleDebug 出包（2026-10-25 验证，见 D7 T-001）。

### TS-011 · 门禁与评测比对逻辑漂移 ｜ 中 ｜ 2026-10-25 ｜ **已关闭**
- **现象**：AnalysisBaselineGate（门禁测试）与 bench 评测基座各自实现了一遍 `analysisToJson` / `contractCompare`，两处口径一旦不同步即产生「测试绿但评测红」或反之的假信号。
- **根因**：同一事实（分析契约 JSON 序列化 + 比对判定）存在**两处定义**，违反单一权威源（C-12）。
- **修复**：抽离为 `core/.../stats/AnalysisContract.kt` 公共单一事实源，AnalysisBaselineGate 与 bench/numeric-accuracy 共用；门禁测试不再内联比对逻辑。
- **预防**：任何「契约序列化 / 比对判定」只许在 `AnalysisContract.kt` 定义；新增评测套件必须复用它，禁止本地重写。
- **验证**：`:core:test` 与 `:bench:benchmark` 同时全绿（最近实测 core 110 + bench 237/237），双向一致。

### TS-009 · 模拟器启动即挂（QEMU CPU=0）｜ 高 ｜ 2026-10-24 ｜ 已关闭
- **现象**：API 36/35 镜像启动后 adb 恒 offline，qemu CPU 累计 0 秒。
- **根因**：固件 VT-x 关闭（systeminfo 确认"固件中已启用虚拟化: 否"）；WHPX/AEHD 均依赖它。非镜像/参数问题（-no-accel、-feature -VirtioWifi 均无效）。
- **修复**：UI 验证改走 Robolectric NATIVE graphics（ScreenshotTest，decorView+popup 合成截图）。
- **预防**：本机禁止再把时间花在模拟器启动上；真机验证前需用户开 BIOS VT-x。
- **验证**：Robolectric 出 9 张像素截图并与预期 UI 比对（多次回归）；模拟器路线已停止。已试失败：API 35 镜像、关闭 netsim/camera、单行参数、Start-Process 分离启动。

### TS-008 · Kotlin `repeat{}` 内写 `continue` 编译错 ｜ 中 ｜ 2026-10-25 ｜ 已关闭
- **根因**：`repeat` 的 lambda 非循环语句体。**修复**：改 `return@repeat`。**预防**：已写入 CONVENTIONS C-08。**验证**：编译通过。失败方案：无。

### TS-007 · Windows 脚本编码三坑 ｜ 中 ｜ 长期 ｜ 已关闭（持续预防）
- ①cmd 内联 `node -e` 遇 `<<` 或中文引号解析错 → 一律写 .cjs 文件执行；②PowerShell here-string 中文乱码 → 用 `[IO.File]::WriteAllText` + UTF8 no-BOM；③含 `*/` 的内容（如 `*.kv`）写进 Kotlin 块注释会提前闭合。预防：C-09。验证：多次实践确认。

### TS-006 · Robolectric compose 规则早于 @Before 启动 Activity ｜ 中 ｜ 2026-10-24 ｜ 已关闭
- **现象**：ScreenshotTest 播种后页面仍空。**根因**：Activity 用空数据初始化了 AppContainer 单例。**修复**：AppContainer.resetForTest() 在 @Before 调用 + recreate()。**预防**：进程级单例在 JVM 测试必须提供重置口。**验证**：截图出现 superstore 数据。

### TS-005 · aggregateBy 原始 double 直出工具 JSON ｜ 中 ｜ 2026-10-25 ｜ 已关闭
- **现象**：工具结果 725457.9365000005，金标 725457.94 断言失败。**根因**：未按 TS 输出口径 round2。**修复**：工具适配层 round2 + jsNumber（见 TS-004）。**验证**：AgentKernelTest 金标断言绿。

### TS-004 · JS 数字语义差异（550.0→"550"）｜ 高 ｜ 2026-10-24 ｜ 已关闭
- **现象**：金标对拍时 median "550.0"≠"550"。**根因**：JSON.stringify 整值浮点不带小数。**修复**：jsNumber()（整值转 Long）统一用于能力层与工具层 JSON。**预防**：C-04。**验证**：AbilityGoldenTest 逐字段对拍绿。

### TS-003 · 质量分双重百分比（显示 10000/100）｜ 中 ｜ 2026-10-24 ｜ 已关闭
- **根因**：scoreQuality 已是百分制，UI 又乘 100；阈值 0.8 应为 80。修复于 ProjectDetailPage。验证：截图显示 100.0/100。

### TS-002 · LineChart 面积从画布原点起笔成楔形 ｜ 中 ｜ 2026-10-24 ｜ 已关闭
- **根因**：Android 空 Path 首次 lineTo 隐式从 (0,0)。**修复**：先 moveTo 首数据点。**验证**：截图无楔形。

### TS-001 · 发丝线 heightIn(max=1.dp) 塌缩不可见 ｜ 中 ｜ 2026-10-24 ｜ 已关闭
- **根因**：Box 无内容时 heightIn 上限约束收缩为 0。**修复**：固定 `height(0.5.dp)`。**预防**：C-10（UI 令牌规则）。**验证**：截图分隔线可见。

### 历史坑（移植期，已全部关闭，细节见 git log）
- JS `-0`/`toLocaleString` 去尾零/PERCENTILE.INC 口径——门 B 逐字节对拍时逐项修复。
- xlsx 1900 闰年日期偏移、缺 r 引用列推断；ODS 尾部全空列（LibreOffice 垫宽 1024）——解析测试覆盖。
- TS 断点续传签名第 7 段语义、turns 截断孤儿修复——OrchestrationTest/LibraryTest 覆盖。
