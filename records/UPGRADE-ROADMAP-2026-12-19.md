# str-agent 后续升级优化路线（2026-12-19）

> **状态**：**R-01~R-20 全部落地（2026-12-20），R-20 为合成基准**｜ **性质**：后续升级优化路线；W0 发 1.1.1，W1 发 1.2.0，W2 发 1.3.0，W3/W4 发 1.4.0
> **依据**：2026-12-19 方案审阅/对话路由上线后的发布复盘、覆盖率读数与代码审查
> **任务编号**：本文件使用 `R-xx` 规划编号；本轮只确定路线，不登记 D7；后续启动时按 `T-269+` 登记到 `records/D7-tasks.md`
> **实施状态**：**R-01~R-20 已全部建卡并落地**——T-269~T-288；R-20 真实 30 份材料未提供，当前为合成评分卡
> **不做什么**：UI/安装包（AD-020）、NL-to-SQL（AD-013/AD-024）、任意 Python/pandas 执行平台、多租户/SaaS、公网化运维；这些不因本路线改变

---

## 一、结论

当前系统功能已可用、双端 CI 已绿，但仍有 **一处发布安全顺序缺陷、两处门禁可信度缺口、一层覆盖率余量不足**，以及审阅/交互在 PDF、XLSX、DOCX、联网核实与移动呈现上的精度欠账。

优化顺序不应按“功能看起来酷”排，而按**失败代价**排：

1. **先修发布链**：不能让 内部 Git 服务 CI 红灯的代码先进入 GitHub 公开镜像。
2. **再修门禁**：本地 `publish.py` 必须真的重跑测试、必须能拦住覆盖率回退。
3. **再补覆盖与可维护性**：覆盖率只比下限高 0.26pp，且两个新规则文件靠抑制压复杂度。
4. **最后做审阅/交互精度**：PDF 图表、XLSX 公式、DOCX 批注锚点、联网 claim 级核实、手机 7 段摘要、路由评测。

**如果只做一件事**：先做 R-01。它影响的是“红灯代码是否可能已经公开”。

---

## 二、路线总览

| 波次 | 主题 | 规划任务 | 目标版本 | 预计 | 退出条件 |
|---|---|---|---|---|---|
| W0 | 发布可信度止血 | R-01 ~ R-04 | 1.1.1 | 1–2 天 | 内部 Git 服务 红时 GitHub 零写入；本地门禁真实执行；覆盖率本地可拦 |
| W1 | 覆盖率与可维护性 | R-05 ~ R-08 | 1.2.0 | 1–2 周 | 总覆盖率 ≥92%；host ≥88%；`ReviewChecks`/`outcomeToJson` 拆分完成 |
| W2 | 审阅精度 | R-09 ~ R-14 | 1.3.0 | 2–3 周 | PDF 图表/表格、XLSX 公式/图表映射、DOCX 锚点、路径安全、联网分级、输出限额均有测试 |
| W3 | 交互与呈现 | R-15 ~ R-18 | 1.3.x / 1.4.0 | 1–2 周 | 路由评测集、followup 前置路由、手机 7 段摘要、审阅可观测性 |
| W4 | 可选增强 | R-19 ~ R-20 | 1.4+ | 按需 | 规范 DSL、性能预算与大规模材料基线 |

**实施原则**

- **先红后绿**：每个 P0/P1 任务先写能红的负控，再修到绿；不允许“改判据换绿”。
- **不降基线**：覆盖率、lint、工具面快照的基线只收不放；确需调整时单独记录理由与影响面。
- **行为中性重构**：R-05/R-06 只拆结构，不改输出；用快照/逐字段对拍证明零差异。
- **发布即证据**：每个任务完成必须有命令、测试数或实跑记录，不能只写“已完成”。

---

## 三、W0 · 发布可信度止血（P0）

### R-01 · 调整发布顺序：内部 Git 服务 CI 通过后才同步 GitHub

- **优先级**：P0
- **预计**：0.5 天
- **问题证据**：`scripts/publish.py` 当前顺序为 `:426` push 内部 Git 服务 → `:448` sync GitHub → `:471` 才 `wait_ci("内部 Git 服务", ...)`。2026-12-19 首次发布 内部 Git 服务 run **#312** 覆盖率失败时，GitHub 镜像 `96acc26a` 已经写入。
- **动作**：
  1. 把 `main()` 拆成显式阶段：`push 内部 Git 服务 → wait 内部 Git 服务 CI → export/sync GitHub → wait GitHub CI`。
  2. 内部 Git 服务 CI 非 `completed+success` 时立即返回，且**不执行** `STAGE EXPORT INDEX` / `SYNC GITHUB`。
  3. 在 `--self-test` 增加负控：模拟 内部 Git 服务 red，断言 export 仓 HEAD 不变、sync 调用次数为 0。
  4. 更新 `scripts/publish.README.md` 阶段表与手册 §二顺序。
- **验收**：
  - `python scripts/publish.py --self-test` 新增 2 条以上判据全过。
  - 伪造 内部 Git 服务 red 的 dry-run/单测证明 GitHub 零写入。
  - 实跑日志阶段顺序为 `PUSH → CI GITEA GREEN → SYNC → CI GITHUB GREEN`。
