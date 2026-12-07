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

internal fun generateReportTool(
    plugin: StrAgentPlugin,
    datasets: AbilityDatasets,
    memory: com.stragent.data.SessionMemoryStore?,
    semantic: com.stragent.data.SemanticStore?,
    metricStore: com.stragent.data.MetricStore?,
    otel: com.stragent.core.observability.OtelTraces? = null,
    costPer1kTokens: Double? = null,
    otelMetrics: com.stragent.core.observability.OtelMetrics? = null,
    recentReports: RecentReports? = null,
    prefs: com.stragent.core.ports.PrefsStore? = null,
    usageLedger: com.stragent.core.observability.UsageLedger? = null,
    caliber: com.stragent.data.CaliberStore? = null,
): AgentTool =
    object : AgentTool {
        override val name = "stragent_generate_report"
        override val description =
            "基于已导入的数据集生成可信中文分析报告：章节化结构 + 每个数字可回溯到原始行。" +  // lint:allow zh-first（用户面中文输出，D19/D21）
            "先用 stragent_import_table 导入表格并取回 datasetId，再调用本工具。"  // lint:allow zh-first（用户面中文输出，D19/D21）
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
                        "useWeb",
                        buildJsonObject {
                            put("type", "boolean")
                            put("description", "是否联网检索（默认 false；联网会增加耗时与不确定性）")  // lint:allow zh-first（用户面中文输出，D19/D21）
                        },
                    )
                    put(
                        "reportType",
                        buildJsonObject {
                            put("type", "string")
                            put("enum", JsonArray(listOf(JsonPrimitive("standard"), JsonPrimitive("executive"), JsonPrimitive("bulletin"), JsonPrimitive("deepdive"), JsonPrimitive("compare"), JsonPrimitive("anomaly"), JsonPrimitive("trend"), JsonPrimitive("quality"))))
                            put("description", "报告类型覆盖（T-105，可选）：standard/executive/bulletin/deepdive/compare/anomaly/trend/quality；缺省用偏好设置") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "style",
                        buildJsonObject {
                            put("type", "string")
                            put("enum", JsonArray(listOf(JsonPrimitive("professional"), JsonPrimitive("concise"), JsonPrimitive("indepth"), JsonPrimitive("executive"), JsonPrimitive("friendly"), JsonPrimitive("teaching"), JsonPrimitive("detective"), JsonPrimitive("news"))))
                            put("description", "文风覆盖（T-105，可选）：professional/concise/indepth/executive/friendly/teaching/detective/news；缺省用偏好设置") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "industry",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "行业框架覆盖（T-105，可选）：general/finance/banking/securities/ecommerce/civil 等 47 项 id；缺省用偏好设置") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "depth",
                        buildJsonObject {
                            put("type", "string")
                            put("enum", JsonArray(listOf(JsonPrimitive("brief"), JsonPrimitive("standard"), JsonPrimitive("deep"))))
                            put("description", "详细程度覆盖（T-105，可选）：brief（篇幅减半）/standard（默认）/deep（篇幅 1.75 倍且分章更细）；仅篇幅轴，与报告类型正交") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "audience",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "受众画像（T-105，可选，≤300 字）：写给谁（如「施工方项目经理，非监测专业」），术语深度按此校准") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "requirements",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "附加输出要求（T-105，可选，≤2000 字）：总结口径等自由要求（如「只写风险与遗留事项」）；优先级高于类型/行业/文风，但不得突破零编造与数字白名单硬约束") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "language",
                        buildJsonObject {
                            put("type", "string")
                            put("enum", JsonArray(listOf(JsonPrimitive("zh"), JsonPrimitive("en"))))
                            put("description", "报告输出语言档位（T-173，可选）：zh（缺省，中文）/ en（英文）。切换语言时写作纪律、结构规范与写作审计的词表同步切换；数据里的列名与专有名词保留原样。") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                    put(
                        "profile",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "预设 bundle（T-106，可选）：内联 JSON 对象一次给出多参（如 {\"depth\":\"deep\",\"audience\":\"施工方项目经理\",\"requirements\":\"只写风险\"}）；显式参数优先于 bundle 值；bundle 值同样过校验") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                        },
                    )
                },
            )
            put("required", JsonArray(listOf(JsonPrimitive("datasetId"))))
            put("additionalProperties", false)
        }

        // 报告生成有副作用（调用模型、耗时与 token），不进缓存
        override val cacheable = false
        // 调模型 + 落记忆/断点：不是只读，也不是封闭世界
        override val readOnly = false
        override val openWorld = true

        override fun invoke(args: JsonObject): JsonObject {
            val datasetId = args.stringArg("datasetId")
                ?: throw IllegalArgumentException("datasetId 不能为空（先用 stragent_import_table 导入）")  // lint:allow zh-first（用户面中文输出，D19/D21）
            val useWeb = args.stringArg("useWeb")?.toBooleanStrictOrNull() ?: false
            fun requireValid(field: String, id: String, ids: List<String>) {
                require(id in ids) { "$field 无效：$id（合法值：${ids.joinToString("/")}）" } // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
            }
            // T-106 预设 bundle（Langfuse prompt 组合先例）：内联 JSON 展开；显式参数优先（后 put 覆盖）。
            // profile 值同样过枚举/长度校验——overlay 不静默回退非法 id。
            val profileBase = args.stringArg("profile")?.takeIf { it.isNotBlank() }?.let { p ->
                val bundle = prefs?.let { ReportLib.expandProfile(it, p) } ?: ReportLib.parseProfileBundle(p)
                    ?: throw IllegalArgumentException("profile 无效：${p.take(80)}（已存名不存在且不是合法 JSON bundle）") // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                ReportLib.requireValidProfileBundle(bundle)
                bundle
            } ?: emptyMap()
            // T-105 按调用输出适配：枚举校验（无效 id 中文报错列合法值）+ prefs 覆盖 map（空 = 偏好设置，零差异）
            val styleOverrides = buildMap {
                profileBase.forEach { (k, v) -> put(k, v) }
                args.stringArg("reportType")?.takeIf { it.isNotBlank() }?.let {
                    requireValid("reportType", it, ReportLib.reportTypes.map { x -> x.id })
                    put(ReportLib.TYPE_PREF_KEY, it)
                }
                args.stringArg("style")?.takeIf { it.isNotBlank() }?.let {
                    requireValid("style", it, ReportLib.reportStyles.map { x -> x.id })
                    put(ReportLib.STYLE_PREF_KEY, it)
                }
                args.stringArg("industry")?.takeIf { it.isNotBlank() }?.let {
                    requireValid("industry", it, ReportLib.industries.map { x -> x.id })
                    put(ReportLib.INDUSTRY_PREF_KEY, it)
                }
                args.stringArg("depth")?.takeIf { it.isNotBlank() }?.let {
                    requireValid("depth", it, ReportLib.depths)
                    put(ReportLib.DEPTH_PREF_KEY, it)
                }
                args.stringArg("audience")?.takeIf { it.isNotBlank() }?.let {
                    require(it.length <= 300) { "audience 过长：${it.length} 字（上限 300）" } // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                    put(ReportLib.AUDIENCE_PREF_KEY, it)
                }
                args.stringArg("requirements")?.takeIf { it.isNotBlank() }?.let {
                    require(it.length <= 2000) { "requirements 过长：${it.length} 字（上限 2000）" } // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                    put(ReportLib.REQ_PREF_KEY, it)
                }
                // T-173：语言档位（zh 缺省 / en）——写进同一张适配 map，
                // 提示词与写作审计按它取对应语言的词表与结构块标记。
                args.stringArg("language")?.takeIf { it.isNotBlank() }?.let { raw ->
                    val normalized = raw.trim().lowercase()
                    require(normalized in setOf("zh", "en", "en-us", "en-gb", "english")) {
                        "language 无效：$raw（合法值：zh / en）" // lint:allow zh-first（用户面中文输出，D19/D21 语言定位）
                    }
                    put(ReportLanguage.PREF_KEY, ReportLanguage.from(raw).id)
                }
            }
            // T-028：首轮报告也带记忆——召回（按内容指纹）在前，生成后落「本轮产出」。
            // 召回失败不阻塞生成（记忆是增强，不是依赖），与追问路径同纪律。
            val recalled = memory?.recall(datasetId) ?: emptyList()
            // T-033：语义层召回——跨数据集指标定义，不按指纹失效。
            // 全部召回（按列名匹配在 core 层做），与记忆同纪律：缺失不阻塞生成。
            val semanticTerms = semantic?.listTerms() ?: emptyList()
            // T-246：口径记忆召回（按数据集分组）——缺失不阻塞生成，与记忆/语义同纪律
            val caliberNotes = caliber?.listCaliberNotes(datasetId) ?: emptyList()
            // T-055：指标目录——内置 + 用户自定义合流；冲突项在写入口已拒，
            // 这里再兜一次（旧数据 / 手工改 kv 也能挡住「同一指标两个数」）。
            val catalog = com.stragent.core.semantic.MetricEngine.resolveCatalog(
                metricStore?.list() ?: emptyList(),
            )
            // T-054：大文件抽样数据集——报告是「样本口径」，必须把指纹与步长随回包交出去
            val dataset = datasets.mustDataset(datasetId)
            // T-056 链路：传输层把上游 `_meta.traceparent` 放进线程上下文（McpTraceContext），
            // 这里把它作为报告根 span 的父上下文；导出的 span 树于是与调用方的 trace 连成一片。
            // traceId 取自同一份 trace，随回包交出，客户端能据此在 Jaeger/Tempo 里对上号。
            var traceId: String? = null
            // T-081：时长走单调时钟（墙钟差值亚刻度量化为 0、可被 NTP 回拨为负）
            val startedNanos = System.nanoTime()
            val result = plugin.generateInsight(
                dataset, useWeb,
                caliberNotes = caliberNotes,
                memory = recalled,
                semantic = semanticTerms,
                metrics = catalog.metrics,
                // MCP 取消：客户端发 notifications/cancelled 后，引擎在下一个章/步边界退出
                cancelSignal = McpRequestCancellation.signal(),
                traceParent = com.stragent.data.McpTraceContext.current(),
                traceSink = { trace ->
                    traceId = trace.traceId
                    otel?.export(trace)
                    // T-065 metrics：报告调用数/时延/token 按 engine.id 记入注册表
                    //（与 span 导出相互独立；未配置注册表 = 不记，零成本）
                    otelMetrics?.let { m ->
                        val engineAttrs = mapOf("engine.id" to (trace.engineId ?: "unknown"))
                        m.counter(StrAgentMetrics.REPORT_CALLS).add(1, engineAttrs)
                        m.histogram(StrAgentMetrics.REPORT_DURATION).record(trace.durationMs().toDouble(), engineAttrs)
                        m.counter(StrAgentMetrics.REPORT_TOKENS).add(trace.totalTokens.toLong(), engineAttrs)
                    }
                },
                costPer1kTokens = costPer1kTokens,
                styleOverrides = styleOverrides,
            )
            // 记一条「这份数据出过什么报告」：存的是报告开头原文截断（core 归一），
            // 不做提炼——提炼是理解，理解就会错，而错的理解下一轮会被当成事实继续用。
            memory?.remember(datasetId, "report", "首轮报告：" + result.report)  // lint:allow zh-first（用户面中文输出，D19/D21）
            // T-070：入最近报告环形缓冲（/ui 驾驶舱数据源；纯内存窗口，失败不阻塞回执）
            // D25 可观测性收口（gap-3）：门禁命中计数——attributes 收敛在 engine×gate 两维（series 有界）。
            // 此前 gateFailed 只进单次回执，AD-028 的核心质量信号无法告警或看趋势。
            otelMetrics?.counter(StrAgentMetrics.GATE_RESULTS)
                ?.add(1, mapOf("engine.id" to (result.engineId ?: "unknown"), "gate.passed" to "${!result.gateFailed}"))
            recentReports?.record(
                RecentReport(
                    atMs = System.currentTimeMillis(),
                    datasetId = datasetId,
                    datasetName = dataset.name,
                    engineId = result.engineId,
                    totalTokens = result.totalTokens,
                    gateFailed = result.gateFailed,
                    traceId = traceId,
                    reportText = result.report,
                    durationMs = (System.nanoTime() - startedNanos) / 1_000_000,
                    // T-086：报告链产出的图表数据随条目入环（/ui 报告视图渲染离线 SVG；
                    // AgentChartCard.data 是 (标签, 值) 对，展平成 StoredChart 的 labels/values）
                    charts = result.agentCharts.map { card ->
                        StoredChart(
                            type = card.type,
                            title = card.title,
                            labels = card.data.map { it.first },
                            values = card.data.map { it.second },
                            description = card.description,
                        )
                    },
                ),
            )
            return buildJsonObject {
                put("report", result.report)
                put("engineId", result.engineId)
                // T-171：用量与成本（估算，basis 明写；未配单价时只给 token 数，不编造金额）
                usageLedger?.let { ledger ->
                    ledger.record("stragent_generate_report", result.totalTokens, result.engineId)
                    put("usage", ledger.usageBlock("stragent_generate_report", result.totalTokens, result.engineId))
                }
                // T-056：本次生成的 trace id（与 OTel 导出的是同一条链）；
                // 客户端给了 `_meta.traceparent` 时与上游 trace 相同，便于在 Jaeger/Tempo 里对上
                traceId?.let { put("traceId", it) }
                put("usedWeb", result.usedWeb)
                put("truncated", result.truncated)
                put("totalTokens", result.totalTokens)
                put("actualChars", result.actualChars)
                put("targetChars", result.targetChars)  // lint:allow zh-first（注释中文规则盲区）——T-096：目标篇幅随回执
                // T-108 生效配置回显（恒输出）：调用方要能分辨「参数生效了」与「走了偏好缺省」
                put(
                    "outputProfile",
                    buildJsonObject {
                        args.stringArg("profile")?.takeIf { it.isNotBlank() }?.let { put("profile", it) }
                        put("overrides", buildJsonObject { styleOverrides.forEach { (k, v) -> put(k, v) } })
                    },
                )
                put("semanticIssues", result.semantic.size)
                put("memoryFactsUsed", recalled.size)
                put("semanticTermsUsed", semanticTerms.size)
                // T-067：数据面注入信号（数据集+记忆+语义术语；命中不拦截，只做可见性）
                put("injectionSignals", injectionSignalsJson(collectInjectionSignals(dataset, recalled, semanticTerms)))
                // T-055：指标目录规模与冲突数随回包交出（0 表示未接或没有用户指标）；
                // 具体哪几个指标在本次数据上可编译，由简报层的「指标口径」段体现。
                put("metricsAvailable", catalog.metrics.size)
                put("metricConflicts", catalog.conflicts.size)
                // T-032 写作审计注记（软提示：缺结构块/篇幅偏离；硬项已走编辑部退稿循环）。
                // 空数组也输出——「审过且干净」与「没有这路信息」是两种事实，宿主要能区分。
                put(
                    "qualityNotes",
                    JsonArray(result.qualityNotes.map { JsonPrimitive(it) }),
                )
                // T-044 发稿门禁记录（恒输出）：gateFailed=true 表示硬问题经 ≤2 轮修订仍未清零，
                // 报告照发但**不静默放行**；gateIssues 是终稿的全量问题清单（含软问题）。
                put("gateFailed", result.gateFailed)
                put("gateIssues", JsonArray(result.gateIssues.map { JsonPrimitive(it) }))
                put("gateRevisions", result.gateRevisions)
                // T-091：引擎回落标记恒输出（T-032 同纪律）——用户所选引擎未被承接、
                // 实际按经典流水线生成时如实可见，原因随 reason 交出
                put("engineFallback", result.engineFallback)
                result.engineFallbackReason?.let { put("engineFallbackReason", it) }
                // T-089（T-086 边界段登记项）：报告链建议的图表随回执交出——
                // 客户端可自行渲染（数据形状 = StoredChart 同构：labels/values 对齐）。
                // 空数组恒输出：「报告无图表」与「回执没带图表」是两种事实（T-032 同纪律）。
                put(
                    "charts",
                    JsonArray(
                        result.agentCharts.map { card ->
                            buildJsonObject {
                                put("type", card.type)
                                put("title", card.title)
                                if (card.description.isNotEmpty()) put("description", card.description)
                                put("labels", JsonArray(card.data.map { JsonPrimitive(it.first) }))
                                put("values", JsonArray(card.data.map { JsonPrimitive(it.second) }))
                            }
                        },
                    ),
                )
                dataset.sampling?.let { put("sampling", samplingJson(it, dataset.rows.size)) }
            }
        }
    }

/**
 * `stragent_save_profile`（T-107）：落库命名预设 bundle（Langfuse name+label 完整形态）。
 * bundle 校验通过才写 prefs；此后 generate_report 的 profile 参数直接传名即可展开。
 * prefs 未接线时工具不注册（诚实边界：无存储就没有持久化）。
 */
