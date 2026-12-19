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

    @Test
    @Suppress("LongMethod")
    fun `空白标题长段落重复标题与图表公式表格边界都会产出发现`() {
        val long = "长".repeat(301)
        val emptyTable = ReviewBlock.Table(ReviewLocator(part = "表格", sheet = "Sheet1"), name = "空表")
        val blankHeader = ReviewBlock.Table(
            ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(listOf("", ""), listOf("1", "2")),
        )
        val dupHeader = ReviewBlock.Table(
            ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(listOf("金额", "金额"), listOf("1", "2")),
        )
        val richTable = ReviewBlock.Table(
            ReviewLocator(part = "表格", sheet = "Sheet1"),
            rows = listOf(
                listOf("A", "B", "C", "D"),
                listOf("1", "2", "3", "4"),
                listOf("5", "6", "7", "8"),
                listOf("9", "10", "11", "12"),
            ),
            merges = listOf(
                MergedRange(0, 1, 0, 1),
                MergedRange(1, 2, 1, 2),
                MergedRange(0, 3, 2, 3),
            ),
            nonAnchorValues = listOf(1 to 1),
            hiddenRows = setOf(2),
            hiddenColumns = setOf(3),
        )
        val series9 = listOf(
            ChartSeries("A", (1..9).map { ChartPoint("$it", it.toDouble()) }),
        )
        val blocks = listOf(
            ReviewBlock.Heading(ReviewLocator(part = "正文", paragraph = 1), 1, "重复标题"),
            ReviewBlock.Heading(ReviewLocator(part = "正文", paragraph = 2), 1, "重复标题"),
            ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = 3), long),
            ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = 4), "正文数字 12345 元。"),
            ReviewBlock.Chart(
                ReviewLocator(part = "图表", chart = "chart1"),
                ChartData(),
            ),
            ReviewBlock.Chart(
                ReviewLocator(part = "图表", chart = "chart2"),
                ChartData(title = "空值", series = listOf(ChartSeries("A", listOf(ChartPoint("1", null))))),
            ),
            ReviewBlock.Chart(
                ReviewLocator(part = "图表", chart = "chart3"),
                ChartData(
                    title = "饼图", chartType = "pie", series = series9,
                    axisMin = 50.0, axisMax = 100.0, threeD = true,
                ),
            ),
            ReviewBlock.Chart(
                ReviewLocator(part = "图表", chart = "chart4"),
                ChartData(
                    title = "未溯源", series = listOf(ChartSeries("A", listOf(7.0, 8.0, 9.0).mapIndexed { i, v -> ChartPoint("$i", v) })),
                    sourceNote = "来源：测试",
                ),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "B1"),
                FormulaData("=A1+1", cachedValue = "#REF!", cell = "B1", sheet = "S"),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "B2"),
                FormulaData("=A2+1", cachedValue = null, cell = "B2", sheet = "S"),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "B3"),
                FormulaData("=[1]Sheet1!A1", cachedValue = "3", cell = "B3", sheet = "S", externalReference = true),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "B4"),
                FormulaData("=A4+1", cachedValue = "5", cell = "B4", sheet = "S", hiddenReference = true),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "B5"),
                FormulaData("=SUM(A1:A2)", cachedValue = "99", cell = "B5", sheet = "S",
                    cellValues = mapOf("A1" to 1.0, "A2" to 2.0)),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "B6"),
                FormulaData("=IF(A1>0,1,0)", cachedValue = "1", cell = "B6", sheet = "S"),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "C1"),
                FormulaData("=A1+1", cachedValue = "2", cell = "C1", sheet = "S", cellValues = mapOf("A1" to 1.0)),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "C2"),
                FormulaData("=A2+1", cachedValue = "3", cell = "C2", sheet = "S", cellValues = mapOf("A2" to 2.0)),
            ),
            ReviewBlock.Formula(
                ReviewLocator(part = "工作表", sheet = "S", cell = "C3"),
                FormulaData("=A3*2", cachedValue = "6", cell = "C3", sheet = "S", cellValues = mapOf("A3" to 3.0)),
            ),
            emptyTable, blankHeader, dupHeader, richTable,
            ReviewBlock.Hidden(ReviewLocator(part = "工作簿"), "sheet", "隐藏工作表"),
            ReviewBlock.Hidden(ReviewLocator(part = "演示"), "slide", "隐藏幻灯片"),
            ReviewBlock.Hidden(ReviewLocator(part = "正文"), "text", "隐藏文字"),
            ReviewBlock.Hidden(ReviewLocator(part = "表格"), "row", "隐藏行"),
            ReviewBlock.Comment(ReviewLocator(part = "批注"), "张三", "未解决", resolved = false),
            ReviewBlock.Comment(ReviewLocator(part = "批注"), "李四", "已解决", resolved = true),
            ReviewBlock.Revision(ReviewLocator(part = "修订"), "insert", "王五", "新增"),
            ReviewBlock.Link(ReviewLocator(part = "链接"), "http://example.com/a", "示例"),
        )
        val web = listOf(
            WebCheck("http://example.com/a", reachable = false, status = 500, note = "server error"),
            WebCheck("http://example.com/b", reachable = true, title = null),
        )
        val outcome = ReviewEngine().review(
            doc(blocks, title = null),
            ReviewStandards.RESEARCH,
            web,
            webEnabled = true,
        )
        val categories = outcome.findings.map { it.category }.toSet()
        assertTrue(ReviewCategory.STRUCTURE in categories)
        assertTrue(ReviewCategory.CHART in categories)
        assertTrue(ReviewCategory.FORMULA in categories)
        assertTrue(ReviewCategory.TABLE in categories)
        assertTrue(ReviewCategory.HIDDEN in categories)
        assertTrue(ReviewCategory.COMMENT in categories)
        assertTrue(ReviewCategory.REVISION in categories)
        assertTrue(ReviewCategory.WEB in categories)
        assertTrue(ReviewCategory.STANDARD in categories)
        assertTrue(outcome.findings.any { it.title == ReviewText.F_MERGE_OVERLAP_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_CHART_TRUNCATED_AXIS_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_FORMULA_MISMATCH_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_HIDDEN_SLIDE_TITLE })
        assertTrue(outcome.findings.any { it.title == ReviewText.F_LINK_BROKEN_TITLE })
        assertEquals(7, outcome.report.sections.size)
    }

    @Test
    fun `空文档直接阻断`() {
        val outcome = ReviewEngine().review(doc(emptyList(), title = null))
        assertTrue(outcome.findings.any { it.title == ReviewText.F_EMPTY_DOC_TITLE })
        assertEquals(ReviewSeverity.BLOCKER, outcome.report.riskLevel)
    }
}
