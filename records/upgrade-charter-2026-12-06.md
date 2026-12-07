# 升级优化立项总纲（2026-12-06）

> 创建：2026-12-06 ｜ 状态：已立项（B0–B3 四批次，T-233~T-263 已登记入 `D7-tasks.md`）｜ 权威范围：本次升级的范围、批次、依赖、风险与验收口径。
> 不是权威：任务状态以 `records/D7-tasks.md` 为准（唯一待办事实源）；进度与证据以 `records/D4-progress-log.md` 为准；本文件不抄写易漂移数值。

---

## 一、立项依据

2026-12-06 完成一轮「开源自用、不考虑商用与大规模分发」前提下的全项目审查（4 份并行审计 + 主线复核），识别短板 60 余项，经逐条抽验后立项 31 项（T-233~T-263）。审计覆盖：功能完整性、架构设计、代码质量、性能、安全、稳定性、可维护性、测试覆盖、文档体验、依赖管理、部署运维。

**已实跑、可复现的读数**：`python scripts/lint.py`（RED，1 Error / 1545 Warnings vs 基线 1538）、`python scripts/check-docs.py`（PASSED 0 错 0 警）、`python scripts/gate-audit.py`（公开仓 58% / 内部仓 83%）、对 `export-public.py` 的 `collect_files()` 只读调用（1906 文件中 932 来自 `export/**`）。

**证据边界（下列结论均标注为未验证）**：
- 本机 `JAVA_HOME`=JDK 21、项目 `jvmToolchain(17)` → **所有 Gradle 门禁本机不可复现**（实测 `tool-surface-snapshot.py --check` 报 "No locally installed toolchains match"）。
- 磁盘 JaCoCo 报告时间戳 2026-12-02 23:01，HEAD 提交为 12-04 → **引用的一切覆盖率数字不含 12-04 合入的 `ContextContract.kt`**，不可当现值。
- 内部 Git 服务 API（`example.internal:8888`）返回 `not found` → CI 现况无法核实。
- 未跑 `export-public.py`（会动 sync 仓 `.git` 与 fork guard）、未跑 `mutation-verify.py`、未跑任何 gradle 任务。
- MCP 2026-07-28 条款属**二手解读层**（本轮 `modelcontextprotocol.io` 抓取失败）；Origin 校验与 GET 405 的 MUST 措辞建议在动 T-244 前再核一次原文。

---

## 二、范围与定位边界

**前提**：开源自用，暂不考虑商用与大规模分发。据此**降级**（不立项）：SBOM 随发版、镜像签名、SLSA provenance、第三方审计、多租户隔离、SLA/响应窗口。

**D7 定位指令（2026-11-08 用户确认）仍然生效**：本项目仅作为工具（MCP 插件）存在——产品决策类任务（UI 体验、成本看板、多租户/水平扩展、公网化运维、i18n、替代插件形态）**不入列**。本轮据此排除的项见 §七。

**立项裁定（2026-12-06 用户确认，四项均取推荐）**：
1. **范围**：全量立项，按 B0→B3 四批次推进；外部条件依赖项单列「日后可选项」不占排期。
2. **口径记忆 caliber**：**接线**（新增 3 个工具 + 注入报告提示词，工具面 44→47）。
3. **安全默认值**：**混合**——PII 脱敏默认开并回归报告样例；`JvmKeyStore` 只补「换网卡丢 key」显式报错与迁移提示、不改加密方案（保持 T-201 跨平台）；TLS **只文档化强制反代、不实现**（公网化运维不入列）。
4. **门禁加严**：**允许一次性重写基线**（coverage / lint / tools.snapshot），换取 patch 覆盖率、lint 基线完整性、tool-surface 边车校验、gate-audit 进 CI。

---

## 三、四批次规划

### B0 · 止血（S0，5 项：T-233~T-237）

**目标**：消除可被利用的越权面与当前红门禁，让「提交前全绿」恢复为真。

