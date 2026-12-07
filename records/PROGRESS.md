# 升级进度（str-agent-upgrade-playbook v1.0）

- 代码版本：`4c86847`（origin/master；GitHub 公开 main = `7a0ad6d2`，含 S3.1+S3.2）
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

## 发布状态（2026-12-04 S3.3 收口）

- 内部 Git 服务：origin/master = **51aaa1e**（S3.3 提交）；Build Gate run #3854 **红在
  `:bench:benchmark` 的 concurrency-baseline（943/944）**——c64 错误 1/511 +
  c16 fastP95 21ms>3×3ms，**时序 flake**（与 S2.4 SqlDefenseTest 超时 flake 同类：
  依赖真实计时，CI 满载机器抖动；S3.3 语义编解码与并发引擎路径零耦合）。
  本地全量重跑 bench **944/944 ALL PASS**（concurrency 9/9）——追记提交重触发 CI。
- 内部 Git 服务：origin/master = **f56ae25**（追记提交）；Build Gate run #3858 **红在
  `PerfRegression`：brief-latency-1000x20 229ms vs 基线 76ms（2.25x ≥ 1.5 FAIL 阈值）**——
  同为时序 flake：act-runner 跑在本机（act cache 路径实证），追记 CI 运行期间本机
  并发跑 gradle 构建与 bench，CPU 争用直接抬高延迟测量。本地（机器空闲）全量重跑
  perf-baseline **15/15 PASS**。S3.3 改动（codec + owner/metricType additive 字段）
  与 brief 生成路径零耦合。**结论：CI 时序门禁在本机自托管 runner + 并发构建
  场景下假红；代码侧无回归。**后续 CI 重触发安排在机器安静窗口。
- GitHub：main = **25ad3e2**（= 51aaa1e 导出面，9 文件 delta）；CI **green**
  （ci completed/success）。
- sync-public-repo 双写跑通（dual-write sha 逐字节相等，VERIFY 1096 entries）；
  export-public 1851 文件 GATE GREEN。

## 发布状态（2026-12-03 S2.7 收口）

- 内部 Git 服务：origin/master = **b52d7c8**（S2.7 提交）；Build Gate success。
- GitHub：main = **ec760bb3**（= b52d7c8 导出面）；CI success。
- publish.py 全链跑通（双端 green）。sync-public-repo 遇 fork guard（本地 main 落后
  远端一个 docs 提交）——手动 `git reset --soft origin/main` 对齐后重 sync 绿。

## 发布状态（2026-12-03 S2.4 收口）

- 内部 Git 服务：origin/master = **3273d3c**（S2.4 提交，含 apiDump 基线更新）；Build Gate
  run #3783 红在 `:host:test` 的 SqlDefenseTest「超时看门狗」——**与 S2.4 无关的
  时序 flake**（该测试依赖真实计时，CI 满载机器上超时边界抖动；本地重跑绿，
  S2.4 只加事件出口与 SQL 看门狗零耦合）。追记提交重触发 CI。
- GitHub：main = **45b9505**（= 3273d3c 导出面）；CI 待验。

## 发布状态（2026-12-03 S2.3 收口）

- 内部 Git 服务：origin/master = **1cf9022**（S2.3 代码 2a90918 + 追记）；CI run #261 completed/success。
- GitHub：main = **4a54047**（= 2a90918 导出面；docs 追记不进公开导出面是既有管道行为）；
  CI run #46 completed/success。
