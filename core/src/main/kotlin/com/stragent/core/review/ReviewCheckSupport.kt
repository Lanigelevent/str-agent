package com.stragent.core.review

import kotlin.math.abs
import kotlin.math.max

/**
 * 审阅规则共享构造器与工具（R-05 从 [ReviewChecks] 拆出）：
 * finding 统一构造、公式一致性、图表数据源、几何/格式化。
 */
internal object ReviewCheckSupport {

    private val DIGITS = Regex("""\d+""")
    private val SPACES = Regex("""\s+""")

    internal fun formulaConsistencyFindings(document: ReviewDocument): List<ReviewFinding> {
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

    internal fun normalizeFormula(expression: String, cell: String): String {
        val row = DIGITS.find(cell)?.value ?: ""
        var normalized = expression.uppercase()
        if (row.isNotEmpty()) normalized = normalized.replace(row, "#")
        return normalized.replace(SPACES, "")
    }

    internal fun dataSourceValues(document: ReviewDocument): List<Double> = buildList {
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

    internal fun intersects(a: MergedRange, b: MergedRange): Boolean =
        a.rowStart <= b.rowEnd && b.rowStart <= a.rowEnd && a.colStart <= b.colEnd && b.colStart <= a.colEnd

    internal fun tolerance(value: Double): Double = max(0.01, abs(value) * 1e-6)

    internal fun fmt(value: Double): String = if (abs(value - value.toLong()) < 1e-9) value.toLong().toString() else "%.2f".format(value)

    @Suppress("LongParameterList")
    internal fun finding(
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