- **依赖**：无。
- **风险**：公开镜像更新会晚一个 CI 周期；这是正确代价。

### R-02 · 本地测试门禁必须真实执行

- **优先级**：P0
- **预计**：0.5 天
- **问题证据**：最终 docs-only 发布时 `gradle test` 输出 `32 actionable tasks: 32 up-to-date`，没有真正重跑；手册明确“UP-TO-DATE 不等于跑过”。
- **动作**：
  1. `GATES_HEAVY` 的 test 改为 `cleanTest test`，或 `test --rerun-tasks`。
  2. 记录本次执行的测试数（从 `build/test-results/test/*.xml` 汇总），写入发布日志。
  3. 增加负控：故意改一个测试断言，发布 dry-run 必须在 test gate 失败。
- **验收**：
  - 发布日志出现 `> Task :core:test` 等非 UP-TO-DATE 执行行。
  - 日志有 `tests=... failures=0 skipped=...` 汇总。
  - 负控可复现。
- **依赖**：无。

### R-03 · 把覆盖率门禁前移到本地发布

- **优先级**：P0
- **预计**：0.5–1 天
- **问题证据**：首次发布本地 10 道门禁全绿，CI 才报覆盖率 90.06% < 91.02%；`publish.py` 的 `GATES_HEAVY` 没有覆盖率步骤。
- **动作**：
  1. 在 `GATES_HEAVY` 增加 `jacocoTestReport -Pcoverage` + `python scripts/coverage-gate.py`。
  2. JaCoCo agent 不可用时显式 SKIP 并打印原因，**不能静默通过**；CI 仍保留强门禁。
  3. `--dry-run` 同样执行覆盖率门禁。
- **验收**：
  - 当前代码 `publish.py --dry-run` 覆盖率步骤 PASS（91.28%）。
  - 用旧提交/故意删测试模拟覆盖率下降，dry-run 在本地失败。
  - 日志写明 “coverage 91.28% >= 91.02%”。
- **依赖**：R-02（确保 test 真跑，exec 数据才新）。

### R-04 · 修正维护手册 README 根路径

- **优先级**：P0（低风险、高频误报）
- **预计**：0.2 天
- **问题证据**：`项目维护手册/tools/readme-roots.json` 的 `str-agent` 根指向不存在的 `C:/Users/<user>/Desktop/docs-rebuild/str-agent`；本轮只能用 `str-agent-clone` 校验。
- **动作**：
  1. 把 `str-agent` 根改为 `C:/Users/<user>/Desktop/agent/str-agent`。
  2. 评估是否保留重复的 `str-agent-clone`；保留时标注“兼容别名/可删除”。
  3. 跑一次 `verify_all_readmes.py --only str-agent`。
- **验收**：
  - `python tools/verify_all_readmes.py --only str-agent` 0 错误。
  - `check_manual_consistency.py` PASS。
- **依赖**：无（不在项目仓内，改动前备份）。

**W0 退出条件**：R-01 的负控证明“内部 Git 服务 红 → GitHub 零写入”；R-02/R-03 让本地发布日志能自证测试与覆盖率真的跑了；R-04 消除手册巡检的陈旧 FAIL。
---

## 四、W1 · 覆盖率与可维护性（P1）

### 当前读数（2026-12-19 本机）

| 指标 | 当前 | 基线/下限 | 判断 |
|---|---|---|---|
| 总行覆盖率 | **91.28%** | 91.12% / 91.02% | 仅高 0.26pp，余量薄 |
| core | 93.70% | — | 健康 |
| data | 93.03% | — | 健康 |
| host | **86.14%** | — | 偏低，集成路径多 |
| str-agent | **86.22%** | — | 偏低，既有面 |
| engine-duckdb | 90.51% | — | 可接受 |

新代码未覆盖热点（JaCoCo LINE missed）：`ReviewPdfKt` 79、`ReviewChecks` 41、`ReviewToolKt` 32、`ReviewInputsKt` 29、`PptxReviewParserKt` 15、`ChartState` 15、`ReviewEngine` 10、`FormulaEval$Parser` 9。

### R-05 · 拆分 `ReviewChecks`（行为中性）

- **优先级**：P1
- **预计**：2–3 天
- **问题**：`core/src/main/kotlin/com/stragent/core/review/ReviewChecks.kt` 约 670 行、15 个函数，靠 `@Suppress("LargeClass", "TooManyFunctions")` 压 detekt；新增规则会继续推高复杂度和审查成本。
- **拆分建议**：
  - `StructureChecks`（标题/段落/重复标题）
  - `ChartChecks`（空图/轴截断/来源/饼图/3D/图中数值）
  - `FormulaChecks`（错误值/缓存/外部引用/隐藏引用/重算/一致性）
  - `TableChecks`（空表/表头/合并/隐藏行/列）
  - `HiddenChecks` / `CommentChecks` / `RevisionChecks`
  - `StandardChecks`（只保留条款映射，判据复用 `StandardEvaluator`）
  - `WebChecks`
  - `ReviewFindingFactory`（统一 `ReviewFinding` 构造，消除 10 参数长签名）
