# str-agent · 贡献与协作

> 权威范围：新人动线、必读顺序、提交与分支规则、门禁清单、改一个工具的完整流程、文档与记忆纪律、工程约定速查（C-xx）、安全与披露。
> 不是权威：约定正文在 `memory/CONVENTIONS.md`；披露渠道与支持版本在根 `SECURITY.md`；门禁判据在 `TESTING.md`；机制在 `ARCHITECTURE.md`。
> 合并说明：由 `docs/CONTRIBUTING.md`、`SECURITY.md` 与 `memory/CONVENTIONS.md` 摘要合并（2026-12-03）。

## 1. 五分钟动线

1. **clone + 跑通**：JDK 17 + 仓库自带 Gradle wrapper（首次构建需联网解析依赖；完全离线可拷旧机的 `~/.gradle`，见 `OPERATIONS.md` §2）。
2. **先验证基线长什么样**：`./gradlew cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test --no-daemon`（改代码后必带 `cleanTest`，UP-TO-DATE 不等于跑过）。
3. **读文档**（§2），然后从 `records/D7-tasks.md` 认领一项（状态关键字是机器检查的）或按审查路线推进。

## 2. 必读动线（按序）

| 顺序 | 文档 | 你从这里拿到什么 |
|---|---|---|
| 1 | `README.md` | 项目是什么、三条接入路线、已知限制 |
| 2 | `docs/ARCHITECTURE.md` | 定位、边界、术语、模块分层、数据流、硬约束、安全模型 |
| 3 | `docs/INDEX.md` | 唯一导航、权威映射、取数命令（数值现取） |
| 4 | `records/D7-tasks.md` | **唯一待办事实源**：做什么、判据、边界 |
| 5 | `docs/OPERATIONS.md` | 环境、命令、配置、CI、操作禁令 |
| 6 | `docs/TESTING.md` | 门禁判据、评测基座、变异与对抗测试、未覆盖清单 |
| 7 | `records/D8-记忆索引.md` | 旧记忆入口（高频上下文与取数方式的原始版本） |
| 8 | `docs/DECISIONS.md` + `records/archive-2026-12-03-doc-restructure/D3-decisions.md` | 为什么这样定、代价是什么 |

## 3. 本地门禁清单（提交前全绿）

完整判据见 `TESTING.md` §2。最常用的七条：

```bash
./gradlew test && ./gradlew :bench:benchmark
./gradlew test jacocoTestReport -Pcoverage && python scripts/coverage-gate.py
python scripts/lint.py
python scripts/check-docs.py
./gradlew apiCheck
python scripts/gen-report-libs.py --check
python scripts/secret-scan.py --self-test && python scripts/secret-scan.py
```

机器内存吃紧时的稳定跑法：`--no-daemon -Dorg.gradle.jvmargs="-Xmx1g"`（bench 用 `-Xmx2g`），`JAVA_HOME` 每条命令内联。**测试失败如实报告，禁止弱化断言换绿**。

## 4. 改一个工具的完整流程

以「给 `stragent_foo` 加一个回执字段」为例：

1. **定位模块**：对外工具面 = `data`（McpBridge + abilityTools）与 `host`（pluginTools 装配）；纯逻辑下沉 `core`（core 不感知 agent 存在）。先看 `ARCHITECTURE.md` §5 的模块职责。
2. **改 schema + 实现 + 回执**：`parametersSchema`（入参）与 `outputSchema`（输出）跟实现同 PR 变化——契约测试会断言 schema ↔ 输出一致，漂移直接红。
3. **回执纪律**：新字段**恒输出**（「扫过且干净」与「没这路信息」是两种事实）；失败路径给可读中文诊断 + 恢复动作（不崩、有诊断、可恢复）。
4. **契约面文档**：工具参数/回执变化同步 `docs/USAGE.md` §3 与运行时快照（`--list-tools` 现取；旧快照在 `records/archive-2026-12-03-doc-restructure/mcp-tool-surface.md`）。
5. **测试**：行为测试（新增用例 + **负控**：故意造一次 FAIL 验证门禁真的拦）+ 既有回归；金标相关改动走「不许改金标」流程。
6. **公开面**：改 `core` / `str-agent` 公开声明 → `./gradlew apiDump` 更新 dump（公开面增长是**有意识动作**）。
7. **文案**：新增中文文案一律进 `core/src/main/resources/i18n/messages_*.properties`（`Messages.get`）——警告预算制会把新增硬编码中文判成 ERROR。
8. **文档回写**：`records/D7-tasks.md`（任务状态/判据/边界）、`records/D4-progress-log.md`（进度条目，必须有证据）、必要时 `ARCHITECTURE.md` / `OPERATIONS.md` / `DECISIONS.md`。
9. **全绿 → 提交**：提交信息 `feat|fix|test|docs|bench: 一句话（T-xxx）`；显式 `git add <文件>`（**禁 `add -A`**）；推送属显式授权动作。
10. **CI**：push 后自托管 runner 实跑 build-gate（与本地同口径）；红了按 `TROUBLESHOOTING.md` 与 `OPERATIONS.md` §8 对照。

