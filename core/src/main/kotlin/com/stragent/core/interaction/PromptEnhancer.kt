package com.stragent.core.interaction

/**
 * 一次提示词强化 —— 只做**一遍**，不循环改写、不扩写事实。
 *
 * 产出结构固定为「任务 / 意图 / 材料 / 输出要求」四块：
 *  - 用户原话原样保留在任务块，避免「强化后意思变了」；
 *  - 意图与置信度来自 [IntentRouter]，让模型知道当前分流；
 *  - 材料状态显式写出，缺材料时先澄清而不是编；
 *  - 输出要求按通道收敛（手机短段落、语音可朗读、表格限行限列）。
 */
data class EnhancedPrompt(
    val original: String,
    val prompt: String,
    val changed: Boolean,
    val notes: List<String> = emptyList(),
)

object PromptEnhancer {

    fun enhance(
        text: String,
        decision: IntentDecision,
        context: IntentContext = IntentContext(),
        channel: ResponseChannel = ResponseChannel.DESKTOP,
    ): EnhancedPrompt {
        val original = text.trim()
        if (original.isEmpty()) {
            return EnhancedPrompt(
                original = original,
                prompt = original,
                changed = false,
                notes = listOf("输入为空，未强化"),
            )
        }
        if (original.contains(InteractionText.PROMPT_TASK)) {
            return EnhancedPrompt(
                original = original,
                prompt = original,
                changed = false,
                notes = listOf("输入已含结构化任务块，按原样使用（只强化一次，不重复包裹）"),
            )
        }
        val material = when {
            context.hasDataset -> "当前会话已有数据集；回答必须基于该数据集，数字需可回溯。"
            context.hasDocument -> "当前会话已附材料；先审阅材料，再回答。"
            decision.intent == InteractionIntent.REVIEW -> "尚未提供材料；先请用户给出文件路径或链接，不要凭空审阅。"
            decision.intent == InteractionIntent.ANALYSIS -> "尚未提供数据；先请用户导入表格或给出文件路径。"
            decision.intent == InteractionIntent.FOLLOWUP -> "尚未确认当前数据集；先澄清要追问哪份数据。"
            else -> "未提供材料；按一般咨询回答，不编造业务数字。"
        }
        val channelRule = when (channel) {
            ResponseChannel.DESKTOP -> "桌面端：可用 Markdown 标题与表格。"
            ResponseChannel.MOBILE -> "手机端：段落不超过 3 行；表格不超过 5 列、8 行；先给结论。"
            ResponseChannel.VOICE -> "语音端：只输出可直接朗读的短句；不要 Markdown、表格、链接或长编号。"
        }
        val clarify = decision.clarification?.let { "【先澄清】$it\n" } ?: ""
        val prompt = buildString {
            append(InteractionText.PROMPT_TASK).append(original).append('\n')
            append(InteractionText.PROMPT_ROUTE).append(decision.intent.label)
            append("（置信度 ").append("%.2f".format(decision.confidence))
            append("；来源 ").append(decision.source).append("）\n")
            append(InteractionText.PROMPT_MATERIAL).append(material).append('\n')
            append(clarify)
            append(InteractionText.PROMPT_RULES).append('\n')
            append(InteractionText.PROMPT_RULES_TEXT).append('\n')
            append("- ").append(channelRule)
        }
        return EnhancedPrompt(
            original = original,
            prompt = prompt,
            changed = true,
            notes = listOf("单次强化：保留原话，只补意图、材料状态与输出约束", "歧义未消时先澄清，不进入执行"),
        )
    }
}
