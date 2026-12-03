# str-agent · 问题排查

> 权威范围：常见故障的「现象 → 根因 → 处置 → 预防 → 验证 → 失败方案」摘要，以及症状速查表。
> 不是权威：条目全文（七项齐全的原始记录）在 `records/archive-2026-12-03-doc-restructure/D5-troubleshooting.md`（TS-xxx，只增不改）；命令见 `OPERATIONS.md`。
> 合并说明：由 D5 的高频条目与 D6 §4 故障入口表合并（2026-12-03）；摘要不替代原文，冲突以原文与代码为准。

## 1. 使用口径

- 每条以 TS 编号引用原文；摘要保留「现象 / 根因 / 处置 / 预防 / 失败方案」，省略实施细节与测试证据（原文有）。
- 新条目必须七项齐全（编号/日期/严重级别、现象、根因、修复位置、预防机制、验证方法、已试过但失败的方案）；**预防机制落地前不得标记已关闭**。
- 已关闭 ≠ 不会复发：多条标注「持续预防」（TS-007 / TS-015 / TS-042 族），改脚本或换设备时仍要对照。

## 2. 症状速查

| 症状 | 先查 |
|---|---|
| 编译 `Unresolved reference`（agent 类） | TS-010（重构脚本漏替换旧前缀；已修，见 git 历史） |
| `serverInfo.version` 是 `unspecified` | TS-016（根版本不继承到子项目） |
| `--list-tools` 与 `tools/list` 不一致 | TS-019（工具面唯一事实源是运行时注册表） |
| `--list-tools` 输出 JSON 解析失败 / 中文乱码 | TS-017（CLI 输出 GBK）、TS-042（CI 编码） |
| 给工具接口加成员后运行期 `AbstractMethodError` | TS-032（增量构建未全量重编实现方；`--rerun-tasks`） |
| 数据库工具报只读/注入相关错误 | TS-018 + AD-024（这是预期拒绝，不是驱动故障） |
| Docker 容器启动 `NoClassDefFoundError` / wrapper 缺失 | TS-020（plain jar、镜像内离线、`.dockerignore` 误排） |
| 冷构建 `Dependency verification failed` | TS-037（校验元数据在热缓存生成，漏产物；用空 `GRADLE_USER_HOME` 重录） |
| 与 TS 对拍数值不一致 | TS-004 / TS-005 + C-04（jsNumber / round2） |
| tier-1 与 tier-2 数字不一致 | bench `engine-parity` 失败明细 + `DuckDbSql` 与 `Csv.parseNumber` 对照 |
| 报告数字被判「未溯源」 | TS-024 / TS-030 / TS-031 / TS-035（口径与豁免；先确认正文与材料同源，见 TS-050） |
| 算式正确却被判算不通 | TS-030（链式解析）、AD-044（容差分档） |
| 报告只有十数字 / 语义审查空转 | TS-048（判据过宽误判审查链）；真实后端见 T-062 修复记录 |
| 报告中 `第 15 章` 类序数被判未溯源 | TS-031（结构性豁免缺口） |
| 长报告崩溃后没续跑 / 疑似回放旧稿 | TS-029；看 `<home>/checkpoints` 残留与阶段签名；`agent.checkpoint=off` 可关 |
| 原生 tools 回落第二次仍 400 | TS-028（残留 `role:"tool"` 历史） |
| 客户端取消后仍跑完 / 照旧计费 | TS-022（历史缺陷，T-039~T-041 已修）；现在只会在「正在进行的模型调用」上发生 |
| 编辑部并行后进度消失 | TS-027（ThreadLocal 不跟协程；T-048 已修） |
| 大查询设了 `setQueryTimeout` 仍不超时 | TS-026（DuckDB JDBC 空实现；看门狗靠 `Statement.cancel()`） |
| 性能回归门打印 FAIL 却退出 0 | TS-023（已修：FAIL 计入退出码）；基线噪声见 TS-054 |
| 共享 runner 上 bench 三连红 | TS-054（点值基线 + 环境噪声；补分布样本，不降阈值） |
| 覆盖率门禁假跌数个百分点 | TS-044（过滤测试的脏 exec 数据；按 CI 原样单次调用 `test jacocoTestReport`） |
| CI 作业 `python: command not found` / 工作区在 `systemprofile\.cache\act` | TS-043（旧 runner 抢活；查全局 + 仓库两级清单） |
| CI 金标只在 fresh clone 红（差异是 `\r`） | TS-041（autocrlf；`.gitattributes` + `-c core.autocrlf=false clone` + 探针） |
| CI 日志中文乱码 / `UnicodeEncodeError: 'gbk'` | TS-042（Python 两个变量 + JVM 一个变量；探针按内容匹配） |
| JWT 合法却 401 / 401 没有 scope 提示 | TS-036（秒 vs 毫秒、算法混淆、`WWW-Authenticate` 中文） |
| 升级后旧客户端突然 401 | TS-025（16 hex → 32 hex 一次性轮换；`--token` 重取） |
| `stragent_elicit_input` 立即 cancel | 客户端未建 `GET /mcp` 消息流（HTTP）或未用 stdio；按 cancel 语义继续，不重试 |
| Jaeger 里没有 span | 未配 `OTEL_EXPORTER_OTLP_(TRACES_)ENDPOINT` 或 `STRAGENT_OTEL_FILE`；端点指向 4318 |
| 报告报「没有配置 xxx API Key」 | 设 `STRAGENT_API_KEY`，或写入 `<home>/api-key` |
| `s3://` 403 / 「凭据不完整」 | 私桶需要成对 accessKey + secretKey（系统属性或环境变量） |
| `gs://` 403 | GCS 只支持匿名公共桶；私有桶改用预签名 `https://` URL |
| 远程对象「下载中断」/ 临时目录残留 | TS-040（半截文件删除并报中断） |
| Parquet 导入失败 | 文件损坏或不支持的压缩编码；错误附可能原因，别改扩展名冒充 |
| JSONL 报「第 N 个非空行不是合法 JSON」 | 每行必须是一个 JSON 对象；数组/标量行不支持 |
| 指标求值「找不到匹配」「存在歧义」 | 先用 `stragent_get_column_profile` 核对真实列名；见 TS-035 |
| 远程绑定启动失败（未配 issuer） | AD-041 / T-146：fail-closed 预期行为，配 `STRAGENT_OAUTH_ISSUER` 或改回回环 |
| `tasks/get` 回 -32602 | 任务只在进程内、终态保留 15 分钟；重启后非终态转 failed |
| 换设备构建失败（JDK 找不到） | TS-015（`JAVA_HOME`）、`OPERATIONS.md` §2 |
| 脚本中文/特殊字符报错 | TS-007 + C-09 |
| 门禁在无夹具机器上红 | TS-051（夹具缺失应 skipped；看 `AB_REAL_*` 与跳过理由） |
| 安全面单红但无法复现 | TS-053（满载抖动；先重跑并核对并行负载，无复现不改产品代码） |
| 覆盖率/bench 红但本地绿 | 先确认工作区静止、命令与 CI 原样一致（TS-044 / TS-054） |

