# 升级进度（str-agent-upgrade-playbook v1.0）

- 代码版本：`f942390`（origin/master；GitHub 公开 main = 4cf7508，公开面无 delta）
- 开始日期：2026-12-02
- 执行人：Claw（WorkBuddy）+ 老大
- 手册：`<本机用户目录>\Desktop\str-agent-upgrade-playbook.txt`（8 阶段 / 40+ 步 / 必做 75.5 人日）

## 口径说明（执行前对齐）

1. 本仓是**内部真源**（内部 Git 服务 origin），公开仓 `Lanigelevent/str-agent` 由
   `scripts/export-public.py` 从本仓导出（`export/` 目录为公开专属手维资产）。
   手册的「声称 vs 实际」观察（CI 只跑 2 道、check-docs 32 错、settings 重复 maven 行）
   **均对公开仓成立**；内部仓 CI（smoke.yml build-gate）已跑全量。
2. 手册预设部分已被 2026-12-02 双仓对齐工作提前完成（公开仓 CHANGELOG.md 已补），
   以实测为准：已完成项验证留证后直接勾，不重复造轮。
3. Windows 纪律：Gradle 必须 `JAVA_HOME=C:/Users/<user>/toolchain/jdk-17`（默认 java 是 21）；
   Python 脚本跑 Gradle 用 `gradlew.bat`（subprocess 不能跑 bash 脚本，WinError 193）。

## 基线读数（S0.1，2026-12-02）

| 命令 | 结果 | 备注 |
|---|---|---|
| `./gradlew :core:compileKotlin` | **PASS**（BUILD SUCCESSFUL, 42s） | up-to-date 缓存命中 |
| `./gradlew test` | **PASS**（BUILD SUCCESSFUL, 31s） | 32 tasks up-to-date；六模块全绿（缓存态=工作区未变） |
| `python3 scripts/check-docs.py` | **PASS**（exit=0） | 47 个 Markdown，0 错 0 警（内部口径全绿） |
| `python3 scripts/lint.py` | **PASS**（exit=0） | no errors；1517+ 警告在预算内（棘轮正常） |
| `./gradlew apiCheck` | **PASS**（BUILD SUCCESSFUL, 16s） | api dump 与公开签名一致 |
| `./gradlew :host:run --args="--list-tools"` | **44 条工具** | `resultType=complete`；与 README/工具面文档声明一致 |
| `./gradlew test jacocoTestReport -Pcoverage` + `python3 scripts/coverage-gate.py` | **PASS**（exit=0） | LINE 合计 23394/26537 = **88.16%** ≥ 基线下限 87.77%（基线 87.87%，2026-10-29） |

环境：
- Gradle 8.10.2（wrapper，SHA-256 固定）；Launcher JVM 17.0.2（JAVA_HOME 指定）
- 全历史 secret 扫描基线：`python scripts/secret-scan.py` → exit=0（未发现未豁免疑似 secret）

## 门禁执行率自检（S0.2，2026-12-02）

`scripts/gate-audit.py`（新建，双面口径：公开仓 = export 文档 vs 公开 CI；内部仓 = 内部文档 vs 自托管 CI）：

| 口径 | 声明门禁 | 已接入 | 本地/opt-in | 未接入 | 执行率 |
|---|---|---|---|---|---|
| **公开仓** | 10 | 3 | 1（secret-scan） | **6** | **30%** |
| **内部仓** | 14 | 13 | 1（realLlmTest 需 Key） | 0 | **93%** |

公开面未接入清单（本表即 S0.4 的靶子）：
- `python scripts/coverage-gate.py` → S0.4 接入
- `python scripts/check-docs.py` → S0.4 接入
- `./gradlew apiCheck` → S0.4 接入
- `./gradlew :bench:benchmark` → S0.4 定时任务
- `./gradlew :bench:externalBench` → S0.4 定时任务
- `python scripts/mutation-verify.py` → S0.4 定时任务

内部面 93% 的 7 条工具/构建命令（:host:run、apiDump、installDist、compileKotlin、
fetch-external-bench、--offline、--no-daemon）不计执行率——它们是示例/构建命令不是门禁。
内部 build-gate 实跑清单与 README:379 描述一致（test+jacoco → coverage-gate → bench →
externalBench → gen-report-libs --check → apiCheck → lint+check-docs → secret-scan）。

