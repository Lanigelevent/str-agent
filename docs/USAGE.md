# str-agent · 使用说明与接口

> 权威范围：接入方式、MCP 工具面（61 条注册 / 52 条默认）、传输与协议行为、调用示例、输出解读、CLI 与门禁退出码。
> 不是权威：工具参数与回执以运行时 `tools/list` 为准；完整参数表见快照 `records/archive-2026-12-03-doc-restructure/mcp-tool-surface.md`（2026-12-02）；环境见 `OPERATIONS.md`。
> 合并说明：由 `mcp-tool-surface.md`、README 使用节与 `QUICKSTART.md` 的调用部分合并（2026-12-03）。

## 1. 三条接入路线

### 路线 A · HTTP 长驻服务（推荐）

```cmd
gradlew.bat :host:installDist
set STRAGENT_HOME=%USERPROFILE%\.str-agent
host\build\install\str-agent-mcp\bin\str-agent-mcp.bat
```

预期横幅（节选；指纹每次安装不同）：

```text
Str Agent · 纯 agent 插件宿主已启动
  MCP 桥  ：http://127.0.0.1:7787/mcp （Bearer 鉴权）
  MCP Token：鉴权已开启（指纹 xxxxxxxx；完整值用 --token 查看）
```

另开窗口取 token（只打印 32 位十六进制值）：

```cmd
host\build\install\str-agent-mcp\bin\str-agent-mcp.bat token
```

### 路线 B · stdio（宿主拉起，无 token）

MCP 客户端把服务器命令配成 `host\build\install\str-agent-mcp\bin\str-agent-mcp.bat --transport stdio` 即可；进程边界即信任边界，不需要 Bearer。stdout 只允许 JSON-RPC 帧，日志与横幅走 stderr。

### 路线 C · 容器（HTTP 传输）

```cmd
STRAGENT_OAUTH_ISSUER=https://idp.example.com docker compose up -d --build
```

拿到 JWT 后请求与路线 A 同形（`http://127.0.0.1:7787/mcp`，`Authorization: Bearer <JWT>`）；数据卷 `str-agent-data`；容器内 `STRAGENT_HTTP_BIND=0.0.0.0` 由 compose 固定。compose 未设 `STRAGENT_OAUTH_ISSUER` 时 `up` 在启动前报错退出；启用 OAuth 后静态 Bearer 失效。

## 2. 第一次调用（三例，可复制）

**示例 1：列工具（无需 `initialize`）**

```json
{"jsonrpc":"2.0","id":1,"method":"tools/list"}
```

```cmd
curl -s -H "Authorization: Bearer <token>" -H "Content-Type: application/json; charset=utf-8" --data-binary @req.json http://127.0.0.1:7787/mcp
```

预期：`result.tools` 为当前形态条数（**以 `--list-tools` 现取为准**；默认形态 52 条），首项为 `stragent_import_table`；每条带 `annotations` 与宽松 `outputSchema`。协议 2026-07-28 是无状态核心，`tools/list` / `tools/call` 不依赖 `initialize`。

**示例 2：导入 4 行 CSV**

```json
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"stragent_import_table","arguments":{"name":"quickstart","csv":"门店,品类,销售额,数量\n东店,A,1200,10\n西店,A,800,8\n东店,B,500,5\n西店,B,700,6"}}}
```

预期：`datasetId` 为内容指纹（同一份 CSV 重复导入返回同一个 id，幂等），`rows` 4，`persisted` true。请求体必须是 UTF-8；GBK 字节照样返回 200，但列名会存成乱码，随后聚合才报「维度列不存在」。

**示例 3：分组聚合并回看原始行**

```json
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"stragent_get_group_aggregate","arguments":{"datasetId":"<datasetId>","dimension":"门店","metric":"销售额","mode":"sum"}}}
```

预期：`total` 2，`items` = 东店 1700（share 0.53125）/ 西店 1500（share 0.46875）；声明了 `outputSchema` 的工具双发 `structuredContent` 与文本结果。`stragent_list_rows` 可用 `sourceRow` 回链原始行。

## 3. MCP 工具面

### 3.1 规模与形态矩阵