## 3. 高频条目摘要

### TS-054 · 共享 runner 下性能基线点值假红（三连红）

- **现象**：CI build-gate 连续在评测基座红（parse 366ms vs 基线 239ms = 1.53× 等），期间代码提交是纯文档。
- **根因**：基线条目仍是**点值**（无 `samplesMs`），判据 = 1.5× 点值；共享 runner 单并发、承接多仓 CI，噪声是结构性的。
- **处置**：不降阈值、不跳过 bench；按既定机制给所有时间指标补分布样本窗口（`-Pbench.updateBaseline` 在安静窗口刷新，保留最近 13 条）。
- **预防**：性能基线必须带分布样本；跨机/共享 runner 读数是环境观测，不是产品承诺。
- **失败方案**：放宽 1.5 倍率、把 perf-baseline 从 CI 摘除、用单次重跑覆盖点值基线——都会削弱鉴别力。

### TS-053 · 机器满载时 OAuth「篡改签名」用例单次抖动红（观察中）

- **现象**：篡改签名的 JWT 被授权（应为 401），单次发生，当时本机满载；单独重跑与全量复跑均绿。
- **根因**：**未定位**；确定性路径上不该发生，单次满载现象无法复现，不轻下「纯抖动」结论。
- **处置**：无产品代码改动；单红重跑 + 观察复现。
- **预防**：满载不轻信安全面单红；确定性证据（变异门独立构建）与偶发抖动互不采信抵消。