- publish.py 全链跑通（双端 green）。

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
  - [x] **S2.4 评分事件出口** —— 2026-12-03 完成（约 1 人日）
    - 新增 `core/observability/EvalEvents.kt`：标准事件 `gen_ai.evaluation.result` +
      `gen_ai.evaluation.name` / `score.value` / `score.label` 三字段（semconv 拼写）。
      **失败处理分支落地**：`Otel` 无 `event` 方法（本仓 OTel 内核只有 span/metrics/logs
      三通道）→ 按手册用结构化日志接口发同名事件，字段名保持一致（事件名与字段按
      semconv 拼写落进结构化日志行，观测端配日志导出即与 span 同流）。
    - 挂点一（主，手册验证口径）：`ReportGate.runReportGate` 两处终态 + `assessAnswer`
      —— gateFailed：failed → score 0.0 / label `failed:hard=N,revisions=M`；
      passed → score 1.0 / label `passed`。
    - 挂点二：`BenchMain` 套件汇总处——每套件 score=通过率（passed/total），
      label=passed/failed/skipped，evalName=`bench:<suite>`。
    - 🔴 **挂点三（覆盖率门）不可接（如实记录）**：覆盖率门禁是 CI 侧
      `scripts/coverage-gate.py`（Python），跨语言边界不在 Kotlin trace 链上——
      不硬接（接了要么编数据要么双通道分裂）。
    - 测试：EvalEventsTest（事件名/字段拼写/score 0-1 双态，sink 捕获）+
      ReportGateTest 两条事件锁（**手册验证口径**：gateFailed=true 的运行事件在场
      且 score.value=0；passed→1.0）。反向探针：事件名写错 → 单元测试红。
    - API 基线：EvalEvents 新 public 类 → apiDump 更新 core.api（diff 复核：只增
      一个类），apiCheck 绿。
    - 门禁：`cleanTest test apiCheck` 全绿 / lint 0 err / check-docs 绿 /
      bench **944/944 全 PASS**（bench 事件出口落地不炸套件）。
  - [x] S2.5 跨跳 trace context
    - 读取侧：`McpBridge.handle` 补 `withHeaderTraceparent`——`params._meta`
      缺 traceparent 时从 HTTP 头 `traceparent`/`tracestate` 注入 `_meta`，
      使 HTTP 客户端的 W3C trace-context 头也能续链。显式 `_meta` 优先，不被头覆盖。
      stdio 路径不变（只有 `_meta` 一条通道）。
    - 🔴 **写入侧（如实记录）**：仓内无出站 MCP client 路径——本仓是 MCP server
      （被调方），不出站调别的 MCP server。写入侧 `_meta` 注入已在读取侧实现
      （读到的 traceparent 透传给工具→报告 span 树），出站写入无落地点。
    - 测试：McpTraceTest 两条新测试——HTTP 头 traceparent 回落续链 + `_meta`
      优先于头（反向探针：移除 fallback → 回落测试红、优先测试仍绿）。
    - 门禁：`cleanTest test apiCheck` 全绿 / lint 0 err / check-docs 绿 /
      bench **944/944 全 PASS**。内部 Git 服务 CI success / GitHub CI success。
  - [x] S2.6 OAuth scope 分级与 step-up
    - 新增 `ToolScopePolicy.kt`：`ScopeTier` 枚举（BASIC=`mcp:tools-basic` / WRITE=`mcp:tools-write`），
      7 个工具映射（5 读 + 2 写），未登记工具 fail-closed 默认 WRITE。
    - `OAuthResourceServer.verify` 改为只做 JWT 校验（不再检查作用域）；新增
      `verifyForTool(toolName, accessToken)` 按工具检查 scope tier；新增
      `checkAllScopes` 供迁移模式。`protectedResourceMetadata` 的 scopes_supported
      改为固定列出两个 tier。
    - `McpAuthGate.ensureAuthorized` 返回 `AuthResult(principal, scopes)` 而非 `String?`；
      新增 `ensureToolScope(exchange, toolName, scopes)` 在 tools/call 时按工具检查作用域。
    - `McpBridge.handle`：auth 后存 AuthResult；tools/call 时提取工具名调 ensureToolScope。
    - 迁移期 `STRAGENT_SCOPE_STRICT=0` 回到单 scope 旧行为（checkAllScopes），默认 `1`。
    - 测试：ToolScopePolicyTest（映射锁）+ OAuthResourceServerTest（verifyForTool 按工具
      分级 + HTTP per-tool scope 403 + WWW-Authenticate 带 mcp:tools-write）。反向探针：
      移除 scope check → HTTP per-tool 测试红。
    - 门禁：`cleanTest test apiCheck` 全绿 / lint 0 err / check-docs 绿 / bench 944/944。
      内部 Git 服务 CI success / GitHub CI success。
    - 🔴 教训：export 后 `git add -u` 不暂存新文件——首次 sync 漏了 ToolScopePolicy.kt
      两个新文件，CI 编译失败（Unresolved reference）。补 `git add <new files>` 后重 sync 才绿。
  - [x] S2.7 任务句柄绑定主体
    - `McpSessionContext` 新增 `principalHolder` ThreadLocal + `currentPrincipal()` + `withPrincipal()`——
      与 sessionId 同形制，传输层设置、业务层读取，签名零改动穿透 dispatch。
    - `McpTaskStore.Task` 新增 `principal` 字段；`create` 签名加 principal；`get`/`cancel`/
      `requestCancel`/`update`/`awaitInput`/`deliverAnswers` 全部按 principal 检查归属——
      跨主体取句柄一律返回 null/false。落盘 `lineOf` 加 principal；恢复时旧数据无 principal
      默认 "local"。
    - `McpTaskDispatch.startTask` 读 `currentPrincipal()` 传入 `create`；worker 线程 cancel 用
      `task.principal`；`tasks/get|update|cancel` 读 `currentPrincipal()` 传入 store。
    - `McpBridge.handle` 用 `withPrincipal(auth.principal)` 包裹 dispatch；`serveStreamed` 加
      principal 参数并同样包裹。stdio 路径 `currentPrincipal()` 默认 "local"（无 OAuth 场景正确）。
    - 测试：更新 McpTaskStorePersistenceTest / TaskPartialDraftTest / McpTaskTest 调用签名；
      新增跨主体拒绝测试（alice 创建 → bob 取 null → alice 取非 null）。反向探针：移除
      `get` 的归属检查 → 跨主体测试红。
    - 门禁：`cleanTest test apiCheck` 全绿 / lint 0 err（1537 ≤ 基线 1538）/ check-docs 绿 /
      bench **944/944 全 PASS**。内部 Git 服务 CI success / GitHub CI success。
    - 🔴 教训：lint inline 中文注释（`// S2.7：跨主体拒绝`）命中硬编码中文字符串规则——
      逐行 `// lint:allow zh-first` 豁免（McpTaskStore.kt 5 条 + McpBridge.kt 1 条 +
      McpTaskDispatch.kt 1 条）。
  - [x] S2.8 Token 透传断言
    - 新增 `host/src/test/kotlin/com/stragent/host/NoTokenPassthroughTest.kt`：用 JDK
      HttpServer 回环桩记录出站请求的 Authorization 头，断言 ObjectStorage.fetch
      的 http/https 出站请求**不携带**任何 Authorization 头。
    - 反向探针：在 fetchHttp 的出站请求上加 `Authorization: Bearer reverse-probe-token`
      → 两条测试全红；恢复后全绿。
    - 门禁：`cleanTest test apiCheck` 全绿 / lint 0 err / check-docs 绿 /
      bench **944/944 全 PASS**。
