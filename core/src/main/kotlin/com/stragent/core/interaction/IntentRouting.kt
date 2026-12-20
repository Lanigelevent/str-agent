package com.stragent.core.interaction

/**
 * 四类意图路由 —— 对话层的第一道分拣。
 *
 * 设计原则：
 *  1. 规则先判：强特征（审阅/分析/追问/寒暄）直接分流，不为每句话付模型费；
 *  2. 歧义才找模型：规则分差不足时调用一次后端分类器，模型结果必须落在四类内；
 *  3. 低置信不猜：仍不确定时返回一个澄清问题，而不是把请求硬塞进某一类；
 *  4. 判据可复核：每个结论带命中词与分数，模型参与时带 `source=model`。
 */
enum class InteractionIntent(val id: String, val label: String, val suggestedTool: String) {
    REVIEW("review", InteractionText.ROUTE_REVIEW, "stragent_review_document"),
    ANALYSIS("analysis", InteractionText.ROUTE_ANALYSIS, "stragent_generate_report"),
    FOLLOWUP("followup", InteractionText.ROUTE_FOLLOWUP, "stragent_ask_followup"),
    GENERAL("general", InteractionText.ROUTE_GENERAL, ""),
}

/** 路由上下文：帮助区分「分析」与「追问」、「审阅」与「一般咨询」 */
data class IntentContext(
    val hasDataset: Boolean = false,
    val hasDocument: Boolean = false,
    val lastIntent: InteractionIntent? = null,
)

/** 后端模型的识别结果（由宿主把 LLM 适配成这个接口） */
data class ModelIntent(
    val intent: InteractionIntent,
    val confidence: Double,
    val reason: String = "",
)

/** 后端模型分类器端口；失败由路由层降级为规则结果 */
fun interface IntentModel {
    fun classify(text: String, context: IntentContext): ModelIntent?
}

/** 一次路由结论 */
data class IntentDecision(
    val intent: InteractionIntent,
    val confidence: Double,
    val ambiguous: Boolean,
    val source: String,
    val scores: Map<String, Double>,
    val evidence: List<String>,
    val clarification: String? = null,
    val modelReason: String? = null,
    val modelError: String? = null,
) {
    /** 低置信：需要先澄清再执行 */
    val needsClarification: Boolean get() = ambiguous && clarification != null
}

object IntentRouter {

