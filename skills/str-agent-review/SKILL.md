---
name: str-agent-review
description: 独立审阅一份方案、报告、表格、演示、图片或网页，输出固定 7 段审阅报告与问题清单。也用于口语说法：帮我看看这份方案有没有问题、审阅这份报告、检查公式和图表、规范对照、批注修订有没有处理
---

# str-agent-review — 独立方案审阅

能力本体在 Str Agent MCP 服务器（`serverName = str-agent`）的 `stragent_review_document` 工具里。
本技能只负责告诉宿主「何时用、怎么用、怎么读回执」。

## 何时用

用户给出或指向一份**材料**，并要求「审阅 / 评审 / 审查 / 复核 / 把关 / 挑错 / 看看有没有问题」时用。
材料可以是：

- 本地文件：`.docx` / `.pdf` / `.xlsx` / `.xlsm` / `.pptx` / `.png` / `.jpg` / `.webp` / `.txt` / `.md`
- 网页链接：`http(s)://…`
- 直接粘贴的纯文本

不要用它做「从零分析数据出报告」——那走 `stragent_generate_report`；也不要用它继续追问数据——那走 `stragent_ask_followup`。

## 调用

```json
{
  "path": "C:/材料/方案.docx",
  "standard": "general",
  "useWeb": false,
  "useVision": true
}
```

或：

```json
{ "url": "https://example.com/report", "standard": "research", "useWeb": true }
```

或：

```json
{ "text": "粘贴的方案正文……", "name": "方案草稿", "standard": "general" }
```

参数：

| 参数 | 说明 |
|---|---|
| `path` / `url` / `text` | 三选一，必须且只能给一个 |
| `standard` | `general`（默认）/ `finance` / `government` / `research` / `bi` |
| `standardFile` | 自定义规范 JSON（优先级高于 `standard`） |
| `useWeb` | 是否联网核实引用链接（默认 false） |
| `useVision` | 图片/扫描 PDF 是否视觉转写（默认 true；不可用时降级） |

## 回执怎么读

- `report`：固定 7 段——范围与材料 / 结论与风险 / 结构与表达 / 数字溯源 / 图表公式表格 / 隐藏内容批注修订 / 规范对照与修订清单。
- `summary`：`verdict` 与阻断/重要/建议/提示计数；`qualityGate.failed=true` 表示至少有一条重要或阻断问题。
- `findings[]`：每条带 `severity`、`category`、`location`、`evidence`、`impact`、`suggestion`；不是「模型感觉」，是规则证据。
- `numbers`：`traced` / `untraced` / `structural` 与逐条 `sources`；未溯源数字是审阅重点。
- `coverage`：实际解析到的表格/图表/公式/批注/修订/隐藏项/链接数量与解析警告。
- `standard.clauses[]`：每条规范的 `satisfied` 布尔值。
- `web.checks[]`：链接可达性与标题；`web.enabled=false` 时报告明确写「未核实」。
- `display.mobileReport` / `display.voiceSummary`：手机/语音可读版本。

## 纪律

- **审阅是基线，不是签批**：报告不替用户做最终决策；阻断/重要问题必须由人确认。
- **PDF 表格是启发式**：无边框/多栏排版可能被识别为段落；图表趋势线、多轴配对、图片读数需要人工复核。
- **联网是 opt-in**：只有 `useWeb=true` 才检查链接；搜索服务不可用时如实写「未做独立检索」。
- **不要编造材料内容**：解析不到的内容写「未解析」，不要用常识补。
- **修订清单优先**：先处理 `BLOCKER` / `MAJOR`，再看 `MINOR` / `INFO`。