### TS-051 · 跨平台实测：门禁在无夹具机器假红 + 断言绑死中文宿主

- **现象**：Linux 容器首跑 21 例失败（Windows 全绿）；7 例因真实材料缺失硬失败，17 例断言写死中文。
- **根因**：缺夹具被当成代码坏了；测试隐含「宿主是中文环境」，而生产侧文案跟随 locale。
- **处置**：`RealMaterialFixture` 统一守卫（缺夹具 → 显式跳过，理由写清怎么补）；断言改为 `Messages.get(key)` 与生产同源；另修两处测试自身缺陷。
- **预防**：断言与生产同源；缺夹具一律显式跳过；跨平台要真的跑。
- **失败方案**：把生产 locale 改回 zh 固定、断言同时接受中英关键词、把夹具 vendored 进仓。

### TS-050 · 替身报告含材料里没有的数字 → `unsourced_number`（门禁生效的正例）

- **现象**：用文本材料撰写的正文去喂表格数据集，门禁判 21.6 无法溯源。
- **根因**：材料与正文不同源——零编造门禁按本次数据摘要核对数字。
- **处置**：适配链改用与样本一一对应的语料，不另写正文。
- **预防**：看到 `unsourced_number` 先问「正文与材料是否同源」，**不要**放宽断言（C-03）。

### TS-046 · 对冲的「取消败者」是假的：`CompletableFuture.cancel(true)` 不中断任务

- **现象**：败者副本「取消」后仍跑完（863ms），成本上界是假的。
- **根因**：`CompletableFuture.cancel(true)` 的 interrupt 标志对 CF 无效；`Future.cancel(true)`（`ExecutorService.submit` 返回）才会中断工作线程；且中断送达是异步的。
- **处置**：改用 `submit` + `Future.cancel(true)`，并直接 `interrupt()` 工作线程。
- **预防**：把「败者真被中断」钉成断言；类注释写明两种取消的差别。
- **失败方案**：只靠 `supplyAsync + cancel(true)`；改用 `anyOf` 竞速但不复位异常。

### TS-045 · 流式用例用错替身把构建挂死：`close()` 不打断已阻塞的 `read()`

- **现象**：`:data:test` 永不返回、无报错；jstack 见线程停在 `PipedInputStream.read()`。
- **根因**：看门狗依赖「关流打断阻塞读」，这是传输层性质：`java.net.http` 响应体满足，`PipedInputStream` 不满足（只置标志位）。
- **处置**：替身换成真实 `java.net.http` 响应体；新增 `StreamCloseContractTest` 把契约独立成件（正/反例都钉）。
- **预防**：给测试加超时只能「红得慢」，掩盖真因；挂死类故障先 jstack 看停在谁的 `read()`。

### TS-044 · 覆盖率门禁假跌 7 个百分点

- **现象**：全量测试绿后单独跑报告，覆盖率 80.98%，covered 行数反而少了 1,159。
- **根因**：此前跑过过滤用例，脏 `.exec` 被 UP-TO-DATE 的报告任务捡走。
- **处置**：门禁命令按 CI 原样**单次调用** `gradlew test jacocoTestReport -Pcoverage`。
- **预防**：不在本地拆步跑覆盖率；covered 反向大跌 = 数据脏，不是代码烂。
- **失败方案**：单独重跑报告（脏数据原样进报告）；`cleanTest` 能修但多跑 5 分钟。

### TS-043 · 作业被同名标签的旧 runner 抢走：`python: command not found`

