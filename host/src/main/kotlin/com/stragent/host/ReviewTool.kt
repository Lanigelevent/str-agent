package com.stragent.host

import com.stragent.core.interaction.ResponseChannel
import com.stragent.core.interaction.ResponseShaper
import com.stragent.core.ports.AgentTool
import com.stragent.core.ports.SearchClient
import com.stragent.core.ports.VisionClient
import com.stragent.core.review.ReviewDocument
import com.stragent.core.review.ReviewEngine
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewOutcome
import com.stragent.core.review.ReviewSource
import com.stragent.core.review.ReviewStandard
import com.stragent.core.review.ReviewStandards
import com.stragent.core.review.ReviewText
import com.stragent.core.review.StandardCheck
import com.stragent.core.review.StandardEvaluator
import com.stragent.data.review.parseDocxReview
import com.stragent.data.review.parsePptxReview
import com.stragent.data.review.parseXlsxReview
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 独立方案审阅工具 —— 输入 docx / pdf / xlsx / pptx / 图片 / 链接 / 纯文本，
 * 输出固定 7 段报告与结构化问题清单。
 *
 * 只读材料；联网核实是显式 opt-in（useWeb），视觉转写可用 useVision 关闭。
 */
internal fun reviewDocumentTool(
    vision: VisionClient?,
    search: SearchClient?,
    otel: com.stragent.core.observability.OtelTraces? = null,
    otelMetrics: com.stragent.core.observability.OtelMetrics? = null,
): AgentTool = object : AgentTool {
    override val name = "stragent_review_document"
    override val description = ReviewText.TOOL_REVIEW_DESCRIPTION
    override val parametersSchema = buildJsonObject {
        put("type", "object")
        put(
            "properties",
            buildJsonObject {
                put("path", buildJsonObject {
                    put("type", "string")
                    put("description", ReviewText.TOOL_REVIEW_PATH_DESC)
                })
                put("allowAnyPath", buildJsonObject {
                    put("type", "boolean")
                    put("description", "配置 STRAGENT_REVIEW_ROOT 时，显式允许读取根外路径（默认 false）")
                })
                put("maxVisionPages", buildJsonObject {
                    put("type", "integer")
                    put("description", "PDF 最多视觉转写页数（默认 2；0 表示不转写）")
                })
                put("visionChartExtraction", buildJsonObject {
                    put("type", "boolean")
                    put("description", "PDF 含图页是否再用抽取提示词反解图表（默认 true）")
                })
                put("url", buildJsonObject {
                    put("type", "string")
                    put("description", ReviewText.TOOL_REVIEW_URL_DESC)
                })
                put("text", buildJsonObject {
                    put("type", "string")
                    put("description", ReviewText.TOOL_REVIEW_TEXT_DESC)
                })
                put("name", buildJsonObject {
                    put("type", "string")
                    put("description", "材料名称（缺省取文件名/网页标题）")
                })
                put("standard", buildJsonObject {
                    put("type", "string")
                    put("description", ReviewText.TOOL_REVIEW_STANDARD_DESC)
                })
                put("standardFile", buildJsonObject {
                    put("type", "string")
                    put("description", ReviewText.TOOL_REVIEW_STANDARD_FILE_DESC)
                })
                put("useWeb", buildJsonObject {
                    put("type", "boolean")
                    put("description", ReviewText.TOOL_REVIEW_WEB_DESC)
                })
                put("useVision", buildJsonObject {
                    put("type", "boolean")
                    put("description", ReviewText.TOOL_REVIEW_VISION_DESC)
                })
            },
        )
        put("additionalProperties", false)
    }

    override val cacheable = false
    override val readOnly = true
    override val openWorld = true

    override fun invoke(args: JsonObject): JsonObject {
        val path = args.stringArg("path")
        val url = args.stringArg("url")
        val text = args.stringArg("text")
        val provided = listOfNotNull(path, url, text)
        if (provided.size != 1) {
            throw IllegalArgumentException("path / url / text 必须且只能提供一个")
        }
        val useWeb = args.reviewBoolArg("useWeb") ?: false
        val useVision = args.reviewBoolArg("useVision") ?: true
        val standard = loadStandard(args)
        val document = when {
            path != null -> readLocal(
                path,
                args.stringArg("name"),
                vision,
                useVision,
                args.reviewBoolArg("allowAnyPath") ?: false,
                args.reviewIntArg("maxVisionPages") ?: 2,
                args.reviewBoolArg("visionChartExtraction") ?: true,
            )
            url != null -> parseLinkReview(url).let { if (args.stringArg("name") != null) it.copy(source = it.source.copy(name = args.stringArg("name")!!)) else it }
            text != null -> parseTextReview(text, args.stringArg("name"))
            else -> error("unreachable")
        }
        // R-12：一次审阅最多核实 10 条链接；超出的只保留在材料清单里，不静默当成已核实。
        val links = document.links
        val reviewDocument = if (links.size > MAX_REVIEW_LINKS) {
            document.copy(
                warnings = document.warnings + "链接共 ${links.size} 条，超过单次核实上限 $MAX_REVIEW_LINKS 条；仅核实前 $MAX_REVIEW_LINKS 条。",
            )
        } else {
            document
        }
        val checks = if (useWeb) verifyWebLinks(links.take(MAX_REVIEW_LINKS).map { it.url }) else emptyList()
        val searchProbes = if (useWeb && search != null) searchClaims(reviewDocument, search) else emptyList()
        val started = System.nanoTime()
        val outcome = ReviewEngine().review(reviewDocument, standard, checks, useWeb)
        val finalOutcome = withClaimSection(outcome, searchProbes)
        otel?.let { traces ->
            val span = com.stragent.core.observability.OtelSpan.child(
                "review.document",
                com.stragent.data.McpTraceContext.current(),
            )
            span.set("review.format", reviewDocument.source.format.name.lowercase())
                .set("review.pages", reviewDocument.pageCount)
                .set("review.tables", reviewDocument.tables.size)
                .set("review.charts", reviewDocument.charts.size)
                .set("review.formulas", reviewDocument.formulas.size)
                .set("review.findings.blocker", finalOutcome.blockerCount)
                .set("review.findings.major", finalOutcome.majorCount)
                .set("review.findings.minor", finalOutcome.minorCount)
                .set("review.findings.info", finalOutcome.infoCount)
                .set("review.web", useWeb)
                .set("review.vision", useVision)
                .ok()
                .end()
            traces.export(listOf(span))
        }
        otelMetrics?.let { m ->
            val attrs = mapOf(
                "review.format" to reviewDocument.source.format.name.lowercase(),
                "review.web" to useWeb.toString(),
            )
            m.counter(com.stragent.core.observability.StrAgentMetrics.REVIEW_CALLS).add(1, attrs)
            m.histogram(com.stragent.core.observability.StrAgentMetrics.REVIEW_DURATION)
                .record((System.nanoTime() - started) / 1_000_000.0, attrs)
        }
        return outcomeToJson(finalOutcome, checks, searchProbes, useWeb)
    }
}

