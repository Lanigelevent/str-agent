package com.stragent.core.review

import kotlin.math.abs
import kotlin.math.max

/**
 * 确定性审阅规则 —— 所有判据都是代码，不在审阅链里做「模型自评」。
 *
 * 规则分七组，与 7 段报告一一对应：结构、数字（另有 [ReviewNumbers]）、
 * 图表/公式/表格、隐藏内容/批注/修订、规范条款、联网核实。
 */
@Suppress("LargeClass", "TooManyFunctions")
object ReviewChecks {

    private val DIGITS = Regex("""\d+""")
    private val SPACES = Regex("""\s+""")

    private val DATE_PATTERN = Regex("""(?:19|20)\d{2}\s*年|\d{4}[-/.]\d{1,2}[-/.]\d{1,2}""")
    private val VERSION_PATTERN = Regex("""(?i)(?:版本\s*[：:]?\s*[vV]?\d|v\d+(?:\.\d+)+|送审稿|定稿|草案)""")
    private val FORMULA_FUNCTIONS = Regex("""(?i)\b(SUM|AVERAGE|MIN|MAX|COUNT)\s*\(""")

    fun structureFindings(document: ReviewDocument): List<ReviewFinding> {
        if (document.text().isBlank()) {
            return listOf(
                finding(
                    "structure-empty",
                    ReviewSeverity.BLOCKER,
                    ReviewCategory.STRUCTURE,
                    ReviewText.F_EMPTY_DOC_TITLE,
                    null,
                    "材料没有任何可读文本、表格或图表。",
                    "无法开展审阅。",
                    ReviewText.F_EMPTY_DOC_SUGGEST,
                ),
            )
        }
        val findings = mutableListOf<ReviewFinding>()
        val hasTitle = !document.title.isNullOrBlank() || document.headings.any { it.text.isNotBlank() }
        if (!hasTitle) {
            findings.add(
                finding(
                    "structure-title",
                    ReviewSeverity.MINOR,
                    ReviewCategory.STRUCTURE,
                    ReviewText.F_NO_TITLE_TITLE,
                    null,
                    "未发现文档标题或一级标题。",
                    "审阅范围与版本无法快速确认。",
                    ReviewText.F_NO_TITLE_SUGGEST,
                ),
            )
        }
        if (document.headings.isEmpty() && document.paragraphs.size >= 5) {
            findings.add(
                finding(
                    "structure-heading",
                    ReviewSeverity.MAJOR,
                    ReviewCategory.STRUCTURE,
                    ReviewText.F_NO_HEADING_TITLE,
                    document.paragraphs.first().locator,
                    "共 ${document.paragraphs.size} 段正文，但没有章节标题。",
                    "长文缺少层级，手机端难以跳读，审阅者也无法按章节定位。",
                    ReviewText.F_NO_HEADING_SUGGEST,
                ),
            )
        }
        document.paragraphs.filter { it.text.length > 300 }.take(3).forEachIndexed { index, paragraph ->
            findings.add(
                finding(
                    "structure-long-${index + 1}",
                    ReviewSeverity.MINOR,
                    ReviewCategory.STRUCTURE,
                    ReviewText.F_LONG_PARAGRAPH_TITLE,
                    paragraph.locator,
                    "该段 ${paragraph.text.length} 字，超过 300 字建议阈值。",
                    "手机端阅读与语音播报都会吃力。",
                    ReviewText.F_LONG_PARAGRAPH_SUGGEST,
                ),
            )
        }
        val duplicates = document.headings.groupBy { it.text.trim() }.filter { it.value.size > 1 }
        duplicates.keys.take(3).forEachIndexed { index, title ->
            findings.add(
                finding(
                    "structure-dup-${index + 1}",
                    ReviewSeverity.MINOR,
                    ReviewCategory.STRUCTURE,
                    ReviewText.F_DUP_HEADING_TITLE,
                    duplicates.getValue(title).first().locator,
                    "标题「${title.take(40)}」出现 ${duplicates.getValue(title).size} 次。",
                    "同名章节会让交叉引用与目录失效。",
                    ReviewText.F_DUP_HEADING_SUGGEST,
                ),
            )
        }
        return findings
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun chartFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        val dataValues = dataSourceValues(document)
        document.charts.forEachIndexed { index, block ->
            val chart = block.data
            val suffix = index + 1
            if (chart.title.isNullOrBlank()) {
                findings.add(
                    finding(
                        "chart-title-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_NO_TITLE_TITLE,
                        block.locator,
                        "图表 ${suffix} 没有标题。",
                        "读者无法确认指标、维度与期间。",
                        ReviewText.F_CHART_NO_TITLE_SUGGEST,
                    ),
                )
            }
            if (chart.series.isEmpty()) {
                findings.add(
                    finding(
                        "chart-series-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_NO_SERIES_TITLE,
                        block.locator,
                        "图表 ${suffix} 解析不到任何数据系列。",
                        "空图不能作为结论依据。",
                        ReviewText.F_CHART_NO_SERIES_SUGGEST,
                    ),
                )
            } else if (chart.valueCount == 0) {
                findings.add(
                    finding(
                        "chart-values-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_NO_VALUES_TITLE,
                        block.locator,
                        "图表 ${suffix} 的 ${chart.pointCount} 个数据点全部为空值。",
                        "空图不能作为结论依据。",
                        ReviewText.F_CHART_NO_VALUES_SUGGEST,
                    ),
                )
            }
            val min = chart.axisMin
            val max = chart.axisMax
            val values = chart.series.flatMap { series -> series.points.mapNotNull { it.y } }
            if (min != null && max != null && max > min && min > 0.0) {
                val truncated = min > max * 0.05 || (values.isNotEmpty() && values.min() < min)
                if (truncated) {
                    findings.add(
                        finding(
                            "chart-axis-$suffix",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.CHART,
                            ReviewText.F_CHART_TRUNCATED_AXIS_TITLE,
                            block.locator,
                            "纵轴范围 ${fmt(min)}–${fmt(max)}，未从 0 起；数据最小值 ${values.minOrNull()?.let(::fmt) ?: "未知"}。",
                            ReviewText.F_CHART_TRUNCATED_AXIS_IMPACT,
                            ReviewText.F_CHART_TRUNCATED_AXIS_SUGGEST,
                        ),
                    )
                }
            }
            if (chart.sourceNote.isNullOrBlank()) {
                findings.add(
                    finding(
                        "chart-source-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_NO_SOURCE_TITLE,
                        block.locator,
                        "图表 ${suffix} 没有数据来源/统计期说明。",
                        "图表数字无法复核。",
                        ReviewText.F_CHART_NO_SOURCE_SUGGEST,
                    ),
                )
            }
            if (chart.chartType.contains("pie", ignoreCase = true) && chart.pointCount > 8) {
                findings.add(
                    finding(
                        "chart-pie-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_MANY_SLICES_TITLE,
                        block.locator,
                        "饼图含 ${chart.pointCount} 个分类。",
                        "过多扇区难以比较。",
                        ReviewText.F_CHART_MANY_SLICES_SUGGEST,
                    ),
                )
            }
            if (chart.threeD) {
                findings.add(
                    finding(
                        "chart-3d-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_3D_TITLE,
                        block.locator,
                        "图表类型为 ${chart.chartType}，含 3D 视图。",
                        "3D 透视会扭曲面积与角度。",
                        ReviewText.F_CHART_3D_SUGGEST,
                    ),
                )
            }
            val chartValues = chart.series.flatMap { it.points.mapNotNull { p -> p.y } }
            if (chartValues.size >= 3 && chartValues.none { value -> dataValues.any { abs(it - value) <= tolerance(value) } }) {
                findings.add(
                    finding(
                        "chart-untraced-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.CHART,
                        ReviewText.F_CHART_UNTRACED_TITLE,
                        block.locator,
                        "图表 ${chartValues.size} 个数值均未在表格或公式缓存值中找到同值。",
                        ReviewText.F_CHART_UNTRACED_IMPACT,
                        ReviewText.F_CHART_UNTRACED_SUGGEST,
                    ),
                )
            }
        }
        return findings
    }