- **约束**：
  - 只移动代码与改调用，不改 finding 的 id/severity/顺序；用现有测试 + 报告快照证明零差异。
  - 拆分后优先移除 `LargeClass`/`TooManyFunctions` 抑制；无法移除的逐条保留理由。
  - 公开面若变化，`apiDump` 显式更新并在 CHANGELOG 注记。
- **验收**：
  - `:core:test` 全绿；`ReviewCoreTest`/`ReviewEdgeTest` 断言不变。
  - `detekt` 绿，`ReviewChecks` 不再需要 `LargeClass`/`TooManyFunctions` 抑制。
  - 同一输入的报告 Markdown 与 findings JSON 逐字节/逐字段一致。
- **依赖**：无；建议在 R-07 补测前完成，避免测试跟着旧结构写死。

### R-06 · 拆分 `ReviewTool.outcomeToJson` 并加 JSON 快照

- **优先级**：P1
- **预计**：1 天
- **问题**：`host/src/main/kotlin/com/stragent/host/ReviewTool.kt:223` 的 `outcomeToJson` 约 189 行，靠 `@Suppress("LongMethod", "CyclomaticComplexMethod")`；新增字段容易漏写或破坏契约。
- **动作**：
  1. 拆为 `sourceJson` / `summaryJson` / `findingsJson` / `numbersJson` / `coverageJson` / `standardJson` / `webJson` / `displayJson` / `qualityGateJson`。
  2. 增加 `ReviewToolJsonSnapshotTest`：固定一份 xlsx + 一份文本，输出去掉 `report` 中的动态指纹后做 JSON 字段快照；新增字段必须显式更新快照。
  3. 明确 `findings` 上限 300、`numbers.items` 上限 200 的截断字段与计数。
- **验收**：
  - 拆分前后同一材料 JSON 逐字段相等（快照证明）。
  - `detekt` 绿，移除 `LongMethod`/`CyclomaticComplexMethod` 抑制。
  - 新字段必须同时出现在 schema/文档/快照三处。
- **依赖**：R-05 可并行。

### R-07 · 补新代码路径测试

- **优先级**：P1
- **预计**：3–4 天
- **目标覆盖**：
  - **PDF**：文本页、表格启发式、文本批注、链接批注、图像计数、视觉转写成功/失败、页数上限。
  - **HTML/链接**：meta author/date、无 `<p>` 回退、相对链接解析、charset、空正文、重定向/超时。
  - **审阅工具**：docx/pptx/PDF/URL/图片/text 六类入口；自定义 standardFile；`useWeb=true` 有/无搜索服务；`useVision=false` 降级。
  - **PPTX**：图片替代文本、OMML 公式、备注、隐藏页、批注作者映射。
  - **DOCX**：vMerge、嵌套表格、页眉页脚、图片 docPr、`w:delText`、已解决批注。
  - **XLSX**：sharedStrings、隐藏列/表、definedName、孤立批注、chart XML。
- **验收**：
  - 总覆盖率 **≥92.0%**；host **≥88%**；str-agent **≥87%**（目标值，不是下限）。
  - `ReviewPdfKt` missed ≤30；`ReviewToolKt` missed ≤15；`ReviewInputsKt` missed ≤15。
  - 新增测试全部有“失败先红”的负控或至少一个判别断言，不做无断言调用。
- **依赖**：R-05/R-06 完成后写，减少返工。

### R-08 · 变更行覆盖率与新代码准入

- **优先级**：P1
- **预计**：1–2 天
- **问题**：T-238 已有变更行覆盖率，但本轮发布显示“本次变更没有可执行主源码行（跳过）”；原因是基线已推进到同一提交，不能证明新代码行被覆盖。
- **动作**：
  1. 在 PR/发布前以 `origin/master` 为 base 跑 changed-line coverage；对新文件（review/interaction/parser）单独列未覆盖行。
  2. 对新增主源码设最低 **90% 变更行覆盖**；纯数据/枚举/生成物显式豁免并登记。
  3. 把结果写入发布日志，而不是只在 CI 里看。
- **验收**：
  - 下一次含新代码的提交，changed-line 报告显示实际新增行数与覆盖率。
  - 新增主源码行覆盖率 <90% 时本地发布失败。
- **依赖**：R-03（本地覆盖率门禁）。

**W1 退出条件**：总覆盖率 ≥92%，host/str-agent 明显抬升；`ReviewChecks` 与 `outcomeToJson` 无“大类/长方法”抑制；发布日志能证明新代码行被覆盖。
---

## 五、W2 · 审阅精度（P2）

### R-09 · PDF：图表反解、表格置信度与视觉页上限可配

