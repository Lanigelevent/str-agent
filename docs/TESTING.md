# str-agent · 测试与质量门禁

> 权威范围：测试分层、门禁命令与判据、评测基座套件、覆盖率与性能基线、变异测试、外部基准的 SKIP 语义、未覆盖清单。
> 不是权威：命令的环境前提见 `OPERATIONS.md`；机制的为什么见 `ARCHITECTURE.md` 与 `DECISIONS.md`；判据实现以脚本与测试代码为准。
> 合并说明：由 D6 测试/评测章节、README 质量门禁节与 `bench/external/README.md` 摘要合并（2026-12-03）。

## 1. 测试分层

| 层 | 载体 | 覆盖什么 | 怎么跑 |
|---|---|---|---|
| 单元/契约测试 | `core` / `str-agent` / `data` / `engine-duckdb` / `host` / `bench` 的 `src/test` | 分析口径、门禁、桥与协议、任务、OAuth、导入解析、导出、工具面、容错 | `./gradlew cleanTest :core:test … :bench:test --no-daemon` |
| 跨语言金标 | `fixtures/baseline/*`、`ability-goldens.json`、`fixtures/sample/*` | 分析基线（门 A）、brief 逐字节（门 B）、verifyReport 行为（门 C）、编排（门 D）、四条数据契约逐字段 | 随模块测试；金标禁止手改 |
| MCP 协议快照 | `fixtures/mcp-transcripts/{stdio,http}` + `McpSnapshotTest` | stdio 与 HTTP 两种传输的真实会话逐字节回放（录制/回放同源） | 默认回放；`STRAGENT_RECORD_MCP_TRANSCRIPTS=1` 重录 |
| 容错/故障注入 | `host/FaultInjectionTest` | 导出器挂慢、kv 损坏、磁盘写失败、SSE 半途断开、stdin 半行 EOF——每例断言不崩 + 中文诊断 + 可恢复 | 随 `:host:test` |
| 对抗语料 | `core/verify` 的 `AdversarialVerifyTest` | 6 类扰动各 ≥50 例（同形换值、精度拔高、算式洗白、算术算错、中文/百分比造假、豁免伪装）+ 干净语料 0 误报 | `./gradlew --offline :core:test --tests "com.stragent.core.verify.*"` |
| 变异测试 | `scripts/mutation-verify.py` | 26 个源变异体逐个编译跑测试，杀死率门槛 80%（改 `core/verify` 后必跑） | `JAVA_HOME=<jdk17> python scripts/mutation-verify.py`（约 30 分钟，独占构建） |
| 评测基座 | `bench/` | 13 个自建套件 + 3 个可选外部套件 | `./gradlew --offline :bench:benchmark` |
| 模型评测 | `host` 的 `ModelEvalSubstituteTest` / `RealBackendEvalTest` / `JaegerOtlpE2ETest` | 替身条件评分卡、真实后端抽样（opt-in）、OTel 端到端（env-gated） | 见 §6 |

## 2. 门禁清单（提交前全绿）

