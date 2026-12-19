package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R-07：模型文本视图与报告行格式覆盖所有块类型。 */
class ReviewModelCoverageTest {

    private val document = ReviewDocument(
        source = ReviewSource("材料", ReviewFormat.DOCX, uri = "file:///m.docx", bytes = 10, sha256 = "sha256:x"),
        title = "标题",
        author = "作者",
        createdAt = "2026-01-01",
        modifiedAt = "2026-01-02",
        pageCount = 1,
        sheetCount = 1,
        slideCount = 1,
        warnings = listOf("警告"),
        blocks = listOf(
            ReviewBlock.Heading(ReviewLocator(paragraph = 1), 1, "标题"),
            ReviewBlock.Paragraph(ReviewLocator(paragraph = 2), "正文 100 万元"),
            ReviewBlock.Table(
                ReviewLocator(part = "表格", sheet = "Sheet1"),
                name = "表",
                rows = listOf(listOf("区域", "金额"), listOf("华东", "100")),
                merges = listOf(MergedRange(1, 1, 0, 1)),
                hiddenRows = setOf(1),
                hiddenColumns = setOf(0),
                nonAnchorValues = listOf(1 to 1),
            ),
            ReviewBlock.Chart(
                ReviewLocator(part = "图表", chart = "图1"),
                ChartData(title = "图", series = listOf(ChartSeries("s", listOf(ChartPoint("x", 1.0))))),
            ),
            ReviewBlock.Formula(ReviewLocator(part = "公式", cell = "B2"), FormulaData("=SUM(B1:B1)", "1")),
            ReviewBlock.Image(ReviewLocator(part = "图片"), altText = "图", caption = "说明", visionText = "转写"),
            ReviewBlock.Comment(ReviewLocator(part = "批注"), "作者", "批注", resolved = true),
            ReviewBlock.Revision(ReviewLocator(part = "修订"), "insert", "作者", "新增"),
            ReviewBlock.Hidden(ReviewLocator(part = "隐藏"), "row", "隐藏行"),
            ReviewBlock.Link(ReviewLocator(part = "链接"), "https://example.com", "链接"),
        ),
    )

    @Test
    fun `文本视图覆盖全部块类型`() {
        val text = document.text()
        listOf("标题", "正文 100 万元", "区域 | 金额", "图", "=SUM", "转写", "批注", "新增", "隐藏行", "https://example.com")
            .forEach { assertTrue(text.contains(it), "text 缺少 $it") }
        assertEquals(1, document.headings.size)
        assertEquals(1, document.tables.size)
        assertEquals(1, document.charts.size)
        assertEquals(1, document.formulas.size)
        assertEquals(1, document.images.size)
        assertEquals(1, document.comments.size)
        assertEquals(1, document.revisions.size)
        assertEquals(1, document.hidden.size)
        assertEquals(1, document.links.size)
    }

    @Test
    fun `报告行格式覆盖来源统计发现规范与联网`() {
        val finding = ReviewFinding(
            "f", ReviewSeverity.MAJOR, ReviewCategory.STRUCTURE, "问题", ReviewLocator(cell = "B2"),
            "证据", "影响", "建议", standardClause = "G-01 标题", verified = true, sources = listOf("https://example.com"),
        )
        assertTrue(ReviewText.sourceLine(document).contains("材料"))
        assertTrue(ReviewText.countsLine(document).contains("段落"))
        assertTrue(ReviewText.coverageLine(document).contains("表格"))
        assertTrue(ReviewText.findingLine(finding, 1).contains("问题"))
        assertTrue(ReviewText.actionLine(finding, 1).contains("建议"))
        assertTrue(ReviewText.standardLine(ReviewStandards.GENERAL.clauses.first(), false).contains("G-01"))
        assertTrue(ReviewText.webLine(WebCheck("https://example.com", true, 200, "标题")).contains("标题"))
    }
}