## 5. 提交与分支规则

- 每个功能一个 commit，message 写清**改了什么 / 为什么 / 怎么验证**（含测试数，C-05）。
- 前缀：`feat` / `fix` / `test` / `docs` / `bench`；涉及任务写 `（T-xxx）`。
- 提交前 `git status` 核对暂存清单；按显式路径 stage；**禁止 `git add -A`**。
- PR 附相关测试与门禁实测输出；新门禁配「故意造 FAIL」的负控证据。
- 推送 内部 Git 服务 需显式授权，推送后按 `OPERATIONS.md` §7 自证四项；双仓发布走 `python scripts/publish.py`（先 `--dry-run`）。

## 6. 工程约定速查（正文在 `memory/CONVENTIONS.md`）

| 编号 | 一句话 |
|---|---|
| C-01 | 跨语言金标纪律（最高优先级）：上游 `the upstream host project` 禁止修改；金标禁手抄手改；文本逐字节、数值 1e-9 |
| C-02 | 模块边界单向 `host → data → str-agent → core`；纯 JVM，禁止 Android/GUI/安装包依赖；引库能不引就不引，禁止升级版本 |
| C-03 | 提交前验收门：五模块测试全绿 + `:bench:benchmark` 全过；测试失败如实报告 |
| C-04 | JS 数字语义：整值转 Long（`jsNumber()`），显示用 `formatNumber()`，聚合值 round2 |
| C-05 | 提交信息三要素：改了什么 / 为什么 / 怎么验证 |
| C-06 | ~~截图回归入库~~（作废，AD-020） |
| C-07 | agent 三护栏：步数预算 + 修复重试 ≤2 + 每步检查取消信号；经典流水线永不删 |
| C-08 | Kotlin `repeat{}` 内用 `return@repeat`（不能 `continue`） |
| C-09 | Windows 脚本纪律：含 `<<`/中文引号的 node 代码写 .cjs；中文文件用 `[IO.File]::WriteAllText` + UTF8-no-BOM |
| C-10 | ~~UI 令牌唯一来源~~（作废；若重出 UI 自动恢复） |
| C-11 | 存储/数据纪律：数据集存 CSV 文本、读取确定性重建；API Key 不进 prefs 明文 |
| C-12 | 文档机制：单一权威源、归档非删除、日志只增不改、数值现取、冲突裁决 |
| C-13 | 文档与记忆维护职责：会话开始读索引、结束回填；数值给命令不给数字；机器门禁必须通过 |

> ⚠ 待确认：C-01 正文仍写「字面数据只能经 `the upstream host project/scripts/sync-*.mjs` 生成器同步」，而 AD-040 / T-058 起报告库已改为本仓 `scripts/reportlib/*.json` + `scripts/gen-report-libs.py`。当前以 AD-040 与 `OPERATIONS.md` §3 为准；C-01 待维护者改口径。

## 7. 文档与记忆纪律

