package com.stragent.host

import com.stragent.core.interaction.InteractionIntent
import com.stragent.core.interaction.InteractionText
import com.stragent.core.interaction.IntentContext
import com.stragent.core.interaction.IntentModel
import com.stragent.core.interaction.IntentRouter
import com.stragent.core.interaction.ModelIntent
import com.stragent.core.interaction.PromptEnhancer
import com.stragent.core.interaction.ResponseChannel
import com.stragent.core.interaction.ResponseShaper
import com.stragent.core.ports.AgentTool
import com.stragent.core.ports.LlmClient
import com.stragent.data.StepfunConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 对话与交互层入口：四类意图路由 + 歧义模型识别 + 一次提示词强化 +
 * 低置信澄清 + 手机/语音/表格呈现约束。
 *
 * 本工具不执行任何业务工具，只返回「该走哪条路、要不要先问、怎么呈现」。
 */
internal fun routeIntentTool(
    llm: LlmClient,
    stepfun: StepfunConfig,
    otelMetrics: com.stragent.core.observability.OtelMetrics? = null,
): AgentTool = object : AgentTool {
    override val name = "stragent_route_intent"
    override val description = InteractionText.TOOL_ROUTE_DESC
    override val parametersSchema = buildJsonObject {
        put("type", "object")
        put(
            "properties",
            buildJsonObject {
                put("text", buildJsonObject {
                    put("type", "string")
                    put("description", InteractionText.TOOL_ROUTE_TEXT)
                })
                put("channel", buildJsonObject {
                    put("type", "string")
                    put("description", InteractionText.TOOL_ROUTE_CHANNEL)
                })
                put("hasDataset", buildJsonObject {
                    put("type", "boolean")
                    put("description", InteractionText.TOOL_ROUTE_HAS_DATASET)
                })
                put("hasDocument", buildJsonObject {
                    put("type", "boolean")
                    put("description", InteractionText.TOOL_ROUTE_HAS_DOCUMENT)
                })
                put("useModel", buildJsonObject {
                    put("type", "boolean")
                    put("description", InteractionText.TOOL_ROUTE_USE_MODEL)
                })
                put("model", buildJsonObject {
                    put("type", "string")
                    put("description", InteractionText.TOOL_ROUTE_MODEL)
                })
                put("draft", buildJsonObject {
                    put("type", "string")
                    put("description", InteractionText.TOOL_ROUTE_DRAFT)
                })
            },
        )
        put("required", JsonArray(listOf(JsonPrimitive("text"))))
        put("additionalProperties", false)
    }

    override val cacheable = false
    override val readOnly = true
    override val openWorld = true

    override fun invoke(args: JsonObject): JsonObject {
        val text = args.stringArg("text") ?: throw IllegalArgumentException("text 不能为空")
        val channel = ResponseChannel.from(args.stringArg("channel"))
        val context = IntentContext(
            hasDataset = args.routeBoolArg("hasDataset") ?: false,
            hasDocument = args.routeBoolArg("hasDocument") ?: false,
        )
        val useModel = args.routeBoolArg("useModel") ?: true
        val modelName = args.stringArg("model") ?: stepfun.getModel()
        val classifier = if (useModel && modelName.isNotBlank()) {
            IntentModel { input, ctx -> classifyWithModel(llm, modelName, input, ctx) }
        } else {
            null
        }
        val decision = IntentRouter.route(text, context, classifier)
        otelMetrics?.let { m ->
            m.counter(com.stragent.core.observability.StrAgentMetrics.INTERACTION_ROUTE).add(
                1,
                mapOf(
                    "intent" to decision.intent.id,
                    "source" to decision.source,
                    "ambiguous" to decision.ambiguous.toString(),
                ),
            )
            if (decision.needsClarification) {
                m.counter(com.stragent.core.observability.StrAgentMetrics.INTERACTION_CLARIFY).add(1)
            }
        }
        val enhanced = PromptEnhancer.enhance(text, decision, context, channel)
        val policy = ResponseShaper.policy(channel)
        return buildJsonObject {
            put("intent", decision.intent.id)
            put("intentLabel", decision.intent.label)
            put("confidence", decision.confidence)
            put("ambiguous", decision.ambiguous)
            put("needsClarification", decision.needsClarification)
            put("source", decision.source)
            put("suggestedTool", decision.intent.suggestedTool)
            decision.clarification?.let { put("clarification", it) }
            decision.modelReason?.let { put("modelReason", it) }
            decision.modelError?.let { put("modelError", it) }
            put("scores", JsonObject(decision.scores.mapValues { JsonPrimitive(it.value) }))
            put("evidence", JsonArray(decision.evidence.map { JsonPrimitive(it) }))
            put("strengthenedPrompt", enhanced.prompt)
            put("strengthened", enhanced.changed)
            put("strengthenNotes", JsonArray(enhanced.notes.map { JsonPrimitive(it) }))
            put(
                "responsePolicy",
                buildJsonObject {
                    put("channel", channel.id)
                    put("channelLabel", channel.label)
                    put("maxParagraphChars", policy.maxParagraphChars)
                    put("maxBullets", policy.maxBullets)
                    put("maxTableRows", policy.maxTableRows)
                    put("maxTableCols", policy.maxTableCols)
                    put("maxChars", policy.maxChars)
                },
            )
            args.stringArg("draft")?.let { draft ->
                val shaped = ResponseShaper.shape(draft, channel)
                put(
                    "display",
                    buildJsonObject {
                        put("text", shaped.text)
                        shaped.voiceSummary?.let { put("voiceSummary", it) }
                        put("tablesTruncated", shaped.tablesTruncated)
                        put("truncated", shaped.truncated)
                        put("notes", JsonArray(shaped.notes.map { JsonPrimitive(it) }))
                    },
                )
            }
        }
    }
}