- **优先级**：P2
- **预计**：3–4 天
- **现状**：`host/src/main/kotlin/com/stragent/host/ReviewPdf.kt:44` 的 `parsePdfReview` 对含图页只做“位图计数 + 最多 2 页视觉转写”；`extractPdfChart` 只作用于视觉转写文本，实际不会主动调用 `VisionPrompts.extractSeries()`；表格是“连续多空格行”的启发式。
- **动作**：
  1. 增加参数 `maxVisionPages`（默认 2，可设 0/1/2/…）与 `visionChartExtraction=true`；对含图页先 `reviewImage()` 再 `extractSeries()`，两次调用共享图像哈希缓存。
  2. 给 PDF 表格加 `confidence`（high/medium/low）与 `method`（text-lines）字段；低置信表格在 findings 中提示“需人工核对”，不直接当确定表。
  3. PDF 文本公式检测保留，但明确 `spreadsheet=false`，不参与“缓存重算”判据。
  4. 页级视觉转写失败时写 warning，不静默丢页。
- **验收**：
  - 合成 PDF：含文本表、含图页、含批注/链接；断言表格 confidence、Chart block 系列、warning 数量。
  - `maxVisionPages=0` 时不调用视觉；`=1` 时只转写第一张含图页。
  - 视觉抽取失败时 findings 不出现“空图”假结论，只有“未转写”提示。
- **依赖**：R-07 的 PDF 测试基座。

### R-10 · XLSX：公式安全子集扩展 + 图表映射到工作表

- **优先级**：P2
- **预计**：4–5 天
- **现状**：`FormulaEval` 只支持四则、区域与 `SUM/AVERAGE/MIN/MAX/COUNT`；`IF/VLOOKUP/跨表` 返回 null 只标 info；xlsx 图表已解析但未映射到具体 sheet，报告 warning 说明“未映射”。
- **动作**：
  1. 公式子集第一批：`IF`（单层，布尔/数值）、`ROUND`、`ABS`、`COUNTA`；仍不执行任意代码、不访问外部文件。
  2. 解析 `xl/drawings/drawing*.xml` 与 rels，把 chart 映射到 sheet + anchor；`ReviewBlock.Chart.locator` 增加 sheet/单元格锚点。
  3. 每个公式输出 `evaluationStatus`（evaluated/unsupported/missingRef/error）；unsupported 函数名进入 findings 的 evidence，不再只说“超出范围”。
  4. 外部引用 `[1]` 与跨表 `Sheet!A1` 明确分类：外部引用 major；跨表引用标 info（可人工核对）。
- **验收**：
  - 测试表含 `IF(B2>0,B2,0)`、`ROUND(...)`、`COUNTA(...)`、跨表、外部引用；断言求值/分类正确。
  - 图表 block 的 `locator.sheet` 与 anchor 正确；无 drawing rels 时回落文件级并 warning。
  - `FormulaEval` 不支持的函数返回 null，不抛异常、不静默当 0。
- **依赖**：R-07 的 xlsx 测试基座。

### R-11 · DOCX：批注锚点、嵌套表格与修订定位

- **优先级**：P2
- **预计**：3–4 天
- **现状**：`ReviewBlock.Comment` 只有批注 id/作者/文本；正文 `w:commentRangeStart/End` 未解析，批注无法定位到段落/引用文本。嵌套表格在 `DocxReviewHandler` 中被压平进外层单元格文本；修订只按段落级 locator。
- **动作**：
  1. 解析 `w:commentRangeStart` / `w:commentRangeEnd` / `w:commentReference`，给 Comment 增加 `anchorText`、`paragraph`、`rangeStart/End`（可为空）。
  2. 嵌套表格保留层级：`Table.depth` 或 `tablePath`（如 `表格 1 / 行 2 / 表格 2`），不再只压平成文本；报告能指出“嵌套表”。
  3. 修订定位到段落 + run 序号；`w:delText` 与 `w:t` 分开统计；移动修订 `w:moveFrom/To` 明确 kind。
- **验收**：
  - 合成 docx：批注锚定到“请确认口径”所在段落；嵌套表出现 depth=2；修订含 insert/delete/move 三类。
  - 批注未锚定时 `anchorText=null`，报告写“未定位”，不伪造位置。
  - 现有 docx 测试不回归。
- **依赖**：R-07 的 docx 测试基座。

### R-12 · 审阅输入安全：本地路径 allowlist 与抓取限额

- **优先级**：P2
- **预计**：1–2 天
- **现状**：`stragent_review_document` 的 `path` 接受任意本地文件；导入工具有 `STRAGENT_IMPORT_ROOT` 约束，审阅没有。链接抓取复用 `ObjectStorage`（有 SSRF 防护），但缺少审阅侧的大小/跳数上限说明。
- **动作**：
  1. 增加 `STRAGENT_REVIEW_ROOT`（默认空 = 不限制？或默认用户目录）；显式 `allowAnyPath=true` 才允许根外路径。默认策略要与 `STRAGENT_IMPORT_ROOT` 一致，避免“导入受限、审阅绕过”。
  2. 路径解析后检查 realpath，拒绝符号链接逃逸；`path` 指向目录一律拒绝。
  3. 链接抓取：最大 10 条、单页 5MB、总 20MB、重定向 ≤5；超限写 warning，不静默截断。
  4. 工具描述写明“可读本地文件范围由宿主策略决定”。
- **验收**：
  - 负控：根外路径 + 默认策略 → 拒绝；`allowAnyPath=true` → 允许。
  - 符号链接逃逸 → 拒绝；目录 → 拒绝。
  - 超限链接 → warning + 不崩溃。