- **单一权威源**：同一事实只在一处写正文，其余放指针；冲突以权威源为准并立即修正非权威方（C-12）。权威映射见 `docs/INDEX.md` §3。
- **记录只追加**：`records/CHANGELOG.md`、`records/D4-progress-log.md`、`records/D7-tasks.md` 只增不改；任务完成回填判据与证据，不重写卡面。
- **决策只追加**：新增 ADR 进 `records/archive-2026-12-03-doc-restructure/D3-decisions.md`（或后续新 ADR 文件）并同步 `docs/DECISIONS.md` 索引；被推翻时新开一条并把旧条目标「已被 AD-xxx 取代」。ADR 索引块由 `python scripts/gen-adr-index.py --write` 生成，禁手改。
- **数值现取**：测试数、bench 分、工具数、体积、提交数一律给命令（`docs/INDEX.md` §6），不抄静态数字；必须引用时标「快照日期 + 命令」。
- **归档非删除**：过期文档移入 `records/archive-<日期>-<主题>/`，原地不留残影。
- **机器门禁**：文档改动必须跑 `python scripts/check-docs.py`；失败按提示修文档，不放宽脚本。
- **当前已知红项**：2026-12-03 合并把旧 `docs/D1..D8` 移入 records 归档，`check-docs.py` 的必检文件名与导航锚点尚未重指——在脚本更新前该门禁会报「缺失」，不得据此回滚文档结构（处置见 `docs/MIGRATION-2026-12-03.md` §4）。
- **禁止**：文档声称「已做」而代码未做；把静态快照当事实源；用「已废弃」条目继续指导开发（必须显式标状态并指向替代项）。

## 8. 安全与披露

### 8.1 必须遵守的安全约束

- 默认只绑回环 + Bearer；**远程绑定必须配 `STRAGENT_OAUTH_ISSUER`**（fail-closed，AD-041）。
- 对外工具面只读/受控、无网络型工具；SQL 只读的硬保证是数据库只读账号。
- Python 沙箱默认关闭；开启即 RCE 授权，只应在信任调用方时启用。
- 禁止明文 API Key 入库或进 `prefs.properties`；密钥只走环境变量或本机密钥文件。
- 溯源与日志必须脱敏（凭据 `***`、SQL 只留结构与哈希）；凭据泄漏由 `secret-scan.py` 全历史扫描拦截。

### 8.2 漏洞披露（渠道权威：根 `SECURITY.md`）

- **渠道**：仓库 Issue（自托管实例仅维护者有账号）。敏感内容在标题加 `[security]` 前缀并留空细节，请求私下渠道；维护者会回复约定收口方式。
- **响应窗口**（尽力承诺，非 SLA）：3 个工作日内确认收到；可被远程利用的问题（RCE / 鉴权绕过 / 数据越权）优先补丁并随发版。
- **支持版本**：1.1.0 支持（安全修复随最新版发布）；< 1.1.0 不支持，请升级。
- **范围**：本仓交付的 MCP 宿主（host / data / core）、OAuth 资源服务器面、Docker 镜像、构建脚本；**范围外**：部署方自身的 内部 Git 服务 实例、JDBC 目标数据库、IdP 与宿主机安全。
- **诚实声明**：无独立第三方审计。防线以官方规范与社区事件成因面为准（fail-closed OAuth / PRM / 禁 token passthrough / SSRF 私网黑名单 / JDBC 白名单 / Bearer 强制），实证见 `OPERATIONS.md` 与记录区。

### 8.3 安全特性速览（供披露沟通引用）

- 鉴权：静态 Bearer（默认）或 OAuth 2.1 RS（远程绑定 + `STRAGENT_OAUTH_ISSUER` 强制启用，fail-closed）。
- 传输：Streamable HTTP + stdio；2026-07-28 路由头校验（-32020）；请求/响应双侧字节闸。
- 数据面：JDBC 白名单 + SQL 脱敏落账；报告数字白名单硬门禁；provenance 溯源清单；PII 盾可选。

## 9. 参与前须知（协作边界）

- 本仓是 内部 Git 服务 主仓（`master`），公开 GitHub 镜像由 `scripts/export-public.py` 导出；两端文档树不同，**不要**在 内部 Git 服务 文档里链接公开端独有文件（用纯文本路径）。
- `contracts/datainsight/` 是 内部 Git 服务 专有的宿主接入契约目录，公开镜像没有；跨端沟通时用纯文本说明。
- 组件/子目录 README（`registry/README.md`、`bench/external/README.md`、`contracts/datainsight/README.md`）保留原位，是各自范围的权威。