- [x] S3.1 MetricDef additivity/deprecatedAt/replacedBy + SemanticTerm deprecation fields
    - `MetricDef`: `Additivity` enum (ADDITIVE/SEMI_ADDITIVE/NON_ADDITIVE) + `deprecatedAt: Long?` + `replacedBy: String?`
    - `SemanticTerm`: `deprecatedAt: Long?` + `replacedBy: String?`（弃用链）
    - `MetricStore`: `StoredMetric` 序列化同步（additivity 存为字符串）
    - `SemanticStore`: `StoredTerm` 序列化同步
    - `core/api/core.api`: apiDump 更新（新增 enum + 字段，无删除/重命名）
    - 测试：round-trip 保真 + 默认值两条；反向验证（默认改 NON_ADDITIVE → 红）
    - 门禁：`cleanTest test apiCheck` 全绿 / lint 0 err / check-docs 绿 / bench 944/944
    - 内部 Git 服务 CI run #276 green（ParallelTest failFast flaky，空 commit 重触发）
    - GitHub CI run #55 green
    - 提交 `ffb1dd4` + 空 commit `00cce7e`（CI 重触发）
- [x] S3.2 定义语义文件格式（docs/semantic-file-schema.md）
    - 顶层 schemaVersion/terms/metrics；terms[] 与 metrics[] 字段表
    - 校验规则 1–5（schemaVersion=1 / id 正则 / ratio 需 num+den / deprecatedAt→replacedBy / terms ≤ 50）
    - export-public.py CURATED_DOCS 白名单加 semantic-file-schema.md
    - check-docs 绿 / lint 0 err / secret-scan 绿
    - 提交链：`c2a59b3`（文件）→ `6bb1e59`（清 .reference-harness/）→ `a84f9ff`（清 export/）→ `4c86847`（secret-scan 跳 export/ 历史）
    - GitHub CI green（run #47174863860）；内部 Git 服务 CI run #3838 in progress