    private val REVIEW_STRONG = mapOf(
        "审阅" to 3.0,
        "评审" to 3.0,
        "审查" to 3.0,
        "复核" to 2.5,
        "把关" to 2.5,
        "挑错" to 2.5,
        "挑毛病" to 2.5,
        "查错" to 2.5,
        "校对" to 2.5,
        "合规" to 2.0,
        "规范对照" to 2.5,
        "批注" to 2.0,
        "修订" to 2.0,
        "合并单元格" to 2.5,
        "有什么问题" to 2.0,
    )
    private val REVIEW_WEAK = mapOf(
        "这份方案" to 1.5,
        "这份报告" to 1.5,
        "这份文档" to 1.5,
        "方案" to 0.8,
        "文档" to 0.8,
        "报告" to 0.5,
        "图表" to 0.5,
        "公式" to 0.8,
        "检查" to 0.8,
    )
    private val ANALYSIS_STRONG = mapOf(
        "分析" to 2.5,
        "统计" to 2.0,
        "同比" to 2.0,
        "环比" to 2.0,
        "分组" to 2.0,
        "汇总" to 2.0,
        "归因" to 2.5,
        "预测" to 2.0,
        "相关性" to 2.0,
        "出报告" to 2.5,
        "生成报告" to 2.5,
        "洞察" to 1.5,
    )
    private val ANALYSIS_WEAK = mapOf(
        "数据" to 0.8,
        "指标" to 0.8,
        "趋势" to 1.0,
        "报表" to 1.0,
        "销售额" to 0.8,
        "转化率" to 0.8,
        "增长" to 0.5,
        "下降" to 0.5,
        "对比" to 0.5,
    )
    private val FOLLOWUP_STRONG = mapOf(
        "追问" to 3.0,
        "继续问" to 2.5,
        "刚才" to 2.5,
        "上面" to 2.0,
        "前面" to 2.0,
        "你说的" to 2.5,
        "再算" to 2.5,
        "再按" to 2.0,
        "换成按" to 2.0,
    )
    private val FOLLOWUP_WEAK = mapOf(
        "为什么" to 1.2,
        "多少" to 1.2,
        "哪个月" to 1.2,
        "这份数据" to 1.5,
        "当前数据" to 1.5,
        "换成" to 1.0,
        "对比一下" to 1.0,
        "继续" to 1.0,
    )
    private val GENERAL_STRONG = mapOf(
        "你好" to 2.0,
        "谢谢" to 2.0,
        "你能做什么" to 3.0,
        "怎么用" to 2.5,
        "介绍" to 1.5,
        "帮助" to 1.0,
        "帮助文档" to 2.5,
        "安装" to 2.0,
        "天气" to 2.5,
        "文件格式" to 2.5,
        "你是谁" to 2.5,
        "笑话" to 2.5,
        "能力" to 1.5,
        "导出" to 2.0,
        "配置" to 2.0,
        "扫描件" to 2.5,
        "批量" to 2.5,
        "历史审阅" to 3.5,
        "手机端" to 2.5,
        "联网核实" to 2.5,
        "规范档案" to 2.5,
        "转成" to 2.0,
        "发给领导" to 2.5,
        "闲聊" to 2.0,
    )

    /** 规则阈值：强支持且与第二名拉开差距才直接分流 */
    private const val STRONG_SCORE = 2.0
    private const val MIN_GAP = 1.0
    private const val MODEL_ACCEPT = 0.60
    private const val MODEL_CONFIDENT = 0.75

    fun route(
        text: String,
        context: IntentContext = IntentContext(),
        model: IntentModel? = null,
    ): IntentDecision {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return IntentDecision(
                intent = InteractionIntent.GENERAL,
                confidence = 0.0,
                ambiguous = true,
                source = "rule",
                scores = emptyMap(),
                evidence = listOf("输入为空"),
                clarification = InteractionText.CLARIFY_GENERIC,
            )
        }
        val rule = score(trimmed, context)
        if (!rule.ambiguous) return rule.toDecision()

