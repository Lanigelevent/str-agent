package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertTrue

/** R-07：审阅引擎的联网未返回/未开启分支。 */
class ReviewEngineCoverageTest {

    private val document = ReviewDocument(
        source = ReviewSource("m", ReviewFormat.LINK, uri = "https://example.com"),
        title = "链接材料",
        blocks = listOf(
            ReviewBlock.Heading(ReviewLocator(part = "正文", paragraph = 1), 1, "标题"),
            ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = 2), "正文"),
            ReviewBlock.Link(ReviewLocator(part = "链接"), "https://example.com"),
        ),
    )

    @Test
    fun `联网开启但无结果与联网关闭都写提示`() {
        val enabled = ReviewEngine().review(document, webChecks = emptyList(), webEnabled = true)
        assertTrue(enabled.findings.any { it.id == "web-unavailable" })
        val disabled = ReviewEngine().review(document, webChecks = emptyList(), webEnabled = false)
        assertTrue(disabled.findings.any { it.id == "web-disabled" })
    }
}