| 命令 | 判据 | 红了怎么办 |
|---|---|---|
| `./gradlew test`（或六模块 `cleanTest … :bench:test`） | 0 失败；改代码后 UP-TO-DATE 不算跑过 | 按失败信息修代码；测试期望错误就修测试 |
| `./gradlew :bench:benchmark` | 全部套件通过 + 性能回归无 FAIL（硬失败与 FAIL 都退出 1） | 按指标定位；基线只在无 FAIL 且显式 `-Pbench.updateBaseline` 时收窄 |
| `./gradlew test jacocoTestReport -Pcoverage` + `python scripts/coverage-gate.py` | 五模块合并 LINE ≥ 基线下限（容差 0.1pp） | 补测试；**不许**为了过门改基线（`--write` 只在系统性重校准时用） |
| `python scripts/lint.py` | 0 Errors；含**警告预算制**：基线外新增警告 = ERROR，超出基线计数 = ERROR，基线缺失/非法 fail closed | 修掉、`// lint:allow <理由>` 或新中文文案进 i18n；清理后 `--update-baseline` 收窄（拒绝上调） |
| `python scripts/check-docs.py` | 文档头字段、相对链接、失效字面量、D7 状态关键字、ADR 索引、运行时事实（工具面/套件数）、i18n 键 | 按提示修文档；ADR 索引用 `gen-adr-index.py --write` 重生成 |
| `./gradlew apiCheck` | core / str-agent 公开面与 dump 一致 | 有意变更 → `apiDump` 更新 dump 并在提交说明 |
| `python scripts/gen-report-libs.py --check` | 三个生成物与规范源逐字节一致 | 手改了生成文件 → 撤销，改 `scripts/reportlib/*.json` 后 `--write` |
| `python scripts/make-pptx-template.py --check` | PPTX 模板生成物一致 | 同上，改规范源后 `--write` |
| `python scripts/secret-scan.py --self-test` + `python scripts/secret-scan.py` | 负控通过 + 全历史无命中 | 撤回密钥并轮换；`secret-scan-allowlist.json` 只用于已确认的假阳性 |
| `python scripts/publish.py --dry-run` | 前置检查 + 全量门禁（零外部写） | 按 BLOCKER 清单处理 |

三条红线：手改生成文件（`ReportLibData.kt` 等）→ `--check` 立红；改公开面不 `apiDump` → `apiCheck` 红；密钥/token 入库 → `secret-scan.py` 红。

**当前已知红项**：本次文档合并把旧 `docs/D1..D8` 移入 `records/archive-2026-12-03-doc-restructure/`，而 `check-docs.py` 仍按旧文件名做必检与导航校验，未重指前会报「缺失」类错误（非文档链接错误）。`lint.py` 不受影响。处置计划见 `MIGRATION-2026-12-03.md` §4。

## 3. 评测基座（bench）

13 个自建套件（`bench/BenchMain.kt` 的 `suites` 列表为事实源）：

| 套件 | 测什么 |
|---|---|
| `numeric-accuracy` | 报告数字与金标逐项一致 |
| `brief-accuracy` | brief 与 TS 金标逐字节一致 |
| `faithfulness` | 复用 `verifyReport` 的忠实度门 |
| `tool-surface` | 工具面元数据与运行时目录一致（分母只算真正做了元数据校验的工具） |
| `engine-parity` | tier-1 vs tier-2 逐样本对拍（聚合/画像，覆盖 `fixtures/sample` 全部样本） |
| `large-data` | 规模路径（默认 500 万行合成数据，可 `-Dbench.largeData.rows=N`） |
| `perf-baseline` | 100K 行解析耗时与堆驻留（min-of-5，可 `-Dbench.perf.rows=N`） |
| `writing-quality` | 写作审计（套话/结构块/篇幅 + 提示词 drift-guard） |
| `concurrency-baseline` | 4/16/64 并发 × 快查 + 长任务 stub 的 P50/P95/错误率/QPS |
| `retrieval-latency` | 固定大材料冷/热追问时延 |
| `text-pipeline` | 分块/检索/要点/门禁/编排五层离线断言 |
| `hedge-latency` | 对冲机制尾延迟改善与成本上界（本地桩只证机制） |
| `brief-latency` | brief 构建耗时基准 |

3 个可选外部套件：