    @Suppress("CyclomaticComplexMethod")
    fun formulaFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        var uncalculable = 0
        document.formulas.forEachIndexed { index, block ->
            val formula = block.data
            val suffix = index + 1
            if (formula.errorValue != null) {
                findings.add(
                    finding(
                        "formula-error-$suffix",
                        ReviewSeverity.BLOCKER,
                        ReviewCategory.FORMULA,
                        ReviewText.F_FORMULA_ERROR_TITLE,
                        block.locator,
                        "公式 ${formula.expression.take(80)} 返回 ${formula.errorValue}。",
                        ReviewText.F_FORMULA_ERROR_IMPACT,
                        ReviewText.F_FORMULA_ERROR_SUGGEST,
                    ),
                )
            }
            if (formula.spreadsheet && formula.cachedValue.isNullOrBlank()) {
                findings.add(
                    finding(
                        "formula-cache-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.FORMULA,
                        ReviewText.F_FORMULA_NO_CACHE_TITLE,
                        block.locator,
                        "公式 ${formula.expression.take(80)} 没有缓存值。",
                        "审阅者看到空白单元格，无法判断结果。",
                        ReviewText.F_FORMULA_NO_CACHE_SUGGEST,
                    ),
                )
            }
            if (formula.spreadsheet && formula.externalReference) {
                findings.add(
                    finding(
                        "formula-external-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.FORMULA,
                        ReviewText.F_FORMULA_EXTERNAL_TITLE,
                        block.locator,
                        "公式 ${formula.expression.take(80)} 引用外部工作簿。",
                        "外部文件缺失或更新会导致结果漂移。",
                        ReviewText.F_FORMULA_EXTERNAL_SUGGEST,
                    ),
                )
            }
            if (formula.spreadsheet && formula.hiddenReference) {
                findings.add(
                    finding(
                        "formula-hidden-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.FORMULA,
                        ReviewText.F_FORMULA_HIDDEN_REF_TITLE,
                        block.locator,
                        "公式 ${formula.expression.take(80)} 的操作数位于隐藏行/列。",
                        "读者看不到操作数，无法复核计算。",
                        ReviewText.F_FORMULA_HIDDEN_REF_SUGGEST,
                    ),
                )
            }
            val cached = formula.cachedValue?.let { ReviewNumbers.parse(it)?.first }
            if (formula.spreadsheet && !formula.expression.contains("!") && cached != null) {
                val evaluated = FormulaEval.evaluate(formula.expression, formula.cellValues)
                if (evaluated == null) {
                    uncalculable += 1
                } else if (abs(evaluated - cached) > tolerance(cached)) {
                    findings.add(
                        finding(
                            "formula-mismatch-$suffix",
                            ReviewSeverity.BLOCKER,
                            ReviewCategory.FORMULA,
                            ReviewText.F_FORMULA_MISMATCH_TITLE,
                            block.locator,
                            "公式 ${formula.expression.take(80)} 重算 ${fmt(evaluated)}，缓存值 ${fmt(cached)}。",
                            ReviewText.F_FORMULA_MISMATCH_IMPACT,
                            ReviewText.F_FORMULA_MISMATCH_SUGGEST,
                        ),
                    )
                }
            } else if (formula.spreadsheet && cached == null && formula.cachedValue != null && formula.errorValue == null) {
                uncalculable += 1
            }
        }
        if (uncalculable > 0) {
            findings.add(
                finding(
                    "formula-uncalculable",
                    ReviewSeverity.INFO,
                    ReviewCategory.FORMULA,
                    ReviewText.F_FORMULA_UNCALCULABLE_TITLE,
                    null,
                    "有 $uncalculable 个公式超出确定性求值范围（如 IF/VLOOKUP/跨表引用）。",
                    "这些公式未被自动复核，不代表一定有错。",
                    ReviewText.F_FORMULA_UNCALCULABLE_SUGGEST,
                ),
            )
        }
        val mathFormulas = document.formulas.count { !it.data.spreadsheet }
        if (mathFormulas > 0) {
            findings.add(
                finding(
                    "formula-math",
                    ReviewSeverity.INFO,
                    ReviewCategory.FORMULA,
                    "文档含数学公式，未做自动符号复核",
                    null,
                    "共 $mathFormulas 个数学公式（OMML/文本公式）。",
                    "公式的符号、上下标与编号可能影响理解。",
                    "人工复核公式符号、编号与正文引用是否一致。",
                ),
            )
        }
        findings.addAll(formulaConsistencyFindings(document))
        return findings
    }

    private fun formulaConsistencyFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        document.formulas.groupBy { it.data.sheet.orEmpty() }.forEach { (sheet, formulas) ->
            formulas.groupBy { formula -> formula.data.cell.orEmpty().takeWhile { it.isLetter() } }
                .filter { it.value.size >= 3 }
                .forEach { (column, group) ->
                    val patterns = group.map { normalizeFormula(it.data.expression, it.data.cell.orEmpty()) }
                    val common = patterns.groupingBy { it }.eachCount().maxByOrNull { it.value }
                    if (common != null && common.value < patterns.size && common.value >= patterns.size * 0.6) {
                        findings.add(
                            finding(
                                "formula-inconsistent-${sheet.ifBlank { "sheet" }}-$column",
                                ReviewSeverity.MINOR,
                                ReviewCategory.FORMULA,
                                "同一列公式模式不一致",
                                group.first().locator,
                                "工作表「${sheet.ifBlank { "未命名" }}」${column} 列 ${patterns.size} 个公式中有 ${patterns.size - common.value} 个与主流模式不同。",
                                "下拉填充漏行或手工改公式，容易造成口径不一致。",
                                "核对同列公式是否应完全一致；若业务上需要差异，请在表下注明。",
                            ),
                        )
                    }
                }
        }
        return findings
    }

    private fun normalizeFormula(expression: String, cell: String): String {
        val row = DIGITS.find(cell)?.value ?: ""
        var normalized = expression.uppercase()
        if (row.isNotEmpty()) normalized = normalized.replace(row, "#")
        return normalized.replace(SPACES, "")
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun tableFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        document.tables.forEachIndexed { index, table ->
            val suffix = index + 1
            if (table.rows.isEmpty()) {
                findings.add(
                    finding(
                        "table-empty-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_TABLE_EMPTY_TITLE,
                        table.locator,
                        "表格 ${table.name ?: suffix} 没有行。",
                        "空表占篇幅且没有信息量。",
                        ReviewText.F_TABLE_EMPTY_SUGGEST,
                    ),
                )
                return@forEachIndexed
            }
            val header = table.rows.firstOrNull().orEmpty()
            val nonBlankHeader = header.count { it.isNotBlank() }
            if (nonBlankHeader == 0 || (header.size >= 2 && nonBlankHeader == 1)) {
                findings.add(
                    finding(
                        "table-header-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_TABLE_NO_HEADER_TITLE,
                        table.locator,
                        "表格 ${table.name ?: suffix} 首行有效列名为 $nonBlankHeader 个。",
                        "没有表头时，列含义依赖读者猜测。",
                        ReviewText.F_TABLE_NO_HEADER_SUGGEST,
                    ),
                )
            }
            val duplicates = header.filter { it.isNotBlank() }.groupingBy { it }.eachCount().filter { it.value > 1 }
            if (duplicates.isNotEmpty()) {
                findings.add(
                    finding(
                        "table-dup-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_TABLE_DUP_HEADER_TITLE,
                        table.locator,
                        "重复列名：${duplicates.keys.joinToString("、")}。",
                        "同名列表无法区分口径。",
                        ReviewText.F_TABLE_DUP_HEADER_SUGGEST,
                    ),
                )
            }
            table.merges.forEachIndexed { mergeIndex, merge ->
                if (table.merges.drop(mergeIndex + 1).any { other -> intersects(merge, other) }) {
                    findings.add(
                        finding(
                            "table-merge-overlap-$suffix-$mergeIndex",
                            ReviewSeverity.BLOCKER,
                            ReviewCategory.TABLE,
                            ReviewText.F_MERGE_OVERLAP_TITLE,
                            ReviewLocator(part = table.name ?: "表格", sheet = table.locator.sheet, cell = merge.label()),
                            "合并范围 ${merge.label()} 与其他合并区域重叠。",
                            "重叠合并会让复制、筛选、公式引用结果不可预测。",
                            ReviewText.F_MERGE_OVERLAP_SUGGEST,
                        ),
                    )
                }
                if (merge.rowStart < table.headerRows && merge.rowEnd >= table.headerRows) {
                    findings.add(
                        finding(
                            "table-merge-header-$suffix-$mergeIndex",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.TABLE,
                            ReviewText.F_MERGE_HEADER_TITLE,
                            ReviewLocator(part = table.name ?: "表格", sheet = table.locator.sheet, cell = merge.label()),
                            "合并范围 ${merge.label()} 跨越表头（前 ${table.headerRows} 行）与数据区。",
                            "表头与数据混并后，排序/筛选会错位。",
                            ReviewText.F_MERGE_HEADER_SUGGEST,
                        ),
                    )
                }
                val tableArea = max(1, table.rowCount * table.columnCount)
                if (merge.area > 50 || merge.area > tableArea * 0.25) {
                    findings.add(
                        finding(
                            "table-merge-large-$suffix-$mergeIndex",
                            ReviewSeverity.MINOR,
                            ReviewCategory.TABLE,
                            ReviewText.F_MERGE_LARGE_TITLE,
                            ReviewLocator(part = table.name ?: "表格", sheet = table.locator.sheet, cell = merge.label()),
                            "合并范围 ${merge.label()} 覆盖 ${merge.area} 个单元格（表面积 $tableArea）。",
                            "大面积合并会影响排序、筛选与程序读取。",
                            ReviewText.F_MERGE_LARGE_SUGGEST,
                        ),
                    )
                }
            }
            if (table.nonAnchorValues.isNotEmpty()) {
                findings.add(
                    finding(
                        "table-merge-nonanchor-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_MERGE_NON_ANCHOR_TITLE,
                        table.locator,
                        "合并区域内有 ${table.nonAnchorValues.size} 个非锚点值，例如 ${table.nonAnchorValues.take(3).joinToString("、") { (r, c) -> ReviewNumbers.cellName(r, c) }}。",
                        "非锚点值在复制/导出时可能丢失。",
                        ReviewText.F_MERGE_NON_ANCHOR_SUGGEST,
                    ),
                )
            }
            table.hiddenRows.filter { row -> table.rows.getOrNull(row)?.any { it.isNotBlank() } == true }
                .take(1)
                .forEach {
                    findings.add(
                        finding(
                            "table-hidden-rows-$suffix",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.HIDDEN,
                            ReviewText.F_HIDDEN_ROWS_TITLE,
                            table.locator,
                            "表格 ${table.name ?: suffix} 有 ${table.hiddenRows.size} 个隐藏行且包含非空数据。",
                            ReviewText.F_HIDDEN_SHEET_IMPACT,
                            ReviewText.F_HIDDEN_ROWS_SUGGEST,
                        ),
                    )
                }
            table.hiddenColumns.filter { col -> table.rows.any { row -> row.getOrNull(col)?.isNotBlank() == true } }
                .take(1)
                .forEach {
                    findings.add(
                        finding(
                            "table-hidden-cols-$suffix",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.HIDDEN,
                            ReviewText.F_HIDDEN_ROWS_TITLE,
                            table.locator,
                            "表格 ${table.name ?: suffix} 有 ${table.hiddenColumns.size} 个隐藏列且包含非空数据。",
                            ReviewText.F_HIDDEN_SHEET_IMPACT,
                            ReviewText.F_HIDDEN_ROWS_SUGGEST,
                        ),
                    )
                }
        }
        return findings
    }

    fun hiddenFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        document.hidden.forEachIndexed { index, hidden ->
            val (title, severity, suggestion) = when (hidden.kind.lowercase()) {
                "sheet", "worksheet" -> Triple(ReviewText.F_HIDDEN_SHEET_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_SHEET_SUGGEST)
                "slide" -> Triple(ReviewText.F_HIDDEN_SLIDE_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_SLIDE_SUGGEST)
                "text" -> Triple(ReviewText.F_HIDDEN_TEXT_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_TEXT_SUGGEST)
                else -> Triple(ReviewText.F_HIDDEN_ROWS_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_ROWS_SUGGEST)
            }
            findings.add(
                finding(
                    "hidden-${index + 1}",
                    severity,
                    ReviewCategory.HIDDEN,
                    title,
                    hidden.locator,
                    hidden.detail,
                    "隐藏内容可能承载未披露的数据或口径。",
                    suggestion,
                ),
            )
        }
        return findings
    }

    fun commentRevisionFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        val openComments = document.comments.filter { !it.resolved }
        if (openComments.isNotEmpty()) {
            findings.add(
                finding(
                    "comment-open",
                    ReviewSeverity.MAJOR,
                    ReviewCategory.COMMENT,
                    ReviewText.F_COMMENT_OPEN_TITLE,
                    openComments.first().locator,
                    "共 ${openComments.size} 条未解决批注；例如「${openComments.first().text.take(80)}」（${openComments.first().author ?: "未知作者"}）。",
                    ReviewText.F_COMMENT_OPEN_IMPACT,
                    ReviewText.F_COMMENT_OPEN_SUGGEST,
                ),
            )
        }
        if (document.revisions.isNotEmpty()) {
            val kinds = document.revisions.groupingBy { it.kind }.eachCount().entries.joinToString("、") { "${it.key} ${it.value}" }
            findings.add(
                finding(
                    "revision-pending",
                    ReviewSeverity.BLOCKER,
                    ReviewCategory.REVISION,
                    ReviewText.F_REVISION_PENDING_TITLE,
                    document.revisions.first().locator,
                    "共 ${document.revisions.size} 处修订（$kinds），作者：${document.revisions.mapNotNull { it.author }.distinct().take(5).joinToString("、").ifBlank { "未知" }}。",
                    ReviewText.F_REVISION_PENDING_IMPACT,
                    ReviewText.F_REVISION_PENDING_SUGGEST,
                ),
            )
        }
        return findings
    }

    fun standardFindings(
        document: ReviewDocument,
        standard: ReviewStandard,
        numbers: NumberAnalysis,
        webChecks: List<WebCheck>,
    ): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        standard.clauses.forEach { clause ->
            val satisfied = StandardEvaluator.satisfied(document, clause, numbers, webChecks)
            if (!satisfied) {
                findings.add(
                    finding(
                        "standard-${clause.id}",
                        clause.severity,
                        ReviewCategory.STANDARD,
                        "${ReviewText.F_STANDARD_TITLE_PREFIX}：${clause.title}",
                        null,
                        "${clause.id} 要求：${clause.requirement}",
                        "该条款未满足会影响材料的可交付性。",
                        "按条款补齐：${clause.requirement}",
                        standardClause = "${clause.id} ${clause.title}",
                    ),
                )
            }
        }
        return findings
    }

    fun webFindings(checks: List<WebCheck>): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        checks.forEachIndexed { index, check ->
            if (!check.reachable) {
                findings.add(
                    finding(
                        "web-broken-$index",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.WEB,
                        ReviewText.F_LINK_BROKEN_TITLE,
                        null,
                        "${check.url} ${check.status?.let { "HTTP $it" } ?: "无法访问"}${check.note?.let { "：$it" } ?: ""}",
                        ReviewText.F_LINK_BROKEN_IMPACT,
                        ReviewText.F_LINK_BROKEN_SUGGEST,
                        sources = listOf(check.url),
                    ),
                )
            } else if (check.title.isNullOrBlank()) {
                findings.add(
                    finding(
                        "web-unverified-$index",
                        ReviewSeverity.INFO,
                        ReviewCategory.WEB,
                        ReviewText.F_LINK_UNVERIFIED_TITLE,
                        null,
                        "${check.url} 可访问，但没有读到页面标题。",
                        "无法确认链接内容与引用结论一致。",
                        ReviewText.F_LINK_UNVERIFIED_SUGGEST,
                        sources = listOf(check.url),
                    ),
                )
            }
        }
        return findings
    }

    private fun dataSourceValues(document: ReviewDocument): List<Double> = buildList {
        document.tables.forEach { table ->
            val header = table.rows.firstOrNull().orEmpty()
            table.rows.forEach { row ->
                row.forEachIndexed { col, cell ->
                    ReviewNumbers.tableValue(cell, header.getOrNull(col).orEmpty())?.let { add(it) }
                }
            }
        }
        document.formulas.forEach { formula ->
            formula.data.cachedValue?.let { ReviewNumbers.parse(it)?.first }?.let { add(it) }
        }
    }

    private fun intersects(a: MergedRange, b: MergedRange): Boolean =
        a.rowStart <= b.rowEnd && b.rowStart <= a.rowEnd && a.colStart <= b.colEnd && b.colStart <= a.colEnd

    private fun tolerance(value: Double): Double = max(0.01, abs(value) * 1e-6)

    private fun fmt(value: Double): String = if (abs(value - value.toLong()) < 1e-9) value.toLong().toString() else "%.2f".format(value)

    @Suppress("LongParameterList")
    private fun finding(
        id: String,
        severity: ReviewSeverity,
        category: ReviewCategory,
        title: String,
        locator: ReviewLocator?,
        evidence: String,
        impact: String,
        suggestion: String,
        standardClause: String? = null,
        sources: List<String> = emptyList(),
    ) = ReviewFinding(
        id = id,
        severity = severity,
        category = category,
        title = title,
        locator = locator,
        evidence = evidence,
        impact = impact,
        suggestion = suggestion,
        standardClause = standardClause,
        sources = sources,
    )
}
