package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertTrue

/** R-07：补齐规范判据、隐藏/批注/修订/联网与合计行的未覆盖分支。 */
class ReviewCoverageBoostTest {

    @Test
    fun `规范判据的作者日期单位方法结论风险行动分支`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.TEXT),
            author = "作者",
            createdAt = "2026-01-01",
            blocks = listOf(
                ReviewBlock.Paragraph(
                    ReviewLocator(paragraph = 1),
                    "单位 万元 方法 结论 风险 建议 下一步 来源",
                ),
                ReviewBlock.Table(
                    ReviewLocator(part = "表"),
                    rows = listOf(listOf("区域", "金额（万元）"), listOf("华东", "100")),
                ),
            ),
        )
        val numbers = NumberAnalysis()
        val clauses = listOf(
            StandardCheck.HAS_AUTHOR,
            StandardCheck.HAS_DATE,
            StandardCheck.HAS_UNITS,
            StandardCheck.HAS_METHOD,
            StandardCheck.HAS_CONCLUSION,
            StandardCheck.HAS_RISK,
            StandardCheck.HAS_ACTION,
        ).map { StandardClause("C", "t", "r", ReviewSeverity.MINOR, it) }
        clauses.forEach { assertTrue(StandardEvaluator.satisfied(document, it, numbers, emptyList()), it.check.name) }
    }

    @Test
    fun `隐藏行列未解决批注修订与坏链接都产出发现`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.XLSX),
            blocks = listOf(
                ReviewBlock.Table(
                    ReviewLocator(part = "表", sheet = "S"),
                    name = "表",
                    rows = listOf(listOf("A", "B"), listOf("1", "2")),
                    hiddenRows = setOf(1),
                    hiddenColumns = setOf(1),
                ),
                ReviewBlock.Comment(ReviewLocator(part = "批注"), "作者", "未解决批注"),
                ReviewBlock.Revision(ReviewLocator(part = "修订"), "insert", "作者", "新增"),
            ),
        )
        val hidden = ReviewChecks.tableFindings(document).map { it.id }
        assertTrue(hidden.any { it.startsWith("table-hidden-rows") })
        assertTrue(hidden.any { it.startsWith("table-hidden-cols") })
        val comments = ReviewChecks.commentRevisionFindings(document).map { it.id }
        assertTrue(comments.contains("comment-open"))
        assertTrue(comments.contains("revision-pending"))
        val web = ReviewChecks.webFindings(listOf(WebCheck("https://example.com", false, 500, null, "错误")))
        assertTrue(web.any { it.id == "web-broken-0" })
    }

    @Test
    fun `合计行不一致产出数字发现`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.XLSX),
            blocks = listOf(
                ReviewBlock.Table(
                    ReviewLocator(part = "表", sheet = "S"),
                    name = "合计表",
                    rows = listOf(
                        listOf("区域", "金额"),
                        listOf("华东", "100"),
                        listOf("华北", "200"),
                        listOf("合计", "400"),
                    ),
                ),
            ),
        )
        val analysis = ReviewNumbers.analyze(document)
        assertTrue(analysis.findings.any { it.id.startsWith("num-total") })
    }

    @Test
    fun `低置信表格提示人工核对`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.PDF),
            blocks = listOf(
                ReviewBlock.Table(
                    ReviewLocator(part = "表格", page = 1),
                    name = "PDF 表",
                    rows = listOf(listOf("A", "B"), listOf("1")),
                    confidence = "low",
                    method = "text-lines",
                ),
            ),
        )
        val ids = ReviewChecks.tableFindings(document).map { it.id }
        assertTrue(ids.any { it.startsWith("table-low-confidence") })
    }
}
