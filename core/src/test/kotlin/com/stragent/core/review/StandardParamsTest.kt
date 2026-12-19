package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R-19：规范条款 params DSL（minCount / keywords / section）。 */
class StandardParamsTest {

    private fun clause(check: StandardCheck, params: Map<String, String>) =
        StandardClause("C", "t", "r", ReviewSeverity.MINOR, check, params)

    private fun doc(text: String, headings: List<String> = emptyList()) = ReviewDocument(
        source = ReviewSource("m", ReviewFormat.TEXT),
        title = "标题",
        blocks = headings.mapIndexed { i, h ->
            ReviewBlock.Heading(ReviewLocator(paragraph = i + 1), 1, h)
        } + ReviewBlock.Paragraph(ReviewLocator(paragraph = headings.size + 1), text),
    )

    @Test
    fun `minCount 控制来源数量`() {
        val two = doc("来源：甲。来源：乙。")
        val one = doc("来源：甲。")
        val c = clause(StandardCheck.HAS_SOURCE, mapOf("minCount" to "2"))
        assertTrue(StandardEvaluator.satisfied(two, c, NumberAnalysis(), emptyList()))
        assertFalse(StandardEvaluator.satisfied(one, c, NumberAnalysis(), emptyList()))
    }

    @Test
    fun `keywords 要求全部命中`() {
        val c = clause(StandardCheck.HAS_RISK, mapOf("keywords" to "风险,假设"))
        assertTrue(StandardEvaluator.satisfied(doc("风险与假设"), c, NumberAnalysis(), emptyList()))
        assertFalse(StandardEvaluator.satisfied(doc("只有风险"), c, NumberAnalysis(), emptyList()))
    }

    @Test
    fun `section 要求存在对应标题`() {
        val c = clause(StandardCheck.HAS_CONCLUSION, mapOf("section" to "结论"))
        assertTrue(StandardEvaluator.satisfied(doc("正文", listOf("结论")), c, NumberAnalysis(), emptyList()))
        assertFalse(StandardEvaluator.satisfied(doc("正文", listOf("过程")), c, NumberAnalysis(), emptyList()))
    }
}
