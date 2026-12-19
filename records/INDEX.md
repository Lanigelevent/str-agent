# records · 追加型记录（原文保留）

> 权威范围：本目录保存**只增不改**的历史、进度、任务、记忆与旧文档原文；本页声明路径基准、历史链接豁免与各文件权威范围。
> 不是权威：当前事实见 `../docs/` 与 `../README.md`；本目录内容不用于推断当前行为。
> 路径基准：以下「原路径」均相对仓库根；迁移日期 2026-12-03（文档合并）。

## 1. 记录清单

| 实体 | 原路径 | 内容 | 纪律 |
|---|---|---|---|
| `CHANGELOG.md` | `CHANGELOG.md` | 逐版变更（Keep a Changelog 体例，含 Unreleased） | 只增不改；由人策展 |
| `D4-progress-log.md` | `docs/D4-progress-log.md` | 进度日志（P-xxx，完成项 + 证据 / 进行中 / 阻塞 / 下一步） | 只增不改 |
| `D7-tasks.md` | `docs/D7-tasks.md` | 任务清单（T-xxx，**唯一待办事实源**；状态关键字由 `check-docs.py` 检查） | 完成回填判据与证据，不重写卡面 |
| `D8-记忆索引.md` | `docs/D8-记忆索引.md` | 旧记忆索引（高频上下文、指针、约定速查、数值获取方式） | 历史快照；数值现取 |
| `PROGRESS.md` | `PROGRESS.md`（根） | 2026-12-02 升级手册执行进度（内部 Git 服务 专有基线读数与阶段勾选） | 历史快照 |
| `UPGRADE-ROADMAP-2026-12-19.md` | — | 方案审阅/对话路由后续升级路线（R-01~R-20，W1 已验收，D7 T-269~T-278 已完成） | 路线文档；不改写既有记录 |
| `archive-2026-12-03-doc-restructure/` | `docs/`（除上表 3 份） | 旧 docs 全树 31 份原样归档 | 冻结层 |

`archive-2026-12-03-doc-restructure/` 内容（31 份）：

| 类别 | 文件 |
|---|---|
| 八类主干旧版 | `D1-overview.md`、`D2-architecture.md`、`D3-decisions.md`、`D5-troubleshooting.md`、`D6-operations.md` |
| 批量报告与审查 | `D9-行业对标审查.md`、`D10-技术升级路线.md`、`D11-成熟方案复用评估.md`、`D12-阶段0执行报告.md`、`D13-插件契约与DSH对齐.md`、`D14-阶段1执行报告.md`、`D15-upgrade-report.md`、`D15-verification-report.md`、`D15-threat-model.md`、`D15-coverage-baseline.md`、`D16-模型替代抽样报告.md`、`D17-全项目深度审查与优化路线.md`、`D18-模型评测报告.md`、`D19-助手模型后端评测.md`、`D20-真实后端抽样报告.md`、`D21-多角色系统审查与优化路线.md`、`D22-多维度能力审查与竞品对照.md`、`D23-性能强化路线.md`、`D24-实时审查与业界对照.md`、`D25-多视角审查与评价.md`、`D26-行业顶尖对标评审.md`、`D27-the upstream host project内置agent接入准备.md` |
| 使用与协作旧版 | `QUICKSTART.md`、`CONTRIBUTING.md`、`mcp-tool-surface.md`（2026-12-02 工具面快照） |
| 任务指南 | `T-063-标注包操作指南.md` |

## 2. 历史链接豁免声明

- **本目录内所有相对链接基于旧目录结构**（文件原先位于 `docs/` 与仓库根），迁移后部分目标已不存在或位置改变；**不保证可达，属正常**。
- 验收口径：只有日常文档（`README.md` / `README.en.md` / `docs/*.md`）要求零断链；本目录与归档区不参与该判据。
- 需要引用历史条目时，优先引用**本目录路径**并注明「历史快照」；不要用历史文档指导当前开发。

## 3. 纪律

- 只追加、不回改历史条目；被取代的内容不删除，状态改为「已被替代 / 已废止」并指向替代项。
- `D7-tasks.md` 是待办唯一事实源；`docs/DECISIONS.md` 与本目录中的 ADR 原文冲突时，以原文与代码为准并修正索引。
- 归档非删除：过期文档移入 `archive-<日期>-<主题>/`，原地不留残影。
- 版本、测试数、工具数、体积等易漂移数值不抄写；取数命令见 `../docs/INDEX.md` §6。

## 4. bench / fixtures（原位保留，不迁移）

以下路径是**代码与数据**，不是文档，保留原位；其纪律与口径如下：

| 路径 | 内容 | 纪律 |
|---|---|---|
| `bench/` | 纯 JVM 评测基座（13 个自建套件 + 3 个可选外部套件，套件清单事实源 `bench/src/main/kotlin/com/stragent/bench/BenchMain.kt`） | 判据与套件说明见 `../docs/TESTING.md` §3 |
| `bench/baseline/` | `perf-baseline.json`（性能回归基线，含分布样本）、`coverage-baseline.json`（覆盖率基线）、`concurrency-baseline.json`、`tools.snapshot.json` | 只在「零失败 + 显式 `-Pbench.updateBaseline`」时覆盖；覆盖率 `--write` 才改 |
| `bench/external/` | 外部基准口径与基线（`README.md` 为组件 README，保留原位）：Spider 2.0-Lite 子集、DAB、ChartQAPro manifest 与校验清单 | 数据不入库（≈950MB / ≈190MB），缺数据显式 SKIP；`db-checksums.json` 逐库校验 |
| `fixtures/` | 金标：`baseline/analysis-baseline.json`（门 A）、`brief-baseline.json`（门 B）、`label-baseline.json`、`sample/*`（样本 CSV/JSON）、`mcp-transcripts/{stdio,http}`（协议快照） | **禁止手改数值**；行尾由 `.gitattributes` 锁定 LF；录制/回放同源（`STRAGENT_RECORD_MCP_TRANSCRIPTS=1` 重录） |
| `data/src/test/resources/ability-goldens.json` | 四条数据契约的跨语言金标 | 逐字段对拍；禁手改 |

公开镜像的 `FIXTURES.md`（数据集来源与许可分类）只存在于 GitHub 端，本检出没有该文件——按两端文档树差异处理，**不做跨端链接**。