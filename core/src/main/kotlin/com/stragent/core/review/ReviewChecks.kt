package com.stragent.core.review

import kotlin.math.abs
import kotlin.math.max

/**
 * 确定性审阅规则 —— 所有判据都是代码，不在审阅链里做「模型自评」。
 *
 * 规则分七组，与 7 段报告一一对应：结构、数字（另有 [ReviewNumbers]）、
 * 图表/公式/表格、隐藏内容/批注/修订、规范条款、联网核实。
 */
object ReviewChecks {


    private val DATE_PATTERN = Regex("""(?:19|20)\d{2}\s*年|\d{4}[-/.]\d{1,2}[-/.]\d{1,2}""")
    private val VERSION_PATTERN = Regex("""(?i)(?:版本\s*[：:]?\s*[vV]?\d|v\d+(?:\.\d+)+|送审稿|定稿|草案)""")
    private val FORMULA_FUNCTIONS = Regex("""(?i)\b(SUM|AVERAGE|MIN|MAX|COUNT)\s*\(""")

    fun structureFindings(document: ReviewDocument): List<ReviewFinding> {
        if (document.text().isBlank()) {
            return listOf(
                ReviewCheckSupport.finding(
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
                ReviewCheckSupport.finding(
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
                ReviewCheckSupport.finding(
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
                ReviewCheckSupport.finding(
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
                ReviewCheckSupport.finding(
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
        val dataValues = ReviewCheckSupport.dataSourceValues(document)
        document.charts.forEachIndexed { index, block ->
            val chart = block.data
            val suffix = index + 1
            if (chart.title.isNullOrBlank()) {
                findings.add(
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                        ReviewCheckSupport.finding(
                            "chart-axis-$suffix",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.CHART,
                            ReviewText.F_CHART_TRUNCATED_AXIS_TITLE,
                            block.locator,
                            "纵轴范围 ${ReviewCheckSupport.fmt(min)}–${ReviewCheckSupport.fmt(max)}，未从 0 起；数据最小值 ${values.minOrNull()?.let(ReviewCheckSupport::fmt) ?: "未知"}。",
                            ReviewText.F_CHART_TRUNCATED_AXIS_IMPACT,
                            ReviewText.F_CHART_TRUNCATED_AXIS_SUGGEST,
                        ),
                    )
                }
            }
            if (chart.sourceNote.isNullOrBlank()) {
                findings.add(
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
            if (chartValues.size >= 3 && chartValues.none { value -> dataValues.any { abs(it - value) <= ReviewCheckSupport.tolerance(value) } }) {
                findings.add(
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                    ReviewCheckSupport.finding(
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
                } else if (abs(evaluated - cached) > ReviewCheckSupport.tolerance(cached)) {
                    findings.add(
                        ReviewCheckSupport.finding(
                            "formula-mismatch-$suffix",
                            ReviewSeverity.BLOCKER,
                            ReviewCategory.FORMULA,
                            ReviewText.F_FORMULA_MISMATCH_TITLE,
                            block.locator,
                            "公式 ${formula.expression.take(80)} 重算 ${ReviewCheckSupport.fmt(evaluated)}，缓存值 ${ReviewCheckSupport.fmt(cached)}。",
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
                ReviewCheckSupport.finding(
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
                ReviewCheckSupport.finding(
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
        findings.addAll(ReviewCheckSupport.formulaConsistencyFindings(document))
        return findings
    }


    fun tableFindings(document: ReviewDocument): List<ReviewFinding> = ReviewChecksContent.tableFindings(document)

    fun hiddenFindings(document: ReviewDocument): List<ReviewFinding> = ReviewChecksContent.hiddenFindings(document)

    fun commentRevisionFindings(document: ReviewDocument): List<ReviewFinding> =
        ReviewChecksContent.commentRevisionFindings(document)

    fun standardFindings(
        document: ReviewDocument,
        standard: ReviewStandard,
        numbers: NumberAnalysis,
        webChecks: List<WebCheck>,
    ): List<ReviewFinding> = ReviewChecksContent.standardFindings(document, standard, numbers, webChecks)

    fun webFindings(checks: List<WebCheck>): List<ReviewFinding> = ReviewChecksContent.webFindings(checks)
}
