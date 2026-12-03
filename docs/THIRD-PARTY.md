# 公开项目引用台账

> **权威范围**：本项目引用的全部公开项目、引用部分与仓库地址（唯一清单）。
> **不是权威**：依赖版本以各 `build.gradle.kts` 与 `gradle/verification-metadata.xml` 为准；数据许可与条款以各上游为准。
> **维护规则**：新增/升级依赖或引入基准数据、上游代码时同批更新本表；移除时删行，不留死行。

## 1. 直接依赖与运行时依赖

| 公开项目 | 仓库地址 | 引用类型 | 引用部分 | 本项目位置/用途 | 许可证 | 依据 |
|---|---|---|---|---|---|---|
| kotlinx-serialization-json | https://github.com/Kotlin/kotlinx.serialization | 直接依赖 | `kotlinx-serialization-json` 1.7.3 | 语义审查结果 JSON、数据契约编解码 | Apache-2.0 | core/data/str-agent 的 build.gradle.kts |
| kotlinx-coroutines-core | https://github.com/Kotlin/kotlinx.coroutines | 直接依赖 | `kotlinx-coroutines-core` 1.9.0 | 记者条线并行采访 | Apache-2.0 | core/build.gradle.kts |
| DuckDB JDBC | https://github.com/duckdb/duckdb-java | 直接依赖 | `duckdb_jdbc` 1.4.5.0 | tier-2 列式引擎（host/bench） | MIT | engine-duckdb；host/build.gradle.kts |
| Apache PDFBox | https://github.com/apache/pdfbox | 直接依赖 | `pdfbox` 3.0.5 | PDF 文本层抽取（零依赖纪律例外） | Apache-2.0 | host/build.gradle.kts |
| Apache Batik | https://github.com/apache/xmlgraphics-batik | 直接依赖 | `batik-transcoder`/`batik-codec` 1.17 | SVG→PNG 栅格化、导出件内嵌图表 | Apache-2.0 | host/build.gradle.kts |
| sqlite-jdbc | https://github.com/xerial/sqlite-jdbc | 直接依赖 | `sqlite-jdbc` 3.46.1.3 | 外部 Spider2 SQLite 基准执行 | Apache-2.0 | bench/build.gradle.kts |
| SLF4J（NOP） | https://github.com/qos-ch/slf4j | 直接依赖 | `slf4j-nop` 1.7.36 | sqlite-jdbc 日志绑定 | MIT | bench/build.gradle.kts |
| binary-compatibility-validator | https://github.com/Kotlin/binary-compatibility-validator | 直接依赖 | Gradle 插件 0.17.0 | 公开 API dump 门禁 | Apache-2.0 | build.gradle.kts |
| JDK 17 / Gradle 8.10.2 / Kotlin 2.0.21 | https://github.com/adoptium/temurin17-binaries | 运行时 | 编译运行；wrapper SHA-256 固定 | 构建链 | GPL-2.0 + 例外 / Apache-2.0 | README；gradle-wrapper.properties |
| Docker 镜像 gradle:8.10.2-jdk17 / eclipse-temurin:17-jre-jammy | https://hub.docker.com/_/gradle | 运行时 | 多阶段构建/运行（按 digest 固定） | Dockerfile | 各层许可 | Dockerfile:16,22 |
| Python 3 | https://github.com/python/cpython | 运行时 | 门禁与取数脚本 | lint/mutation/fetch | PSF-2.0 | README；scripts/*.py |

## 2. 代码 / 数据 / 模型级引用