- **现象**：CI smoke 探针 5 失败，工作区在 SYSTEM 账户 profile 下。
- **根因**：实例里有两个 `windows` 标签 runner，调度给了 SYSTEM 启动的旧 runner，用户级 Python 不在 PATH。
- **处置**：查全局 + 仓库两级清单 → 吊销旧注册 → 重新注册 → 用启动器显式设置 `JAVA_HOME`/PATH/编码变量。
- **预防**：同标签旧 runner 必须吊销；runner 环境由启动器显式声明；看 `runner_name` 与工作区路径判断落在哪台。
- **失败方案**：`taskkill` SYSTEM 进程（Access denied）；只删仓库级注册；换标签绕开；workflow 里写死个人路径。

### TS-042 · Windows 代码页把 CI 日志变乱码或报错

- **现象**：`✔` 触发 `UnicodeEncodeError: 'gbk'`；benchmark 中文明细变 `?`。
- **根因**：Python 未配置时 stdout 用 ANSI 代码页；JDK 17 的 `file.encoding` 同样默认 ANSI（JEP 400 在 Java 18 才改）。
- **处置**：workflow 顶层加 `PYTHONIOENCODING=utf-8`、`PYTHONUTF8=1`、`JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8`；通过标记改 ASCII；JDK 探针按内容匹配（`Picked up` 行会污染首行）。
- **预防**：CI 标记只用 ASCII；打印中文的运行时都显式声明编码；日志乱码视为缺陷。

### TS-041 · 金标只在 fresh clone 变红：autocrlf 改 CRLF

- **现象**：CI 3 例字节级门禁失败，本地全绿。
- **根因**：`core.autocrlf=true` 把 LF 换 CRLF；门禁比的是工作区字节。
- **处置**：`.gitattributes`（`* text=auto eol=lf`，脚本例外 CRLF，二进制显式）；checkout 用 `-c core.autocrlf=false`；smoke 加探针扫 `\r\n`。
- **预防**：字节级金标由仓库层策略保证；CI 有独立探针说明「为什么红」；本地验收要 fresh clone。
- **失败方案**：测试里做 CRLF 归一（放宽门禁）；只 `git config` 再 checkout（不重写已检出文件）；把夹具标成二进制。

### TS-040 · 远程对象下载半途断流：裸 IOException + 半截文件残留

- **根因**：`send()` 只等到响应头；读取阶段的异常与「没读满」都没处理。
- **处置**：写文件循环整体 catch，删除未完成临时文件并抛可解释错误；结束后核对 `written != declared`。
- **预防**：下载必须同时处理「读抛异常」与「读没抛但没读满」；不完整文件绝不交给解析器；测试要造短响应。

### TS-037 · 依赖校验元数据在热缓存生成，冷构建失败

- **根因**：`--write` 只记录本次实际解析/下载的产物；热缓存里已有的 BOM 不会被记录，冷环境首次解析即拒绝。
- **处置**：用全新 `GRADLE_USER_HOME` 或 Docker builder 重新生成（最终 70 组件 / 130 产物），再跑冷构建验收。
- **预防**：校验清单必须在冷环境生成；新增插件/工具链（如 JaCoCo）后重录；「空缓存能构建」才是验收标准。
- **失败方案**：反复在热缓存重录；手抄 SHA-256；把校验策略改 lenient 或关闭。

### TS-036 · JWT 鉴权三连坑

- **根因**：`exp/nbf` 是秒（NumericDate）而 JVM 用毫秒；HTTP 头按 ISO-8859-1 传输，中文原因会吞掉后续参数；只验签名不限算法（`alg:HS256`/`none` 可伪造）。
- **处置**：单位统一；`WWW-Authenticate` 只放 ASCII（scope / `resource_metadata`）；只接受 RS256 并拒绝 `none`。
- **预防**：安全面契约用负控测试钉住（篡改签名、算法混淆、垃圾格式全部 401）。

### TS-032 · 给接口加默认成员后 5 条工具运行期 `AbstractMethodError`