| 任务 | 主题 | 优先级 |
|---|---|---|
| T-233 | `/ui/call` 补 scope 分级 + 限流 + 走 `respond()` | P0 |
| T-234 | SQL 面补环境/配置函数黑名单 + 连接级 `enable_external_access=false` / `lock_configuration=true` | P0 |
| T-235 | `ContextContract` 补测试 + 堵闭标签越界 + 明确 digest 非认证 | P0 |
| T-236 | lint 门禁转绿（禁手改基线） | P0 |
| T-237 | 导出链路止血（清 `export/` 陈旧镜像 / MODULES 去 `export` / overlay 走脱敏 / 公开资产入库） | P0 |

**预期收益**：越权面关闭、进程环境泄漏面关闭、安全关键契约从 0 测试到有负向对照、CI 恢复绿、公开仓不再静默回退旧文件且脱敏不再靠末端 gate 兜底。
**风险**：T-233 会让现有低权 token 的 UI 调用开始被拒（需同步 UI 提示）；T-234 可能打断依赖外部访问的既有查询（先跑 bench）；T-237 需重跑导出 + 同步，fork guard 可能拦（按 `scripts/sync-public-repo.README.md` 顺序）。
**依赖**：T-236 应先于 T-237（先让门禁绿再动导出）；其余无前置。

### B1 · 门禁自证（6 项：T-238~T-243）

**目标**：把「能被静默绕过 / 已静默失效」的尺子修成会红的尺。

| 任务 | 主题 | 优先级 |
|---|---|---|
| T-238 | 覆盖率门禁加变更文件下限（patch coverage）+ 一次性重写基线 | P1 |
| T-239 | lint 基线完整性校验（比对 `git show HEAD:scripts/lint-baseline.json` 的 total） | P1 |
| T-240 | tool-surface 边车 sha256 校验 + 改真实 stdio `tools/list` 采集 | P1 |
| T-241 | `gate-audit.py` 接进 `smoke.yml` build-gate | P1 |
| T-242 | 变异门对齐（`SafeXml` 进 FILES 或收窄触发面）+ 加 `schedule` | P1 |
| T-243 | 记账对账：修 `check-docs` 的 D7 路径、补 T-220~T-232 卡、回填 `registry/server.json` 状态、改正 ARCHITECTURE 两处失实 | P1 |

**预期收益**：新增零测试代码不再能过门；手改基线不再能过门；工具面快照不再能手改过门；审门禁的门禁自己进门禁；XXE 防线进变异门且有定期跑；D7 的机器检查恢复生效。
**风险**：三份基线一次性重写（用户已授权）；T-242 变异体增加会拉长运行时长（现 25–35 分钟）；T-243 补卡可能牵出历史记账差异。
**依赖**：B0 全部完成（尤其 T-236，否则新门禁一上线就红）。

### B2 · 安全与稳定性（11 项：T-244~T-254）

**目标**：补协议 MUST 缺口、消除静默错范围数据与长跑故障源。

| 任务 | 主题 | 优先级 |
|---|---|---|
| T-244 | 协议符合性：Origin 校验 + GET `/mcp` 改 405 | P1 |
| T-245 | session 工具回带数据集身份 + 可选 `datasetId`（16 条） | P1 |
| T-246 | 口径记忆 caliber 接线（3 工具 + 报告提示词注入） | P1 |
| T-247 | 图表能力回正（非 SVG 类型改报错 + 文档改「4 类 SVG + 8 类 ECharts」） | P1 |
| T-248 | `PDFRenderer` 串行化 + `/ui/call`、`/ui/data` 异常收口 | P1 |
| T-249 | 启动恢复改懒加载 + `tasks.jsonl` 流式读入 | P1 |
| T-250 | `FilePrefs` 先写盘后提交缓存 + `ATOMIC_MOVE`；SQL 看门狗多线程 + cancel 超时 | P1 |
| T-251 | 取消语义修正（`GenerationCancelled` 必先 rethrow + lint 规则；Hedge 不再 interrupt 共享池；`InterruptedException` 映射「已取消」） | P1 |
| T-252 | `db_connect` 路径限制 + `dbToolsAuthorized` 升级为 dispatch 期拦截 + `import_file` 路径允许清单 | P1 |
| T-253 | 工具入参 schema 收紧（enum / oneOf / `additionalProperties:false`）+ 统计诚实边界进工具描述 | P2 |
| T-254 | 可观测性与运维（OTel 文件轮转 / 启动器堆上限 / 备份覆盖 prefs + version 迁移 / 控制字符转义 / 导出缺图披露） | P2 |