| 分组 | 注册 | 默认下发 | 说明 |
|---|---|---|---|
| 一、数据契约 | 4 | 4 | 四条冻结契约，跨语言金标逐字段对拍 |
| 二、报告、记忆与语义 | 9 | 9 | 报告、追问、画像、记忆、语义层、指标 |
| 三、统计计算与可视化 | 8 | 5 | 受控计算两档与 `analyze_image` 受授权/视觉门控 |
| 四、大文件流式处理 | 2 | 2 | 按路径探索，tier-2 可选 |
| 五、导入导出 | 6 | 6 | 文件/PDF/文本导入、总结、分段读取、报告导出 |
| 六、数据库 | 6 | 0 | 需 `STRAGENT_DB_TOOLS=1` 或 prefs `tools.db.enabled=true` |
| 七、溯源 | 1 | 1 | 清单重放 |
| 八、会话内分析 | 16 | 16 | 作用于会话当前数据集 |
| 九、人机交互 | 1 | 1 | elicitation |
| 十、审阅与对话路由 | 2 | 2 | 7 段方案审阅 + 四类意图/澄清/呈现约束 |
| 十一、口径与语义文件 | 6 | 6 | 口径 list/add/remove；语义文件 export/import/check |
| **合计** | **61** | **52** | 形态：默认 52 / 沙箱开 54 / 视觉就绪 53 / 双就绪 55 / db 授权 58；分组快照与运行时不一致时以 `--list-tools` 为准 |

**唯一事实源是运行时**：`./gradlew :host:run --args="--list-tools"`（与 HTTP/stdio 的 `tools/list` 同一分发路径）；上表数字仅为 2026-12-03 实测的快照口径，若与现场不一致以现场为准。

### 3.2 工具目录（61 条注册名）

- **数据契约（4）**：`stragent_import_table`、`stragent_get_column_profile`、`stragent_get_group_aggregate`、`stragent_list_rows`
- **报告、记忆与语义（9）**：`stragent_generate_report`、`stragent_ask_followup`、`stragent_save_profile`、`stragent_list_profiles`、`stragent_recall_memory`、`stragent_list_semantic_terms`、`stragent_list_metrics`、`stragent_define_metric`、`stragent_evaluate_metric`
- **统计计算与可视化（8）**：`stragent_forecast`、`stragent_whatif`、`stragent_render_chart`、`stragent_regression`、`stragent_hypothesis_test`、`stragent_compute`（受控表达式，默认不下发）、`stragent_compute_python`（沙箱子集，默认不下发）、`stragent_analyze_image`（视觉未就绪不下发）
- **大文件（2）**：`stragent_aggregate_csv`、`stragent_profile_csv`
- **导入导出（6）**：`stragent_import_file`、`stragent_import_pdf`、`stragent_import_text`、`stragent_summarize_text`、`stragent_read_segments`、`stragent_export_report`
- **数据库（6，默认不下发）**：`stragent_db_connect`、`stragent_db_query`、`stragent_db_list_tables`、`stragent_db_describe`、`stragent_db_sample`、`stragent_db_column_stats`
- **溯源（1）**：`stragent_provenance`
- **会话内分析（16）**：`stragent_session_overview`、`_column_profile`、`_group_aggregate`、`_outliers`、`_anomalies`、`_attribution_chain`、`_group_yoy`、`_cross_tab`、`_group_trend`、`_correlations`、`_drill_down`、`_series`、`_extremes`、`_quality`、`_report_context`、`_audit_report`（均以 `stragent_session_` 为前缀）
- **人机交互（1）**：`stragent_elicit_input`
- **审阅与对话路由（2）**：`stragent_review_document`（独立方案审阅，7 段报告）、`stragent_route_intent`（四类意图路由、歧义模型识别、一次提示词强化、低置信澄清、手机/语音/表格约束）

契约字段：全部工具下发 `annotations`（`readOnlyHint` / `destructiveHint` / `idempotentHint` / `openWorldHint`；hints 是提示，不是权限边界）与宽松对象 `outputSchema`，`tools/call` 一律双发 `structuredContent`。目录只公布 `stragent_` 规范名；16 个历史裸名别名已于 1.1.0 退役（旧名调用返回 -32602 并附规范名指引）。对外工具面**不含** `web_search` / `web_fetch` 等网络型工具。

## 4. 传输、协议与交互行为

