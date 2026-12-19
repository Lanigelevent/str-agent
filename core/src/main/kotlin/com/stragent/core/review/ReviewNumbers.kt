package com.stragent.core.review

import kotlin.math.abs
import kotlin.math.round

/**
 * 数字抽取与溯源 —— 审阅里最容易被「看起来专业」骗过去的环节。
 *
 * 口径：
 *  - 正文/标题里的数字，必须在表格单元格、图表数据点或公式缓存值中找到同值；
 *  - 百分比与小数互认（50% ↔ 0.5），千分位与中文单位归一（1.5 万元 → 15000）；
 *  - 年份、章节序号、日期、版本号等结构性数字不计入溯源分母；
 *  - 表格「合计」行与明细加总比对，占比列与 100% 比对——这两类错误会直接污染结论。
 */
@Suppress("TooManyFunctions")
object ReviewNumbers {

    private val NUMBER = Regex(
        """(?<![A-Za-z0-9_])[-+]?(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?(?:\s*(?:%|％|万元|亿元|万|亿|元|人|次|个|户|笔|台|吨|平方米|公里|km|pct))?""",
    )

    private val CHAPTER_PREFIX = Regex("""第\s*$""")
    private val CHAPTER_SUFFIX = Regex("""^\s*(章|节|条|款|页|部分|项|步)""")
    private val DATE = Regex("""\d{4}[-/.]\d{1,2}[-/.]\d{1,2}""")
    private val VERSION_PREFIX = Regex("""(?i)(?:^|[^A-Za-z])v\s*$""")
    private val VERSION_WORD = Regex("""版本\s*$""")
    private val VERSION_DOTS = Regex("""^\s*\.\d+""")
    private val TIME = Regex("""\d{1,2}:\d{2}""")
    private val LINE_PREFIX = Regex("""(?:^|\n)\s*\(?\s*$""")
    private val LIST_SUFFIX = Regex("""^\s*[.、)）]""")

    private val TOTAL_WORDS = listOf("合计", "总计", "小计", "汇总", "总额")
    private val PERCENT_HEADERS = listOf("占比", "比例", "百分比", "份额", "比重")

    /** 解析一段文本里的数字；返回出现位置与归一值 */
    fun occurrences(text: String, locator: ReviewLocator): List<NumberOccurrence> =
        NUMBER.findAll(text).mapNotNull { match ->
            val raw = match.value.trim()
            val parsed = parse(raw) ?: return@mapNotNull null
            val start = (match.range.first - 24).coerceAtLeast(0)
            val end = (match.range.last + 25).coerceAtMost(text.length)
            NumberOccurrence(
                raw = raw,
                value = parsed.first,
                unit = parsed.second,
                locator = locator,
                context = text.substring(start, end).replace('\n', ' ').trim(),
            )
        }.toList()

    /** 解析单个数字 token：返回 (归一值, 单位) */
    fun parse(raw: String): Pair<Double, String?>? {
        val token = raw.trim()
        if (token.isEmpty()) return null
        var body = token
        var unit: String? = null
        for (candidate in listOf("万元", "亿元", "平方米", "公里", "%", "％", "万", "亿", "元", "人", "次", "个", "户", "笔", "台", "吨", "km", "pct")) {
            if (body.endsWith(candidate, ignoreCase = true)) {
                unit = candidate
                body = body.dropLast(candidate.length).trim()
                break
            }
        }
        body = body.replace(",", "").replace("，", "")
        val value = body.toDoubleOrNull() ?: return null
        val normalized = when (unit) {
            "%", "％", "pct" -> value / 100.0
            "万", "万元" -> value * 10_000.0
            "亿", "亿元" -> value * 100_000_000.0
            else -> value
        }
        return normalized to unit
    }

    /** 结构性数字：年份、章节序号、日期、版本、页码、列表序号、时间 */
    @Suppress("CyclomaticComplexMethod")
    fun isStructural(raw: String, context: String): Boolean {
        val token = raw.trim()
        val value = parse(token)?.first ?: return false
        val before = context.substringBefore(token, "")
        val after = context.substringAfter(token, "")

        // 年份：1900–2100 且紧邻「年」
        if (value in 1900.0..2100.0 && (after.trimStart().startsWith("年") || before.trimEnd().endsWith("年"))) {
            return true
        }
        // 章节/条款/页：第 N 章/节/条/款/页/部分
        if (CHAPTER_PREFIX.containsMatchIn(before) &&
            CHAPTER_SUFFIX.containsMatchIn(after)
        ) {
            return true
        }
        // 日期：2024-01-02 / 2024/1/2 / 2024.01.02（只有 token 本身在日期串里才算结构性）
        if (DATE.find(context)?.value?.contains(token) == true) return true
        // 版本：v1.2 / 1.2.3 / 版本 2
        if (VERSION_PREFIX.containsMatchIn(before)) return true
        if (VERSION_WORD.containsMatchIn(before)) return true
        if (VERSION_DOTS.containsMatchIn(after) && VERSION_DOTS.containsMatchIn(after)) return true
        // 时间：12:30（只有 token 本身在时间串里才算结构性）
        if (TIME.find(context)?.value?.contains(token) == true) return true
        // 列表序号：行首 1. / 1、/ (1)
        val linePrefix = context.substringBefore(token).takeLast(3)
        if (LINE_PREFIX.containsMatchIn(linePrefix) &&
            LIST_SUFFIX.containsMatchIn(after)
        ) {
            return true
        }
        return false
    }