- [x] **S3.3 实现编解码层** —— 2026-12-04 完成（约 3 人日）
    - 新建 `data/src/main/kotlin/com/stragent/data/SemanticFileCodec.kt`：
      `SemanticFile`/`TermEntry`/`MetricEntry`/`MetricTestEntry`（文件 DTO，不动 core 的
      MetricTest 公开签名）/`ImportReport`/`MetricStoreLike`/`SemanticFileCodec`（export/import）。
    - `SemanticStore.upsertFromFile(entry)`：文件 → kv 唯一写入口（source="file"、
      version+1、到顶拒收）；`MetricStore` 实现 `MetricStoreLike`（`listAll()` =
      BUILTINS + 用户指标，`upsert` 单参转发）。
    - core additive 字段：`SemanticTerm.owner`、`MetricDef.metricType`（apiDump 已更新，
      diff 纯增量：+getMetricType/getOwner + component 位移，与 S3.1 同款）。
    - **相对手册 sketch 的三处扩展（偏离留证）**：
      ① **指标也导入**（sketch 的 import() 只循环 terms——只出不进是半成品）；
      指标导入复用 MetricStore.upsert（自带 validate/冲突），失败按条进 skipped 不炸整批。
      ② **导出含内置指标**（listAll = BUILTINS + list；导入跳过 builtin——编译在引擎不可覆盖）。
      ③ **MetricEntry 补 tests/fields**：schema 文档列了 tests；fields 是列名匹配依据，
      丢了会静默改变行为——schema 文档同步加 fields 行（docs/semantic-file-schema.md）。
    - 校验落地（schema 规则 1–5 全部有对应代码）：schemaVersion=1 / id 正则 / 文件内 id
      重复 fail-fast / ratio 无分子分母 fail-fast / replacedBy 悬空 fail-fast / terms ≤ 50。
    - 测试 `SemanticFileCodecTest` 14 条：手册五条（往返一致/字节一致/同名冲突/超限/
      缺项不删）+ 指标补充（builtin 跳过/ratio 拒绝/id 重复/replacedBy 悬空/非法 id/
      schemaVersion/按条跳过/版本递增/确定性排序）。
    - **反向验证（改坏必红，两个探针各精确 1 红）**：① 禁用术语 id 正则检查 →
      `非法 id 拒绝` 红；② 去掉导出排序 → `导出确定性排序` 红；恢复后全绿。
    - 教训：lint 新文件预算制（3 行中文消息漏 `lint:allow zh-first` 当场红，逐行补齐）；
      测试两处预期写错（往返测试导回同一 kv 会进 updated 非 added——手册口径是空 store；
      skipped 消息无 `metric:` 前缀——那是 orphans 格式），修正后绿。
    - 门禁：`cleanTest test apiCheck` 全绿（5m23s）/ lint 0 err / check-docs 绿 /
      secret-scan 绿 / bench 944/944 ALL PASS。
- [x] **S3.4 增加导出/导入命令** —— 2026-12-04 完成（约 1.5 人日）
    - 新建 `host/src/main/kotlin/com/stragent/host/SemanticFileTools.kt`：
      `stragent_semantic_export`（只读，返回 codec.export() 文本 + 字节数）/
      `stragent_semantic_import`（入参 text，返回 ImportReport 的 JSON：
      added/updated/skipped/orphans/nameConflicts 清单 + 计数）。
    - 注册进 `McpToolCatalog.buildStandaloneTools`（semantic/metrics 依赖已在参数表）。
    - `SemanticFileToolsTest` 6 条：导出文本与字节数 / 工具层往返（added→updated）/
      文件内 id 重复 fail-fast / 缺 text 参数拒绝 / 非法 schemaVersion 拒绝 /
      readOnly 注解（导出 true、导入 false）。
    - **工具面快照**：`--check` 按手册预期红（+2 工具）→ `--write` 46 条 +
      sha256 重写；连带更新 4 处计数断言（McpToolContractTest 默认 46/沙箱 48/
      视觉 47/双就绪 49/db 授权 52；McpSurfaceScanTest 46；ReadSegmentsToolTest 46）。
    - **反向验证（改坏必红）**：工具改名 `stragent_semantic_export_BROKEN` →
      快照 `--check` 精确报「+BROKEN -原名」；还原后绿。
    - 教训：① backtick 测试函数名**禁含点号**（`S3.4` 编译报 illegal characters，
      sed 去点）；② lint 新文件预算制——9 行中文串（描述/参数描述/错误消息）逐行补
      `lint:allow zh-first`；③ `git checkout -- <file>` 对**未跟踪新文件无效**
      （反向验证后改名残留，靠 grep 发现）。
    - 门禁：`test apiCheck` 全绿 / lint PASSED / check-docs 绿 / secret-scan 绿 /
      bench 944/944 ALL PASS。
