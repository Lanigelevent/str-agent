package com.stragent.core.review

/**
 * 7 段审阅报告生成器。
 *
 * 固定章节顺序（不随材料格式变化）：
 *   1 范围与材料 / 2 结论与风险 / 3 结构与表达 / 4 数字溯源 /
 *   5 图表公式表格 / 6 隐藏内容批注修订 / 7 规范对照与修订清单。
 *
 * 报告只陈述「发现了什么、在哪、为什么重要、怎么改」，不替用户做最终决策；
 * 未开启联网时明确写「未核实」，不把静态链接清单冒充已核实。
 */
object ReviewReportBuilder {

    /** R-14：报告正文的 findings 展示上限；完整清单仍由 JSON 输出。 */
    const val REPORT_FINDINGS_LIMIT = 100

    fun build(
        document: ReviewDocument,
        findings: List<ReviewFinding>,
        numbers: NumberAnalysis,
        standard: ReviewStandard,
        webChecks: List<WebCheck>,
        webEnabled: Boolean,
    ): ReviewReport {
        val sorted = findings.sortedWith(compareBy({ it.severity.rank }, { it.id }))
        // R-14：报告正文只展示前 100 条，完整清单仍在 outcome.findings（JSON 上限 300）。
        val reported = sorted.take(REPORT_FINDINGS_LIMIT)
        val blockers = sorted.count { it.severity == ReviewSeverity.BLOCKER }
        val majors = sorted.count { it.severity == ReviewSeverity.MAJOR }
        val verdict = when {
            blockers > 0 -> ReviewText.VERDICT_BLOCK
            majors > 0 -> ReviewText.VERDICT_REVISE
            else -> ReviewText.VERDICT_PASS
        }
        val risk = when {
            blockers > 0 -> ReviewSeverity.BLOCKER
            majors > 0 -> ReviewSeverity.MAJOR
            else -> ReviewSeverity.MINOR
        }

        val sections = listOf(
            ReviewSection(ReviewText.SECTION_TITLES[0], scopeBody(document, standard)),
            ReviewSection(
                ReviewText.SECTION_TITLES[1],
                summaryBody(document, sorted, reported, standard, verdict),
            ),
            ReviewSection(ReviewText.SECTION_TITLES[2], structureBody(document, reported)),
            ReviewSection(ReviewText.SECTION_TITLES[3], numberBody(document, numbers, reported)),
            ReviewSection(ReviewText.SECTION_TITLES[4], chartFormulaTableBody(document, reported)),
            ReviewSection(ReviewText.SECTION_TITLES[5], hiddenBody(document, reported)),
            ReviewSection(ReviewText.SECTION_TITLES[6], standardWebBody(document, reported, standard, numbers, webChecks, webEnabled)),
        )
        return ReviewReport(ReviewText.REPORT_TITLE, verdict, risk, sections)
    }

    private fun scopeBody(document: ReviewDocument, standard: ReviewStandard): String = buildString {
        append(ReviewText.sourceLine(document)).append("\n\n")
        append(ReviewText.countsLine(document)).append("\n\n")
        append(ReviewText.coverageLine(document)).append("\n\n")
        append("- 规范档案：").append(standard.name).append("（").append(standard.id).append("）\n")
        append("- 审阅方式：确定性规则 + 静态解析；未做人工签批。")
    }

    private fun summaryBody(
        document: ReviewDocument,
        findings: List<ReviewFinding>,
        reported: List<ReviewFinding>,
        standard: ReviewStandard,
        verdict: String,
    ): String = buildString {
        append("**").append(verdict).append("**\n\n")
        append("- 阻断 ").append(findings.count { it.severity == ReviewSeverity.BLOCKER })
        append("；重要 ").append(findings.count { it.severity == ReviewSeverity.MAJOR })
        append("；建议 ").append(findings.count { it.severity == ReviewSeverity.MINOR })
        append("；提示 ").append(findings.count { it.severity == ReviewSeverity.INFO }).append("\n")
        append("- 规范档案：").append(standard.name).append("\n\n")
        if (findings.size > reported.size) {
            append("- 报告正文仅列前 ").append(reported.size).append(" 条（共 ")
            append(findings.size).append(" 条）；完整清单见结构化 findings.\n")
        }
        val top = findings.take(5)
        if (top.isEmpty()) {
            append(ReviewText.NO_ITEMS)
        } else {
            append("**优先处理：**\n")
            top.forEachIndexed { index, finding ->
                append("- [").append(finding.severity.label).append("] ").append(finding.title)
                finding.locator?.let { append("（").append(it.label()).append("）") }
                append('\n')
            }
        }
    }

