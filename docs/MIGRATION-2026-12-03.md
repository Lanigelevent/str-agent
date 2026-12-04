# MIGRATION · str-agent 文档合并记录（2026-12-03）

> **文件性质**：本次合并时点记录（非现行权威）；现行结构以 `docs/INDEX.md` 为准；后续已追加 `THIRD-PARTY.md` 与 `records/` 双件（开发日志/待办）。

> 权威范围：本次说明性文档合并的策略、文件级映射、去重项、待确认、验证结果与回滚方式。
> 执行位置：独立 worktree `docs/standardize-2026-12-03`（未提交、未推送、未改代码）。
> 上游依据：`项目维护手册/02-文档编制/01-规范手册.md` §三、§六、§七、§十；`05-交付与验收/文档包合并操作卡.md`（str-agent 特例）。

## 1. 合并策略与数量变化

- **说明性文档合并**：31 份（D1、D2、D3、D5、D6、D8 之外的 docs 全树 + QUICKSTART + mcp-tool-surface + docs/CONTRIBUTING）→ **8 份日常文档**（INDEX / ARCHITECTURE / DECISIONS / OPERATIONS / USAGE / TESTING / CONTRIBUTING / TROUBLESHOOTING）。
- **README**：README.md 与 README.en.md 采用 2026-12-03 标准化版本；相对链接改指本仓真实文件（`docs/INDEX.md`、`records/D7-tasks.md` 等），公开端独有文件（`FIXTURES.md`）一律纯文本提及。
- **记录类原文迁移**：`CHANGELOG.md`、`PROGRESS.md`（根）、`docs/D4-progress-log.md`、`docs/D7-tasks.md`、`docs/D8-记忆索引.md` → `records/`；其余旧 docs 原样进入 `records/archive-2026-12-03-doc-restructure/`。
- **保留原位**：`SECURITY.md`（平台披露入口）、`registry/README.md`（子目录发布口径）、`bench/external/README.md`（组件 README）、`memory/MEMORY.md`、`memory/CONVENTIONS.md`、`contracts/datainsight/`（内部 Git 服务 专有）。
- 文档数量变化：说明性 31 → 8；记录区新增 5 份原文 + 1 个归档目录（31 份）。

## 2. 文件级映射

| 原文件 | 新位置 | 处理 |
|---|---|---|
| `docs/D1-overview.md` | `docs/ARCHITECTURE.md` §1–4、§12 | 合并重写（定位、适用/不适用、角色、术语、外部关系） |
| `docs/D2-architecture.md` | `docs/ARCHITECTURE.md` §5–11 | 合并重写（模块、数据流、依赖、部署、硬约束、架构局限）；§8 结构性变更记录不逐条复制 |
| `docs/D15-threat-model.md` | `docs/ARCHITECTURE.md` §9 | 安全节合并（4 攻击面 + 缓解 + 残余风险 + 建模后加固） |
| `docs/D3-decisions.md` | `docs/DECISIONS.md` + 原文归档 | 45 条索引 + 13 条关键摘要 + 状态规则；全文保留在归档 |
| `docs/D6-operations.md` | `docs/OPERATIONS.md` + `docs/TESTING.md` + `docs/TROUBLESHOOTING.md` §2 | 拆分：环境/命令/配置/CI → OPERATIONS；测试/评测/门禁 → TESTING；故障入口 → TROUBLESHOOTING |
| `docs/QUICKSTART.md` | `docs/OPERATIONS.md` §9 + `docs/USAGE.md` §1–2 | 合并（jar / Docker 两条最小路径与首次调用） |
| `docs/mcp-tool-surface.md` | `docs/USAGE.md` §3 + 原文归档 | 工具面目录与形态矩阵进 USAGE；2026-12-02 快照原文保留 |
| `docs/CONTRIBUTING.md` | `docs/CONTRIBUTING.md` | 合并重写（动线、门禁、改工具流程、约定速查、披露） |
| `docs/D5-troubleshooting.md` | `docs/TROUBLESHOOTING.md`（摘要）+ 原文归档 | 症状速查 + 高频条目摘要；七项全文保留在归档 |
| `docs/D8-记忆索引.md` | `docs/INDEX.md` §5–6 + `records/D8-记忆索引.md` | 高频上下文与取数命令进 INDEX；原文迁移 |
| `docs/D7-tasks.md` | `records/D7-tasks.md` | 原文迁移（唯一待办事实源） |
| `docs/D4-progress-log.md` | `records/D4-progress-log.md` | 原文迁移 |
| `CHANGELOG.md`（根） | `records/CHANGELOG.md` | 原文迁移 |
| `PROGRESS.md`（根） | `records/PROGRESS.md` | 原文迁移（升级手册执行进度，内部 Git 服务 专有） |
| `docs/D9–D27`、`docs/T-063-标注包操作指南.md` | `records/archive-2026-12-03-doc-restructure/` | 原样归档（24 份） |
| `SECURITY.md`（根） | 保留原位；摘要进 `docs/CONTRIBUTING.md` §8 | 平台标准文件保留；披露渠道以根 `SECURITY.md` 为权威 |
| `registry/README.md` | 保留原位；发布三步进 `docs/OPERATIONS.md` §7 | 子目录 README 保留；OPERATIONS 为读者视图 |
| `bench/external/README.md` | 保留原位；口径摘要进 `docs/TESTING.md` §3 | 组件 README 保留 |