- **依赖**：无；建议在 1.2.0 前完成，属于安全面。

### R-13 · 联网核实升级为三级：链接 / 标题 / claim

- **优先级**：P2
- **预计**：2–3 天
- **现状**：`verifyWebLinks` 只检查可达性与 `<title>`；`searchClaims` 对含“据/显示/来源”的段落做最多 3 条检索探针，结果只放在 `web.search`，不进入 findings；没有 claim 级比对。
- **动作**：
  1. 定义 `verificationLevel`：`link`（可达）/ `title`（标题可读）/ `claim`（检索到独立来源）。默认 `title`，`useWeb` 才升到 `claim`。
  2. claim 探针：抽取含数字/机构/时间的句子，搜索 top 3；命中要求标题/摘要与 claim 关键词重合 ≥2 个，否则标 `unverified`，不写成“已核实”。
  3. 报告第 7 段列出每个 claim 的 `query / hits / matchedTerms / verdict`；`verified` 只在有明确来源时置 true。
  4. 搜索服务不可用时明确 `searchUnavailable`，不把“无结果”当“假”。
- **验收**：
  - 桩搜索：命中 3 条且关键词重合 → claim verified；0 条 → unverified；服务异常 → searchUnavailable。
  - 报告不出现“已核实”但无来源的句子。
- **依赖**：R-12（抓取限额）。

### R-14 · 审阅输出限额与性能预算

- **优先级**：P2
- **预计**：2 天
- **现状**：`outcomeToJson` 对 findings/numbers 有 300/200 上限，但 `report` 全文无上限；`ReviewReportBuilder.findingsBlock` 用 `findings.indexOf`（O(n²)）；大 docx/xlsx 可把整表读入内存；PDF 页数无上限。
- **动作**：
  1. 报告按严重度取 top N（建议 100），其余折叠为“完整清单见 findings”；`findingsTruncated=true` 明确。
  2. `findingsBlock` 改为传入索引或 `mapIndexed`，消除 O(n²)。
  3. 解析上限：docx/xlsx 单元格 ≤20 万、表格行 ≤5 万/表、PDF ≤500 页；超限写 warning 并截断，不 OOM。
  4. 建立轻量性能基线：50MB docx、200 页 PDF、5 万行 xlsx 的 p95 与峰值内存；目标值先测量后定，不拍脑袋。
- **验收**：
  - 大材料测试不 OOM、不超时；报告含截断说明。
  - `ReviewReportBuilder` 1 万 findings 的构造时间从 O(n²) 降到线性（基准测试）。
  - `findings` 上限与报告上限字段一致。
- **依赖**：R-09/R-10/R-11 的解析改动。

**W2 退出条件**：PDF 图表/表格、XLSX 公式/图表、DOCX 锚点、路径安全、联网分级、输出/性能六项均有正负测试；报告不再出现“未转写却判空图”“未核实却写已核实”的假结论。
---

## 六、W3 · 交互与呈现（P2）

### R-15 · 建立四类意图评测集与阈值

- **优先级**：P2
- **预计**：2–3 天
- **现状**：`IntentRouter` 的关键词表是中文手写权重，置信度是“分数占比”而非校准概率；没有离线评测集，改关键词无法判断是变好还是变坏。
- **动作**：
  1. 建 `fixtures/intent-routing/cases.jsonl`：150–200 条，覆盖 review / analysis / followup / general / ambiguous 五类；每条含 `text`、`context`（hasDataset/hasDocument）、`expected`、`acceptableAlt`、`note`。
  2. 增加 `IntentRoutingEvalTest`：输出 accuracy、per-class precision/recall、abstention rate、误分流样例；门槛建议 accuracy ≥85%、ambiguous 召回 ≥80%、review→analysis 混淆 ≤10%。
  3. 评测集按版本冻结；新增词表/阈值必须跑评测并记录 diff。
- **验收**：
  - 评测报告能列出每类混淆矩阵与 top 10 错误样例。
  - 修改前后可对比；不达标不允许调阈值“凑绿”。
- **依赖**：无。

### R-16 · 把路由接进追问入口（可选、默认不改变行为）

- **优先级**：P2
- **预计**：2 天
- **现状**：`stragent_route_intent` 是独立工具，`stragent_ask_followup` 不会自动调用；客户端忘记前置路由时，交互层能力等于不存在。
- **动作**：
  1. `stragent_ask_followup` 增加可选 `autoRoute=false`；开启时先路由：
     - `review` → 返回 `route=review` + 建议调用 `stragent_review_document`，不强行回答；
     - `analysis` → 返回 `route=analysis` + 建议导入/报告；
     - `followup` → 正常回答；
     - 低置信 → 返回 `clarification`，不调用模型回答。
  2. 回执统一带 `route` 块（intent/confidence/source/clarification），默认关闭时字段为空/不出现。
  3. 不改变既有 `question` 参数语义；默认路径逐字节兼容。
- **验收**：
  - 默认 `autoRoute=false`：既有 FollowupMemoryTest 等全绿，回执无新增必填字段。
  - `autoRoute=true`：四类样例分别走对应分支；低置信返回澄清且不产生模型调用（用计数 fake LLM 证明）。