**预期收益**：符合 2026-07-28 的两条 MUST；多数据集并存时不再静默取错范围；口径修正真正生效；扫描件导入不再并发崩；启动不再可能 OOM；取消不再被误报成网络故障；「已禁用」的 db 工具真正不可调。
**风险**：T-244 会断开依赖 GET 流的旧客户端（自用可接受，CHANGELOG 记）；T-246 改提示词需重跑报告门禁与 tool-surface 快照；T-253 收紧 schema 后既有客户端可能开始被拒；T-252 默认收紧会改变既有部署行为。
**依赖**：T-244 需先复核规范原文措辞；T-246 依赖 T-240（工具面快照先能校验）；T-253 依赖 T-240。

### B3 · 技术债与测试基座（9 项：T-255~T-263）

**目标**：把「聚合数字」变可信、把通用坏味道的发现能力补上。

| 任务 | 主题 | 优先级 |
|---|---|---|
| T-255 | 修 `create-venv` 空路径指引 + 导出目录名统一 + Excel 缺图披露 | P2 |
| T-256 | 依赖治理（`verify-signatures=true` / 仓库顺序 / SBOM + 漏洞扫描 / 公开 CI action SHA 钉 + wrapper jar 校验） | P2 |
| T-257 | 依赖与工具链升级（版本目录 + foojay 工具链供给 + DuckDB 1.5 / PDFBox 3.0.7 / coroutines 1.10.2 / serialization 1.9.x） | P2 |
| T-258 | 跨模块覆盖率聚合 + JUnit 5 迁移 + 单例 reset | P2 |
| T-259 | 补测：AnalysisTools 五个 0% 工具 / `core/ports` / `HostMain` 参数解析 | P2 |
| T-260 | detekt + 模块方向判据（与 `lint.py` 并存） | P2 |
| T-261 | 拆分上帝文件 `McpTaskDispatch` / `PluginMcpTools` | P3 |
| T-262 | `sync-public-repo.py` 参数化（fork 可用） | P3 |
| T-263 | bench 纳入 lint + 外部基准 SKIP 显式计数（退出码可区分「通过」与「未跑」） | P2 |

**预期收益**：覆盖率数字可分层解读（分清「没测」与「别处测了」）；测试框架回到主流；通用坏味道与架构越界有机器判据；供应链从「钉首次抓到的字节」变成「钉签名」；换机不再因 JDK 工具链红。
**风险**：T-258 是全仓改动，需一次全量跑（≈1.5–2h）；T-260 首次接入告警量大（用 detekt baseline 一次性吸收后收窄）；T-257 的 Kotlin 大版本跨建议单独一批（本批只升库版本，Kotlin 2.4 留作日后可选项）；T-256 开签名后需重新生成 metadata。
**依赖**：T-257 依赖 B1（先有判据再动版本）；T-258 依赖 T-238；T-260 依赖 T-236；T-261 依赖 T-258。

---

## 四、依赖关系（关键路径）

```
B0: T-236 ──► T-237
    T-233 / T-234 / T-235（并行）

B1: B0 全绿 ──► T-238 / T-239 / T-240 / T-241 / T-242 / T-243
    T-240 ──► T-246 / T-253

B2: T-244（先核规范原文）
    T-245 / T-247 / T-248 / T-249 / T-250 / T-251 / T-252（可并行）
    T-246 依赖 T-240

B3: T-238 ──► T-258 ──► T-261
    T-236 ──► T-260
    B1 ──► T-257
    T-255 / T-256 / T-262 / T-263（可并行）
```

**串行瓶颈**：B0 → B1 → B3（T-257/T-258/T-260）。B2 与 B1 可部分并行，但 T-246/T-253 需等 T-240。

---

## 五、风险登记