## 3. 删除的重复内容（均可在归档中找回）

- 每份旧文档的元信息块（创建日期 / 状态 / 权威范围）与文末「相关文档」表：由 `docs/INDEX.md` §4 统一声明复核规则。
- 类入口导航（D1 §5 文档导航、D8 §2 文档树指针）：由 `docs/INDEX.md` §1–2 统一承担。
- README 与 docs 重复的安装/配置/限制清单：README 保留摘要，细节进 OPERATIONS / ARCHITECTURE。
- D2 §8「结构性变更记录」逐条复制：保留在归档原文，合并版只在 ARCHITECTURE §1 保留形态沿革结论。
- D6 §2.9 各次 CI run 的逐条实测数字：合并版只保留「947 例 / 88.17% / 879 全过 / lint 0 Errors」作为历史锚点，其余以现场取数为准。
- D8 §1 的静态计数（44/50/53 等）：改为 `--list-tools` 现取口径，只保留「默认 44 / 注册 53」作为形态说明并注明快照日期。

## 4. 待确认项（冲突不擅自选边）

1. **`/ui` 定位冲突**：AD-023（状态仍「生效中」，只做事件查看器、不渲染报告）vs T-070/D2 §5（四区驾驶舱，含报告正文）。代码现状为四区单页（`host/src/main/resources/web/index.html`，vanilla JS，无 CDN 脚本引用）。已在 `ARCHITECTURE.md` §11 标 ⚠，裁决前两侧表述都保留。
2. **`/ui` 离线可用性**：D1 §2.2 与 D6 §3.1 写「依赖 Alpine.js CDN，离线不可用」；代码与 `WebUiPage.kt` 注释显示 HTML 从 classpath 加载、页面无外部脚本引用（离线可用）。合并版按代码口径写（ARCHITECTURE §9 与 §11），旧说法作为过期陈述未采用——需维护者确认并回改 D1/D6 原文（归档内）。
3. **工具面条数**：D1 §4 写「53 注册 / 默认 50」，D8 写「53 / 44」，2026-12-02 快照写 44。`--list-tools` 现场实测 **44**（2026-12-03，44/44 带 annotations 与 outputSchema）→ 合并版采用「注册 53 / 默认 44 / 以现取为准」；D1 的 50 视为过期。
4. **导出格式**：D2 §3.6 写「不提供 PDF/PPT，只有 excel/html」；`ExportTool` 的 `format` 枚举为 `excel/docx/pdf/pptx/landing/html`，AD-043 记录 DOCX/PPTX/PDF 已交付 → 合并版按代码枚举写，D2 §3.6 视为过期。
5. **约定 C-01 与 AD-040 冲突**：C-01 正文仍写「字面数据只能经 `the upstream host project/scripts/sync-*.mjs` 同步」，而 T-058/AD-040 起报告库为本仓 `scripts/reportlib/*.json` + `gen-report-libs.py`。已在 `CONTRIBUTING.md` §6 标 ⚠；`memory/CONVENTIONS.md` 未改（非本任务范围）。
6. **AD-016 套件计数**：ADR 正文写「12 个自建套件 + 1 个可选外部套件」，现值为 13 个自建 + 3 个可选外部（`bench/BenchMain.kt` 事实源）。ADR 只追加不回改，`DECISIONS.md` §4 已登记。
7. **旧别名退役口径**：D1 §4 写「16 个历史裸名保留一版调用别名」；D8 与工具面快照写「1.1.0 已退役（旧名 -32602）」。合并版采用后者（与快照和代码一致），未实测旧名调用。
8. **快照时效**：mcp-tool-surface（2026-12-02）、D15 威胁模型（2026-10-28）、覆盖率基线（2026-10-29 写入 87.87%）均为历史快照；现值一律现取。
9. **绝对路径**：归档内 D6/D8/memory 含开发机绝对路径（`<本机用户目录>\…`），属历史记录；日常文档只保留「本机示例、不得写死进提交文件」的表述。
10. **许可证**：内部 Git 服务 端 `LICENSE.txt` 仍为专有声明、GitHub 端为 Apache-2.0；README 已按「Apache-2.0 已裁定、旧文件随交付替换」口径声明，**本次未替换 LICENSE 文件**（不属文档范围）。

## 5. 验证结果