- **依赖**：R-15。

### R-17 · 手机端 7 段摘要与语音结论摘要

- **优先级**：P2
- **预计**：1–2 天
- **现状**：`display.mobileReport` 是整篇报告按 4000 字截断，长报告会丢掉第 5–7 段；`voiceSummary` 是去 Markdown 后前 300 字，可能只是材料清单。
- **动作**：
  1. 新增 `display.mobileSections`：固定 7 段，每段 1 句结论 + 最多 2 条关键 finding（按严重度）；总长度上限 1200 字。
  2. `voiceSummary` 改为“结论 + 风险等级 + top 3 建议”，不取报告开头；控制在 120 字内。
  3. `display` 增加 `version` 与 `truncated` 字段；旧字段保留一个版本。
  4. `ResponseShaper` 增加 `SECTION_SUMMARY` 模式，避免把整篇 Markdown 截断当摘要。
- **验收**：
  - 长报告（>8000 字）手机端 7/7 段标题都在；每段不超过 2 条；无尾部硬截断。
  - 语音摘要包含 verdict 与 top 1 建议；不含 Markdown/表格/URL。
- **依赖**：R-06（报告结构 JSON 稳定）。

### R-18 · 审阅与路由的可观测性

- **优先级**：P2
- **预计**：1–2 天
- **现状**：审阅工具没有独立 span/指标；路由决策只回给调用方，宿主侧无法统计误分流与澄清率。
- **动作**：
  1. 新增 OTel span `review.document`：属性只放格式、页/表/图/公式数量、findings 分级计数、耗时、是否联网/视觉；**不放正文与文件名**。
  2. 路由指标：`interaction.route`（intent/source/ambiguous）、`interaction.clarify`（是否澄清）；高基数文本不进标签。
  3. 日志只记哈希/长度，不记原文。
- **验收**：
  - 未配置 OTel 时零成本、零行为差异。
  - 配置后能在 JSONL/OTLP 看到 span 与计数；正文不出现在属性。
- **依赖**：R-06/R-16。

---

## 七、W4 · 可选增强（P3）

### R-19 · 规范条款 DSL（自定义规则的表达能力）

- **优先级**：P3
- **预计**：3–5 天
- **现状**：`StandardClause.check` 是固定枚举（`HAS_TITLE` / `HAS_UNITS` / `NUMBER_TRACE` 等），自定义 `standardFile` 只能选枚举，不能表达“必须有 3 个以上数据来源”“图表必须引用表 X”这类项目规则。
- **动作**：
  1. 定义 `StandardClause` 的可选 `params`（如 `minCount`、`keywords`、`section`），先覆盖 5–8 个高频规则，不引入脚本执行。
  2. 加 JSON Schema 与校验；未知 `check`/`params` fail-fast。
  3. 文档给出 finance/government/research 三个扩展示例。
- **验收**：
  - 自定义规范能表达“至少 2 个来源”“必须有风险章节”“图表来源必填”等 3 类规则。
  - 非法 JSON 给中文错误与行号；不执行任意代码。
- **依赖**：R-05（StandardChecks 拆分后）。

### R-20 · 审阅质量基准集（30 份材料）

- **优先级**：P3
- **预计**：3–5 天
- **现状**：审阅规则只有单元测试，没有“真实材料上的误报/漏报”基线；规则一多，容易用“多报”换“看起来严谨”。
- **动作**：
  1. 选 30 份脱敏材料：10 docx（含批注/修订）、10 xlsx（含公式/合并/隐藏）、5 pptx、5 PDF/图片/链接。
  2. 人工标注期望 findings（至少 blocker/major）；计算 precision/recall；记录误报类型。
  3. 目标：blocker/major precision ≥80%，number trace recall ≥90%，false blocker = 0；未达标只调规则，不删样本。
- **验收**：
  - `bench/review-quality` 或 `scripts/review-quality.py` 可重复跑出评分卡。
  - 每次规则变更附 before/after。
- **依赖**：R-09/R-10/R-11。

---

## 八、发布节奏建议

| 版本 | 内容 | 周期 | 发布门槛 |
|---|---|---|---|
| **1.1.1** | R-01 ~ R-04（发布顺序、cleanTest、覆盖率本地门禁、手册根路径） | 1–2 天 | 双端 CI 绿；内部 Git 服务 red 时 GitHub 零写入负控通过 |
| **1.2.0** | R-05 ~ R-08 + R-12 + R-14（拆分、补测、路径安全、输出限额） | 1–2 周 | 总覆盖率 ≥92%；host ≥88%；无 LargeClass/LongMethod 抑制 |
| **1.3.0** | R-09 ~ R-11 + R-13 + R-15 ~ R-17（PDF/XLSX/DOCX、联网分级、路由评测、手机摘要） | 2–3 周 | 30 份材料基准 blocker precision ≥80%；路由 accuracy ≥85% |
| **1.4.0+** | R-18 ~ R-20（可观测性、规范 DSL、质量基准固化） | 按需 | 指标可观测；不改变默认行为 |

