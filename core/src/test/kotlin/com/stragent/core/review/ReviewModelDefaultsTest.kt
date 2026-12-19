package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R-07：模型默认参数、定位标签与报告/结果计数的默认路径。 */
class ReviewModelDefaultsTest {

    @Test
    fun `定位与合并范围的默认值与标签`() {
        assertEquals("正文", ReviewLocator().label())
        val full = ReviewLocator(
            part = "材料", page = 1, sheet = "S", slide = 2, paragraph = 3,
            cell = "B4", line = 5, chart = "图1",
        ).label()
        assertTrue(full.contains("第 1 页") && full.contains("工作表「S」") && full.contains("单元格 B4"))
        val merge = MergedRange(0, 0, 0, 27)
        assertEquals(28, merge.colSpan)
        assertEquals(1, merge.rowSpan)
        assertEquals(28, merge.area)
        assertEquals("A1:AB1", merge.label())
    }

    @Test
    fun `模型默认参数与空分析`() {
        assertEquals(null, ChartData().title)
        assertEquals(0, ChartData().pointCount)
        assertEquals(null, FormulaData("=1").cachedValue)
        assertEquals(null, ReviewDocument(ReviewSource("m", ReviewFormat.TEXT)).title)
        assertTrue(NumberAnalysis().traces.isEmpty())
        assertTrue(NumberAnalysis().untraced.isEmpty())
        val report = ReviewReport("t", "v", ReviewSeverity.MINOR, listOf(ReviewSection("s", "b")))
        assertTrue(report.markdown().contains("**风险等级：**建议"))
        val outcome = ReviewOutcome(
            document = ReviewDocument(ReviewSource("m", ReviewFormat.TEXT)),
            findings = listOf(
                ReviewFinding("f", ReviewSeverity.BLOCKER, ReviewCategory.SOURCE, "t", null, "e", "i", "s"),
            ),
            numbers = NumberAnalysis(),
            standard = ReviewStandards.GENERAL,
            webChecks = emptyList(),
            report = report,
        )
        assertEquals(1, outcome.blockerCount)
        assertEquals(0, outcome.majorCount)
        assertEquals(0, outcome.minorCount)
        assertEquals(0, outcome.infoCount)
    }
}