- **协议**：默认 2026-07-28 无状态核心；旧版 2025-06-18 / 2025-03-26 可协商至 2027-07-28（`initialize` 为带弃用提示的兼容壳，`Warning: 299` + `initialize._meta.deprecated`）；HTTP 接受/回显 `MCP-Protocol-Version`，未知版本 400 并列出支持集；错误码 -32601（未知方法）/ -32602（参数与未知工具）/ -32603（内部错误）。
- **会话**：HTTP 可带 `Mcp-Session-Id` 分桶当前数据集指针；具名会话隔离，缺省走 `default`（全局最近导入）。stdio 由宿主单进程串行处理，读线程就地处理取消。
- **进度与流式**：`tools/call` 带 `_meta.progressToken` 订阅进度；HTTP 另需 `Accept: text/event-stream`；报告正文按 token 增量（≥120 字或 ≥400ms 一帧）；片段拼接等于最终正文。
- **Tasks（异步）**：`params._meta.task` 出现即回任务句柄（`resultType:"task"` + `taskId`/`status`/`ttlMs`/`pollIntervalMs`）；`tasks/get` 轮询、`tasks/update` 交付输入、`tasks/cancel` 取消（后两者回空确认）；未知/过期任务回 -32602。任务表进程内有界 128 条、终态保留 15 分钟；重启后终态句柄可取回，非终态转 failed。
- **elicitation**：`stragent_elicit_input` 两轮（表单 → 校验 → 再问）；stdio 在 `serve()` 期间自动可用，HTTP 需客户端先建 `GET /mcp` 消息流；无通道立刻返回 `action=cancel`（`channelAvailable=false`），`decline` 表示用户拒绝、不要换问法重试；只接受平铺原始字段（string / number / integer / boolean，可带 enum）。
- **取消**：发 `notifications/cancelled`（同一 `Mcp-Session-Id` + 原 requestId，回 204），原请求回 -32800；正在进行的模型调用会跑完。
- **OAuth**：远程绑定 + `STRAGENT_OAUTH_ISSUER` 时只认 RS256 JWT；401 `invalid_token` / 403 `insufficient_scope` 带 RFC 9728 元数据；回环不启用 OAuth。
- **追踪**：请求带 `_meta.traceparent` 即与 `tools/call` → `report.generate` → 阶段 span 串成同一条链，报告回执带 `traceId`；未配置导出器时零成本。

## 5. 典型任务用法

### 5.1 导入数据

| 入口 | 适用 | 要点 |
|---|---|---|
| `stragent_import_table` | 粘贴 CSV/TSV 文本 | ≤10,000 行（超出截断）；幂等 datasetId |
| `stragent_import_text` | 多格式文本 / docx / pdf（取最大表） | 分隔符与编码自动探测，理由随回执 |
| `stragent_import_file` | 本地路径：csv/tsv/txt（确定性抽样）、jsonl/ndjson、parquet、xlsx/xls/ods/fods/docx；`s3://` / `gs://` / `https://` | 回执含 `rows`（源文件行数）/ `analyzedRows` / `sampling.step` / `sampling.fingerprint` / `encoding` / `schema` |
| `stragent_import_pdf` | 纯文本 PDF 表格 | 无表格时明示失败原因 |
| `stragent_db_*` | JDBC 只读查询 | 仅单条 `SELECT` / `WITH`；5 万行上限 + 5s 看门狗；连接 id 为 `db_<UUID>` |

大文件回执示例字段：`rows`（源文件行数）、`analyzedRows`（样本行数）、`truncated`、`sampling.step`（每 N 行取 1）、`sampling.fingerprint`（SHA-256）；报告 brief 写明样本口径，`stragent_list_rows` 的 `sourceRow` 可回源核对。

### 5.2 分析与报告

- 会话内分析（16 条）作用于「显式 `datasetId` → 会话指针 → 全局最近导入」，覆盖总览、列画像、分组聚合、离群、异常、归因链、同比、交叉表、趋势、相关、下钻、序列、极值、质量、报告上下文、报告自检。
- `stragent_generate_report`：8 报告类型 × 8 文风 × 47 行业；三层门禁（数字 → 写作 → 语义）；硬伤 ≤2 轮修订，未清零标 `gateFailed` 并返回问题清单。
- `stragent_ask_followup`：报告后追问；回执带 `memoryFactsUsed` 与 `provenanceRef`（步骤下标 + 命中数字；未接线/无留痕/未命中/命中四态如实区分）。
- 记忆与语义：`stragent_recall_memory`（按内容指纹）、`stragent_save_profile` / `list_profiles`、`stragent_list_semantic_terms`；指标 `stragent_list_metrics` / `define_metric`（写入时挡同名冲突）/ `evaluate_metric`。

### 5.3 导出与溯源

- `stragent_export_report` 的 `format`：`excel`（.xlsx 多工作表）/ `docx` / `pdf` / `pptx` / `html`（离线单文件仪表盘）/ `landing`（离线落地页）；docx/pdf/pptx 内嵌图与仪表盘同源，不可渲染的图如实注明；导出件自动前置「报告元信息」节（数据集、短哈希、ISO 时点）。
- `stragent_provenance`：逐步骤重放并比对结果哈希；数据集哈希在调用时捕获，事后换数据判不可复核；凭据脱敏 `***`，SQL 只留结构与原文哈希。