**每个版本的 DoD**

1. 代码：全量测试 + 新增测试；`apiCheck`/`detekt`/`lint`/`check-docs` 全绿。
2. 覆盖率：总覆盖率不低于基线，变更行 ≥90%。
3. 发布：内部 Git 服务 CI 通过后才同步 GitHub；双端 `conclusion=success`。
4. 文档：README/USAGE/ARCHITECTURE/D7/CHANGELOG 同步；Skill 如有行为变化同步。
5. 证据：命令、测试数、覆盖率、CI run 号写入 D7/CHANGELOG。

---

## 九、验收指标

| 维度 | 指标 | 目标 | 取数 |
|---|---|---|---|
| 发布安全 | 内部 Git 服务 red 后 GitHub 写入次数 | **0** | `publish.py` 自测 + 日志顺序 |
| 门禁可信 | 发布日志中 test 非 UP-TO-DATE | 100% | `publish.py` 日志 |
| 覆盖率 | 总行覆盖率 | ≥92.0% | `coverage-gate.py` |
| 覆盖率 | host / str-agent | ≥88% / ≥87% | 同上 |
| 覆盖率 | 变更主源码行 | ≥90% | T-238 报告 |
| 审阅质量 | blocker/major precision | ≥80% | 30 份基准集 |
| 审阅质量 | number trace recall | ≥90% | 同上 |
| 审阅质量 | false blocker | 0 | 同上 |
| 交互 | 四类路由 accuracy | ≥85% | R-15 评测集 |
| 交互 | ambiguous 召回 | ≥80% | 同上 |
| 呈现 | 手机端 7/7 段 | 100% | R-17 测试 |
| 性能 | 50MB docx / 200 页 PDF p95 | 测量后定基线 | R-14 基准 |
| CI | 首次推送绿灯率 | ≥90% | 发布记录 |
---

## 十、风险与回滚

| 风险 | 影响 | 缓解 | 回滚 |
|---|---|---|---|
| 调整 publish 顺序后，公开镜像更新延迟一个 CI 周期 | 发布总时长增加 5–15 分钟 | 内部 Git 服务 CI 超时 25 分钟；失败即停 | 恢复旧顺序需显式记录原因，禁止静默改回 |
| `cleanTest` 让发布耗时增加 | 本地发布 3–5 分钟 | 仅发布/CI 用 cleanTest；日常开发仍可增量 | 保留 `--fast` 显式选项，但默认全量 |
| 本地 JaCoCo 不可用 | 覆盖率门禁无法本地执行 | 显式 SKIP + CI 强门禁；不伪造通过 | 无 JaCoCo 时发布日志标 `coverage=SKIPPED` |
| 拆分 `ReviewChecks` 改变公开 API | 宿主编译失败 | 先 `apiDump` 对比；保持 `ReviewEngine` 入口不变 | 按 `core.api` 回退；拆分提交独立可 revert |
| PDF 视觉抽取成本上升 | 审阅耗时/费用增加 | 默认最多 2 页、图像哈希缓存、参数可关 | `maxVisionPages=0` 即回旧行为 |
| 规则扩展导致误报上升 | 用户不信任审阅 | 30 份基准集 + 人工抽样；false blocker 必须为 0 | 关闭新增规则开关，保留旧基线 |
| 路径 allowlist 破坏既有调用 | 用户无法审阅根外文件 | 默认策略与导入一致；提供 `allowAnyPath` 显式开关 | 放开策略需记录安全评审 |
| 手册配置改动影响其他项目 | 批量巡检误报 | 只改 str-agent 根；先备份；跑全量 `verify_all_readmes` | 恢复 `readme-roots.json` 备份 |

**通用回滚原则**：每个 R 任务独立提交；行为变更带开关；数据/报告格式变更带版本字段；不以“删除测试/降低基线”回滚。

---

## 十一、依赖与执行顺序

```text
W0（可立即）
  R-01 发布顺序
  R-02 cleanTest
  R-03 本地覆盖率门禁  ← R-02
  R-04 手册根路径

W1
  R-05 拆分 ReviewChecks ─────────────┐
  R-06 拆分 outcomeToJson ──┐         │
  R-07 补 PDF/HTML/Tool 测试 ← R-05/R-06
  R-08 变更行覆盖率 ← R-03/R-07       │
                                      │
W2                                    │
  R-09 PDF 精度 ← R-07                │
  R-10 XLSX 精度 ← R-07               │
  R-11 DOCX 精度 ← R-07               │
  R-12 路径安全（可提前）              │
  R-13 联网分级 ← R-12                │
  R-14 输出/性能 ← R-09/R-10/R-11     │
                                      │
W3                                    │
  R-15 路由评测集（可提前）             │
  R-16 followup 前置路由 ← R-15        │
  R-17 手机/语音摘要 ← R-06            │
  R-18 可观测性 ← R-06/R-16            │
                                      │
W4                                    │
  R-19 规范 DSL ← R-05                 │
  R-20 审阅质量基准 ← R-09/R-10/R-11   │
```