## 步骤清单

### 阶段 0 · 准备与止血

- [x] S0.1 取代码并锁定基线 —— 2026-12-02 完成（基线读数见上表，约 0.5 人日）
- [x] S0.2 建立门禁自检脚本 `scripts/gate-audit.py` —— 2026-12-02 完成（公开 30%/内部 93%）
- [x] S0.3 check-docs 对公开仓可通过 —— 2026-12-02 完成（公开面 0 错；反向验证全过，约 1 人日）
  - 改动：①`check-docs.py` D4–D8+memory 改 OPTIONAL_DOCS（在场仍校验头字段，缺失跳过）；
    导航令牌按「本检出存在」过滤；②**反向验证暴露真缺口并已补**：脚本原本没有任何
    「结构被掏空」检查（两面删掉全部 `## ` 标题都 exit=0），新增 `check_structure`
    （在场主干文档必须有 ≥1 个 2–6 级标题）；③`gen-adr-index.py` 加表格体回退
    （公开 D3 无 `### AD-` 小节，仅表格——回退仅在零标题时启用，不重复计数内部台账）
    + 可选路径参数 + 解析前剥已生成索引块（自指污染 15→30 的 bug 已修）；
    ④公开 D1/D2/D3 补「创建/状态/权威范围」头字段；⑤公开 D3 写入 ADR 索引块（15 条）。
  - 验证：内部 check-docs exit=0（47 文档 0 错）；导出面（build/export-public）exit=0（5 文档 0 错）；
    反向①删 D1 全部 `## ` → exit=1（[结构]）；反向②删头字段 → exit=1（3×[头字段]）；恢复 → exit=0。
- [x] S0.5 secret 扫描验证 —— 2026-12-02 完成（发现并修复 2 个真缺口，约 1 人日）
  - **缺口①（规则漏类）**：原 6 条规则无 GitHub 令牌类（ghp_/gho_/…），手册探针 `ghp_aaa…` 完全不命中
    ——本项目双仓同步实际用该类凭据，属真覆盖洞。已补 SEC-007 + selftest 负控 + 干净样例。
  - **缺口②（扫描面）**：工作区扫描只扫 `git ls-files`（已跟踪），手册「cp 探针文件后直接扫」的
    未跟踪文件不在扫描面。已扩为 跟踪 + 未跟踪未忽略（`git ls-files --others --exclude-standard`）。
  - 顺带发现：新规则命中 PiiShieldTest.kt 的 T-203 伪造夹具（字母表顺序假 token），逐条确认非凭据，
    按纪律入 allowlist（带理由），不盲白。
  - 验证：`--self-test` 7 规则负控 + 7 干净样例 OK；正向全仓+全历史 exit=0；
    反向（手册原样 cp 未跟踪探针）exit=1 精确指 `LeakProbe.kt:1`；恢复 exit=0。
  - **公开面口径裁定**：扫描器不进公开导出（SEC-004 规则本体含内部平台名，违禁词闸按设计拦截），
    对齐既有导出边界「内部运维工具不外发」与手册回滚预案（「由内部 CI 执行」）。公开 CONTRIBUTING
    原先声明 `python scripts/secret-scan.py` 但公开仓无此文件（假声明），已改为诚实口径：
    「secret 全历史扫描由发布流水线 CI 执行」；公开 README 供应链行同步注明「发布流水线 CI」。
- [x] S0.6 补 CHANGELOG（三处引用核对）—— 2026-12-02 完成（文件既有，引用齐全，0.25 人日）
  - CHANGELOG.md 存在（Keep a Changelog/SemVer，2026-12-02 双仓对齐时入公开仓）；
    README.md、gradle.properties、build.gradle.kts 三处引用均指向它；公开 README 亦有链接。