| 风险 | 触发条件 | 缓解 |
|---|---|---|
| Gradle 门禁本机不可复现 | 本机 JDK 21 vs `jvmToolchain(17)` | T-257 引入 foojay 工具链自动供给；在此之前所有 gradle 判据需在 CI 或 JDK 17 环境复核 |
| 基线重写被误当作「放宽门禁」 | T-238/T-239/T-240 一次性重写 | 三份基线改动单独成 commit，提交信息写明「判据收紧 + 基线重写」，并在 D4 留改动前后读数 |
| 覆盖率数字不可信 | JaCoCo 报告为 12-02，早于 HEAD | T-238 落地时先重跑一次 `-Pcoverage` 取现值，再定新基线 |
| 规范条款误读 | Origin / GET 405 的 MUST 措辞来自二手解读 | T-244 动手前复核 `modelcontextprotocol.io` 原文；核不到则按「安全加固」而非「合规」立项并如实标注 |
| 导出/同步链路中断 | T-237 改动触发 fork guard | 按 `scripts/sync-public-repo.README.md` 顺序：先 `export-public.py` → 刷索引 → 再同步；失败即停不硬推 |
| 大版本升级连锁 | T-257 库版本升级引发行为变化 | DuckDB 升级必须重跑 engine-parity 与 externalBench；Kotlin 大版本跨不进本批 |
| 提示词改动影响报告质量 | T-246 注入 caliber 块 | 重跑报告门禁与既有抽样口径；`caliberBlock` 不进 `allowed_numbers`（沿用 T-008 纪律 a） |

---

## 六、度量与验收

- **B0 完成定义**：实跑 `python scripts/lint.py` 退出 0；`ContextContractTest` 存在且含闭标签注入负控；`/ui/call` 对低 scope token 返回拒绝；`export/` 内不再有模块镜像且 overlay 走脱敏。
- **B1 完成定义**：新增一个零测试的源文件会让覆盖率门转红；手改 `lint-baseline.json` 会让 lint 门转红；手改 `tools.snapshot.json` 会让快照门转红；`gate-audit` 出现在 `smoke.yml` 且执行率读数可见；`check-docs` 重新校验 `records/D7-tasks.md`。
- **B2 完成定义**：Origin 非法请求返回 403；GET `/mcp` 返回 405；session 工具结果含数据集身份；caliber 三工具在 `tools/list` 可见且报告提示词含口径块；`stragent_render_chart` 对非 SVG 类型报错；启动恢复峰值内存与数据集总数脱钩。
- **B3 完成定义**：覆盖率报告可按模块/类分层解读；JUnit 5 下全量绿；detekt 与模块方向判据在 CI 生效；依赖签名校验生效；换机（无 JDK 17）可自动供给工具链。
- **每批收口纪律**：完成项回填 D7 判据与证据（不许只写「已完成」）；跨批次未完成项不得标记为已完成；跳过的门禁要写明理由。

---

## 七、按定位指令不入列（本轮明确排除）

| 项 | 排除依据 |
|---|---|
| i18n 完备化、英文报告端到端、`STRAGENT_LANG` 生效面扩大 | D7 定位指令：i18n 属产品决策，不入列 |
| TLS 服务端实现（keystore / HTTPS 监听） | D7 定位指令：公网化运维不入列；本轮只做「文档化强制反代」（并入 T-254 的文档部分） |
| `/ui` 体验深化（报告渲染、图表展示） | D7 定位指令：UI 体验不入列（`/ui` 定位冲突见 ARCHITECTURE §11） |
| 多租户 / 水平扩展 / 成本看板 | D7 定位指令；单机工具形态 |
| SBOM 随发版、镜像签名、SLSA | 前提：自用、不考虑大规模分发（B3 的 T-256 只做仓库内可自证的签名校验与漏洞扫描，不做发版物签名） |

---

## 八、日后可选项（依赖外部条件，不占排期）

> 记为「日后可选项」= 改的是**追踪状态**，不解除约束；条件具备时须重新立项。