- [x] **S3.5 `--check` 模式** —— 2026-12-04 完成（约 1.5 人日）
    - `scripts/semantic-check.py`（CI 侧入口）：规范化哈希（`json.dumps(sort_keys=True,
      separators=(",",":")`，ensure_ascii=False）+ 用法提示；文件不存在 exit 1。
    - host 工具 `stragent_semantic_check`（入参 path）：读文件 → canonicalHash；
      运行时 `codec.export()` → canonicalHash；双侧同口径比对 → `{match, fileHash,
      runtimeHash, fileBytes}`。文件缺失/缺参数 fail-fast。
    - **canonicalizer**（SemanticFileTools.kt 内）：递归 sortKeys + 紧凑分隔符，
      与 python 脚本同口径；JsonLiteral 为 JsonPrimitive 子类（internal 类不可
      直接引用，编译实证）。sha256 走 MessageDigest。
    - `SemanticFileToolsTest` +3 条：一致判定（导入种子→导出→落盘→match=true；
      改 definition→match=false，手册验证口径）/ 缺 path 拒绝 / 文件不存在拒绝。
    - 工具面快照 46→47；三处计数断言同步（默认 47 / 沙箱 49 / 视觉 48 / 双就绪 50 /
      db 53；McpSurfaceScanTest/ReadSegmentsToolTest 47）。
    - 教训：① lint 行尾中文注释（代码行尾的 `// 说明`）也要 `lint:allow zh-first`
      （只豁免行**开头**是注释的行）；② 空 store 导出的文本没有种子术语，
      replace 探针是 no-op——check 不一致测试必须先导入种子（测试预期写错第 3 次）。
    - 门禁：`test apiCheck` 全绿 / lint PASSED / check-docs 绿 / secret-scan 绿 /
      bench 944/944 ALL PASS。
- [x] **S3.6 弃用链** —— 2026-12-04 完成（约 1.5 人日）
    - `SemanticStore.listTerms(includeDeprecated: Boolean = false)`：默认过滤
      deprecatedAt 非空项——报告路径/语义块注入/目录查询都不再漏进弃用口径；
      codec 导出与导入冲突面显式 `includeDeprecated = true`（弃用链进文件、
      往返不丢历史）。
    - `runReportGate` 新增 `deprecatedTerms` 参数（apiDump 更新，+2 行纯增量）：
      报告文本引用弃用术语名 → `deprecated_term` **软问题**（不判失败不修订，
      与 untraced_claim 同纪律——显式标记不静默）；`InsightOrchestrator.gateReport`
      从 semantic 过滤弃用项穿参。
    - 测试 +2：`弃用术语默认不出现`（SemanticStoreTest：默认 1 条/显式 2 条 +
      replacedBy 链保留）；`报告引用弃用术语触发门禁`（ReportGateTest：引用报
      deprecated_term、未引用不报、failed=false 软问题口径）。
    - **反向验证（两探针各精确 1 红）**：① 过滤改恒真 → 默认过滤测试红；
      ② 门禁检查改 `if (false)` → deprecated_term 测试红；恢复后绿。
    - 教训：Edit 的 old_string 命中了测试方法头而 new_string 自带闭合括号——
      把「修订抛普通异常」测试体吃了、类提前闭合（grep @Test 计数 + tail
      才发现）；大段替换必须核对 old_string 的边界。
    - 门禁：`test apiCheck` 全绿 / lint PASSED / check-docs 绿 / secret-scan 绿 /
      bench 944/944 ALL PASS。
    - 发布状态（2026-12-04 复核）：内部 Git 服务 `db12e14` 运行 success（树含 S3.4/S3.5，
      覆盖被 cancel 的 `78a1c1d`/`255660c` 旧运行）；GH `2cb8a027` success。
