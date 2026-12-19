package com.stragent.bench.review

import com.stragent.core.review.ReviewBlock
import com.stragent.core.review.ReviewDocument
import com.stragent.core.review.ReviewEngine
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewLocator
import com.stragent.core.review.ReviewSeverity
import com.stragent.core.review.ReviewSource
import com.stragent.core.review.ReviewStandard
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * R-20：审阅质量评分卡。
 *
 * 30 条合成材料（clean / 合计不一致 / 隐藏行 / 修订），覆盖 blocker+major 的
 * precision/recall 与 false blocker。真实 30 份脱敏材料未随仓提供；本测试是
 * 可重复的**规则回归基线**，不冒充真实材料 precision。
 */
class ReviewQualityBenchTest {

    private data class Case(val name: String, val doc: ReviewDocument, val expected: Set<String>)

    private val emptyStandard = ReviewStandard("empty", "空规范", "", emptyList())

    private fun doc(blocks: List<ReviewBlock>) = ReviewDocument(
        source = ReviewSource("m", ReviewFormat.TEXT),
        title = "材料",
        blocks = blocks,
    )

    private fun clean(i: Int) = Case(
        "clean-$i",
        doc(
            listOf(
                ReviewBlock.Heading(ReviewLocator(paragraph = 1), 1, "结论"),
                ReviewBlock.Paragraph(ReviewLocator(paragraph = 2), "来源：统计。单位 万元。结论：稳定。风险：低。建议：保持。"),
            ),
        ),
        emptySet(),
    )

    private fun totalMismatch(i: Int) = Case(
        "total-$i",
        doc(
            listOf(
                ReviewBlock.Table(
                    ReviewLocator(part = "表"),
                    name = "合计表",
                    rows = listOf(
                        listOf("区域", "金额"),
                        listOf("华东", "100"),
                        listOf("华北", "200"),
                        listOf("合计", "400"),
                    ),
                ),
            ),
        ),
        setOf("num-total-1-1"),
    )

    private fun hidden(i: Int) = Case(
        "hidden-$i",
        doc(
            listOf(
                ReviewBlock.Table(
                    ReviewLocator(part = "表"),
                    name = "隐藏表",
                    rows = listOf(listOf("A", "B"), listOf("1", "2")),
                    hiddenRows = setOf(1),
                ),
            ),
        ),
        setOf("table-hidden-rows-1"),
    )

    private fun revision(i: Int) = Case(
        "revision-$i",
        doc(
            listOf(
                ReviewBlock.Revision(ReviewLocator(part = "修订"), "insert", "作者", "新增"),
            ),
        ),
        setOf("revision-pending"),
    )

    @Test
    fun `30 条材料评分卡达到 precision recall 与 false blocker 门槛`() {
        val cases = buildList {
            repeat(10) { add(clean(it)) }
            repeat(10) { add(totalMismatch(it)) }
            repeat(5) { add(hidden(it)) }
            repeat(5) { add(revision(it)) }
        }
        assertTrue(cases.size == 30)
        var tp = 0
        var fp = 0
        var fn = 0
        var falseBlocker = 0
        cases.forEach { case ->
            val findings = ReviewEngine().review(case.doc, emptyStandard).findings
                .filter { it.severity == ReviewSeverity.BLOCKER || it.severity == ReviewSeverity.MAJOR }
            val actual = findings.map { it.id }.toSet()
            tp += (actual intersect case.expected).size
            fp += (actual - case.expected).size
            fn += (case.expected - actual).size
            falseBlocker += findings.count { it.severity == ReviewSeverity.BLOCKER && it.id !in case.expected }
        }
        val precision = if (tp + fp == 0) 1.0 else tp.toDouble() / (tp + fp)
        val recall = if (tp + fn == 0) 1.0 else tp.toDouble() / (tp + fn)
        println("review-quality cases=${cases.size} precision=${"%.3f".format(precision)} recall=${"%.3f".format(recall)} falseBlocker=$falseBlocker")
        assertTrue(precision >= 0.80, "precision=$precision")
        assertTrue(recall >= 0.80, "recall=$recall")
        assertTrue(falseBlocker == 0, "falseBlocker=$falseBlocker")
    }
}
