package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R-07：数字解析的结构性判定、表头倍率与占比列边界。 */
class ReviewNumbersCoverageTest {

    @Test
    fun `结构性数字覆盖年份章节日期版本时间`() {
        assertTrue(ReviewNumbers.isStructural("2026", "2026 年"))
        assertTrue(ReviewNumbers.isStructural("3", "第 3 章"))
        assertTrue(ReviewNumbers.isStructural("1.2", "v1.2"))
        assertTrue(ReviewNumbers.isStructural("12", "12:30"))
        assertTrue(ReviewNumbers.isStructural("2024", "2024-01-02"))
        assertTrue(!ReviewNumbers.isStructural("abc", "正文"))
    }

    @Test
    fun `表头倍率与单元格归一`() {
        assertEquals(100_000_000.0, ReviewNumbers.headerMultiplier("金额（亿元）"))
        assertEquals(10_000.0, ReviewNumbers.headerMultiplier("金额（万元）"))
        assertEquals(10_000.0, ReviewNumbers.headerMultiplier("金额（万）"))
        assertEquals(100_000_000.0, ReviewNumbers.headerMultiplier("金额（亿）"))
        assertEquals(1.0, ReviewNumbers.headerMultiplier("金额"))
        assertEquals(1_000_000.0, ReviewNumbers.tableValue("100", "金额（万元）"))
        assertEquals(0.5, ReviewNumbers.tableValue("50%", "占比"))
    }

    @Test
    fun `占比列不闭合产出数字发现`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.XLSX),
            blocks = listOf(
                ReviewBlock.Table(
                    ReviewLocator(part = "表", sheet = "S"),
                    name = "占比表",
                    rows = listOf(
                        listOf("区域", "占比"),
                        listOf("华东", "30"),
                        listOf("华北", "30"),
                    ),
                ),
            ),
        )
        val analysis = ReviewNumbers.analyze(document)
        assertTrue(analysis.findings.any { it.id.startsWith("num-percent") })
    }
}