**建议实际执行顺序**：R-01 → R-02 → R-03 → R-04 → R-05 → R-06 → R-07 → R-08 → R-12 → R-14 → R-09/R-10/R-11 → R-13 → R-15 → R-16/R-17 → R-18 → R-19/R-20。

---

## 十二、立项映射（建议）

> 以下仅在用户确认后登记到 `records/D7-tasks.md`；未登记前本表只是规划，不是承诺。

| 规划 | 建议 D7 编号 | 标题 | 优先级 |
|---|---|---|---|
| R-01 | T-269 | 发布顺序：内部 Git 服务 CI 通过后才同步 GitHub | P0 |
| R-02 | T-270 | 发布门禁：test 必须真实执行（cleanTest） | P0 |
| R-03 | T-271 | 本地发布接入覆盖率门禁 | P0 |
| R-04 | T-272 | 维护手册 README 根路径修正 | P0 |
| R-05 | T-273 | 拆分 ReviewChecks（行为中性） | P1 |
| R-06 | T-274 | 拆分 outcomeToJson + JSON 快照 | P1 |
| R-07 | T-275 | 补 PDF/HTML/Tool 路径测试，覆盖率 ≥92% | P1 |
| R-08 | T-276 | 变更行覆盖率准入 | P1 |
| R-09 | T-277 | PDF 图表反解与表格置信度 | P2 |
| R-10 | T-278 | XLSX 公式子集与图表映射 | P2 |
| R-11 | T-279 | DOCX 批注锚点与嵌套表 | P2 |
| R-12 | T-280 | 审阅本地路径 allowlist | P2 |
| R-13 | T-281 | 联网核实三级（link/title/claim） | P2 |
| R-14 | T-282 | 审阅输出限额与性能预算 | P2 |
| R-15 | T-283 | 四类意图评测集与阈值 | P2 |
| R-16 | T-284 | followup 前置路由（可选） | P2 |
| R-17 | T-285 | 手机 7 段摘要与语音摘要 | P2 |
| R-18 | T-286 | 审阅/路由可观测性 | P2 |
| R-19 | T-287 | 规范条款 DSL | P3 |
| R-20 | T-288 | 30 份审阅质量基准集 | P3 |

**编号说明**：T-269+ 为建议占位；D7 当前最后编号以文件为准，立项时按实际顺延，避免撞号。

---

## 十三、已确定的执行口径

> 2026-12-19 用户决定：**先将整条路线确定，暂不实施**。以下为路线冻结口径；启动时间与批次另行确认。

1. **路线范围**：R-01 ~ R-20、W0 ~ W4 全部确定；实施顺序按 W0 → W1 → W2 → W3 → W4，不跳波次。
2. **启动后的第一波**：先发 **1.1.1**（R-01 ~ R-04），先修发布顺序与门禁可信度，不夹带功能。
3. **1.2.0 口径**：只做拆分/补测/路径安全/输出限额（R-05 ~ R-08、R-12、R-14），不夹带 PDF/XLSX/DOCX 新功能。
4. **1.3.0 口径**：集中做审阅精度与交互（R-09 ~ R-11、R-13、R-15 ~ R-17）；R-20 的 30 份材料未到位时保持 P3，不作为 1.3.0 阻塞项，但 1.3.0 不得声明“真实材料 precision ≥80%”。
5. **D7 登记**：W0 已按 `T-269~T-272` 建卡；后续波次按序顺延，D7 是唯一待办事实源。
6. **变更控制**：路线变更需在本文件追加“日期 + 原因 + 影响任务”，并同步 `records/INDEX.md`；不得静默改任务范围或验收判据。

**启动检查（已完成）**：2026-12-19 用户确认全量实施；W0 先发 1.1.1，D7 从 T-269 起。

---

## 十四、变更记录

| 日期 | 变更 |
|---|---|
| 2026-12-19 | 初稿：基于方案审阅/对话路由上线复盘、覆盖率 91.28%、内部 Git 服务 run #312 覆盖率失败与 run #314/#84 发布结果，整理 R-01~R-20 路线 |
| 2026-12-19 | **路线确定（暂不实施）**：用户确认整条路线；冻结 W0~W4 顺序与 1.1.1/1.2.0/1.3.0 口径；D7 暂不登记，启动需再次确认批次 |

| 2026-12-19 | **启动 W0**：用户确认全量实施；登记 T-269~T-272，实施 R-01~R-04，目标版本 1.1.1 |
| 2026-12-19 | **W0 验收**：`publish.py --dry-run` 全量门禁通过；1741 用例 0 失败；覆盖率 91.28%；T-269~T-272 完成 |
| 2026-12-19 | **W1 验收**：覆盖率 92.01%/host 88.01%/str-agent 87.07%，变更行 98.5%；T-273~T-278 完成；1.2.0 待发布 |
| 2026-12-20 | **W2 部分验收**：R-09/R-10/R-11/R-13 已落地；覆盖率 92.05%，变更行 94.6%；T-279~T-282 建卡；1.3.0 待发布 |
| 2026-12-20 | **W3/W4 验收**：R-15~R-20 落地；1801 用例、覆盖率 92.05%；T-283~T-288 建卡；1.4.0 待发布 |