private fun readLocal(
    path: String,
    name: String?,
    vision: VisionClient?,
    useVision: Boolean,
    allowAnyPath: Boolean,
    maxVisionPages: Int,
    visionChartExtraction: Boolean,
): ReviewDocument {
    enforceReviewPath(path, com.stragent.core.config.Config.get("STRAGENT_REVIEW_ROOT"), allowAnyPath)
    val file = File(path)
    if (!file.isFile) throw IllegalArgumentException("文件不存在或不是普通文件：$path")
    val hash = fileSha256(file)
    val source = ReviewSource(
        name = name ?: file.name,
        format = formatOf(file),
        uri = file.absolutePath,
        bytes = file.length(),
        sha256 = hash,
    )
    return when (source.format) {
        ReviewFormat.DOCX -> parseDocxReview(file, source)
        ReviewFormat.XLSX -> parseXlsxReview(file, source)
        ReviewFormat.PPTX -> parsePptxReview(file, source)
        ReviewFormat.PDF -> parsePdfReview(file, source, vision, useVision, maxVisionPages, visionChartExtraction)
        ReviewFormat.IMAGE -> parseImageReview(file, vision, useVision)
        ReviewFormat.TEXT -> parseTextReview(file.readText(), name ?: file.nameWithoutExtension)
        ReviewFormat.LINK, ReviewFormat.UNKNOWN -> throw IllegalArgumentException(
            "不支持的文件类型：${file.extension.ifBlank { "无扩展名" }}；支持 docx/pdf/xlsx/pptx/图片/文本",
        )
    }
}