### 5.1 结构与链接

- 8 份日常文档 + README×2 + MIGRATION：H1 唯一（代码围栏外的 `# ` 各 1 个）、无跳级标题。
- 日常文档相对链接（README、docs/*.md）：**共 52 条，0 断链**（含锚点校验；`records/` 历史链接豁免，`records/INDEX.md` §2 已声明）。
- `records/` 与归档区不纳入断链判据（原文迁移，路径基准为旧结构）。

### 5.2 项目门禁（只读执行）

- `python scripts/check-docs.py`：**FAIL，exit=1**（已知红项，非文档断链）。实测输出：扫描 22 个 Markdown，错误 4、警告 0——
  - `[缺失] docs/D1-overview.md 不存在`
  - `[缺失] docs/D2-architecture.md 不存在`
  - `[缺失] docs/D3-decisions.md 不存在`
  - `[ADR索引] Traceback`（`gen-adr-index.py --check` 找不到 `docs/D3-decisions.md` 的索引块）

  原因：脚本仍按旧文件名做必检（`REQUIRED_DOCS`）、导航（`check_navigation` 找 `docs/D8-记忆索引.md`）与运行时事实/失效字面量锚定旧路径；旧文件已按任务要求移入 `records/archive-2026-12-03-doc-restructure/`。**未发现任何相对链接/锚点错误**（`check_links` 对 `docs/*.md` 全绿）。**未修改脚本**（不绕过判据），处置见 §6。
- `python scripts/lint.py`：**PASSED，exit=0**（no errors；1517+ 条存量警告在 `scripts/lint-baseline.json` 预算内；另有一条既有「基线可收窄」提示，与本次文档改动无关）。
- 独立链接校验（本次自带脚本，口径同 `check-docs` 的链接规则）：README×2 + `docs/*.md` 共 **52 条相对链接，0 断链 / 0 锚点错**。
- 未执行 `./gradlew` 全量门禁（本任务为文档合并；`--list-tools` 已通过 `:host:installDist` 产物实测）。

### 5.3 事实抽检（≥5 处，来源分级）

| # | 陈述 | 来源（S1） | 结果 |
|---|---|---|---|
| 1 | 默认工具面 44 条，首项 `stragent_import_table`，44/44 带 annotations 与 outputSchema | `host --list-tools` 实测（2026-12-03） | 一致 |
| 2 | 协议默认 2026-07-28、旧版兼容至 2027-07-28 | `data/McpProtocol.kt` | 一致 |
| 3 | 版本 1.1.0（单一事实源根 `build.gradle.kts`） | `build.gradle.kts:14` | 一致 |
| 4 | 覆盖率基线 87.87%、容差 0.1pp、五模块口径 | `bench/baseline/coverage-baseline.json` | 一致 |
| 5 | 导出格式枚举 `excel/docx/pdf/pptx/landing/html` | `host/ExportTool.kt:48-51` | 一致 |
| 6 | CLI 未知子命令 / 非法 transport / OAuth 下 `token` 退出码 2 | `host/HostMain.kt` | 一致 |
| 7 | bench 自建套件 13 个 + 外部 3 个 | `bench/BenchMain.kt` 的 `suites` 列表 | 一致 |

## 6. 后续动作（本次未做，需授权/改代码）

1. **重指判据锚点**（改 `scripts/check-docs.py`、`scripts/gen-adr-index.py`）：必检文档改为 `docs/INDEX.md` 等新名；导航校验改查 `docs/INDEX.md`；ADR 索引块定位改到 `records/archive-2026-12-03-doc-restructure/D3-decisions.md`，或把 ADR 原文移为 `records/DECISIONS.md` 并同步脚本路径；`STALE_LITERALS` 与 `check_runtime_facts` 的 `docs/D2|D6` 锚点同步重指。改完必须补「注入缺陷 → 判红 → 还原 → 复绿」的判别力实证。
2. **替换 `LICENSE.txt`** 为 Apache-2.0 全文（README 已声明；本任务不改许可证文件）。
3. **裁决 `/ui` 定位**（AD-023 vs T-070）并回改归档原文状态或补新 ADR。
4. **修订 C-01**（`memory/CONVENTIONS.md`）到本仓生成器口径。
5. 双端同步：按 `scripts/publish.py` 流程推送后，公开镜像的文档树由 `export-public.py` 重新导出；`README.en.md` 为新增文件，需确认导出白名单包含它。

## 7. 回滚

- 本 worktree 未提交：`git checkout -- .` + 删除未跟踪的 `records/` 与 `docs/` 新文件即可回到合并前状态；旧 docs 原文在 `records/archive-2026-12-03-doc-restructure/`（即使已提交也可恢复）。
- 原仓库（`C:/Users/<user>/Desktop/agent/str-agent`）未被改动；本 worktree 的变更不推送到任何远端。