- **根因**：JVM default 模式关闭时，接口带方法体的属性编译成「抽象 getter + DefaultImpls」；增量构建只重编了变化模块，未改动实现类仍用旧字节码（`UP-TO-DATE` 掩盖）。
- **处置**：`--rerun-tasks` 全量重编实现方；不改接口设计。
- **预防**：跨模块接口加成员后必须全量重编；验收包含「运行期调用」不只「编译通过」。

### TS-031 · 白名单收紧后 `第 15 章` 被判未溯源

- **根因**：旧白名单把 `15%` 存成裸数 15，偶然背书了章节号；改自然值后假背书消失，暴露结构性豁免只覆盖 0/1 的缺口。
- **处置**：补序数类结构性豁免（只作用于该数字本身，同行数据主张照旧溯源）。
- **预防**：豁免规则要有正例与负例（公式行里的序数不豁免）。

### TS-030 · 算式校验扩到加减乘后的假阳/假阴

- **现象**：正确链式算式被判算不通；`0.5%` 被 `50.0%` 放行；干净语料 15/272 假阳性。
- **根因**：按相邻运算符切分；白名单存裸数；结果解析 `^` 没吃前导空白；把 ≤2% 门槛误用成「允许接近上限」。
- **处置**：按位置解析操作数/运算符；百分比按实际值；结果解析容忍前导空白；干净语料要求 0 误报。
- **预防**：对抗集 6 类 × ≥50 例 + 干净语料 + 变异门（杀死率 ≥80%）。

### TS-029 · 断点「续上了旧任务」

- **根因**：断点身份不能由文件名/时间决定，必须由「这次任务是什么」决定（数据集内容 + 插件 + 报告类型 + 篇幅 + 阶段签名）。
- **处置**：`runKey = sha256(内容派生键)`、阶段签名覆盖模型/提示词/工具/温度/步数；完成态回放、成功清理、取消保留。
- **预防**：内容级幂等键把「接错任务」变成不可能；边界（无文件锁/TTL）如实登记。

### TS-026 · DuckDB JDBC 的 `setQueryTimeout` / `setMaxRows` 是空实现

- **根因**：驱动把值存字段、不参与执行（javap + 探针双重确认）。
- **处置**：外层 `LIMIT 50001` 探针 + 读上限 5 万行 + 5s 看门狗 `Statement.cancel()`。
- **预防**：不能把 JDBC 标准接口当护栏证据；护栏要有运行探针断言。

### TS-023 · 性能回归门「打印 FAIL 却放行」；驻留内存混入垃圾

- **根因**：退出码只看评分卡，`perfResult.ok` 没接进 `System.exit`；驻留内存在 GC 前测量。
- **处置**：FAIL 计入退出码；解析后显式 GC、强引用仍在时测堆增量。
- **预防**：门禁的「红」必须体现在退出码；性能口径写进基线说明。

### TS-022 · 取消信号「收了不执行」（历史缺陷）

- **根因**：经典路径从未检查信号；agent 取消异常被 `runCatching` 当失败并回落；MCP 层未实现通知。
- **处置**：T-039~T-041 落地协作式取消（通知 → 令牌 → 章/步边界退出 → -32800），追问与续写轮同样受管。
- **预防**：取消不回落；取消异常与普通失败分开；stdio 读线程就地处理通知。

### TS-020 · Docker 构建「看起来能构建」

- **根因**：只拷 plain jar（缺运行时依赖）；镜像内 `--offline`；`.dockerignore` 误排 wrapper 与 `safe_runner.py`；用 `buildx --call check` 充当验证。
- **处置**：用 `:host:installDist` 产物；镜像构建允许联网；`.dockerignore` 为必需文件留例外；只认实构建 + 容器冒烟。

### TS-019 · 工具面静态快照漂移

- **根因**：静态 `mcp-tools.json` 与代码注册表两个事实源；bench 分母把只做命名检查的工具算进来。
- **处置**：删除静态快照，`--list-tools` 走与客户端相同的 `tools/list` 分发（AD-025）。
- **预防**：文档只是快照，冲突以运行时为准。

