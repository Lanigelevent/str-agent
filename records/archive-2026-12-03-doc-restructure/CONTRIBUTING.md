# CONTRIBUTING · 新人贡献指南（D21 D-1）

> 创建：2026-10-31 ｜ 维护：随门禁演进更新 ｜ 定位：**第一次贡献的完整动线**——从 clone 到 CI 绿。
> 本文档是动线入口，不是权威事实源：机制细节以文档树声明的单一权威源为准（C-12/C-13）。

## 0. 五分钟动线

1. **clone + 跑通**：JDK 17 + 仓库自带 Gradle wrapper（首次构建需联网解析依赖；完全离线可拷旧机 `~/.gradle`，见 D6 §5 换设备清单）。
2. **全量验证一遍基线**：`./gradlew cleanTest :core:test :str-agent:test :data:test :host:test --no-daemon  # 改代码后必带 cleanTest（UP-TO-DATE 不等于跑过，D6 纪律）`（约 5 分钟，1000+ 例 0 失败）——先确认「绿长什么样」，再动手改。
3. **读文档**（下一节），然后从 D7 的待办里认领一项（或按 D21 路线推进）。

## 1. 必读文档动线（按序）

| 顺序 | 文档 | 你从这里拿到什么 |
|---|---|---|
| 1 | `README` | 项目是什么、MCP 客户端接入走查（路线 A/B/C） |
| 2 | [D1 项目概述](D1-overview.md) | 定位、范围、角色、术语 |
| 3 | `D8 记忆索引` | **新会话第一件事**：高频上下文 + 全部数值的现取方式 |
| 4 | [D2 架构说明](D2-architecture.md) | 模块分层（`host → data → str-agent → core`）、数据流 |
| 5 | `D7 任务清单` | **唯一待办事实源**：做什么、判据、边界 |
| 6 | [D6 运维手册](D6-operations.md) | 门禁命令、CI、环境、换设备 |
| 7 | [D21 审查路线](D21-多角色系统审查与优化路线.md) | 优化项的背景与验收口径 |

文档纪律：D1–D8 八类各管一个权威范围，**任何冲突以权威源为准并立即修正非权威方**；改文档后必须跑 `python scripts/check-docs.py`（机器门禁，失败按提示修文档，不要放宽脚本）。

## 2. 本地门禁清单（提交前全绿）

| 命令 | 语义 | 红了怎么办 |
|---|---|---|
| `./gradlew test` | 全量测试（1000+ 例） | 按失败信息修代码；测试期望错误就修测试 |
| `./gradlew test jacocoTestReport -Pcoverage` + `python scripts/coverage-gate.py` | 覆盖率 ≥ 基线下限 | 补测试；不许改基线（`--write` 只在系统性重校准时用） |
| `./gradlew :bench:benchmark` | 评测基座 13 套件 + 性能回归门 + 并发基线 | 性能 FAIL 按指标定位；基线只在无 FAIL 时 `-Pbench.updateBaseline` 收窄 |
| `python scripts/lint.py` | 静态检查 + **警告预算制** | 新增警告 = ERROR：修掉、`// lint:allow <理由>`，或新中文文案进 i18n；存量清理后 `--update-baseline` 收窄 |
| `python scripts/check-docs.py` | 文档一致性 + ADR 索引 | 按提示修文档 / `gen-adr-index.py --write` 重新生成索引 |
| `./gradlew apiCheck` | BCV 二进制兼容（core/str-agent 公开面） | 有意变更公开面 → `apiDump` 更新 dump 并在提交里说明 |
| `python scripts/gen-report-libs.py --check` | 报告库生成物与规范源一致 | 手改了生成文件 → 撤销，改规范源后 `--write` |

机器内存吃紧时的稳定跑法：`--no-daemon -Dorg.gradle.jvmargs="-Xmx1g"`（bench 用 `-Xmx2g`），`JAVA_HOME` 每条命令内联（见 D6）。

## 3. 「改一个工具的完整流程」走查

以「给 `stragent_foo` 加一个回执字段」为例，从定位到提交：

1. **定位模块**：工具实现在哪一层？对外工具面 = `data`（McpBridge + abilityTools）与 `host`（pluginTools 装配）；纯逻辑下沉 `core`（core 不感知 agent 存在）。改行为先看 D2 的模块职责。
2. **改 schema + 实现 + 回执**：`parametersSchema`（入参契约）与 `outputSchema`（输出契约）要跟实现同 PR 变化——`McpToolContractTest` 会自动断言 schema ↔ 输出一致，漂移直接红。
3. **回执纪律**：新字段**恒输出**（「扫过且干净」与「没这路信息」是两种事实）；失败路径给可读中文诊断 + 恢复动作（参考 T-074 的三性质：不崩、有诊断、可恢复）。
4. **工具面文档**：`docs/mcp-tool-surface.md` 同步该工具的参数/回执变化——这是外部 agent 看到的契约面。
5. **测试**：行为测试（新增用例 + **负控**：故意造一次 FAIL 验证门禁真的拦）+ 既有回归；金标相关改动走「门 B 不许改金标」流程（见 D6）。
6. **公开面**：改了 `core`/`str-agent` 的公开声明 → `./gradlew apiDump` 更新 dump（公开面增长是**有意识动作**）。
7. **文案**：新增中文文案一律进 `core/src/main/resources/i18n/messages_*.properties`（`Messages.get`），KDoc 用多行形制——警告预算制会把新增硬编码中文判成 ERROR。
8. **文档回写**：D7（任务状态/判据/边界）、D4（进度条目 P-xxx）、必要时 D2/D6/D8——这是本仓的既定节奏，不是可选项。
9. **全绿 → 提交**：提交信息格式 `feat|fix|test|docs|bench: 一句话（T-xxx）`；显式 `git add <文件>`（**禁 `add -A`**）；推送 内部 Git 服务 属显式授权动作（见 D6 §2.8）。
10. **CI**：push 后自托管 runner 实跑 build-gate（与本地同口径）；红了按 D6 §2.11 的历史坑清单对照。

## 4. 纪律速查（为什么这些门禁存在）

- **负控纪律**：每个新门禁配一次「故意造 FAIL」的实证（证明它真的会拦）——T-071/072/075 都是这么验收的。
- **诚实边界**：每个任务的边界（做不到什么、口径是什么）写进 D7/D4——**不装作归因成功、不把未知成本写成 0**。
- **确定性优先**：审计是代码不是 LLM（AD-003）、无 LLM 依赖可离线跑、同输入同字节。
- **零三方运行时依赖**（除 kotlinx-serialization/coroutines 与 DuckDB JDBC）：引新依赖是高成本决策（AD-004），先在 D3 立一条 ADR。

## 5. 有问题？

- 门禁行为的历史坑与排查：D5（troubleshooting）。
- 「这个决策为什么这么做」：D3 的 ADR 索引（头部自动生成表）+ 对应条目。
- 流程卡住：D6 §2（本地运维）/ §2.11（CI 历史）。
