package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertTrue

/** R-14：报告正文只展示前 100 条 findings，并明确写出截断。 */
class ReviewReportLimitTest {

    @Test
    fun `报告正文截断到一百条并提示完整清单位置`() {
        val findings = (1..120).map { index ->
            ReviewFinding(
                id = "f-%03d".format(index),
                severity = ReviewSeverity.MINOR,
                category = ReviewCategory.STRUCTURE,
                title = "问题 $index",
                locator = null,
                evidence = "证据 $index",
                impact = "影响 $index",
                suggestion = "建议 $index",
            )
        }
        val document = ReviewDocument(
            source = ReviewSource("材料", ReviewFormat.TEXT),
            title = "材料",
            blocks = listOf(ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = 1), "正文")),
        )
        val report = ReviewReportBuilder.build(
            document = document,
            findings = findings,
            numbers = NumberAnalysis(),
            standard = ReviewStandards.GENERAL,
            webChecks = emptyList(),
            webEnabled = false,
        )
        val markdown = report.markdown()
        assertTrue(markdown.contains("报告正文仅列前 100 条（共 120 条）"))
        assertTrue(markdown.contains("问题 100"))
        assertTrue(!markdown.contains("问题 101"), "第 101 条不应出现在报告正文")
    }
}
