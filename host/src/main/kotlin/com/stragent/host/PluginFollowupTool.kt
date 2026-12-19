package com.stragent.host

import com.stragent.core.interaction.IntentContext
import com.stragent.core.interaction.IntentRouter
import com.stragent.core.ports.AgentTool
import com.stragent.agent.plugin.StrAgentPlugin
import com.stragent.core.observability.StrAgentMetrics
import com.stragent.data.AbilityDatasets
import com.stragent.data.McpRequestCancellation
import com.stragent.data.StoredChart
import com.stragent.core.trace.stepIndicesMentioning
import com.stragent.core.report.ReportLanguage
import com.stragent.core.report.ReportLib
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun askFollowupTool(
    plugin: StrAgentPlugin,
    datasets: AbilityDatasets,
    memory: com.stragent.data.SessionMemoryStore?,
    semantic: com.stragent.data.SemanticStore?,
    provenance: com.stragent.data.ProvenanceRecorder? = null,
    embedding: com.stragent.core.ports.EmbeddingClient? = null,
    rerank: com.stragent.core.ports.RerankClient? = null,
    decomposer: com.stragent.core.ports.QueryDecomposer? = null,
    chunkContext: com.stragent.core.ports.ChunkContextClient? = null,
    blockSummarizer: com.stragent.core.ports.BlockSummarizer? = null,
): AgentTool =
    object : AgentTool {
        override val name = "stragent_ask_followup"
        override val description =
            "对已生成报告的数据集继续追问：回答基于同一份数据与报告垫底，口径与报告一致。"  // lint:allow zh-first（用户面中文输出，D19/D21）
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "datasetId",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "stragent_import_table 返回的 datasetId")  // lint:allow zh-first（用户面中文输出，D19/D21）
                        },
                    )
                    put(
                        "question",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "追问内容（自然语言）")  // lint:allow zh-first（用户面中文输出，D19/D21）
                        },
                    )
                    put(
                        "autoRoute",
                        buildJsonObject {
                            put("type", "boolean")
                            put("description", "先做意图路由再回答（默认 false；review/analysis 返回建议工具，低置信返回澄清）")
                        },
                    )
                    put(
                        "audience",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "受众画像（T-106，可选，≤300 字）：写给谁；非空时注入 persona 块校准回答的术语深度与背景交代") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                },
            )
            put("required", JsonArray(listOf(JsonPrimitive("datasetId"), JsonPrimitive("question"))))
            put("additionalProperties", false)
        }

        override val cacheable = false
        // 调模型 + 落记忆：不是只读，也不是封闭世界
        override val readOnly = false
        override val openWorld = true

        override fun invoke(args: JsonObject): JsonObject {
            val datasetId = args.stringArg("datasetId")
                ?: throw IllegalArgumentException("datasetId 不能为空（先用 stragent_import_table 导入）")  // lint:allow zh-first（用户面中文输出，D19/D21）
            val question = args.stringArg("question")
                ?: throw IllegalArgumentException("question 不能为空")  // lint:allow zh-first（用户面中文输出，D19/D21）
            // R-16：可选前置路由；默认关闭，既有调用逐字节兼容。
            val autoRoute = (args["autoRoute"] as? JsonPrimitive)?.booleanOrNull ?: false
            if (autoRoute) {
                val decision = IntentRouter.route(
                    question,
                    IntentContext(hasDataset = true),
                )
                val route = buildJsonObject {
                    put("intent", decision.intent.id)
                    put("confidence", decision.confidence)
                    put("source", decision.source)
                    put("ambiguous", decision.ambiguous)
                    put("suggestedTool", decision.intent.suggestedTool)
                    decision.clarification?.let { put("clarification", it) }
                }
                if (decision.needsClarification) {
                    return buildJsonObject {
                        put("route", route)
                        put("autoRouted", true)
                        put("clarification", decision.clarification ?: "")
                        put("answer", "")
                    }
                }
                if (decision.intent.id == "review" || decision.intent.id == "analysis") {
                    return buildJsonObject {
                        put("route", route)
                        put("autoRouted", true)
                        put("suggestedTool", decision.intent.suggestedTool)
                        put("answer", "")
                    }
                }
            }
            // 先召回再问：本轮的问答要等答完才入库，否则提示词里会出现「自己刚说的话」，
            // 模型会把它当成既有结论复述一遍（自证预言的最短路径）
            val recalled = memory?.recall(datasetId) ?: emptyList()
            // T-033：语义层召回——全部术语（追问可能涉及任意已知术语）。
            val semanticTerms = semantic?.listTerms() ?: emptyList()
            // T-054：追问同样基于抽样数据集时，口径提示随回包交出（数字仍是样本口径）
            val dataset = datasets.mustDataset(datasetId)
            val result = plugin.askFollowup(
                dataset, emptyList(), question,
                memory = recalled, semantic = semanticTerms,
                cancelSignal = McpRequestCancellation.signal(),
                embedding = embedding,
                rerank = rerank,
                decomposer = decomposer,
                chunkContext = chunkContext,
                blockSummarizer = blockSummarizer,
                audience = args.stringArg("audience")?.takeIf { it.isNotBlank() }?.also {
                    require(it.length <= 300) { "audience 过长：${it.length} 字（上限 300）" } // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                },
            )
            memory?.remember(datasetId, "followup", "问：$question 答：${result.content}")
            // T-033：从追问里抽语义术语候选——用户在追问里说「销售额指的是不含退货」时
            // 自动抽取候选入库（版本门控保护已有定义）。与 caliber 同纪律：候选不静默入库。
            val candidate = com.stragent.core.semantic.extractTermHint(question)
            if (candidate != null && semantic != null) {
                semantic.upsert(candidate, source = "followup")
            }
            // ---- T-073 追问归因：回答引用的数字 ↔ 已留痕步骤的数值面对拍 ----
            // 说明文案走 i18n（预算制：新代码零新增硬编码中文）
            val answerNumbers = com.stragent.core.trace.numericSurface(JsonPrimitive(result.content))
            val provSteps = provenance?.stepsOf(datasetId) ?: emptyList()
            val refs = provSteps.stepIndicesMentioning(answerNumbers)
            val provenanceNote = when {
                provenance == null ->
                    com.stragent.core.i18n.Messages.get("followup.provenance.not_wired")
                provSteps.isEmpty() ->
                    com.stragent.core.i18n.Messages.get("followup.provenance.no_steps")
                refs.isEmpty() ->
                    com.stragent.core.i18n.Messages.get("followup.provenance.no_match")
                else ->
                    com.stragent.core.i18n.Messages.get("followup.provenance.ok")
            }
            return buildJsonObject {
                put("answer", result.content)
                put("totalTokens", result.totalTokens)
                put("truncated", result.truncated)
                // T-044 追问门禁（记录级）：回答不改写，但数字是否都能回到摘要必须可见
                put("gateFailed", result.gateFailed)
                put("gateIssues", JsonArray(result.gateIssues.map { JsonPrimitive(it) }))
                // T-073 追问溯源：引用数字 ↔ 留痕步骤对拍；空表与未接线都如实说明（不装作归因成功）
                put(
                    "provenanceRef",
                    JsonArray(
                        refs.map { (idx, matched) ->
                            buildJsonObject {
                                put("step", idx)
                                put("tool", provSteps[idx].tool)
                                put("matched", JsonArray(matched.map { JsonPrimitive(it) }))
                            }
                        },
                    ),
                )
                put("provenanceNote", provenanceNote)
                // 本次带了几个字节的记忆进上下文：外部 agent 要能分辨「这是背景还是结论」，所以召回量必须出现在回包里，而不是只在提示词里默默生效
                put("memoryFactsUsed", recalled.size)
                put("semanticTermsUsed", semanticTerms.size)
                // T-113 查询分解回显：本次实际生效的子查询（空表=未分解/未启用）——配置回显纪律（T-108 同源）
                put("subQueries", JsonArray(result.subQueries.map { JsonPrimitive(it) }))
                // T-114 块上下文回显：检索索引中获得上下文补语的块数（0=未启用/全失败）
                put("chunkContextCount", result.contextualChunks)
                // T-067：数据面注入信号（同报告口径）
                put("injectionSignals", injectionSignalsJson(collectInjectionSignals(dataset, recalled, semanticTerms)))
                // 候选术语抽取结果：外部 agent 要知道这次追问有没有产出新的语义定义
                val extractedName = candidate?.name
                if (extractedName != null) {
                    put("semanticTermExtracted", extractedName)
                    put("semanticTermKind", candidate.kind)
                }
                dataset.sampling?.let { put("sampling", samplingJson(it, dataset.rows.size)) }
            }
        }
    }

/**
 * 只读召回工具：把某份数据的历史会话产出摊给外部 agent 看。
 *
 * `cacheable = false` —— 记忆是**会变的**（每轮追问后多一条），同参数命中缓存就等于
 * 把「刚写进去的记忆」看不见；这与「导入顺序会变」那类有状态工具同口径。
 * 未接记忆层时本工具不注册（`pluginTools` 末尾 filterNotNull），工具目录不骗人。
 */
