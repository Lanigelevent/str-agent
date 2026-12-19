package com.stragent.core.interaction

/**
 * 对话与交互层的产品文案。
 *
 * 与 `ReviewText.kt` 同一定位：这些中文是路由标签、澄清话术与呈现提示，
 * 属于产品内容本体，集中放置便于校对与调整。
 */
object InteractionText {

    const val ROUTE_REVIEW = "审阅方案/文档"
    const val ROUTE_ANALYSIS = "数据分析/出报告"
    const val ROUTE_FOLLOWUP = "追问当前数据"
    const val ROUTE_GENERAL = "一般咨询"

    const val CHANNEL_DESKTOP = "桌面"
    const val CHANNEL_MOBILE = "手机"
    const val CHANNEL_VOICE = "语音"

    const val CLARIFY_GENERIC =
        "我需要先确认一下：你是想①审阅一份方案/文档，②分析一份数据并出报告，③继续追问当前数据，还是④一般咨询？" +
            "回复序号或直接补充对象即可。"

    fun clarify(label: String): String =
        "我不确定你是想「$label」还是其他类型。请补一句：对象是什么（文档/数据/当前报表），以及你想要什么结果（审阅意见/分析报告/继续追问）。"

    const val PROMPT_TASK = "【任务】"
    const val PROMPT_ROUTE = "【意图】"
    const val PROMPT_MATERIAL = "【材料】"
    const val PROMPT_RULES = "【输出要求】"
    const val PROMPT_RULES_TEXT =
        "- 先给结论，再给证据；每个数字注明出处或标注「未溯源」。\n" +
            "- 不确定的内容标注「待确认」，不要编造；不要用套话填充。\n" +
            "- 手机端：短段落、少层级；语音端：先给一句话结论，再补充最多三点。"

    const val TABLE_TRUNCATED = "表格行数/列数超出当前通道上限，已截取；完整表格请查看原文件或导出附件。"
    const val TEXT_TRUNCATED = "内容较长，已按当前通道截取；完整内容请查看原文。"
    const val VOICE_TABLE_OMITTED = "表格已省略，完整表格请查看屏幕或附件。"

    const val TOOL_ROUTE_DESC =
        "对话前置路由：把用户输入分到四类意图（review 审阅 / analysis 数据分析 / followup 追问 / general 一般咨询），" +
            "歧义时可按需调用后端模型识别；低置信度返回一个澄清问题；同时给一次提示词强化与手机/语音/表格呈现约束。" +
            "不执行任何业务工具，只返回路由与呈现建议。"
    const val TOOL_ROUTE_TEXT = "用户原话"
    const val TOOL_ROUTE_CHANNEL = "呈现通道：desktop（默认）/ mobile / voice"
    const val TOOL_ROUTE_HAS_DATASET = "当前会话是否已有数据集（帮助区分 analysis 与 followup）"
    const val TOOL_ROUTE_HAS_DOCUMENT = "当前会话是否已附材料（帮助区分 review 与 general）"
    const val TOOL_ROUTE_USE_MODEL = "歧义时是否调用后端模型识别（默认 true；无模型 Key 时自动降级为规则结果）"
    const val TOOL_ROUTE_MODEL = "识别使用的模型名（缺省用宿主当前模型）"
    const val TOOL_ROUTE_DRAFT = "可选的回答草稿；给出时按 channel 返回手机/语音可读版本"
}
