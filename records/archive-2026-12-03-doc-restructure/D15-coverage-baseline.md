# D15 覆盖率基线

> 创建：2026-10-27（初版）｜ 状态：维护中（2026-10-29 实测基线入库，T-057）｜ 权威范围：覆盖率口径、基线值与门禁策略；测试数/分数现取，不写死在本文。
> 工具：JaCoCo 0.8.12（Gradle 内置；**需显式 `-Pcoverage` 开启**）
> 配置：排除 `**/model/**`、`**/trace/**`、`**/dto/**`

## 现状（2026-10-29 实测）

覆盖率报告已真实生成并入库为基线（此前「从未生成过」的记录见下方历史说明）：

```bash
./gradlew :core:test :str-agent:test :data:test :engine-duckdb:test :host:test jacocoTestReport -Pcoverage
python scripts/coverage-gate.py          # 对照基线，低于 0.1pp 退出 1
python scripts/coverage-gate.py --write  # 唯一改基线方式（确属结构性变化时）
```

| 模块 | 行覆盖 | 未覆盖 | LINE 覆盖率 |
|------|--------|--------|-------------|
| core | 8829 | 825 | 91.45% |
| str-agent | 1777 | 805 | 68.82% |
| data | 2985 | 355 | 89.37% |
| engine-duckdb | 187 | 66 | 73.91% |
| host | 2905 | 253 | 91.99% |
| **合并** | **16683** | **2304** | **87.87%** |

- 基线文件：`bench/baseline/coverage-baseline.json`（含分模块 covered/missed/percent 与 `measuredAt`）。
- **bench 不计入**：它是评测基座，覆盖率不代表产品质量。
- 门禁：合并 LINE 低于基线 **0.1pp** 即退出 1；容差用于吸收 JaCoCo 统计噪声；报告缺失同样失败。
- 报告位置：各模块 `build/reports/jacoco/test/jacocoTestReport.xml`（HTML 同目录）。

## 历史说明（2026-10-27 初版）

初版记录的是「**覆盖率报告尚未生成过一次**」：离线 Gradle 缓存里缺 `org.jacoco.agent`，若默认挂 reporter，连普通 `test` 都会因依赖解析失败而红。因此 JaCoCo 一直是**可选**任务，默认 `test` 不跑覆盖率。该阻塞已在 T-057 解除：冷构建补录 JaCoCo 全链校验元数据后，`-Pcoverage` 可离线跑通（D5 TS-037）。**JaCoCo 仍需显式开启**，CI 的 build-gate 已带 `-Pcoverage`。

## 测试基数（历史快照，不是覆盖率）

下表是 2026-10-28 的测试用例数，仅作历史对照；**现值按各模块 `build/test-results/test/*.xml` 或报告现取**（`memory/MEMORY.md` §4）：

| 模块 | 测试用例（2026-10-28） |
|------|----------|
| core | 299 |
| str-agent | 39 |
| data | 83 |
| engine-duckdb | 5 |
| host | 171 |
| bench | 7 |
| **合计** | **604** |

## 覆盖率门禁策略

- **T6 配置**：各模块独立 `jacocoTestReport`，XML + HTML 双输出；报告任务**不默认执行**
- **排除规则**：model/trace/dto 包不纳入统计（DTO 无逻辑、trace 是日志桩）；bench 模块整体不计入
- **基线纪律**：`--write` 只在「确属重构/新增模块导致口径变化」时使用，且需在提交信息里写明理由；退化不能用 `--write` 洗白
- **CI 集成**：`.内部 Git 服务/workflows/smoke.yml` 的 build-gate 在 `test jacocoTestReport -Pcoverage` 之后运行 `coverage-gate.py`。**边界**：CI 实际运行当时被 T-023（无 CI 执行器）阻塞，命令可手工复现；2026-10-29 T-023 收口后已在自托管 runner 实跑（run 1599，D4 P-089）

## bench 性能基线（实测值，取代占位值）

`bench/baseline/perf-baseline.json`（10 万行合成样本；跨机器会波动，只作趋势不作承诺）：

| 指标 | 基线值 | 套件门限 | 说明 |
|------|--------|----------|------|
| tier-1 100K 行解析耗时 | 344ms | 4000ms | `Csv.parseDelimitedFull` |
| 解析后堆驻留 | 85MB | 768MB | GC 后基线差值口径 |
| 解析期采样峰值 | 261MB | 2048MB | 10ms 采样，**下限**口径（真峰值只高不低） |

退化阈值：相对基线 ≥20% → WARN，≥50% → FAIL。原文件中的 3000ms / 500MB / 1500MB 是**未经测量的占位值**，已作废。
