package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertTrue

/** R-07：结构/图表/公式检查中此前未覆盖的分支。 */
class ReviewChecksCoverageTest {

    private fun paragraph(index: Int, text: String = "正文") =
        ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = index), text)

    @Test
    fun `无标题长段落与重复标题都产出结构发现`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.TEXT),
            blocks = listOf(
                ReviewBlock.Heading(ReviewLocator(paragraph = 1), 1, "重复"),
                ReviewBlock.Heading(ReviewLocator(paragraph = 2), 1, "重复"),
                paragraph(3, "长".repeat(320)),
                paragraph(4),
                paragraph(5),
            ),
        )
        val ids = ReviewChecks.structureFindings(document).map { it.id }
        assertTrue(ids.any { it.startsWith("structure-long") })
        assertTrue(ids.any { it.startsWith("structure-dup") })
    }

    @Test
    fun `图表未溯源空系列与空值分支`() {
        val untraced = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.TEXT),
            blocks = listOf(
                ReviewBlock.Chart(
                    ReviewLocator(part = "图"),
                    ChartData(
                        title = "图",
                        chartType = "pie",
                        series = listOf(ChartSeries("s", (1..9).map { ChartPoint("x$it", 900.0 + it) })),
                        axisMin = 10.0,
                        axisMax = 20.0,
                        threeD = true,
                    ),
                ),
            ),
        )
        val ids = ReviewChecks.chartFindings(untraced).map { it.id }
        assertTrue(ids.any { it.startsWith("chart-untraced") })
        assertTrue(ids.any { it.startsWith("chart-axis") })
        assertTrue(ids.any { it.startsWith("chart-pie") })
        assertTrue(ids.any { it.startsWith("chart-3d") })
        assertTrue(ids.any { it.startsWith("chart-source") })

        val empty = ReviewDocument(
            source = ReviewSource("e", ReviewFormat.TEXT),
            blocks = listOf(
                ReviewBlock.Chart(ReviewLocator(part = "图"), ChartData(title = "空")),
                ReviewBlock.Chart(
                    ReviewLocator(part = "图2"),
                    ChartData(title = "空值", series = listOf(ChartSeries("s", listOf(ChartPoint("x", null))))),
                ),
            ),
        )
        val emptyIds = ReviewChecks.chartFindings(empty).map { it.id }
        assertTrue(emptyIds.any { it.startsWith("chart-series") })
        assertTrue(emptyIds.any { it.startsWith("chart-values") })
    }

    @Test
    fun `公式不可计算数学公式与同列模式不一致`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.XLSX),
            blocks = listOf(
                ReviewBlock.Formula(
                    ReviewLocator(part = "公式", sheet = "S", cell = "B2"),
                    FormulaData("=IF(A1>0,1,0)", cachedValue = "1", cell = "B2", sheet = "S"),
                ),
                ReviewBlock.Formula(
                    ReviewLocator(part = "公式", sheet = "S", cell = "C2"),
                    FormulaData("=C2+1", cachedValue = "2", cell = "C2", sheet = "S"),
                ),
                ReviewBlock.Formula(
                    ReviewLocator(part = "公式", sheet = "S", cell = "C3"),
                    FormulaData("=C3+1", cachedValue = "3", cell = "C3", sheet = "S"),
                ),
                ReviewBlock.Formula(
                    ReviewLocator(part = "公式", sheet = "S", cell = "C4"),
                    FormulaData("=C4+2", cachedValue = "5", cell = "C4", sheet = "S"),
                ),
                ReviewBlock.Formula(
                    ReviewLocator(part = "公式", paragraph = 1),
                    FormulaData("x = 1", spreadsheet = false),
                ),
            ),
        )
        val ids = ReviewChecks.formulaFindings(document).map { it.id }
        assertTrue(ids.any { it == "formula-uncalculable" })
        assertTrue(ids.any { it == "formula-math" })
        assertTrue(ids.any { it.startsWith("formula-inconsistent") })
    }

    @Test
    fun `无标题且五段正文触发缺标题与缺章节`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.TEXT),
            blocks = (1..5).map { paragraph(it) },
        )
        val ids = ReviewChecks.structureFindings(document).map { it.id }
        assertTrue(ids.contains("structure-title"))
        assertTrue(ids.contains("structure-heading"))
    }

    @Test
    fun `表格空表缺表头跨表头合并大面积合并非锚点值`() {
        val document = ReviewDocument(
            source = ReviewSource("m", ReviewFormat.XLSX),
            blocks = listOf(
                ReviewBlock.Table(ReviewLocator(part = "空表"), name = "空表", rows = emptyList()),
                ReviewBlock.Table(
                    ReviewLocator(part = "缺表头"),
                    name = "缺表头",
                    rows = listOf(listOf("金额", ""), listOf("100", "")),
                ),
                ReviewBlock.Table(
                    ReviewLocator(part = "合并"),
                    name = "合并",
                    rows = listOf(listOf("A", "B"), listOf("1", "2"), listOf("3", "4")),
                    merges = listOf(
                        MergedRange(0, 1, 0, 0),
                        MergedRange(1, 2, 1, 1),
                    ),
                    nonAnchorValues = listOf(1 to 1),
                ),
            ),
        )
        val ids = ReviewChecks.tableFindings(document).map { it.id }
        assertTrue(ids.any { it.startsWith("table-empty") })
        assertTrue(ids.any { it.startsWith("table-header") })
        assertTrue(ids.any { it.startsWith("table-merge-header") })
        assertTrue(ids.any { it.startsWith("table-merge-large") })
        assertTrue(ids.any { it.startsWith("table-merge-nonanchor") })
    }
}
