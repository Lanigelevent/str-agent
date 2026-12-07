package com.stragent.host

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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 把插件能力包成 MCP 工具 —— 让**无头宿主**也具备「生成报告 / 追问」这两条主链路。
 *
 * 为什么要补这一层：
 *   MCP 桥原本只暴露四条数据契约（import_table / column_profile / group_aggregate /
 *   list_rows），那是「把表交给外部 agent 去分析」的路；**报告生成**（agent-report）
 *   与**追问**（agent-followup）才是 Str Agent 自己的看家本领。以前它们只在 App UI 里可达，
 *   去掉 App 后若无这一层，纯插件形态下最核心的能力对外就断了。
 *
 * 口径纪律：
 *   - 工具语义直接走插件的 `generateInsight` / `askFollowup`（同一条代码路径，不另写实现）；
 *   - 数据集用 `stragent_import_table` 返回的 datasetId 定位（会话内存，与能力契约一致）；
 *   - 报告经引擎无关的发稿门禁（T-044：verify → revise≤2 → 写作审计 / 语义审校），
 *     回执恒带 `gateFailed` / `gateIssues` / `gateRevisions`——过了闸与「没这路信息」是两种事实。
 *
 * **跨会话记忆（T-008）**：`memory` 给了就接上三条动作——
 *   ① 追问前按 datasetId 召回上次会话的产出，随参数进提示词（数据一改指纹就变，召不回来）；
 *   ② 报告与追问各自记一条事实（存的是原文截断，不做提炼）；
 *   ③ 多一个只读工具 `stragent_recall_memory`，让外部 agent 自己看这份数据以前聊过什么。
 * 不给 `memory` 时三条全不生效，行为与本改动前逐字一致（宿主可以选择不接这层）。
 *
 * **指标目录（T-055）**：`metrics` 给了就先把用户自定义指标与内置指标合流
 * （[MetricEngine.resolveCatalog]：内置优先、同口径去重、冲突剔除并留痕），
 * 再把可编译的 `MetricDef` 交给简报层——报告里的核心数字按指标口径算，
 * 引用时写指标名而不是现编口径。不给时简报与本改动前逐字节一致。
 */
fun pluginTools(
    plugin: StrAgentPlugin,
    datasets: AbilityDatasets,
    memory: com.stragent.data.SessionMemoryStore? = null,
    semantic: com.stragent.data.SemanticStore? = null,
    metrics: com.stragent.data.MetricStore? = null,
    /** OTel 导出器（T-056）：非 null 时报告 span 树随工具调用上报；null = 只录制不导出 */
    otel: com.stragent.core.observability.OtelTraces? = null,
    /** 每 1K token 估算单价（USD）：null = span 上不写成本（不编造） */
    costPer1kTokens: Double? = null,
    /** OTel metrics 注册表（T-065）：非 null 时报告调用数/时延/token 计数随生成入注册表 */
    otelMetrics: com.stragent.core.observability.OtelMetrics? = null,
    /** 最近报告环形缓冲（T-070）：非 null 时每次报告入表，/ui 驾驶舱数据源 */
    recentReports: RecentReports? = null,
    /**
     * 溯源留痕器（T-073）：非 null 时追问回执带 provenanceRef（引用数字 ↔ 留痕步骤对拍）；null = 不归因
     */
    provenance: com.stragent.data.ProvenanceRecorder? = null,
    /** 嵌入客户端（T-100）：非 null 时文本追问检索走 hybrid（BM25+语义 RRF）；null = BM25 单路既有行为 */
    embedding: com.stragent.core.ports.EmbeddingClient? = null,
    /** 重排客户端（T-101）：非 null 时 hybrid 召回后精排取 top-K；null = 融合序直出 */
    rerank: com.stragent.core.ports.RerankClient? = null,
    /** 查询分解器（T-113 隐式多跳检索侧）：非 null 且分解出 ≥2 子查询时逐子查询检索、RRF 合并 */
    decomposer: com.stragent.core.ports.QueryDecomposer? = null,
    /** 块级上下文前缀（T-114）：非 null 时检索索引文本带 LLM 上下文补语（索引专用） */
    chunkContext: com.stragent.core.ports.ChunkContextClient? = null,
    /** 块摘要器（T-117）：非 null 时粗层索引文本用 LLM 摘要（索引专用） */
    blockSummarizer: com.stragent.core.ports.BlockSummarizer? = null,
    /** 偏好存储（T-107）：非 null 时启用已存名预设（expandProfile 查询与 stragent_save_profile 落库） */
    prefs: com.stragent.core.ports.PrefsStore? = null,
    /** 用量与成本账本（T-171）：非 null 时报告用量入账并在回执里给出用量/成本块 */
    usageLedger: com.stragent.core.observability.UsageLedger? = null,
    /** 口径记忆（T-246）：非 null 时报告生成前按 datasetId 召回并注入 `<user_caliber>` 块 */
    caliber: com.stragent.data.CaliberStore? = null,
): List<AgentTool> = listOfNotNull(
    generateReportTool(plugin, datasets, memory, semantic, metrics, otel, costPer1kTokens, otelMetrics, recentReports, prefs, usageLedger, caliber),
    askFollowupTool(plugin, datasets, memory, semantic, provenance, embedding, rerank, decomposer, chunkContext, blockSummarizer),
    recallMemoryTool(datasets, memory),
    saveProfileTool(prefs),
    listProfilesTool(prefs),
)