    private fun structureBody(document: ReviewDocument, findings: List<ReviewFinding>): String = buildString {
        append("- 标题 ").append(document.headings.size).append(" 个；正文 ").append(document.paragraphs.size).append(" 段。\n")
        if (document.headings.isNotEmpty()) {
            append("- 章节：").append(document.headings.take(12).joinToString(" / ") { it.text.take(30) }).append("\n")
        }
        append('\n')
        append(findingsBlock(findings.filter { it.category == ReviewCategory.STRUCTURE }))
    }

    private fun numberBody(document: ReviewDocument, numbers: NumberAnalysis, findings: List<ReviewFinding>): String = buildString {
        append("- 正文数字 ").append(numbers.traces.size).append(" 处：已溯源 ")
        append(numbers.traced.size).append("，未溯源 ").append(numbers.untraced.size)
        append("，结构性 ").append(numbers.structural.size).append("。\n")
        append("- ").append(ReviewText.F_NUMBER_STRUCTURAL).append("\n\n")
        if (numbers.untraced.isNotEmpty()) {
            append("**未溯源数字（前 20 条）：**\n")
            numbers.untraced.take(20).forEach { trace ->
                append("- 「").append(trace.occurrence.raw).append("」")
                append("（").append(trace.occurrence.locator.label()).append("）")
                append("：").append(trace.occurrence.context.take(70)).append('\n')
            }
            append('\n')
        }
        append(findingsBlock(findings.filter { it.category == ReviewCategory.NUMBER }))
        if (document.tables.isNotEmpty()) {
            append("\n- 已解析表格 ").append(document.tables.size).append(" 张，参与数字比对。\n")
        }
    }

    private fun chartFormulaTableBody(document: ReviewDocument, findings: List<ReviewFinding>): String = buildString {
        append("- 图表 ").append(document.charts.size).append("；公式 ").append(document.formulas.size)
        append("；表格 ").append(document.tables.size).append("。\n\n")
        append(findingsBlock(findings.filter { it.category in setOf(ReviewCategory.CHART, ReviewCategory.FORMULA, ReviewCategory.TABLE) }))
    }

    private fun hiddenBody(document: ReviewDocument, findings: List<ReviewFinding>): String = buildString {
        append("- 批注 ").append(document.comments.size).append(" 条（未解决 ")
        append(document.comments.count { !it.resolved }).append("）；修订 ").append(document.revisions.size)
        append(" 处；隐藏项 ").append(document.hidden.size).append(" 个。\n\n")
        append(findingsBlock(findings.filter { it.category in setOf(ReviewCategory.HIDDEN, ReviewCategory.COMMENT, ReviewCategory.REVISION) }))
    }

    private fun standardWebBody(
        document: ReviewDocument,
        findings: List<ReviewFinding>,
        standard: ReviewStandard,
        numbers: NumberAnalysis,
        webChecks: List<WebCheck>,
        webEnabled: Boolean,
    ): String = buildString {
        append("**规范对照：**\n")
        standard.clauses.forEach { clause ->
            append(ReviewText.standardLine(clause, StandardEvaluator.satisfied(document, clause, numbers, webChecks))).append('\n')
        }
        append('\n')
        append("**联网核实：**\n")
        when {
            !webEnabled -> append("- ").append(ReviewText.WEB_NOT_ENABLED).append('\n')
            webChecks.isEmpty() -> append("- ").append(ReviewText.WEB_NO_LINKS).append('\n')
            else -> webChecks.forEach { append(ReviewText.webLine(it)).append('\n') }
        }
        append('\n')
        val actions = findings.filter { it.severity != ReviewSeverity.INFO }.take(10)
        if (actions.isEmpty()) {
            append("**修订清单：**").append(ReviewText.NO_ITEMS)
        } else {
            append("**修订清单（按优先级）：**\n")
            actions.forEachIndexed { index, finding -> append(ReviewText.actionLine(finding, index + 1)).append('\n') }
        }
        if (findings.any { it.category == ReviewCategory.STANDARD }) {
            append("\n")
            append(findingsBlock(findings.filter { it.category == ReviewCategory.STANDARD }))
        }
        if (findings.any { it.category == ReviewCategory.WEB }) {
            append("\n")
            append(findingsBlock(findings.filter { it.category == ReviewCategory.WEB }))
        }
    }

    private fun findingsBlock(findings: List<ReviewFinding>): String {
        if (findings.isEmpty()) return ReviewText.NO_ITEMS
        return findings.mapIndexed { index, finding ->
            ReviewText.findingLine(finding, index + 1)
        }.joinToString("\n")
    }
}