- [x] **S3.7 写 ADR-046** —— 2026-12-04 完成（约 0.5 人日）
    - 手册原文写 ADR-040，但仓内 ADR 已到 AD-045（2026-12-03 批次 S1.4/S2.3 占了
      044/045）——按「只追加、不回改」纪律取下一号 **AD-046**，不沿用手册旧号。
    - 全文（含备选 A/B/C 对比）追加到 `records/archive-2026-12-03-doc-restructure/
      D3-decisions.md`（归档全文是论证权威）；`docs/DECISIONS.md` 手工维护索引行 +
      §3 摘要（背景/决定/代价/回滚四段按手册口径），头部范围 AD-001~046 /
      14 条摘要。
    - 手册要求「ADR 索引能解析到新条目」——check-docs 的 ADR 索引校验在 D3 归档后
      早退（索引移交 DECISIONS.md 手工维护），`check-docs.py` 全绿即为通过口径。
    - 教训：手册编号与实际编号漂移时，**取仓内真实下一号**，并在 PROGRESS 留证
      （手册 S1.x/S2.x 批次已占两个号）。
    - 门禁：check-docs 绿 / lint 绿。
- [x] **S3.8 双读迁移** —— 2026-12-04 完成（代码部分约 1 人日；观察窗口待运行）
    - `SemanticReadMode`（KV/FILE/DUAL）+ env `STRAGENT_SEMANTIC_SOURCE`
      （默认 kv，非法值构造期 fail-fast——typo 不许静默改变读取行为）；
      文件路径 `STRAGENT_SEMANTIC_FILE` > `<home>/semantic.json`（bootstrap 传
      homeDir）。
    - 读分派：DUAL = 文件优先、缺失回落 kv；FILE = 文件单源（缺失 fail-fast，
      真相源必须存在）；损坏文件一律 fail-fast 不静默回落（与 AD-041 fail-closed
      精神一致）。文件术语无时间戳（schema 不含）→ createdAt/updatedAt 置 0，
      排序退化为稳定序（如实登记）。
    - 写分派：DUAL 双写（kv 派生缓存 + 文件真相源，防漂移）；FILE 仅写文件；
      写文件保留 metrics 段（指标归 MetricStore，术语写不得吞指标面）。
      原子写 tmp + `Files.move(REPLACE_EXISTING)`——**Windows 上 File.renameTo
      对已存在目标实证失败**（探针 DEBUG 捕获 IllegalStateException:
      rename failed；FileDatasetStore 早有 delete+copy 兜底，本处用单一可靠原语）。
    - codec：`parse`/`serialize` 公开化（companion），import 与双读共用同一解析
      路径（文件→运行时口径唯一）；Json 配置上移 companion 共享。
    - 测试 +9：双读文件优先/缺失回落/file 单源/file 缺失 fail-fast/kv 默认忽略
      文件/损坏 fail-fast/env 解析非法值/双写同步/file 写保留 metrics。
    - **反向验证（两探针）**：① DUAL 回落改恒空 → 3 红；② DUAL 忽略文件 → 2 红；
      恢复复绿。
    - 教训：① 测试种子 kv 别手写 JSON——StoredTerm 必填字段不全 decode 即空
      （预算制教训第 4 次：测试预期先于语义）；② addTerm 的 id 是 uuid 不是
      name，断言按 name；③ 行尾中文注释（代码行尾 `// 说明`）仍要单独成行或
      lint:allow（SemanticStore 预算红 1 条由此）。
    - 门禁：`cleanTest test apiCheck` 全绿 / lint PASSED / check-docs 绿 /
      secret-scan 绿 / bench ALL PASS。
    - **发布状态（2026-12-04）**：内部 Git 服务 `181c8ff`+`afe9215` → 首次运行 #3879
      **红在 concurrency-baseline 8/9**（c64 错误 2/512 SocketException Connection
      reset + c16 fastP95 14.0ms>3×3ms——与 S3.3 留证的时序抖动**同签名**；测试+
      覆盖率段 CI 内全绿 88.26%，GH 同树绿，代码侧零耦合——bench 并发路径不碰
      SemanticStore）；机器空闲后 workflow_dispatch 重派 #3882 → **success**。
      GH `e9b5637b`（S3.7+3.8 同树）→ success；旧三对 `d4e6de2`/`ef6610e`/
      `2cb8a027` 亦全 success。内部 Git 服务 `78a1c1d`/`255660c` 运行被 cancel（连推
      触发），已被 `db12e14` 绿运行按树 lineage 覆盖（S3.4/S3.5 改动全在其树内）。
      dual-write sha 逐字节相等（VERIFY 1099）。
    - S3.8 迁移操作（备份 kv→导出→review→check→开 dual→跑报告→观察切 file）为
      运行时 runbook，本环境无活部署——代码路径交付，操作待运行时执行。