private fun saveProfileTool(prefs: com.stragent.core.ports.PrefsStore?): AgentTool? {
    if (prefs == null) return null
    return object : AgentTool {
        override val name = "stragent_save_profile"
        override val description =
            "保存命名输出预设（T-107）：bundle 校验通过后落库，此后 stragent_generate_report 的 profile 参数传名即可。" // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "name",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "预设名（字母/数字/下划线/连字符/中文，≤64 字符）") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "bundle",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "预设 JSON：{\"reportType\":..,\"style\":..,\"industry\":..,\"depth\":..,\"audience\":..,\"requirements\":..}（键均可选，值过校验）") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                },
            )
            put("required", JsonArray(listOf(JsonPrimitive("name"), JsonPrimitive("bundle"))))
            put("additionalProperties", false)
        }

        override val cacheable = false
        override val readOnly = false
        override val openWorld = false

        override fun invoke(args: JsonObject): JsonObject {
            val name = args.stringArg("name")?.trim()
                ?: throw IllegalArgumentException("name 不能为空") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
            val bundle = args.stringArg("bundle")
                ?: throw IllegalArgumentException("bundle 不能为空") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
            com.stragent.core.report.ReportLib.saveProfile(prefs, name, bundle)
            return buildJsonObject {
                put("saved", name)
                put("usage", "stragent_generate_report 传 profile=\"$name\" 即可展开该预设") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
            }
        }
    }
}

/**
 * `stragent_list_profiles`（T-108）：列出已存命名预设（只读；recall_memory/list_semantic_terms 同纪律——
 * 注册表要可发现，外部 agent 才能在 profile 参数传名）。prefs 未接线时不注册。
 */
private fun listProfilesTool(prefs: com.stragent.core.ports.PrefsStore?): AgentTool? {
    if (prefs == null) return null
    return object : AgentTool {
        override val name = "stragent_list_profiles"
        override val description =
            "列出已保存的命名输出预设（T-108，只读）：返回每个预设的 name 与 bundle，可把 name 传给 stragent_generate_report 的 profile 参数。" // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {})
            put("required", JsonArray(emptyList()))
        }

        override val cacheable = false
        override val readOnly = true
        override val openWorld = false

        override fun invoke(args: JsonObject): JsonObject {
            val profiles = com.stragent.core.report.ReportLib.listProfiles(prefs)
            return buildJsonObject {
                put("count", profiles.size)
                put(
                    "profiles",
                    JsonArray(
                        profiles.map { (name, bundle) ->
                            buildJsonObject { put("name", name); put("bundle", bundle) }
                        },
                    ),
                )
                // 恒输出：「没有已存预设」与「回执没带清单」是两种事实（T-032 纪律）
                if (profiles.isEmpty()) {
                    put("notice", "尚无已存预设：用 stragent_save_profile 保存后即可按名使用。") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                }
            }
        }
    }
}