- [x] S0.7 版本单源 —— 2026-12-02 完成（漂移比手册描述更深，被存量测试当场抓住，约 1.5 人日）
  - 手册只见 `plugin.json 1.0.0 vs 构建 1.1.0`；实测版本载体有**三个**：Kotlin 清单字面量
    （`StrAgentPluginManifest.kt`）、随包资源 `str-agent.plugin.json`、`.zcode-plugin/plugin.json`
    ——全部钉着 1.0.0。只同步 zcode 后 `HostIntegrationTest ③「清单可发现——三者一致」`当场变红
    （expected 1.0.0 but was 1.1.0）——这测试就是版本漂移的真哨兵，红绿本身就是双向证据。
  - 根因修法：`generatePluginManifest` 扩为同步两个 JSON 载体（zcode + 随包资源）← project.version；
    Kotlin 字面量更新为 1.1.0；测试改为对 `BuildInfo.version`（= 根构建 version，单一事实源）
    断言三载体一致——**手写漂移即红的棘轮**，不再依赖人肉记忆同步。
  - 验证：`./gradlew :host:generatePluginManifest` 后 grep 两 JSON 均 1.1.0 = `./gradlew -q properties`；
    `:host:test --tests '*HostIntegrationTest*'` 绿；全量 `cleanTest test apiCheck` 绿（6m09s）。
- [x] S0.8 工具面快照门禁 —— 2026-12-02 完成（44 条快照落盘，双向验证过，约 1 人日）
  - 新建 `scripts/tool-surface-snapshot.py`（--write/--check；Windows 走 gradlew.bat——
    subprocess 不能跑 bash 形态 ./gradlew，同 publish.py 纪律）；快照落
    `bench/baseline/tools.snapshot.json` + `.sha256`（44 条，sha256=72bc3131…）。
  - 验证：`--check` 一致 exit=0；反向（临时给 stragent_import_table 的 description 加字）
    → exit=1 精确打印 `~ stragent_import_table（变更字段：description）`；撤回后复绿。
- [x] S0.4 门禁接进公开 CI —— 2026-12-02 CI 已接线；gate-audit 复测：公开 30%→**100%**、内部 93%、exit=0
  - 公开 ci.yml：测试步并入 `jacocoTestReport -Pcoverage`（一次跑完，不双跑全量测试）→
    新增 Coverage gate / Docs consistency / API binary compatibility / Tool surface snapshot 四步。
  - 新建公开 `heavy-gates.yml`（每周一定时 + 手动）：bench:benchmark / externalBench / mutation-verify
    ——gate-audit「schedule 候选」口径的落地：重型门禁有真实 CI 记录但不挤占 PR 30 分钟预算。
  - 内部 smoke.yml build-gate 补「工具面快照门禁」步（S0.8 接线）。
  - 偏差记录：手册 S0.4 的 `fetch-depth: 0` 未采用——secret 扫描留内部 CI（见 S0.5 裁定），
    公开 CI 无任何历史依赖检查，全历史拉取只增耗时不增判据。
  - 反向验证（CI 变红）：随发布管道跑一次留证（本地可验部分已双绿）。
- [x] S0.9 表述与配置清理 —— 2026-12-02 完成（五项全清，0.5 人日）
  - ①settings.gradle.kts 各块删 aliyun/google 重复行（导出后 `repo.maven.apache.org` 4→**2**）；
    ②bench 描述「8 套件」→「13 套件」；③公开 README「零三方运行时依赖（纯 JDK）」→
    「分析核心只依赖 kotlinx-serialization 与 kotlinx-coroutines；PDFBox/Batik 与 DuckDB 为登记例外」
    （与 core 实际依赖树一致，实测 compileClasspath 佐证）；④README CI 表格两处对齐实际
    （内部 build-gate 行补 tool-surface/模板校验步；公开 README scripts/ 行去掉未随仓的
    secret 扫描/导出管道，补覆盖率门禁/工具面快照）；⑤mcp-tool-surface.md 快照日期 → 2026-12-02。
  - 验证：导出 settings `grep -c 'repo.maven.apache.org'` = 2；`纯 JDK` 两 README 均 0 命中；
    仓库配置改动后 `:core:dependencies` 实解析通过（kotlinx-* 树完整）。
- [x] 阶段 0 收口门禁（2026-12-02 全量实跑）：lint 0 err / check-docs 47 文档 0 错 / secret-scan
  self-test 7+7 + 全历史干净 / gate-audit 公开 100% 内部 93% / tool-surface --check 44 条一致 /
  `cleanTest test apiCheck` 全绿 / bench **944/944 ALL PASS**（3 外部套件缺数据显式 SKIP）/
  导出违禁词闸 GREEN（922 文件）。