- [ ] 阶段 3 语义层文件化（S3.9 可选：Ossie 导出器；S3.8 观察窗口运行中）
- [ ] 阶段 4 学习闭环（S4.1–S4.6）
- [ ] 阶段 5 评测方法学（S5.0–S5.5）
- [ ] 阶段 6 工程债（S6.1–S6.6）
- [ ] 阶段 7 可选增强（S7.1–S7.3，需先确认目标用户）

## 变更与验证记录

（每步完成后追记：改了什么、验证命令与实际输出、反向验证结果、耗时）
- [x] **README 按维护手册 v4.1 重构** —— 2026-12-04 完成（约 1 小时）
    - 触发：所有者指令「按照最新的 readme 编写规章重构本项目的 readme 并推送」。
    - 改动（两版同步）：① 切换行固定 ``简体中文` | `English``
      （此前中文版中文为纯文本、英文版英文为纯文本且用词「中文文档」不规范）；
      ② 新增第二章「目录 / Table of Contents」（章节数 10 → 11，条目与标题逐字一致）；
      ③ 贡献指南补规范 §9.10 必答项（PR 接收 / Issue 渠道 / CoC 与 SECURITY 指针，
      CoC 仅 GitHub 端有 → 纯文本提及）。
    - 登记：docs/MIGRATION-2026-12-03.md §8（冻结条款：第三章起内容未动）。
    - 验证：`verify_readmes.py --root`（交付包工具）**TOTAL ERRORS: 0**；
      check-docs 绿（追加段相对链接按 docs/ 解析 → 改 `../README.*` 后复绿）；
      lint 绿；两版 11 章对齐。
    - **export/ 镜像陷阱新面**：README.md/README.en.md 不在 ROOT_FILES/CURATED_DOCS——
      公开端 README **只走 export/ 镜像通道**（overlay 原样复制、不脱敏）。
      旧镜像是标准化前的旧公开版（虚构 Tests 徽章、旧切换行，本就违反现行规则）；
      刷新镜像时若直接 cp 仓库原文件 → 导出闸红（内部 Git 服务 16 处）。修法：镜像必须存
      **脱敏后**内容（复用 apply_replacements 写镜像，残留 0）。删除陈旧镜像让新版
      流过亦为选项，最终按「公开端 README 与仓库版同源」取脱敏镜像。
    - 双端：内部 Git 服务 `905ab4a`；export-public 1854 文件 GATE GREEN → GitHub main
      `b9f3396`（dual-write sha 逐字节相等，VERIFY 1099）。同步时远端有他会话的
      gradlew 可执行位修复（1cbba3a）——fetch + reset --soft 对齐后在其上叠加。
    - **CI 终态**：内部 Git 服务 `6ebaf19`（含 README 重构树）**success**（`905ab4a` 被连推取消，按 lineage 覆盖）。
    - ⚠️ **GitHub 公开仓跨会话冲突**：我的同步 `b9f3396` 落地后，另一会话（修 gradlew
      可执行位 CI 失败）推 `8573140`「回退到上一构建绿树（文档升级待 CI 适配）」——
      把 README 重构一并回滚（GitHub main README 现为旧 22 章公开版）。未擅自重推
      （公开仓 + 跨会话在飞工作），待老大裁决：待其 CI 修复落地后重跑 sync，或维持回退态。

## 2026-12-07 · T-264~T-267（升级四项，本地提交、未推送）
- Kotlin 2.4.21 + Gradle 9.7.1（工具链仍 17）；foojay 1.0.0；bench `synchronized(Int)` 修正；detekt 基线签名重生成。
- 属性测试基座（kotest-property 6.2.7，3 条不变量）；core.api 4935→4330 行（11 文件/62 声明 internal）；DuckDB 2.0.1.0 留用（engine-parity 568/568）。
- 全量 1697/0/13 跳过；容器按新 digest 重建、50 工具 smoke 绿。
- **供应链更正**：签名强制依赖本机公钥缓存（假绿）→ 回退校验和模式，metadata 366 组件自包含，全新 home/容器复验绿。
- 文档：README/INDEX/OPERATIONS/ARCHITECTURE/THIRD-PARTY/MEMORY 版本同步；AD-047；`gen-adr-index.py` 路径修复。
