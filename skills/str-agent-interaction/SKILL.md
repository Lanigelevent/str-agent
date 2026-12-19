---
name: str-agent-interaction
description: 对话前置路由：把用户输入分到审阅/数据分析/追问/一般咨询四类，歧义时识别意图，低置信先澄清，并给一次提示词强化与手机、语音、表格呈现约束。也用于口语说法：先判断用户想干什么、这句话该走哪个工具、手机上看怎么写
---

# str-agent-interaction — 对话与交互层

对应工具：`stragent_route_intent`（只路由，不执行业务）。

## 何时用

- 用户一句话里可能混着「审阅」「分析」「追问」「咨询」多种意图，先路由再选工具。
- 输入很短或指代不明（「看看这个」「帮我看看」），需要判断是否先澄清。
- 需要把回答收敛到手机/语音通道，或限制表格行列数。
- 需要一次提示词强化：保留用户原话，补任务、材料状态与输出约束。

## 调用

```json
{
  "text": "帮我看看这份方案有没有问题",
  "channel": "mobile",
  "hasDataset": false,
  "hasDocument": true,
  "useModel": true,
  "draft": "可选的回答草稿……"
}
```

## 回执怎么读

| 字段 | 含义 |
|---|---|
| `intent` | `review` / `analysis` / `followup` / `general` |
| `confidence` | 0–1；规则或模型给出的置信度 |
| `ambiguous` / `needsClarification` | 是否歧义、是否应先澄清 |
| `source` | `rule`（规则直接判）/ `model`（模型识别）/ `rule+model`（模型未过阈值，保留规则结果） |
| `suggestedTool` | 建议下一步调用的工具 |
| `clarification` | 低置信时唯一一个澄清问题；不要绕过它硬答 |
| `strengthenedPrompt` | 一次强化后的提示词（保留原话，补材料与输出约束） |
| `responsePolicy` | 当前通道的段落/列表/表格/总字数上限 |
| `display` | 传了 `draft` 时，按通道收敛后的文本；手机端表格超限会截取并注明 |

## 四类意图的下一步

| 意图 | 下一步 |
|---|---|
| `review` | 调 `stragent_review_document`（需要 path/url/text） |
| `analysis` | 先导入数据，再调 `stragent_generate_report` |
| `followup` | 调 `stragent_ask_followup`（需要当前 datasetId） |
| `general` | 直接回答，不调业务工具 |

## 纪律

- **低置信不猜**：`needsClarification=true` 时先把 `clarification` 原样问给用户，不要替用户选一个意图。
- **模型只做识别**：`useModel=true` 只用于歧义分类；模型失败自动降级，不阻塞。
- **一次强化**：`strengthenedPrompt` 只强化一遍，不循环改写；用户原话必须保留在任务块。
- **手机/语音不是缩小版桌面**：语音端不要 Markdown/表格/链接；手机端表格超限时给结论 + 截取，不硬塞。