private fun classifyWithModel(
    llm: LlmClient,
    model: String,
    text: String,
    context: IntentContext,
): ModelIntent? {
    val prompt = buildString {
        append("你是对话意图分类器。把用户输入分到四类之一，只输出一个 JSON 对象，不要解释：\n")
        append("{\"intent\":\"review|analysis|followup|general\",\"confidence\":0.0-1.0,\"reason\":\"一句话\"}\n")
        append("定义：review=审阅方案/文档/报告并挑问题；analysis=分析数据并出报告/指标；")
        append("followup=追问当前数据集/上一轮结论；general=寒暄、能力咨询、与数据和文档无关。\n")
        append("上下文：hasDataset=").append(context.hasDataset).append("；hasDocument=").append(context.hasDocument).append("。\n")
        append("用户输入：").append(text.take(600))
    }
    val result = runCatching {
        llm.chat(model, listOf("system" to "只输出 JSON。", "user" to prompt), 0.0, 200)
    }.getOrNull() ?: return null
    val jsonText = Regex("""\{[\s\S]*}""").find(result.text)?.value ?: return null
    val obj = runCatching { Json.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return null
    val intentId = runCatching { obj["intent"]?.jsonPrimitive?.content }.getOrNull() ?: return null
    val intent = InteractionIntent.entries.firstOrNull { it.id.equals(intentId, ignoreCase = true) } ?: return null
    val rawConfidence = runCatching { obj["confidence"]?.jsonPrimitive?.content?.toDoubleOrNull() }.getOrNull() ?: 0.0
    // 兼容模型输出 0–100 的口径；>1 时按百分制换算
    val confidence = if (rawConfidence > 1.0) rawConfidence / 100.0 else rawConfidence
    val reason = runCatching { obj["reason"]?.jsonPrimitive?.content }.getOrNull().orEmpty()
    return ModelIntent(intent, confidence.coerceIn(0.0, 1.0), reason)
}

private fun JsonObject.routeBoolArg(key: String): Boolean? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return primitive.booleanOrNull
}