### TS-018 · 数据库「只读」是假象（安全）

- **根因**：把连接级开关当安全边界（DuckDB `setReadOnly` 抛异常）；`startsWith` + 子串匹配可被空白/多语句/标识符注入绕过。
- **处置**：单语句 + `SELECT/WITH` + 词边界 + 来源函数黑名单 + 标识符引号化；外层 LIMIT 探针 + 看门狗；只读账号是硬保证。
- **预防**：安全修复只改与威胁相关的那一项（见 TS-052 的教训）。

### TS-017 · CLI 重定向输出 GBK

- **根因**：JVM `file.encoding` 跟随系统代码页。**处置**：CLI 输出显式 UTF-8（`printUtf8`；`list-tools` 可写文件通道）。**预防**：外部脚本按 UTF-8 读取，重定向后自检字节。

### TS-016 · `serverInfo.version` 回 `unspecified`

- **根因**：根 `version` 不自动继承到子项目。**处置/预防**：子项目显式 `version = rootProject.version`；契约测试断言该字段。

### TS-012 · 流式回落写在 try 内部，4xx 也重打一次请求

- **根因**：回落判定与「写请求 + 读状态码」在同一 try，`StepError` 被外层 catch 成「网络异常」走了回落。
- **处置**：回落分支移到状态码判定之后；测试断言「4xx 只发一个请求」。
- **预防**：一个 try 只管一件事；计费敏感路径必须有请求计数断言。

### TS-015 · `./gradlew` 报 "JAVA_HOME is not set"

- **根因**：JDK 在工具链目录但未进 PATH。**处置**：每条命令内联 `JAVA_HOME`（或启动器显式设置）。**预防**：不写死路径进提交文件（`gradle.properties` 已移除硬编码）。

### TS-007 · Windows 脚本编码三坑（持续预防）

- cmd 内联 `node -e` 遇 `<<` 或中文引号 → 写 .cjs 文件；PowerShell here-string 中文乱码 → `[IO.File]::WriteAllText` + UTF8 no-BOM；含 `*/` 的内容写进 Kotlin 块注释会提前闭合。预防条目：C-09。

## 4. 通用排障顺序

1. 先确认**工作区静止**（无未提交改动、无后台构建）——否则结果不可归因。
2. 门禁命令**按 CI 原样单次调用**（尤其覆盖率与 bench），不拆步、不 `--rerun` 混跑（TS-044）。
3. 看退出码与日志「是否真的跑了」：UP-TO-DATE ≠ 跑过；SKIP ≠ 通过；FAIL 打印不等于门禁接上退出码（TS-023）。
4. 区分「环境问题」与「代码问题」：缺夹具（TS-051）、缺 JDK/编码（TS-015 / TS-042）、旧 runner（TS-043）、脏缓存（TS-037）。
5. 安全面与字节级门禁的单红：先复现，再判定；不因单次抖动改产品代码（TS-053）。
6. 修完补一条**负控**（故意造 FAIL 证明拦截还在），并在记录区留条目。

## 5. 失败方案登记（跨条目共性）

- **放宽门禁/改断言换绿**：TS-050、TS-030、TS-041、TS-051 均明确拒绝——这是本仓最忌讳的处置。
- **把「没跑」写成「通过」**：外部基准 SKIP、UP-TO-DATE、打印 FAIL 但退出 0（TS-023）同族。
- **用替身/桩的性质当产品性质**：TS-045（`PipedInputStream`）、TS-047（单线程 dispatcher）、TS-038（自家 Csv 读官方 gold）。
- **热缓存下断言「已验证」**：TS-037（依赖校验）、TS-020（语法检查冒充构建）。
- **在错误层修问题**：TS-052（安全修复顺手改 namespace）、TS-049（用 ThreadLocal 传跨线程状态）、TS-039（在回调里统计空行）。
- **以「杀掉进程」证明「它不会再干活」**：TS-043（SYSTEM 进程杀不掉但可吊销注册）。