    /** 主入口：正文数字 vs 表格/图表/公式 */
    @Suppress("NestedBlockDepth")
    fun analyze(document: ReviewDocument): NumberAnalysis {
        val index = buildSourceIndex(document)
        val traces = mutableListOf<NumberTrace>()

        document.blocks.forEach { block ->
            val text = when (block) {
                is ReviewBlock.Heading -> block.text
                is ReviewBlock.Paragraph -> block.text
                is ReviewBlock.Image -> listOfNotNull(block.altText, block.caption, block.visionText).joinToString(" ")
                else -> ""
            }
            if (text.isBlank()) return@forEach
            occurrences(text, block.locator).forEach { occurrence ->
                if (isStructural(occurrence.raw, occurrence.context)) {
                    traces.add(NumberTrace(occurrence, TraceStatus.STRUCTURAL))
                } else {
                    val isPercent = occurrence.unit == "%" || occurrence.unit == "％" || occurrence.unit == "pct"
                    val sources = if (isPercent) {
                        index.direct[matchKey(occurrence.value)].orEmpty() + index.percent[matchKey(occurrence.value)].orEmpty()
                    } else {
                        index.direct[matchKey(occurrence.value)].orEmpty()
                    }
                    traces.add(
                        NumberTrace(
                            occurrence,
                            if (sources.isEmpty()) TraceStatus.UNTRACED else TraceStatus.TRACED,
                            sources.distinct().take(4),
                        ),
                    )
                }
            }
        }

        val findings = mutableListOf<ReviewFinding>()
        traces.filter { it.status == TraceStatus.UNTRACED }.forEachIndexed { index, trace ->
            findings.add(
                ReviewFinding(
                    id = "num-untraced-${index + 1}",
                    severity = ReviewSeverity.MAJOR,
                    category = ReviewCategory.NUMBER,
                    title = ReviewText.F_NUMBER_UNTRACED_TITLE,
                    locator = trace.occurrence.locator,
                    evidence = "「${trace.occurrence.raw}」出现在：${trace.occurrence.context.take(90)}",
                    impact = ReviewText.F_NUMBER_UNTRACED_IMPACT,
                    suggestion = ReviewText.F_NUMBER_UNTRACED_SUGGEST,
                ),
            )
        }
        findings.addAll(tableNumberFindings(document))
        return NumberAnalysis(traces, findings)
    }

    private data class SourceIndex(
        val direct: Map<Long, List<String>>,
        val percent: Map<Long, List<String>>,
    )

    private fun matchKey(value: Double): Long = round(value * 1_000_000.0).toLong()

    @Suppress("CyclomaticComplexMethod")
    private fun buildSourceIndex(document: ReviewDocument): SourceIndex {
        val direct = LinkedHashMap<Long, MutableList<String>>()
        val percent = LinkedHashMap<Long, MutableList<String>>()
        fun put(map: MutableMap<Long, MutableList<String>>, value: Double, source: String) {
            if (value.isNaN() || value.isInfinite()) return
            val key = matchKey(value)
            map.getOrPut(key) { mutableListOf() }.add(source)
        }

        document.tables.forEach { table ->
            val header = table.rows.firstOrNull().orEmpty()
            val percentColumns = header
                .mapIndexedNotNull { col, text -> col.takeIf { PERCENT_HEADERS.any { word -> text.contains(word) } || text.contains("%") } }
                .toSet()
            val multipliers = header.map { headerMultiplier(it) }
            table.rows.forEachIndexed { rowIndex, row ->
                row.forEachIndexed { colIndex, cell ->
                    val hasPercentMark = cell.contains('%') || cell.contains('％')
                    val percentColumn = colIndex in percentColumns
                    val multiplier = multipliers.getOrNull(colIndex) ?: 1.0
                    occurrences(cell, table.locator).forEach { occ ->
                        val label = "${table.name ?: "表格"}!${cellName(rowIndex, colIndex)}"
                        val effective = when {
                            occ.unit != null -> occ.value
                            percentColumn -> occ.value * 0.01
                            else -> occ.value * multiplier
                        }
                        put(direct, effective, label)
                        // 百分比列同时挂原值，兼容「占比 50」这种写法
                        if (percentColumn && occ.unit == null && !hasPercentMark) put(direct, occ.value, label)
                    }
                }
            }
        }
        document.charts.forEachIndexed { chartIndex, chart ->
            chart.data.series.forEach { series ->
                series.points.forEachIndexed { pointIndex, point ->
                    point.y?.let { value ->
                        val label = "图表 ${chart.data.title ?: (chartIndex + 1)} / ${series.name} / 第 ${pointIndex + 1} 点"
                        put(direct, value, label)
                        put(percent, value / 100.0, label)
                    }
                }
            }
        }
        document.formulas.forEach { formula ->
            val cached = formula.data.cachedValue?.let { parse(it)?.first }
            if (cached != null) {
                put(direct, cached, "公式 ${formula.data.sheet.orEmpty()}${formula.data.cell.orEmpty()}".trim())
            }
        }
        return SourceIndex(direct, percent)
    }