| 公开项目 | 仓库地址 | 引用类型 | 引用部分 | 本项目位置/用途 | 许可证 | 依据 |
|---|---|---|---|---|---|---|
| Spider 2.0-Lite | https://github.com/xlang-ai/Spider2 | 代码·数据 | 50 题/20 个 SQLite 库、gold CSV、`compare_pandas_table`/`compare_multi` 比较器移植 | `externalBench` 外部 SQL 基准 | MIT | bench/external/README；LICENSE-Spider2.txt |
| ChartQAPro | https://github.com/vis-nlp/ChartQAPro | 代码·数据 | test split 1,948 题/1,341 图题面与图片；`VisionManifest` 三哈希链 | 视觉抽取链 | 上游未声明（见待确认） | chartqapro/manifest.json；fetch-chartqapro.py |
| DAB（DataAgentBench）子集 | ⚠ 待确认（仓内无 URL） | 代码·数据 | numeric/tool-use/rlm 三维（题面 manifest 为空，待接入） | `external-dab-bench` | 待确认 | dab/manifest.json |
| DeepSeek Harness（MCP 桥接） | https://github.com/deepseek-ai/the reference harness | 仅参考 | `@deepseek-ai/dsh-mcp-client` stdio 接线、cordis.yml 示例 | `interop/the reference harness/` | MIT | interop README；cordis.yml.example |
| the upstream host project | ⚠ 私有仓（本仓无公开 URL） | 代码·数据 | 冻结 TS 参考实现的逐字移植：csv/dataset/dataset-brief/ai-insight/stepfun/caliber-memory/table-text 等 | `core` 分析内核与金标对齐 | 私有 | docs/ARCHITECTURE.md:287；各 Kotlin 文件注释 |
| dev-agent | https://github.com/Lanigelevent/dev-agent | 仅参考 | `interop/` 目录形态对齐 | `interop/the reference harness/` | 随上游 | interop README:6 |
| MCP 规范（2026-07-28） | https://modelcontextprotocol.io/ | 仅参考 | stdio/HTTP 双传输、tools/call、SSE、progressToken、任务句柄 | 插件协议面 | 规范文本 | README:6,42-49 |
| MCP 宿主：ZCode / Claude Code / Cursor / DeepSeek Harness | https://github.com/deepseek-ai/the reference harness | 运行时 | 插件清单与互操作接线 | `.zcode-plugin/plugin.json`；interop | 各自条款 | plugin.json |
| 模型 API：StepFun / DeepSeek / DashScope / 智谱 / Moonshot / SiliconFlow / OpenAI | https://platform.deepseek.com/ | 运行时 | OpenAI 兼容 base URL 与模型清单 | 用户 Key 的运行时后端 | 各平台条款 | StepfunConfig.kt:52-153 |

基准数据（Spider2 约 950MB、ChartQAPro 题面/图片）不随仓分发，获取脚本与哈希链见 `bench/external/` 与 `scripts/fetch-*.py`。

## 3. 仅参考设计 / 接口（无代码引入）

- DeepSeek Harness、dev-agent：只按互操作形态接线/对齐，不复制其代码。
- MCP 规范：按公开规范实现协议面，不引入参考实现源码。

## 4. ⚠ 待确认

| 项 | 现状 | 核实方法 |
|---|---|---|
| DAB 来源与许可 | manifest 为空，仓内无 URL | 接入前补上游地址与许可，或保持 SKIP |
| ChartQAPro 许可 | 上游未声明 | 以数据集卡为准；题面/图片不入库，风险限于评测 |
| the upstream host project 公开性 | 代码来源自述私有仓 | 所有者裁决是否入公开台账；如公开补 URL |
| 本地 LICENSE.txt | 仍为专有声明，与 README/GitHub Apache-2.0 冲突 | 按 2026-12-03 裁定替换为 Apache-2.0 全文 |

## 5. 维护规则

- 引用范围：Gradle 依赖、基准语料、上游代码来源、构建镜像、MCP 宿主与模型 API。
- 地址必须可点击；无法确认写 `⚠ 待确认` 并给核实方法，不得编造。
- 依赖/语料变更同批更新本表与 `gradle/verification-metadata.xml`；本表与 [INDEX](INDEX.md) 同批登记。