private fun recallMemoryTool(
    datasets: AbilityDatasets,
    memory: com.stragent.data.SessionMemoryStore?,
): AgentTool? {
    if (memory == null) return null
    return object : AgentTool {
        override val name = "stragent_recall_memory"
        override val description =
            "查询这份数据在此前会话里留下的产出记录（报告要点与追问问答）。" +
                "记忆按数据集内容指纹存取：数据改过就召不回，同内容跨进程可复现。" +
                "**记忆不是数据**——里面的数字是上一轮的复述，要用的话得在本次数据上重算。"
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "datasetId",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "缺省用会话当前数据集（最近一次导入）；显式传则指定")
                        },
                    )
                    put(
                        "kind",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "只看某类：report / followup，缺省全部")
                        },
                    )
                },
            )
        }

        override val cacheable = false

        override fun invoke(args: JsonObject): JsonObject {
            val datasetId = args.stringArg("datasetId")
                ?: datasets.currentId()
                ?: throw IllegalArgumentException("datasetId 不能为空（且当前会话还没有导入数据集）")
            val kind = args.stringArg("kind")
            val facts = memory.recall(datasetId).let { if (kind == null) it else it.filter { f -> f.kind == kind } }
            return buildJsonObject {
                put("datasetId", datasetId)
                put("count", facts.size)
                put(
                    "facts",
                    JsonArray(
                        facts.map { f ->
                            buildJsonObject {
                                put("id", f.id)
                                put("kind", f.kind)
                                put("text", f.text)
                                put("source", f.source)
                                put("savedAt", f.savedAt)
                            }
                        },
                    ),
                )
                put("notice", "以上为此前会话的复述，未在本次数据上复核；数字与名称一律不可直接引用。")
            }
        }
    }
}

/**
 * 只读语义术语查询工具（T-033）：把跨数据集沉淀的指标定义与约束摊给外部 agent 看。
 *
 * 语义层与记忆（按指纹失效）互补——术语定义跨数据集持久，不随数据更换丢失。
 * `cacheable = false`——术语是**会变的**（追问后可能新增），同参数命中缓存
 * 就等于把「刚抽取的术语」看不见。
 */
fun listSemanticTermsTool(semantic: com.stragent.data.SemanticStore): AgentTool =
    object : AgentTool {
        override val name = "stragent_list_semantic_terms"
        override val description =
            "查询已定义的指标口径与业务约束（跨数据集沉淀，不随数据更换而丢失）。" +
                "用户在追问里说「销售额指的是不含退货的净销售」时自动抽取入库；" +
                "到另一份数据上有一列也叫「销售额」时，这条定义仍适用。" +
                "**语义不是数据**——定义里的数字与名称不可直接引用。"
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "name",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "按术语名过滤（精确匹配，缺省全部）")
                        },
                    )
                },
            )
        }

        override val cacheable = false

        override fun invoke(args: JsonObject): JsonObject {
            val nameFilter = args.stringArg("name")
            val terms = if (nameFilter != null) {
                listOfNotNull(semantic.findTerm(nameFilter))
            } else {
                semantic.listTerms()
            }
            return buildJsonObject {
                put("count", terms.size)
                put(
                    "terms",
                    JsonArray(
                        terms.map { t ->
                            buildJsonObject {
                                put("id", t.id)
                                put("name", t.name)
                                if (t.aliases.isNotEmpty()) {
                                    put("aliases", JsonArray(t.aliases.map { JsonPrimitive(it) }))
                                }
                                if (t.definition.isNotEmpty()) put("definition", t.definition)
                                t.unit?.let { put("unit", it) }
                                if (t.constraints.isNotEmpty()) {
                                    put("constraints", JsonArray(t.constraints.map { JsonPrimitive(it) }))
                                }
                                put("source", t.source)
                                put("version", t.version)
                                put("updatedAt", t.updatedAt)
                            }
                        },
                    ),
                )
                put("notice", "以上为跨数据集指标口径定义，不随数据更换失效；数字与名称不可直接引用。")
            }
        }
    }