    @Suppress("CyclomaticComplexMethod")
    private fun tableNumberFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        document.tables.forEachIndexed { tableIndex, table ->
            if (table.rows.size < 3 || table.columnCount < 2) return@forEachIndexed
            val totalRow = table.rows.indexOfFirst { row ->
                row.firstOrNull()?.let { cell -> TOTAL_WORDS.any { cell.contains(it) } } == true
            }
            if (totalRow >= 0) {
                val detailRows = table.rows.filterIndexed { index, row ->
                    index != totalRow && row.firstOrNull()?.let { cell ->
                        TOTAL_WORDS.none { cell.contains(it) }
                    } != false
                }
                val columns = (1 until table.columnCount).filter { col ->
                    detailRows.count { row -> numeric(row.getOrNull(col)) != null } >= 2 &&
                        numeric(table.rows[totalRow].getOrNull(col)) != null
                }
                columns.forEach { col ->
                    val sum = detailRows.sumOf { row -> numeric(row.getOrNull(col)) ?: 0.0 }
                    val declared = numeric(table.rows[totalRow].getOrNull(col)) ?: return@forEach
                    val tolerance = maxOf(0.01, abs(declared) * 1e-6)
                    if (abs(sum - declared) > tolerance) {
                        findings.add(
                            ReviewFinding(
                                id = "num-total-${tableIndex + 1}-$col",
                                severity = ReviewSeverity.MAJOR,
                                category = ReviewCategory.NUMBER,
                                title = ReviewText.F_TOTAL_MISMATCH_TITLE,
                                locator = ReviewLocator(
                                    part = table.name ?: "表格",
                                    sheet = table.locator.sheet,
                                    cell = "${cellName(totalRow, col)}（合计列 ${cellName(0, col)}）",
                                ),
                                evidence = "明细加总 ${fmt(sum)}，合计行写 ${fmt(declared)}，差 ${fmt(declared - sum)}。",
                                impact = ReviewText.F_TOTAL_MISMATCH_IMPACT,
                                suggestion = ReviewText.F_TOTAL_MISMATCH_SUGGEST,
                            ),
                        )
                    }
                }
            }

            val percentCol = table.rows.firstOrNull()?.indexOfFirst { header ->
                PERCENT_HEADERS.any { header.contains(it) }
            } ?: -1
            if (percentCol >= 0) {
                val values = table.rows.drop(table.headerRows.coerceAtLeast(1))
                    .filter { row -> row.firstOrNull()?.let { cell -> TOTAL_WORDS.none { cell.contains(it) } } != false }
                    .mapNotNull { row -> numeric(row.getOrNull(percentCol)) }
                if (values.size >= 2) {
                    val sum = values.sum()
                    val normalized = if (sum > 2.0) sum / 100.0 else sum
                    if (abs(normalized - 1.0) > 0.02) {
                        findings.add(
                            ReviewFinding(
                                id = "num-percent-${tableIndex + 1}",
                                severity = ReviewSeverity.MINOR,
                                category = ReviewCategory.NUMBER,
                                title = ReviewText.F_PERCENT_SUM_TITLE,
                                locator = ReviewLocator(
                                    part = table.name ?: "表格",
                                    sheet = table.locator.sheet,
                                    cell = cellName(0, percentCol),
                                ),
                                evidence = "占比列合计 ${fmt(sum)}（按百分比口径 ${fmt(normalized * 100)}%）。",
                                impact = ReviewText.F_PERCENT_SUM_IMPACT,
                                suggestion = ReviewText.F_PERCENT_SUM_SUGGEST,
                            ),
                        )
                    }
                }
            }
        }
        return findings
    }

    private fun numeric(text: String?): Double? {
        val token = text?.trim().orEmpty()
        if (token.isEmpty()) return null
        return parse(token)?.first
    }

    private fun fmt(value: Double): String {
        val rounded = round(value * 100.0) / 100.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    }

    /** 表头单位 → 数值倍率（「万元」列里的 100 表示 1,000,000） */
    fun headerMultiplier(header: String): Double = when {
        header.contains("亿元") -> 100_000_000.0
        header.contains("万元") -> 10_000.0
        header.contains("万") -> 10_000.0
        header.contains("亿") -> 100_000_000.0
        else -> 1.0
    }

    /** 表格单元格按表头单位归一（供图表溯源等复用） */
    fun tableValue(cell: String, header: String): Double? {
        val occ = parse(cell) ?: return null
        return if (occ.second != null) occ.first else occ.first * headerMultiplier(header)
    }

    /** 0 起行列 → A1 引用 */
    fun cellName(row: Int, col: Int): String {
        var n = col
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + n % 26).toChar())
            n = n / 26 - 1
        }
        return sb.reverse().toString() + (row + 1)
    }
}