### 5.4 方案审阅与对话路由

- `stragent_review_document`：输入 `path`（docx/pdf/xlsx/pptx/图片/文本）或 `url`（网页）或 `text`（纯文本），输出**固定 7 段报告** + 结构化 `findings` / `numbers` / `coverage` / `standard` / `web`。
  - 覆盖：图表结构（标题/系列/纵轴截断/3D/饼图分类）、公式（错误值/缓存重算/外部引用/隐藏引用）、合并单元格（重叠/跨表头/大面积/非锚点值）、隐藏内容（隐藏表/行/列/幻灯片/文字）、批注与修订（未解决/未接受）。
  - 数字溯源：正文数字与表格/图表/公式缓存值比对；百分比与小数互认、万元/亿元按表头归一；合计行与明细加总、占比列与 100% 对拍。
  - 规范对照：内置 `general` / `finance` / `government` / `research` / `bi` 五套条款；`standardFile` 可加载自定义 JSON 条款。
  - 联网核实：`useWeb=true` 时检查引用链接可达性与标题；搜索服务可用时对含「据/显示/来源」的段落做一次检索探针；未开启时报告明确写「未核实」。
  - 视觉：图片与扫描 PDF 在 `useVision=true`（默认）时调用视觉模型转写；视觉不可用时如实降级，不假装已读。
  - 呈现：回执带 `display.mobileReport` 与 `display.voiceSummary`，可直接给手机/语音通道使用。
- `stragent_route_intent`：输入用户原话与上下文（`hasDataset` / `hasDocument`），输出四类意图（`review` / `analysis` / `followup` / `general`）、置信度、命中证据、`suggestedTool`、`clarification`、`strengthenedPrompt`、`responsePolicy`。
  - 规则先判；规则分差不足时调用一次后端模型（`useModel=true`，失败自动降级）；模型置信度低于阈值时返回澄清问题，不硬猜。
  - `channel=mobile/voice` 时给出段落/列表/表格上限；`draft` 提供时按通道返回收敛后的 `display`。

### 5.5 计算、视觉与图表

- `stragent_compute`（表达式）与 `stragent_compute_python`（Python 标准库子集）默认关闭；开启后产物进同一溯源清单。**开启 Python 沙箱等同 RCE 授权**。
- `stragent_analyze_image`：描述或 `extract_series` 反解图表为 CSV（可回灌导入链）；产出进 `VisionManifest`。
- `stragent_render_chart`：8 类图表，SVG + ECharts option 双输出。

## 6. 输出解读

- **结构化输出**：声明 `outputSchema` 的工具同时返回 `structuredContent` 与文本；未声明严格 schema 的字段视为可变动，不要写死解析。
- **回执纪律**：新字段恒输出（「扫过且干净」与「没这路信息」是两种事实）；失败路径给可读中文诊断 + 恢复动作。
- **质量注记**：`qualityNotes` 承载软伤（写作审计、语义审校建议）；`gateFailed` 表示硬伤未清零，报告不应被当作已验收。
- **诚实标注**：样本口径、编码判定理由、`schema.inferredBy`、`metricConflicts`、`injectionScan`、`datasetAsOf` 都是「可核事实」，不是承诺。
- **工具目录**：`stragent_tools_list` / `stragent_tools_call` 是能力层（ability）的对外扩展口，用于插件/宿主侧枚举与派发，不属于 MCP `tools/list` 的 61 条。

## 7. 退出码

| 命令 | 退出码语义 |
|---|---|
| `./gradlew …` | 失败 = 1；成功 = 0 |
| `python scripts/lint.py` / `check-docs.py` / `coverage-gate.py` | 有发现或失败 = 1 |
| `gen-report-libs.py --check` / `make-pptx-template.py --check` | 生成物与规范源漂移 = 1 |
| `mutation-verify.py` | 杀死率 <80% = 1 |
| `secret-scan.py` | 命中 = 1（`--self-test` 负控失败同样 1） |
| `:bench:benchmark` | 套件硬失败**或**性能回归 FAIL = 1 |
| 外部基准（`externalBench` / DAB / ChartQAPro） | 无数据 / 未配后端 = **显式 SKIP 退出 0**（评分卡不含通过数，不可读成通过）；数据在但校验和不符 = FAIL |
| 宿主 CLI（`str-agent-mcp`） | 正常 = 0；未知子命令 / 非法 `--transport` = **2**；启用 OAuth 后 `token` 子命令 = **2**（静态 Bearer 已失效） |

更多门禁判据见 `TESTING.md`；环境与风险标注见 `OPERATIONS.md` §10。