- [x] 阶段 0 验收（八项）——2026-12-02，7/8 已实证 + 1 项待 GitHub CI 实证：
  ① gate-audit 执行率公开 100%/内部 93%（剩余仅 realLlmTest opt-in）✓
  ② check-docs exit=0 且删标题/删头字段变红（双向实证）✓
  ③ 四个新 step：**GitHub CI 实证完成**（run 46935517646 全绿：Coverage/Docs/API/
     Tool-surface 四步 success + lint）；内部 Git 服务 CI 已含工具面快照步（见下方发布状态）
  ④ secret-scan 正向绿 + 埋假 key 红（LeakProbe.kt:1 精确命中）✓
  ⑤ CHANGELOG 存在且 README/gradle.properties/build.gradle.kts 三处引用 ✓
  ⑥ 插件清单版本 = 构建版本（三载体 1.1.0 = BuildInfo 1.1.0）✓
  ⑦ tool-surface --check 44 条一致 ✓
  ⑧ 四处表述漂移已改 ✓

## 发布状态（2026-12-03 S2.3 收口）

- 内部 Git 服务：origin/master = 待推（S2.3 提交，含 apiDump 基线更新）；CI 待验。
- GitHub：main = 待推（S2.3 导出面）；CI 待验。

## 发布状态（2026-12-03 S2.2 收口）

- 内部 Git 服务：origin/master = **c54b3eb**（S2.2 提交）；CI run #259 completed/success。
- GitHub：main = **0221f6e**（= c54b3eb 导出面）；CI run #45 completed/success。
- publish.py 本次全链跑通（机器负载缓解，未再触发 CI 等待超时误报）。

## 发布状态（2026-12-03 S2.1 收口）

- 内部 Git 服务：origin/master = **46b32a8**（S2.1 提交）；CI Smoke / Build Gate 均 success。
- GitHub：main = **2b9d733**（= 46b32a8 导出面）；build-gate completed/success。
- publish.py 再次在 CI 等待阶段 SIGTERM（满载误报），推送实际已完成，
  API 轮询双端终态补验均绿。

## 发布状态（2026-12-03 S1.5+S1.6 收口）

- 内部 Git 服务：origin/master = **3fc88ef**（S1.5+S1.6 合并提交）；CI 三门禁全绿
  （Smoke / Build Gate / Mutation Gate 均 success）。
- GitHub：main = **3200ae5**（= 3fc88ef 导出面）；CI run build-gate **success**。
- publish.py 在 CI 等待阶段被 SIGTERM（共享机器满载，25 分钟上限误报——
  已知工程债，阶段 6 候选），但导出+推送实际已完成，仅终态等待被切断；
  改由 API 轮询补验双端终态（均绿）。教训已沉淀：变异套件/发布管道运行期间
  不得 git commit（会捕获注入中间态），提交一律等脚本 finally 还原后。

## 发布状态（2026-12-03 凌晨收口）

- 内部 Git 服务：origin/master = **7c445ce**（阶段 0 共 8 提交：4164a1f/d65e8d5/6ee659d/5085171/
  4d56cbe/87a69b0/2e4bd7c/7c445ce）。Smoke 全绿；Build Gate run #240 在共享机器满载下
  跑得很慢（另一项目的 Gradle 8.13 守护占 CPU 98%，非本仓问题），终态以 run 为准。
- GitHub：main = **cd27e0f**（内容 = 7c445ce 导出面）；CI run 46935517646 **全绿**。
- 双写阻塞已解除（老大补了 PAT 的 Workflows 权限；`tree + .github/workflows/ 路径 → 201` 实证）。
- **S0.8 追补（跨平台一致性）**：GitHub CI 首跑暴露快照 44 条全条不一致——根因是
  `--list-tools` 的 stdout 经 Gradle JavaExec 转发被按平台默认码重编码（Windows GBK 把
  中文毁成 U+FFFD 固化进快照）。修法：host `--list-tools <path>` 文件通道 UTF-8 直写 +
  快照脚本走文件通道。**双向证据**：修复前 内部 Git 服务 run（2e4bd7c）恰好红在「工具面快照门禁」
  步、GitHub run（f9d0e6b）同红，修复后两端同绿——门禁在 Windows/Linux 双平台都真的在比对。
- 管道顺带修的两个真缺陷：①publish preflight 拦 ahead≠0 与「一键含推送」裁定矛盾
  （push 阶段永远推不出新提交）→ 放行 ahead、拦 behind/分叉；②sync 遇 workflow 路径
  403 只吐 traceback → 改为可执行指引。