private fun formatOf(file: File): ReviewFormat = when (file.extension.lowercase()) {
    "docx" -> ReviewFormat.DOCX
    "xlsx", "xlsm" -> ReviewFormat.XLSX
    "pptx" -> ReviewFormat.PPTX
    "pdf" -> ReviewFormat.PDF
    "png", "jpg", "jpeg", "webp", "gif", "bmp" -> ReviewFormat.IMAGE
    "txt", "md", "csv", "tsv", "json", "jsonl", "html", "htm" -> ReviewFormat.TEXT
    else -> ReviewFormat.UNKNOWN
}

private fun fileSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return "sha256:" + digest.digest().joinToString("\n") { "%02x".format(it) }
}

private fun loadStandard(args: JsonObject): ReviewStandard {
    val file = args.stringArg("standardFile")
    if (file != null) return parseStandardFile(File(file))
    val id = args.stringArg("standard") ?: "general"
    return ReviewStandards.byId(id) ?: throw IllegalArgumentException(
        "未知规范档案「$id」；可选：" + ReviewStandards.ALL.joinToString("、") { it.id },
    )
}

@Suppress("CyclomaticComplexMethod")
private fun parseStandardFile(file: File): ReviewStandard {
    if (!file.isFile) throw IllegalArgumentException("规范文件不存在：${file.absolutePath}")
    val root = Json.parseToJsonElement(file.readText()).jsonObject
    val id = root["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
    val name = root["name"]?.jsonPrimitive?.content ?: id
    val description = root["description"]?.jsonPrimitive?.content.orEmpty()
    val clauses = root["clauses"]?.jsonArray?.mapIndexed { index, element ->
        val obj = element.jsonObject
        val check = obj["check"]?.jsonPrimitive?.content
            ?: throw IllegalArgumentException("clauses[$index] 缺 check")
        val severity = obj["severity"]?.jsonPrimitive?.content ?: "MINOR"
        val params = obj["params"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
        val unknown = params.keys - setOf("minCount", "keywords", "section")
        if (unknown.isNotEmpty()) {
            throw IllegalArgumentException("clauses[$index].params 含未知键：${unknown.joinToString("、")}")
        }
        params["minCount"]?.let {
            if (it.toIntOrNull() == null || it.toInt() < 0) {
                throw IllegalArgumentException("clauses[$index].params.minCount 需为非负整数")
            }
        }
        com.stragent.core.review.StandardClause(
            id = obj["id"]?.jsonPrimitive?.content ?: "C-${index + 1}",
            title = obj["title"]?.jsonPrimitive?.content ?: "条款 ${index + 1}",
            requirement = obj["requirement"]?.jsonPrimitive?.content ?: "",
            severity = runCatching { com.stragent.core.review.ReviewSeverity.valueOf(severity.uppercase()) }
                .getOrElse { throw IllegalArgumentException("clauses[$index].severity 非法：$severity") },
            check = runCatching { StandardCheck.valueOf(check.uppercase()) }
                .getOrElse { throw IllegalArgumentException("clauses[$index].check 非法：$check") },
            params = params,
        )
    } ?: emptyList()
    if (clauses.isEmpty()) throw IllegalArgumentException("规范文件 clauses 为空")
    return ReviewStandard(id, name, description, clauses)
}

private data class SearchProbe(
    val query: String,
    val hits: Int,
    val titles: List<String>,
    val error: String? = null,
    val matchedTerms: List<String> = emptyList(),
    val verdict: String = "unverified",
)

private fun searchClaims(document: ReviewDocument, search: SearchClient): List<SearchProbe> {
    val queries = document.paragraphs.asSequence()
        .map { it.text }
        .filter { text -> text.length in 12..120 && listOf("据", "显示", "来源", "报告", "统计").any { text.contains(it) } }
        .map { it.take(60) }
        .distinct()
        .take(3)
        .toList()
    return queries.map { query ->
        runCatching {
            val hits = search.search(query)
            val titles = hits.take(3).map { it.title }
            val terms = query.filter { it.isLetterOrDigit() }.windowed(2).distinct().take(8)
            val matched = terms.filter { term -> titles.any { it.contains(term) } }
            val verdict = when {
                hits.size >= 3 && matched.size >= 2 -> "verified"
                hits.isEmpty() -> "unverified"
                else -> "partial"
            }
            SearchProbe(query, hits.size, titles, matchedTerms = matched, verdict = verdict)
        }.getOrElse { error ->
            SearchProbe(query, 0, emptyList(), error.message?.take(120) ?: "搜索失败")
        }
    }
}

private fun withClaimSection(outcome: ReviewOutcome, probes: List<SearchProbe>): ReviewOutcome {
    if (probes.isEmpty()) return outcome
    val lines = probes.joinToString("\n") { probe ->
        "- 「${probe.query.take(40)}」→ ${probe.verdict}（命中 ${probe.hits}；关键词 ${probe.matchedTerms.take(3).joinToString("、").ifBlank { "无" }}）"
    }
    val sections = outcome.report.sections.mapIndexed { index, section ->
        if (index == 6) section.copy(body = section.body.trimEnd() + "\n\n**claim 核实：**\n" + lines) else section
    }
    return outcome.copy(report = outcome.report.copy(sections = sections))
}

private fun outcomeToJson(
    outcome: ReviewOutcome,
    checks: List<com.stragent.core.review.WebCheck>,
    probes: List<SearchProbe>,
    webEnabled: Boolean,
): JsonObject {
    val document = outcome.document
    val report = outcome.report.markdown()
    val mobile = ResponseShaper.shape(report, ResponseChannel.MOBILE)
    val voice = ResponseShaper.shape(report, ResponseChannel.VOICE)
    return buildJsonObject {
        put("source", sourceJson(document))
        put("summary", summaryJson(outcome))
        put("report", report)
        put("sections", sectionsJson(outcome))
        put("findings", findingsJson(outcome.findings))
        if (outcome.findings.size > FINDINGS_LIMIT) put("findingsTruncated", true)
        put("numbers", numbersJson(outcome))
        put("formulaEvaluations", formulaEvaluationsJson(outcome))
        put("coverage", coverageJson(document))
        put("standard", standardJson(outcome, checks))
        put("web", webJson(checks, probes, webEnabled))
        put("display", displayJson(mobile, voice, outcome))
        put("qualityGate", buildJsonObject {
            put("failed", outcome.blockerCount > 0 || outcome.majorCount > 0)
            put("verdict", outcome.report.verdict)
        })
    }
}

private const val FINDINGS_LIMIT = 300
private const val MAX_REVIEW_LINKS = 10
private const val NUMBERS_LIMIT = 200

private fun sourceJson(document: ReviewDocument): JsonObject = buildJsonObject {
    put("name", document.source.name)
    put("format", document.source.format.name.lowercase())
    put("formatLabel", document.source.format.label)
    document.source.uri?.let { put("uri", it) }
    document.source.bytes?.let { put("bytes", it) }
    document.source.sha256?.let { put("sha256", it) }
    document.title?.let { put("title", it) }
    document.author?.let { put("author", it) }
    document.createdAt?.let { put("createdAt", it) }
    document.modifiedAt?.let { put("modifiedAt", it) }
    document.pageCount?.let { put("pages", it) }
    document.sheetCount?.let { put("sheets", it) }
    document.slideCount?.let { put("slides", it) }
}

private fun summaryJson(outcome: ReviewOutcome): JsonObject = buildJsonObject {
    put("verdict", outcome.report.verdict)
    put("riskLevel", outcome.report.riskLevel.name.lowercase())
    put("riskLabel", outcome.report.riskLevel.label)
    put("blocker", outcome.blockerCount)
    put("major", outcome.majorCount)
    put("minor", outcome.minorCount)
    put("info", outcome.infoCount)
    put("findings", outcome.findings.size)
    put("reportFindings", minOf(outcome.findings.size, com.stragent.core.review.ReviewReportBuilder.REPORT_FINDINGS_LIMIT))
    put("reportTruncated", outcome.findings.size > com.stragent.core.review.ReviewReportBuilder.REPORT_FINDINGS_LIMIT)
    put("untracedNumbers", outcome.numbers.untraced.size)
}

private fun sectionsJson(outcome: ReviewOutcome): JsonArray = JsonArray(
    outcome.report.sections.map { section ->
        buildJsonObject {
            put("title", section.title)
            put("body", section.body)
        }
    },
)

private fun findingsJson(findings: List<com.stragent.core.review.ReviewFinding>): JsonArray = JsonArray(
    findings.take(FINDINGS_LIMIT).map { finding ->
        buildJsonObject {
            put("id", finding.id)
            put("severity", finding.severity.name.lowercase())
            put("severityLabel", finding.severity.label)
            put("category", finding.category.name.lowercase())
            put("categoryLabel", finding.category.label)
            put("title", finding.title)
            put("location", finding.locator?.label() ?: "全文")
            put("evidence", finding.evidence)
            put("impact", finding.impact)
            put("suggestion", finding.suggestion)
            finding.standardClause?.let { put("standardClause", it) }
            put("verified", finding.verified)
            put("sources", JsonArray(finding.sources.map { JsonPrimitive(it) }))
        }
    },
)

private fun numbersJson(outcome: ReviewOutcome): JsonObject = buildJsonObject {
    put("total", outcome.numbers.traces.size)
    put("traced", outcome.numbers.traced.size)
    put("untraced", outcome.numbers.untraced.size)
    put("structural", outcome.numbers.structural.size)
    put(
        "items",
        JsonArray(
            outcome.numbers.traces.take(NUMBERS_LIMIT).map { trace ->
                buildJsonObject {
                    put("raw", trace.occurrence.raw)
                    put("value", trace.occurrence.value)
                    put("unit", trace.occurrence.unit)
                    put("status", trace.status.name.lowercase())
                    put("statusLabel", trace.status.label)
                    put("location", trace.occurrence.locator.label())
                    put("context", trace.occurrence.context)
                    put("sources", JsonArray(trace.sources.map { JsonPrimitive(it) }))
                }
            },
        ),
    )
    if (outcome.numbers.traces.size > NUMBERS_LIMIT) put("truncated", true)
}

private fun formulaEvaluationsJson(outcome: ReviewOutcome): JsonArray = JsonArray(
    outcome.document.formulas.map { formula ->
        val data = formula.data
        val cached = data.cachedValue?.let { com.stragent.core.review.ReviewNumbers.parse(it)?.first }
        val evaluated = if (data.spreadsheet) {
            com.stragent.core.review.FormulaEval.evaluate(data.expression, data.cellValues)
        } else {
            null
        }
        val status = when {
            data.errorValue != null -> "error"
            !data.spreadsheet -> "not-applicable"
            data.cachedValue == null -> "no-cache"
            evaluated == null -> "uncalculable"
            cached != null && kotlin.math.abs(evaluated - cached) > 0.01 -> "mismatch"
            else -> "match"
        }
        buildJsonObject {
            put("cell", data.cell.orEmpty())
            put("sheet", data.sheet.orEmpty())
            put("expression", data.expression)
            put("status", status)
            data.cachedValue?.let { put("cached", it) }
            evaluated?.let { put("evaluated", it) }
        }
    },
)

private fun coverageJson(document: ReviewDocument): JsonObject = buildJsonObject {
    put("paragraphs", document.paragraphs.size)
    put("headings", document.headings.size)
    put("tables", document.tables.size)
    put("charts", document.charts.size)
    put("formulas", document.formulas.size)
    put("images", document.images.size)
    put("comments", document.comments.size)
    put("revisions", document.revisions.size)
    put("hidden", document.hidden.size)
    put("links", document.links.size)
    put("warnings", JsonArray(document.warnings.map { JsonPrimitive(it) }))
}

private fun standardJson(
    outcome: ReviewOutcome,
    checks: List<com.stragent.core.review.WebCheck>,
): JsonObject = buildJsonObject {
    put("id", outcome.standard.id)
    put("name", outcome.standard.name)
    put("description", outcome.standard.description)
    put(
        "clauses",
        JsonArray(
            outcome.standard.clauses.map { clause ->
                buildJsonObject {
                    put("id", clause.id)
                    put("title", clause.title)
                    put("requirement", clause.requirement)
                    put("severity", clause.severity.name.lowercase())
                    put("check", clause.check.name.lowercase())
                    put("satisfied", StandardEvaluator.satisfied(outcome.document, clause, outcome.numbers, checks))
                }
            },
        ),
    )
}

private fun webJson(
    checks: List<com.stragent.core.review.WebCheck>,
    probes: List<SearchProbe>,
    webEnabled: Boolean,
): JsonObject = buildJsonObject {
    put("enabled", webEnabled)
    put(
        "checks",
        JsonArray(
            checks.map { check ->
                buildJsonObject {
                    put("url", check.url)
                    put("reachable", check.reachable)
                    check.status?.let { put("status", it) }
                    check.title?.let { put("title", it) }
                    check.note?.let { put("note", it) }
                    put("level", check.level)
                    if (check.matchedTerms.isNotEmpty()) {
                        put("matchedTerms", JsonArray(check.matchedTerms.map { JsonPrimitive(it) }))
                    }
                }
            },
        ),
    )
    put(
        "search",
        JsonArray(
            probes.map { probe ->
                buildJsonObject {
                    put("query", probe.query)
                    put("hits", probe.hits)
                    put("titles", JsonArray(probe.titles.map { JsonPrimitive(it) }))
                    probe.error?.let { put("error", it) }
                    put("verdict", probe.verdict)
                    if (probe.matchedTerms.isNotEmpty()) {
                        put("matchedTerms", JsonArray(probe.matchedTerms.map { JsonPrimitive(it) }))
                    }
                }
            },
        ),
    )
}

private fun displayJson(
    mobile: com.stragent.core.interaction.ShapedResponse,
    voice: com.stragent.core.interaction.ShapedResponse,
    outcome: ReviewOutcome,
): JsonObject = buildJsonObject {
    put("mobileReport", mobile.text)
    put("mobileTablesTruncated", mobile.tablesTruncated)
    put("voiceSummary", voiceSummary(outcome))
    put("version", 2)
    val sections = mobileSections(outcome)
    put("mobileSections", JsonArray(sections.map { JsonPrimitive(it) }))
    put("mobileSectionsTruncated", sections.sumOf { it.length } >= MOBILE_SECTIONS_LIMIT)
}

private const val MOBILE_SECTIONS_LIMIT = 1200

private fun voiceSummary(outcome: ReviewOutcome): String {
    val top = outcome.findings
        .filter { it.severity != com.stragent.core.review.ReviewSeverity.INFO }
        .sortedWith(compareBy({ it.severity.rank }, { it.id }))
        .take(3)
        .joinToString("；") { it.suggestion }
    val text = "${outcome.report.verdict}；风险等级：${outcome.report.riskLevel.label}；建议：$top"
    return text.take(120)
}

private fun mobileSections(outcome: ReviewOutcome): List<String> {
    val categories = listOf(
        setOf(com.stragent.core.review.ReviewCategory.SOURCE),
        setOf(com.stragent.core.review.ReviewCategory.STRUCTURE),
        setOf(com.stragent.core.review.ReviewCategory.STRUCTURE),
        setOf(com.stragent.core.review.ReviewCategory.NUMBER),
        setOf(
            com.stragent.core.review.ReviewCategory.CHART,
            com.stragent.core.review.ReviewCategory.FORMULA,
            com.stragent.core.review.ReviewCategory.TABLE,
        ),
        setOf(
            com.stragent.core.review.ReviewCategory.HIDDEN,
            com.stragent.core.review.ReviewCategory.COMMENT,
            com.stragent.core.review.ReviewCategory.REVISION,
        ),
        setOf(
            com.stragent.core.review.ReviewCategory.STANDARD,
            com.stragent.core.review.ReviewCategory.WEB,
        ),
    )
    var used = 0
    return outcome.report.sections.mapIndexed { index, section ->
        val sentence = section.body.lineSequence()
            .firstOrNull { it.isNotBlank() && !it.startsWith("#") }
            ?.trim()
            ?.take(120)
            ?: section.title
        val top = outcome.findings
            .filter { it.category in (categories.getOrNull(index) ?: emptySet()) }
            .sortedWith(compareBy({ it.severity.rank }, { it.id }))
            .take(2)
            .joinToString("；") { "[${it.severity.label}] ${it.title}" }
        val body = "## ${section.title}\n$sentence" + (if (top.isBlank()) "" else "\n- $top")
        val remaining = MOBILE_SECTIONS_LIMIT - used
        val clipped = body.take(remaining.coerceAtLeast(0))
        used += clipped.length
        clipped
    }
}

private fun JsonObject.reviewBoolArg(key: String): Boolean? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return primitive.booleanOrNull
}

private fun JsonObject.reviewIntArg(key: String): Int? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return primitive.intOrNull
}
