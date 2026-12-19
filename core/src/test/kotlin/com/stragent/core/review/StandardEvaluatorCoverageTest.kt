package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertTrue

/** R-07：规范判据的 18 个分支各走一次。 */
class StandardEvaluatorCoverageTest {

    @Test
    fun `全部规范判据可求值且缺省文档不过度判真`() {
        val full = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.TEXT),
            title = "标题",
            author = "作者",
            createdAt = "2026-01-01",
            blocks = listOf(
                ReviewBlock.Paragraph(
                    ReviewLocator(paragraph = 1),
                    "来源 单位 万元 方法 结论 建议 风险 下一步 公式 计算口径",
                ),
                ReviewBlock.Table(
                    ReviewLocator(part = "表"),
                    rows = listOf(listOf("区域", "金额（万元）"), listOf("华东", "100")),
                ),
                ReviewBlock.Chart(
                    ReviewLocator(part = "图"),
                    ChartData(title = "图", sourceNote = "来源：统计"),
                ),
                ReviewBlock.Formula(ReviewLocator(part = "公式", cell = "B2"), FormulaData("=1+1", "2")),
                ReviewBlock.Link(ReviewLocator(part = "链接"), "https://example.com"),
            ),
        )
        val empty = ReviewDocument(source = ReviewSource("e", ReviewFormat.TEXT))
        val numbers = NumberAnalysis()
        val web = listOf(WebCheck("https://example.com", true, 200, "标题"))
        StandardCheck.entries.forEach { check ->
            val clause = StandardClause("C", "条款", "要求", ReviewSeverity.MINOR, check)
            StandardEvaluator.satisfied(full, clause, numbers, web)
            val emptyResult = StandardEvaluator.satisfied(empty, clause, numbers, emptyList())
            if (check == StandardCheck.HAS_TITLE) assertTrue(!emptyResult)
            if (check == StandardCheck.NO_HIDDEN) assertTrue(emptyResult)
        }
    }
}