- 遗留观察：publish.py 的 CI 终态等待上限 25 分钟，在共享机器满载时会误报超时
  （判据本身没错——run 确实未完；但发布脚本需容忍并改为「超时后继续轮询/人工确认」，
  列入阶段 6 工程债候选）。

### 阶段 1–7

- [x] 阶段 1 校验器正确性（S1.1–S1.6，五类绕过口子 + 变异验证）——2026-12-03 全部完成
  - 验收：`cleanTest test apiCheck` 全绿 / 新增对抗用例 21 条（≥12）/ 变异杀死率 97.5%（≥80%，
    阶段 1 新增 5 个变异体全 KILLED）/ bench 944/944 与基线一致（gateFailed 无变化）/
    S1.1–S1.5 每条修复均有「改坏必红」证据（出口标志：五类绕过口子全部锁死）
  - [x] **S1.1 科学计数法归一** —— 2026-12-03 完成（约 0.5 人日）
    - `VerifyCore.normalize` 加 `expandScientific`（BigDecimal 展开，指数越界 ±308 不展开
      不炸、判 null）；`NUMBER_TOKEN` 与算式 `EXPR` 加 e 后缀。
    - **偏离手册一处并注明理由**：e 后缀只接在**带小数点的尾数**后（`1.2e5` 收、
      裸整数 `5e8` 不收）——否则十六进制哈希行（`a3f5e8b2…` 里的 `5e8`）会往 brief
      白名单塞 5×10^8 假数，门禁被反向放宽。负控测试钉住。
    - 新测试 4 条（归一/小值不得背书/等值互认/哈希负控）；反向验证：
      `expandScientific` 退化为不展开 → **4/4 全红**；撤探针复绿。
    - 门禁：`cleanTest test apiCheck` 全绿（含全模块回归）。
  - [x] **S1.2 中文字段名白名单校验** —— 2026-12-03 完成（约 0.5 人日）
    - `checkFields`：中文引号内容不再一律 `continue`（旧口径下中文报告字段门禁=关闭），
      改「形似字段名」判定（2–20 字、无空白、以字母/汉字结尾）；`NOT_A_FIELD` 追加
      分析语汇（增长/同比下降/环比/占比/合计/均值/结论/建议…），防 2 字强调词误报。
    - **偏离手册一处并注明理由**：形似字段判定只对**含非 ASCII** 的引用启用——ASCII
      引号内容维持旧口径（不放宽英文多词字段名的校验）。负控用例钉住该边界。
    - 新测试 5 条（幻觉拦截/正常引用/空白与非字母结尾负控/分析语汇负控+正控/
      ASCII 口径保持）；**双向反向验证**：A) 退回「中文一律跳过」→ 正控 2 条红；
      B) 去掉形似门（全收）→ 负控 1 条红；恢复后全绿。
    - 门禁：`cleanTest test apiCheck` 全绿（42 任务）；bench **944/944 全 PASS**
      （手册风险条款：存量报告零新增命中）。
    - ⚠️ 证据强度如实记录：bench 夹具**不含「」引用**（资源里 `「` 计数 0），bench
      对 S1.2 是空信号；误报控制靠新增的定向负控用例（含现实强调句 4 例）而非 bench。
  - [x] **S1.3 收紧假设句豁免** —— 2026-12-03 完成（约 0.5 人日）
    - 假设句拆强弱两档：强假设（假设/若该/如果是/假如/设…为）出现即豁免；弱举例
      （例如/比如/打个比方/待查）还需确认不是事实主张——带指标词或带金额/数量单位的
      数字即按事实主张处理。
    - **手册实现会挂在自己的测试上**（已核实）：FACTUAL_CLAIM 原表不含「采购额」，
      `例如，某客户年采购额 3800 万元` 按手册代码仍被豁免。按根因补两道闸：
      ①指标词表追加 采购/金额/收入/营收/支出/费用/单价/价格/销量/产量/产值/投资/预算/
      税额/欠款/库存；②新增 MONEY_UNIT（数字后跟 元/万元/亿元/万亿/千/万/亿）——
      词表外的指标（「某客户付了 3800 万元」）也拦。
    - 新测试 5 条（手册两条 + 纯举例隔离负控 + 金额单位单独生效 + 强假设仍豁免）；
      **双向反向验证**：A) 去掉事实判别（太松）→ 2 条正控红；B) 弱举例一律不豁免
      （太紧）→ 纯举例负控红；恢复后全绿。
    - 门禁：`cleanTest test apiCheck` 全绿（42 任务）；bench **944/944 全 PASS**。
    - 🔴 **CI 抓到的真红（已修）**：S1.2 的 内部 Git 服务 Build Gate 红在 step 12 静态检查——
      `VerifyCore.kt` 警告 30 > 基线 25（新增 5 条「硬编码中文字符串」，全是门禁正则本体，
      不可 i18n）。按文件既有纪律逐行 `// lint:allow zh-first（门禁规则本体）`（b81c2bd），
      lint 回绿（Errors 0、Warnings 1537 ≤ 基线 1538）。教训：本地收口只跑了 test/apiCheck，
      漏了 lint.py——门禁清单里的必跑项。
    - 🔴 **CI 抓到的第二处真红（已修）**：Mutation Gate 锚点自检失败——
      `hypothetical-number-cap-10` 的锚点 `return countNumbers(line) <= 2` 被 S1.3 重写掉了。
      按手册失败表更新锚点为新形态（`if (countNumbers(line) > 2) return false` → `> 10`），
      锚点自检 36/36 通过、该变异体 KILLED；受影响的另一变异体
      format-example-ignores-factual 复跑也 KILLED。
    - ⚠️ 证据强度如实记录：bench 语料无「例如/比如」句，该信号对 S1.3 也为空；
      收紧的误报风险本身较低（只在数字无依据时才报，有依据的仍放行），误报控制靠
      定向负控用例。变异脚本无 isHypothetical 锚点，无冲突。
  - [x] **S1.4 统一算式容差** —— 2026-12-03 完成（约 0.5 人日）
    - `checkArithmeticAll` 的 `max(|v|×0.5%, 0.0005)` → **`min(tolerance(v), |v|×0.5%)`**：
      统一到正文分档容差（大数档 0.1%/0.05% 更严、与正文一致），但**加相对上限保护**——
      `tolerance` 在 |v|<10 时由 0.05 绝对底托住（跨源「均值约 230」四舍五入设计），
      算式是同一式子算出的数，0.05 绝对底会放过占比类 5–15% 相对误差（实测 `1÷3=0.38`
      相对差 14%，纯 tolerance 口径会放行）。
    - 按手册要求为本处偏离立 **AD-044**（docs/D3-decisions.md，索引 41 条已重生成）。
    - 新测试 3 条 + 2 条负控（大数档位收紧 / 小值不被绝对底放宽 / 精度内小值仍放行）；
      **双向反向验证**：A) 纯 `tolerance(expected)`（手册字面）→ 小值占比红；
      B) 旧 `maxOf` 公式 → 大数档位红；恢复后全绿。
    - 变异锚点预更新：`arithmetic-tolerance-unbounded` 锚点随实现改为两行形态，
      自检 36/36 通过、该变异体 KILLED（按上轮教训先跑自检再推）。
    -     门禁：lint 0 err（1537 ≤ 基线 1538）/ check-docs 绿 / `cleanTest test apiCheck` 全绿 /
      bench 944/944 全 PASS（faithfulness 8/8 不变，无新增命中）。
  - [x] **S1.5 结构数定位改用 token 偏移** —— 2026-12-03 完成（约 0.5 人日）
    - `isStructural` 增 `start: Int = -1` 参数：`rawPos = if (start >= 0) start else
      trimmed.indexOf(raw)`；唯一生产调用处（VerifyReport 的 extractNaturalNumbers 遍历）
      传 `item.start`；未传偏移处维持 -1 走旧行为（向后兼容，测试里直接调用的旧形态不变）。
    - 🔴 **手册用例不判别（如实记录）**：手册示例「2024 年营收 500 万，同比增长 2024%」
      修复前后都绿——年份豁免（STRUCT_YEAR + STRUCT_TIME_WORD）只看整行有无时间词、
      与位置无关，且第二个 token 的 raw 带 % 后与第一个不同形，indexOf 本就命中正确位置。
      该用例保留为端到端回归锁，真正判别修复的是另补的两条控制。
    - 新增测试 4 条：①手册用例适配实际 API（回归锁）；②序数判别控制「第 3 章讲了 3 个
      论点」——修复前第二个 3 被「第」前缀代言豁免（计数 0），修复后计数恰 1；③零与一
      判别控制「第 1 项已处理，共 1 例」——同形态；④单元级 isStructural start 参数三态
      （序数豁免/数据主张不豁免/未传维持旧口径）。
    - **双向反向验证**：`rawPos` 退化回 `trimmed.indexOf(raw)` → 恰好 2 条报告级控制 +
      1 条单元控制变红（3/3 判别控制全红），手册用例保持绿（印证其不判别）；恢复后全绿。
    - 变异脚本：新增变异体 `structural-position-ignores-start`（锚点自检 36→37 全过），
      `structural-exemption-disabled` 锚点同步更新为传 start 的新调用形态。
    - 门禁：`cleanTest test apiCheck` 全绿（42 任务）/ lint 0 err / check-docs 绿 /
      bench **944/944 全 PASS**（存量语料零影响）。
  - [x] **S1.6 负控与变异验证** —— 2026-12-03 完成（约 1 人日）
    - 每条修复的反向用例齐备：S1.1–S1.5 各自「改坏必红」证据见各条目（本轮 S1.5 双向
      探针：rawPos 退化回 indexOf → 3 条判别控制全红）。
    - 变异测试：`mutation-verify.py` 全量 **39/40 KILLED，杀死率 97.5%**（≥80% 门槛）。
      唯一 SURVIVED `normalize-drops-halfwidth-percent` 为**阶段 1 之前就存在**的
      老幸存者（半角 % token 丢失形态无对应用例），非本轮引入，列入观察不强行加断言。
    - 🔴 补齐阶段 1 三处无变异覆盖的修复（新增 3 个变异体，全部 KILLED）：
      `scientific-notation-not-expanded`（S1.1）/ `chinese-field-check-bypassed`（S1.2）/
      `weak-example-exempts-factual`（S1.3）——满足「本次新增变体 ≥5 KILLED」
      （连同 S1.4 的 arithmetic-tolerance-unbounded 与 S1.5 的
      structural-position-ignores-start，阶段 1 新增 5 个全 KILLED）。
    - 变异体总数 37 → 40；锚点自检全过；报告
      `build/reports/mutation-verify-2026-12-03_163127.md`。
    - ⚠️ 过程教训：变异套件运行期间**不可 git commit**（脚本逐体改写源文件，
      提交会捕获注入中的中间态——本轮 git diff 复核时抓到 percent 变异体注入态，
      幸未提交；等套件 finally 还原后再提交）。