| 项 | 阻塞条件 |
|---|---|
| 真实 IdP / 官方 MCP 一致性套件接入 | 需外部 IdP 或网络；自用可先做本地容器化 IdP（Keycloak 一次性） |
| 真实 LLM 评测断言化（`hard==0` + judge 下限 + 人工标注集） | 需第三方 Key 与真人标注时间 |
| Kotlin 2.4.x + Gradle 9.x + JDK 21 工具链 | 需 T-257 完成后单独排批，含 `apiDump` 重跑 |
| DuckDB 2.0 LTS | 需在 engine-parity 与 externalBench 下影子跑；D11 既有口径为「不追 2.0」 |
| 属性测试 / 模糊测试基座（kotest-property 或 jqwik） | 工作量在建模不变量，不在代码 |
| MCP Registry 重新发版（v1.2.0） | 需先收编 `build/tmp` 下三个 helper（T-216 余量） |
| `core.api` 进一步收窄 | 需先复核 D4 P-195④（T-156）已收窄的判据与剩余面 |
| 公开仓 `export/` 资产治理的长期形态 | 与 T-237 的入库方案绑定，后续按 T-237 结论定 |

---

## 九、本轮对立项依据的更正（防止把错账立成任务）

| 更正 | 事实 |
|---|---|
| MCP Registry **已发布** | D7 T-216 / D4 P-267：`io.github.Lanigelevent/str-agent@1.1.0` 已收录并经 registry API 验证。`registry/server.json` 的 `_meta.status: preparation-not-published` 是**过期标记**，须回填（T-243） |
| `core.api` 收窄**已做过一轮** | D4 P-195④（T-156，Wave 8）。当前 4931 行 / 27 包是收窄后的状态，「继续收窄」降为日后可选项 |
| 口径记忆 caliber 是 **T-008 的余量未立项** | T-008 的记忆余量由 T-028 补齐（报告路径已接线）；caliber 无对应任务，宿主从未接线（`StrAgentHostBootstrap.kt:86` 构造后未使用）。本轮 T-246 立项 |
| `tasks.jsonl` 无轮转是**已声明边界** | D7 T-204 明确「JSONL 只追加不轮转（重启累积由 maxTasks 有界恢复约束）」。本轮 T-249 只补「启动 `readAllLines` 读入量无界」这一未被覆盖的面 |
| 变异门进 CI **已完成** | D4 P-196。本轮 T-242 只补「触发面 > 变异面」与「无 schedule」 |
| 磁盘 kv 淘汰 **已完成** | D4 P-196。本轮 T-250 关联项只补「保护前缀漏 `chapter-draft.` / `checkpoint.`」 |
| `STRAGENT_LANG` **有记载** | `docs/OPERATIONS.md:132` 有该 env 行；子代理「完全未文档化」不准确。真实缺口是 README/USAGE 未说明且生效面极小（255 处硬编码中文 vs 53 处 `Messages.get`）——按定位指令不入列 |
| 子代理结论**否证 1 条** | `McpTaskStore.recordPartial` 覆盖旧片段是 KDoc 明确的有意设计（`McpTaskStore.kt:374-387`），不立项 |
| 子代理结论**未证实 1 条** | `messages_{en,zh}.properties` 的「stray `Modes:` 块」在 58–72 行未见到，不采信 |
| **本轮新发现** | `scripts/check-docs.py:256` 的 `check_task_states()` 读 `docs/D7-tasks.md`，而 D7 已于 2026-12-03 迁至 `records/` → 该函数 `if not path.exists(): return` **静默失效**；这解释了 D7 缺 T-220~T-232 卡为何不红。修法并入 T-243 |

## 附记（2026-12-07）：日后可选项已重新立项
用户从「日后可选项」中全选四项，按本 charter 的立项纪律重新登记为 **T-264 ~ T-267**（见 D7）：
Kotlin 2.4.21 + Gradle 9.7.1 + JDK 21（T-264，地基，先行）、属性测试基座（T-265）、
core.api 再收窄（T-266）、DuckDB 2.0 影子评估（T-267）。原先「非本批范围」的口径随之作废；
「不入列」章节（i18n/UI 体验/公网化运维/SBOM 发版签名）仍然有效。

