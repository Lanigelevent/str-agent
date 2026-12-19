package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReviewCoreTest {

    private fun locator() = ReviewLocator(part = "正文", paragraph = 1)

    private fun doc(blocks: List<ReviewBlock>, title: String? = "测试方案"): ReviewDocument = ReviewDocument(
        source = ReviewSource("test.docx", ReviewFormat.DOCX),
        title = title,
        blocks = blocks,
    )

    @Test
    fun `数字归一——千分位、中文单位与百分比`() {
        assertEquals(1500.0, ReviewNumbers.parse("1,500")!!.first, 1e-9)
        assertEquals(15000.0, ReviewNumbers.parse("1.5 万元")!!.first, 1e-9)
        assertEquals(0.5, ReviewNumbers.parse("50%")!!.first, 1e-9)
        assertEquals(100_000_000.0, ReviewNumbers.parse("1 亿元")!!.first, 1e-9)
    }

    @Test
    fun `结构性数字不进入溯源分母`() {
        assertTrue(ReviewNumbers.isStructural("2024", "2024 年经营计划"))
        assertTrue(ReviewNumbers.isStructural("3", "第 3 章 方案"))
        assertTrue(ReviewNumbers.isStructural("2", "2. 项目背景"))
        assertTrue(!ReviewNumbers.isStructural("999", "销售额 999 万元"))
        // 日期串里的数字不应把同一句的其他数字也带上「结构性」豁免
        assertTrue(!ReviewNumbers.isStructural("999", "2024-01-02 销售额 999 万元"))
    }

    @Test
    fun `正文数字能从表格溯源，找不到的报未溯源`() {
        val table = ReviewBlock.Table(
            locator = ReviewLocator(part = "表格", sheet = "Sheet1"),
            name = "区域销售",
            rows = listOf(listOf("区域", "销售额（万元）"), listOf("华东", "100")),
        )
        val ok = ReviewBlock.Paragraph(locator(), "华东销售额 100 万元。")
        val bad = ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = 2), "华南销售额 999 万元。")
        val analysis = ReviewNumbers.analyze(doc(listOf(table, ok, bad)))
        assertEquals(1, analysis.traced.size, "应有一条已溯源：${analysis.traces}")
        assertEquals(1, analysis.untraced.size, "应有一条未溯源：${analysis.traces}")
        assertTrue(analysis.findings.any { it.title == ReviewText.F_NUMBER_UNTRACED_TITLE })
    }

    @Test
    fun `百分比与表格百分数互认`() {
        val table = ReviewBlock.Table(
            locator = ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(listOf("区域", "占比"), listOf("华东", "50"), listOf("华南", "50")),
        )
        val paragraph = ReviewBlock.Paragraph(locator(), "华东占比 50%。")
        val analysis = ReviewNumbers.analyze(doc(listOf(table, paragraph)))
        assertEquals(1, analysis.traced.size, "50% 应匹配表格中的 50：${analysis.traces}")
    }

    @Test
    fun `合计行与明细不一致会报重要问题`() {
        val table = ReviewBlock.Table(
            locator = ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(
                listOf("项目", "金额"),
                listOf("A", "10"),
                listOf("B", "20"),
                listOf("合计", "40"),
            ),
        )
        val analysis = ReviewNumbers.analyze(doc(listOf(table)))
        assertTrue(
            analysis.findings.any { it.title == ReviewText.F_TOTAL_MISMATCH_TITLE },
            "应报合计不一致：${analysis.findings.map { it.title }}",
        )
    }

    @Test
    fun `占比列不闭合会报建议问题`() {
        val table = ReviewBlock.Table(
            locator = ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(listOf("区域", "占比"), listOf("华东", "0.4"), listOf("华南", "0.4")),
        )
        val analysis = ReviewNumbers.analyze(doc(listOf(table)))
        assertTrue(analysis.findings.any { it.title == ReviewText.F_PERCENT_SUM_TITLE })
    }

    @Test
    fun `公式求值覆盖四则运算与区域聚合`() {
        val cells = mapOf("B2" to 10.0, "B3" to 20.0, "B4" to 30.0, "C2" to 2.0)
        assertEquals(60.0, FormulaEval.evaluate("=SUM(B2:B4)", cells)!!, 1e-9)
        assertEquals(20.0, FormulaEval.evaluate("=AVERAGE(B2:B4)", cells)!!, 1e-9)
        assertEquals(20.0, FormulaEval.evaluate("=B2*C2", cells)!!, 1e-9)
        assertEquals(null, FormulaEval.evaluate("=IF(B2>0,1,0)", cells))
    }

    @Test
    fun `公式缓存不一致与错误值分别报阻断`() {
        val blocks = listOf(
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "Sheet1", cell = "B5"),
                FormulaData("=SUM(B2:B4)", cachedValue = "99", cell = "B5", sheet = "Sheet1",
                    cellValues = mapOf("B2" to 10.0, "B3" to 20.0, "B4" to 30.0)),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "Sheet1", cell = "C5"),
                FormulaData("=B5/B6", cachedValue = "#DIV/0!", cell = "C5", sheet = "Sheet1"),
            ),
        )
        val outcome = ReviewEngine().review(doc(blocks))
        assertTrue(outcome.findings.any { it.title == ReviewText.F_FORMULA_MISMATCH_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_FORMULA_ERROR_TITLE })
    }

    @Test
    fun `图表截断纵轴、合并重叠、隐藏表与未解决批注都进入发现`() {
        val table = ReviewBlock.Table(
            locator = ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(listOf("A", "B"), listOf("1", "2")),
            merges = listOf(MergedRange(0, 1, 0, 1), MergedRange(1, 1, 1, 1)),
        )
        val chart = ReviewBlock.Chart(
            ReviewLocator(part = "图表", chart = "chart1"),
            ChartData(
                title = "销售额",
                chartType = "bar",
                series = listOf(ChartSeries("华东", listOf(ChartPoint("1月", 60.0), ChartPoint("2月", 80.0)))),
                axisMin = 50.0,
                axisMax = 100.0,
            ),
        )
        val blocks = listOf(
            table,
            chart,
            ReviewBlock.Hidden(ReviewLocator(part = "工作簿"), "sheet", "隐藏工作表「原始数据」含 12 个非空单元格"),
            ReviewBlock.Comment(ReviewLocator(part = "批注"), "张三", "这里口径不对", resolved = false),
            ReviewBlock.Revision(ReviewLocator(part = "修订"), "insert", "李四", "新增一段"),
        )
        val outcome = ReviewEngine().review(doc(blocks))
        assertTrue(outcome.findings.any { it.title == ReviewText.F_CHART_TRUNCATED_AXIS_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_MERGE_OVERLAP_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_HIDDEN_SHEET_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_COMMENT_OPEN_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_REVISION_PENDING_TITLE })
    }

    @Test
    fun `报告固定七段且结论随阻断问题升级`() {
        val blocks = listOf(
            ReviewBlock.Revision(ReviewLocator(part = "修订"), "insert", "李四", "新增一段"),
        )
        val outcome = ReviewEngine().review(doc(blocks), ReviewStandards.GENERAL)
        assertEquals(7, outcome.report.sections.size)
        assertEquals(ReviewText.SECTION_TITLES, outcome.report.sections.map { it.title })
        assertEquals(ReviewSeverity.BLOCKER, outcome.report.riskLevel)
        val md = outcome.report.markdown()
        assertTrue(md.contains("## 1. 审阅范围与材料清单"))
        assertTrue(md.contains("## 7. 规范对照、联网核实与修订清单"))
    }

    @Test
    fun `规范条款未满足会带条款编号`() {
        val outcome = ReviewEngine().review(
            doc(listOf(ReviewBlock.Paragraph(locator(), "这里只有一段正文。")), title = null),
            ReviewStandards.FINANCE,
        )
        val standardFindings = outcome.findings.filter { it.category == ReviewCategory.STANDARD }
        assertTrue(standardFindings.isNotEmpty())
        assertTrue(standardFindings.all { it.standardClause != null })
        assertTrue(standardFindings.any { it.standardClause!!.startsWith("F-") })
    }
}