- [ ] 阶段 2 协议与安全（S2.1–S2.8）
  - [x] **S2.1 列表结果补缓存提示** —— 2026-12-03 完成（实测口径，0.25 人日）
    - 🔴 **手册前提已过时**：手册称「当前 tools/list 两者都没有」——实测 T-163
      （commit 4b3e9c0）已落地：`tools/list` 带 `ttlMs=60_000` + `cacheScope="private"`
      （目录随运行时授权收放 → private + 短 TTL，语义比手册的 session/300s 更贴本仓），
      `server/discover` 带 `ttlMs=3_600_000` + `"public"`，且 McpConformanceTest
      两条用例已锁（282–293 / 264–279）。按「已完成项验证留证后直接勾」不重复造轮，
      不做手册的 withCacheHints 重构（内联 put 语义更清楚、已有测试锁住）。
    - 🔴 **手册三方法假设不成立**：本服务是**纯 tools 型**（capabilities 只声明
      tools/tasks/elicitation/extensions，instructions 自述「仅作为工具存在」），
      `prompts/list`、`resources/list` 分支**不存在也不该存在**——假装有这两个能力
      才是协议违规。
    - 真正补的缺口：新增用例「未声明的 list 方法按协议拒绝」——锁定 prompts/list、
      resources/list 走 `McpMethodNotFoundException(-32601)` 且指名方法（此前无任何
      测试锁这条拒绝路径；反向探针实证：else 分支回空对象 → 新用例 + 既有未知方法
      HTTP 用例**双红**，恢复后绿）。
    - 门禁：`cleanTest test apiCheck` 全绿（42 任务）/ lint 0 err / check-docs 绿 /
      bench BUILD SUCCESSFUL。
  - [x] **S2.2 内部工具目录形状对齐** —— 2026-12-03 完成（0.25 人日）
    - `AbilityService.dispatch` 的 `stragent_tools_list` 此前只回 `{tools: [...]}`，
      缺 `resultType` 判别字段，与 MCP `tools/list` 形状不一致（外部 Agent 一套
      解析逻辑吃两个口是设计目标）。补 `resultType="complete"` + 缓存提示
      （`ttlMs=300_000` / `cacheScope="session"`，按 S2.1 手册 helper 默认口径）。
    - 新增形状锁（ToolsPortTest）：断言 resultType/ttlMs/cacheScope/tools 四键齐全；
      既有目录测试（只读 tools）不受影响。
    - **反向验证**：撤掉三键 → 形状锁红、目录测试仍绿（证明锁的是新形状而非目录内容）；
      恢复后全绿。
    - 影响面核查：main 源码无 stragent_tools_list 消费者（对外扩展口，供外部 Agent），
      execAbility 包装层 `{ok, result}` 内层加键安全。
    - 门禁：`cleanTest test apiCheck` 全绿（42 任务）/ lint 0 err / check-docs 绿 /
      bench **944/944 全 PASS**。
  - [x] **S2.3 OTel 属性名校准** —— 2026-12-03 完成（约 1 人日）
    - `GenAiAttrs` 加 `PROVIDER_NAME="gen_ai.provider.name"`（semconv v1.37.0 起
      system → provider.name）；埋点（InsightTrace 根 span）**直接替换**为写新名；
      `SYSTEM` 常量保留在映射层带 `@Deprecated`（双写触发条件：观测端只认旧名时
      补双写一个版本周期——写进 ADR-045，不预先双写避免 kotlinc deprecation 噪音）。
      另补 `INPUT_TOKENS`/`OUTPUT_TOKENS`/`FINISH_REASONS` 标准常量（映射层就位，
      契约扩展出拆分后埋点）。
    - 🔴 **偏离一处（手册子项不可执行，立 ADR-045）**：手册要求「额外写 INPUT_TOKENS /
      OUTPUT_TOKENS」——但 `LlmClient`/`ChatResult` 契约只有 `totalTokens`，拆分不可得，
      写这两个键只能编造（与「不编数」纪律冲突，既有负控 InsightTraceTest 已锁
      「attrs 不得含这两键」）。按偏离处理：常量入映射层，契约扩展后埋点。
    - 测试同步三处：InsightTraceTest（新名在场 + 旧名不在场断言）/ OtelReportTraceTest
      （host 端到端）/ JaegerOtlpE2ETest（**OTLP wire 级**：新名到达导出格式 +
      旧名不在 wire——改名在真实导出路径上落地）。
    - **反向验证**：埋点退回旧名 → InsightTraceTest 红（provider.name 缺失 + 旧名
      在场双断言）；恢复后绿。
    - API 基线：`GenAiAttrs` 新增 4 个 public 常量 → `apiDump` 更新 core.api
      （diff 复核：只增 4 行常量，SYSTEM 保留），apiCheck 绿。
    - lint 教训：`@Deprecated` 注解消息里的中文命中「硬编码中文字符串」规则
      （注解参数行不以注释前缀开头）——注解消息改英文（开发者元数据，非 UI 文案）。
    - 门禁：`cleanTest test apiCheck` 全绿（42 任务）/ lint 0 err / check-docs 绿 /
      bench **944/944 全 PASS**。
  - [ ] S2.4 评分事件出口
  - [ ] S2.5 跨跳 trace context
  - [ ] S2.6 OAuth scope 分级与 step-up
  - [ ] S2.7 任务句柄绑定主体
  - [ ] S2.8 Token 透传断言
- [ ] 阶段 3 语义层文件化（S3.1–S3.9）
- [ ] 阶段 4 学习闭环（S4.1–S4.6）
- [ ] 阶段 5 评测方法学（S5.0–S5.5）
- [ ] 阶段 6 工程债（S6.1–S6.6）
- [ ] 阶段 7 可选增强（S7.1–S7.3，需先确认目标用户）

## 变更与验证记录

（每步完成后追记：改了什么、验证命令与实际输出、反向验证结果、耗时）