| 套件 | 口径 | 数据与 SKIP |
|---|---|---|
| `external-sql-bench` | Spider 2.0-Lite SQLite 子集 50 题 / 20 库，只评「SQL → 结果」正确；官方比较器语义逐条移植；回归门相对基线下降 **>5% 退出 1**，题数或已知失败集合变化同样失败 | 约 950MB，不入库；`fetch-external-bench.py` 按固定 zip SHA-256 拉取并逐库校验；缺数据 `[SKIP]` 退出 0，数据在但校验和不符 FAIL；`local331` 官方 gold 自相矛盾，登记 `knownFailure` 不计分（49 题计分） |
| `external-dab-bench` | DAB 三维执行正确性（numeric / tool-use / rlm），共享比较器 | 数据缺省显式 SKIP；6 例负控证明比较器真的在比较 |
| `external-chartqapro-vision` | 视觉抽取链完整性（`VisionManifest` 三哈希 + `verifyReport` 零未溯源）；gold 命中率是读数不是门禁 | 题面/图片不入库；题面空 / 数据缺 / vision 后端未配任一成立 → SKIP；后端不可达 / 清单哈希不符 / 全题解析失败 → FAIL；10 例负控 |

**评分卡**：`bench/build/reports/benchmark-*.md`（gitignored，需重跑）；跨机器读数只作趋势，不作承诺。

## 4. 基线与判据细节

- **覆盖率**：口径 = core / str-agent / data / engine-duckdb / host 五模块合并 LINE；bench 不计入；JaCoCo 必须 `-Pcoverage` 显式开启。基线 `bench/baseline/coverage-baseline.json`（2026-10-29 实测写入 87.87%，容差 0.1pp）；当前值以 `coverage-gate.py` 现场输出为准。
- **性能回归门**：与 `bench/baseline/perf-baseline.json` 逐指标对比，**WARN ≥ 1.2×、FAIL ≥ 1.5×**；WARN 只提示，FAIL 使 `:bench:benchmark` 退出 1。基线只在「本轮无 FAIL 且显式 `-Pbench.updateBaseline`」时覆盖，退化值不会被写成新基线。
- **分布样本口径**：基线条目可带 `samplesMs` / `samplesMemoryMb`；样本 ≥3 条时判据自动稳健化——**中位数**作基线、**FAIL = max(1.5×中位, P90×1.1)**；`-Pbench.updateBaseline` 刷新时保留并追加样本窗口（最近 13 条）。
- **runner 类别基线**：`-Pbench.profile=<name>`（如 `github-hosted`）把并发基线、性能回归基线与 large-data 门限切到 `bench/baseline/<name>/`（`limits.json` 的 `largeDataAggregateLimitMs` 缩放绝对门限），只在同类机器内比较；不传时沿用仓库既有基线与 2s 门限。判定规则（3× / 1-3 / 1.2×-1.5×）不变。公开镜像 `heavy-gates` 固定带 `github-hosted`，该 profile 基线由一次性 `update-baseline` dispatch 采集、下载 artifact 后提交入库。
- **测量纪律**：100K 行解析与采样峰值取 **min-of-5**（每轮先 GC）；共享 runner 单次测量噪声可达 ±25%，最小值才是回归检测应使用的统计量。跨机只作趋势。
- **驻留内存口径**：解析结束后显式 GC、数据集仍被强引用时的堆增量。
- **外部基准基线**：`bench/external/baseline/external-baseline.json` 入库，首跑缺失直接失败；缺数据 SKIP 不是通过。
- **CI 汇总证据（2026-10-29 起的实跑记录）**：947 例 0 失败 0 跳过、覆盖率 88.17%（≥ 下限）、benchmark 879/879 ALL PASS（外部 SKIP）、lint 0 Errors、check-docs 0/0、生成物 `--check` 一致（run 1613）。数值仅作历史锚点，现值现场取。

## 5. 未覆盖与边界（诚实清单）

