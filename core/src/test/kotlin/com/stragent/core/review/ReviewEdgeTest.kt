package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReviewEdgeTest {

    @Test
    fun `公式求值覆盖括号一元负号聚合函数与失败路径`() {
        val cells = mapOf("B2" to 10.0, "B3" to 20.0, "B4" to 30.0)
        assertEquals(9.0, FormulaEval.evaluate("=(1+2)*3", cells)!!, 1e-9)
        assertEquals(5.0, FormulaEval.evaluate("=10/2", cells)!!, 1e-9)
        assertEquals(-10.0, FormulaEval.evaluate("=-B2", cells)!!, 1e-9)
        assertEquals(10.0, FormulaEval.evaluate("=MIN(B2:B4)", cells)!!, 1e-9)
        assertEquals(30.0, FormulaEval.evaluate("=MAX(B2:B4)", cells)!!, 1e-9)
        assertEquals(3.0, FormulaEval.evaluate("=COUNT(B2:B4)", cells)!!, 1e-9)
        assertEquals(20.0, FormulaEval.evaluate("=SUM(B2:B4)/COUNT(B2:B4)", cells)!!, 1e-9)
        assertNull(FormulaEval.evaluate("=AVERAGE()", cells))
        assertNull(FormulaEval.evaluate("=UNKNOWN(B2)", cells))
        assertNull(FormulaEval.evaluate("=B9", cells))
        assertNull(FormulaEval.evaluate("=1/0", cells))
        assertNull(FormulaEval.evaluate("=B2+", cells))
    }

    @Test
    fun `数字解析与结构性判定的边界`() {
        assertEquals(-0.015, ReviewNumbers.parse("-1.5%")!!.first, 1e-9)
        assertEquals(100_000_000.0, ReviewNumbers.parse("1亿")!!.first, 1e-9)
        assertEquals(2.5, ReviewNumbers.parse("250 pct")!!.first, 1e-9)
        assertNull(ReviewNumbers.parse("abc"))
        assertTrue(ReviewNumbers.isStructural("3", "第 3 条"))
        assertTrue(ReviewNumbers.isStructural("12", "会议 12:30 开始"))
        assertTrue(!ReviewNumbers.isStructural("100", "12:30 销售额 100 万元"))
        assertEquals("AA1", ReviewNumbers.cellName(0, 26))
        assertEquals(10_000.0, ReviewNumbers.tableValue("1", "金额（万元）")!!, 1e-9)
        assertEquals(1.0, ReviewNumbers.tableValue("1", "数量")!!, 1e-9)
        assertEquals(10_000.0, ReviewNumbers.headerMultiplier("金额（万元）"), 1e-9)
    }

    @Test
    fun `审阅引擎的联网分支与空链接分支`() {
        val noLinks = ReviewEngine().review(
            ReviewDocument(
                source = ReviewSource("a.txt", ReviewFormat.TEXT),
                title = "无链接材料",
                blocks = listOf(ReviewBlock.Paragraph(ReviewLocator(part = "正文"), "正文 100。")),
            ),
            ReviewStandards.RESEARCH,
            webChecks = emptyList(),
            webEnabled = true,
        )
        assertTrue(noLinks.findings.none { it.category == ReviewCategory.WEB })
        val withLinks = ReviewDocument(
            source = ReviewSource("b.txt", ReviewFormat.TEXT),
            title = "有链接材料",
            blocks = listOf(
                ReviewBlock.Paragraph(ReviewLocator(part = "正文"), "正文 100。"),
                ReviewBlock.Link(ReviewLocator(part = "链接"), "https://example.com"),
            ),
        )
        val noWeb = ReviewEngine().review(withLinks, ReviewStandards.RESEARCH, webEnabled = false)
        assertTrue(noWeb.findings.any { it.id == "web-disabled" })
        val withWeb = ReviewEngine().review(
            withLinks,
            ReviewStandards.RESEARCH,
            listOf(WebCheck("https://example.com", reachable = false, status = 404)),
            webEnabled = true,
        )
        assertTrue(withWeb.findings.any { it.title == ReviewText.F_LINK_BROKEN_TITLE })
    }
}