        if (model == null) {
            return rule.toDecision(clarification = clarificationFor(rule))
        }
        val modeled = runCatching { model.classify(trimmed, context) }.getOrNull()
        if (modeled == null) {
            return rule.toDecision(
                clarification = clarificationFor(rule),
                source = "rule+model",
                modelError = "模型分类未返回结果或调用失败",
            )
        }
        val intent = modeled.intent
        val confidence = modeled.confidence.coerceIn(0.0, 1.0)
        if (confidence < MODEL_ACCEPT) {
            return rule.toDecision(
                clarification = clarificationFor(rule),
                source = "rule+model",
                modelReason = modeled.reason,
                modelError = "模型置信度 ${format(confidence)} 低于阈值 $MODEL_ACCEPT",
            )
        }
        val ambiguous = confidence < MODEL_CONFIDENT
        return IntentDecision(
            intent = intent,
            confidence = confidence,
            ambiguous = ambiguous,
            source = "model",
            scores = rule.scores + (intent.id to maxOf(rule.scores[intent.id] ?: 0.0, confidence * 10)),
            evidence = rule.evidence + "模型判定：${modeled.reason.take(80)}",
            clarification = if (ambiguous) InteractionText.clarify(intent.label) else null,
            modelReason = modeled.reason,
        )
    }

    private data class RuleResult(
        val intent: InteractionIntent,
        val scores: Map<String, Double>,
        val evidence: List<String>,
        val confidence: Double,
        val ambiguous: Boolean,
    ) {
        fun toDecision(
            clarification: String? = null,
            source: String = "rule",
            modelReason: String? = null,
            modelError: String? = null,
        ) = IntentDecision(
            intent = intent,
            confidence = confidence,
            ambiguous = ambiguous || clarification != null,
            source = source,
            scores = scores,
            evidence = evidence,
            clarification = clarification,
            modelReason = modelReason,
            modelError = modelError,
        )
    }

    @Suppress("CyclomaticComplexMethod")
    private fun score(text: String, context: IntentContext): RuleResult {
        val scores = linkedMapOf(
            InteractionIntent.REVIEW.id to 0.0,
            InteractionIntent.ANALYSIS.id to 0.0,
            InteractionIntent.FOLLOWUP.id to 0.0,
            InteractionIntent.GENERAL.id to 0.0,
        )
        val evidence = mutableListOf<String>()

        fun add(intent: InteractionIntent, keywords: Map<String, Double>, tag: String) {
            keywords.forEach { (word, weight) ->
                if (text.contains(word, ignoreCase = true)) {
                    scores[intent.id] = (scores[intent.id] ?: 0.0) + weight
                    evidence.add("$tag「$word」+$weight")
                }
            }
        }

        add(InteractionIntent.REVIEW, REVIEW_STRONG, "审阅强特征")
        add(InteractionIntent.REVIEW, REVIEW_WEAK, "审阅弱特征")
        add(InteractionIntent.ANALYSIS, ANALYSIS_STRONG, "分析强特征")
        add(InteractionIntent.ANALYSIS, ANALYSIS_WEAK, "分析弱特征")
        add(InteractionIntent.FOLLOWUP, FOLLOWUP_STRONG, "追问强特征")
        add(InteractionIntent.FOLLOWUP, FOLLOWUP_WEAK, "追问弱特征")
        add(InteractionIntent.GENERAL, GENERAL_STRONG, "寒暄特征")

        if (context.hasDataset) {
            scores[InteractionIntent.FOLLOWUP.id] = (scores[InteractionIntent.FOLLOWUP.id] ?: 0.0) + 1.5
            scores[InteractionIntent.ANALYSIS.id] = (scores[InteractionIntent.ANALYSIS.id] ?: 0.0) + 0.5
            evidence.add("上下文：已有数据集 → 追问 +1.5 / 分析 +0.5")
        }
        if (context.hasDocument) {
            scores[InteractionIntent.REVIEW.id] = (scores[InteractionIntent.REVIEW.id] ?: 0.0) + 1.5
            evidence.add("上下文：已附材料 → 审阅 +1.5")
        }
        context.lastIntent?.let { last ->
            scores[last.id] = (scores[last.id] ?: 0.0) + 0.5
            evidence.add("上下文：上一轮意图「${last.label}」+0.5")
        }

        val sorted = scores.entries.sortedByDescending { it.value }
        val top = sorted.first()
        val second = sorted.getOrNull(1)
        val total = scores.values.sum()
        val confidence = if (total <= 0.0) 0.0 else (top.value / total).coerceIn(0.0, 1.0)
        val gap = top.value - (second?.value ?: 0.0)
        val ambiguous = top.value <= 0.0 || top.value < STRONG_SCORE || gap < MIN_GAP
        return RuleResult(
            intent = InteractionIntent.entries.first { it.id == top.key },
            scores = scores,
            evidence = evidence.ifEmpty { listOf("无强特征") },
            confidence = confidence,
            ambiguous = ambiguous,
        )
    }

    private fun clarificationFor(rule: RuleResult): String =
        if ((rule.scores.values.maxOrNull() ?: 0.0) <= 0.0) {
            InteractionText.CLARIFY_GENERIC
        } else {
            InteractionText.clarify(rule.intent.label)
        }

    private fun format(value: Double): String = "%.2f".format(value)
}