| # | 没验的东西 | 单独怎么验 |
|---|---|---|
| 1 | Python 沙箱（默认关闭） | `STRAGENT_SANDBOX=1 ./gradlew :host:test --tests "com.stragent.host.PythonComputeToolTest" --tests "com.stragent.host.ComputeToolTest"` |
| 2 | 真实模型报告质量（默认与 CI 不跑，需 Key，会真实计费） | `STRAGENT_REAL_LLM_KEY=<key> ./gradlew :host:realLlmTest --rerun`（评分卡 `host/build/model-eval/real/`） |
| 3 | 校验器变异测试（约 30 分钟，独占构建） | `JAVA_HOME=<jdk17> python scripts/mutation-verify.py`（`--list` 校锚点；杀死率 <80% 退出 1） |
| 4 | 外部基准（SQL / DAB / ChartQAPro） | 见 §3；SKIP ≠ 通过 |
| 5 | Docker 镜像与容器冒烟（build-gate 不构建镜像） | `docker build -t str-agent-mcp:verify .` 或 `docker compose up -d --build`；OAuth 容器全链需真实 IdP（未验证） |
| 6 | macOS；OTel Tempo；官方 MCP 一致性套件；真实 IdP 互操作 | 在目标平台跑全量门禁；一致性验收是自建套件（AD-037） |
| 7 | 真实材料 PDF/docx 用例（客户资产不入库） | 设 `AB_REAL_PDF` / `AB_REAL_PDF4` / `AB_REAL_DOCX` 后重跑对应测试类；缺夹具时 9 例显式跳过 |
| 8 | 语义门禁的「观点正确性」 | 门禁只判数字与算式溯源；观点质量靠 `WritingAudit` / `ReviewerAgent` 启发式与人工核对 |
| 9 | i18n 完整性 | `messages_en` 只覆盖框架性键；模型面刻意 zh-first |

**负控纪律**：每个新门禁必须配一次「故意造 FAIL」的实证（证明它真的会拦）；判据注入缺陷 → 判红 → 还原 → 复绿，记录注入点。门禁全绿只证明**文本/结构属性**，不证明句子为真。

## 6. 模型评测与 OTel 验证（env-gated）

```bash
# 替身条件评测（不是真实模型）：48 份替身报告走真实流水线 + 双闸
./gradlew --offline :host:test --tests "com.stragent.host.ModelEvalSubstituteTest"
# 评分卡：host/build/model-eval/scorecard.md（gitignored；冻结副本 D18）

# 真实后端抽样（opt-in；Key 只从环境变量读入内存，不落盘不打印）
JAVA_HOME=<jdk17> STRAGENT_REAL_LLM_KEY=<key> STRAGENT_REAL_LLM_SCORECARD=batch-a-scorecard.md \
  ./gradlew --offline :host:realLlmTest --rerun

# 本地 OTel 收集器端到端（默认跳过；不设变量不发任何网络请求）
STRAGENT_OTEL_E2E_ENDPOINT=http://127.0.0.1:4318 STRAGENT_OTEL_E2E_UI=http://127.0.0.1:16686 \
  JAVA_HOME=<jdk17> ./gradlew --offline :host:test --tests 'com.stragent.host.JaegerOtlpE2ETest'
```

Gradle 不把环境变量当任务输入，重跑务必带 `--rerun`。替身评测的 κ 是「确定性 rubric 与同族评审标签」的一致性，不代表人类一致性；真实后端结论按批次归属，不跨模型外推。

## 7. CI 执行口径

- 内部 Git 服务 `smoke.yml`：smoke 探针（结构、wrapper、校验元数据、`distributionSha256Sum`、金标 LF）+ build-gate（JDK 17 → test + JaCoCo → 覆盖率门 → bench → externalBench → 生成物 `--check` → lint + check-docs），超时 30 分钟。
- 内部 Git 服务 `mutation.yml`：变异门；`renovate.yml`：依赖升级定时任务（需 `RENOVATE_TOKEN`）。
- 报告 artifact 是附件（`continue-on-error`），不参与判定；CI 不是沙箱、单 runner 单并发（详见 `OPERATIONS.md` §8）。
- 门禁命令、风险与包安装方式见 `OPERATIONS.md` §3、§10；提交纪律见 `CONTRIBUTING.md`。