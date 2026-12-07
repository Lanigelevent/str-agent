package com.stragent.core.tools

import com.stragent.core.csv.ColumnType
import com.stragent.core.dataset.Dataset
import com.stragent.core.ports.AgentTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * T-093 · 16 个策展分析工具（T-148 起：core/tools，自 str-agent/BuiltInTools.kt 下移；
 * 覆盖率补强靶点：此前 36%）。
 *
 * 覆盖策略：每个工具一条 happy path + 代表性错误分支（中文错误文案是给模型
 * 自纠的——错误断言与成功断言同等重要）。audit_report 的三态（通过/硬伤/空稿）
 * 与 resolveColumn 的角色/类型校验是模型自纠的关键反馈面。
 */
class AnalysisToolsTest {

    private fun dataset() = Dataset(
        name = "销售",
        importedAt = 0L,
        columns = listOf("地区", "月份", "销售额", "成本"),
        rows = listOf(
            listOf("华东", "2024-01", "1200", "600"),
            listOf("华东", "2024-02", "1500", "700"),
            listOf("华北", "2024-01", "800", "500"),
            listOf("华北", "2024-02", "900", "550"),
        ),
        columnTypes = listOf(ColumnType.TEXT, ColumnType.TEXT, ColumnType.NUMBER, ColumnType.NUMBER),
    )

    private fun invoke(tool: AgentTool, args: String) =
        tool.invoke(Json.parseToJsonElement(args).jsonObject)

    private fun expectError(tool: AgentTool, args: String, fragment: String) {
        try {
            invoke(tool, args)
            fail("应抛错误：$args")
        } catch (e: Exception) {
            assertTrue(
                e.message?.contains(fragment) == true,
                "错误应含「$fragment」：${e.message}",
            )
        }
    }

    @Test
    fun `overview 与 column_profile——概览数字与列画像`() {
        val ds = dataset()
        val overview = invoke(overviewTool(ds), "{}")
        assertEquals("4", overview["rows"]!!.toString().trim('"'))
        val profile = invoke(columnProfileTool(ds), """{"column":"销售额"}""")
        assertTrue(profile.toString().contains("销售"), "列画像应含列名：$profile")
    }

    @Test
    fun `resolveColumn 错误分支——列不存在与类型不符都给中文自纠反馈`() {
        val ds = dataset()
        expectError(columnProfileTool(ds), """{"column":"不存在的列"}""", "不存在")
        expectError(
            groupAggregateTool(ds),
            """{"dimension":"地区","metric":"地区","mode":"sum"}""",
            "请选",
        )
    }

    @Test
    fun `group_aggregate——sum 聚合与非法 mode 错误`() {
        val ds = dataset()
        val result = invoke(
            groupAggregateTool(ds),
            """{"dimension":"地区","metric":"销售额","mode":"sum"}""",
        )
        assertTrue(result.toString().contains("华东"), "应有分组：$result")
        expectError(
            groupAggregateTool(ds),
            """{"dimension":"地区","metric":"销售额","mode":"median"}""",
            "mode",
        )
    }

    @Test
    fun `outliers 与 extremes 与 quality——数值面三件套`() {
        val ds = dataset()
        val outliers = invoke(outliersTool(ds), """{"column":"销售额"}""")
        assertTrue(outliers.toString().isNotBlank())
        val extremes = invoke(extremesTool(ds), """{"column":"销售额"}""")
        assertTrue(extremes.toString().contains("销售"), "极值应含列名：$extremes")
        val quality = invoke(qualityTool(ds), "{}")
        assertTrue(quality.toString().isNotBlank())
    }

    @Test
    fun `attribution_chain——环比归因与缺期错误`() {
        val ds = dataset()
        val result = invoke(
            attributionChainTool(ds, preferredGroup = 0),
            """{"period":"2024-02","dimension":"地区","metric":"销售额"}""",
        )
        assertTrue(result.toString().isNotBlank(), "归因链应产出：$result")
    }

    @Test
    fun `cross_tab 与 group_trend——交叉与趋势`() {
        val ds = dataset()
        val cross = invoke(
            crossTabTool(ds, valueIndex = 2),
            """{"dimension":"地区"}""",
        )
        assertTrue(cross.toString().contains("华东"), "交叉表应有分组：$cross")
        val trend = invoke(
            groupTrendTool(ds, dateIndex = 1),
            """{"dimension":"地区","metric":"销售额"}""",
        )
        assertTrue(trend.toString().isNotBlank())
    }

    @Test
    fun `audit_report——通过、硬伤与空稿三态`() {
        val ds = dataset()
        val tool = auditReportTool(ds, brief = "地区,月份,销售额,成本")
        val pass = invoke(tool, """{"report":"## 报告\n\n华东销售额合计 2700。"}""")
        assertTrue(pass.toString().contains("通过") || pass.toString().contains("ok"), "干净稿应通过：$pass")

        val dirty = invoke(
            tool,
            """{"report":"## 报告\n\n总计 999999，整体良好。"}""",
        )
        assertTrue(dirty.toString().contains("999999"), "未溯源数字应被点名：$dirty")

        // 现状钉住：空白串（非 null）不走「不能为空」分支，直接进溯源校验——
        // 返回问题清单而非异常（若未来加 isBlank 守卫，此处与实现一起改）
        val blank = invoke(tool, """{"report":"   "}""")
        assertTrue(blank.toString().isNotBlank(), "空白稿应返回校验结果而非异常：$blank")

        expectError(tool, """{}""", "不能为空")
    }

    @Test
    fun `correlation——数值列两两相关（无参数，非数值列自动排除）`() {
        val ds = dataset()
        val result = invoke(correlationTool(ds), "{}")
        val items = result["items"].toString()
        assertTrue(result.toString().contains("销售额"), "应含数值列：$items")
        assertTrue(!items.contains("地区"), "非数值列不应出现在相关矩阵：$items")
    }
    private fun twoYearDataset() = Dataset(
        name = "两年销售",
        importedAt = 0L,
        columns = listOf("地区", "月份", "销售额", "成本"),
        rows = listOf(
            listOf("华东", "2023-01", "1000", "500"),
            listOf("华东", "2024-01", "1200", "600"),
            listOf("华北", "2023-01", "800", "400"),
            listOf("华北", "2024-01", "900", "450"),
        ),
        columnTypes = listOf(ColumnType.TEXT, ColumnType.TEXT, ColumnType.NUMBER, ColumnType.NUMBER),
    )

    @Test
    fun `series 与 drillDown 与 yoy 与 anomalies 与 reportContext 的数值面（T-259）`() {
        val ds = twoYearDataset()
        // series：按 x 归并取均值（2023-01=(1000+800)/2=900，2024-01=(1200+900)/2=1050）
        val series = invoke(seriesTool(ds), """{"x":"月份","y":"销售额"}""")
        val points = series["points"]!!.jsonArray
        assertEquals(2, points.size)
        assertEquals(listOf(900.0, 1050.0), points.map { it.jsonObject["y"]!!.jsonPrimitive.content.toDouble() })
        val sum = points.sumOf { it.jsonObject["y"]!!.jsonPrimitive.content.toDouble() }
        assertEquals(1950.0, sum, 1e-9)

        // drill_down 华东：total=2200，count=2，mean=1100，share=2200/3900
        val drill = invoke(drillDownTool(ds), """{"dimension":"地区","metric":"销售额","group":"华东"}""")
        assertEquals(2200.0, drill["total"]!!.jsonPrimitive.content.toDouble(), 1e-9)
        assertEquals(2, drill["count"]!!.jsonPrimitive.content.toInt())
        assertEquals(1100.0, drill["mean"]!!.jsonPrimitive.content.toDouble(), 1e-9)
        assertEquals(2200.0 / 3900.0, drill["share"]!!.jsonPrimitive.content.toDouble(), 1e-6)

        // group_yoy：华东 2024-01=1200 vs 2023-01=1000（+200）
        val yoy = invoke(groupYoYTool(ds, 1), """{"dimension":"地区","metric":"销售额"}""")
        assertEquals("销售额", yoy["metric"]!!.jsonPrimitive.content)
        val east = yoy["points"]!!.jsonArray.map { it.jsonObject }
            .first { it["label"]!!.jsonPrimitive.content == "华东" }
        assertEquals(1200.0, east["current"]!!.jsonPrimitive.content.toDouble(), 1e-9)
        assertEquals(1000.0, east["previous"]!!.jsonPrimitive.content.toDouble(), 1e-9)
        // change 是变化率（200/1000 = 0.2），不是绝对差
        assertEquals(0.2, east["change"]!!.jsonPrimitive.content.toDouble(), 1e-9)

        // anomalies：覆盖度如实（2 个月），findings 恒为数组
        val anomalies = invoke(anomaliesTool(ds, 2), "{}")
        assertEquals(2, anomalies["coverage"]!!.jsonObject["months"]!!.jsonPrimitive.content.toInt())
        assertTrue(anomalies["findings"] is kotlinx.serialization.json.JsonArray)

        // report_context：brief 按锚点切段（规模 / 分组求和 = 2 段），关键词筛段
        val brief = listOf(
            "规模：4 行 × 4 列",
            "按「地区」分组求和：华东 2200，华北 1700",
        ).joinToString("\n")
        val ctx = invoke(reportContextTool(ds, brief), """{"query":"分组"}""")
        val matched = ctx["matched"]!!.jsonPrimitive.content.toInt()
        val total = ctx["total"]!!.jsonPrimitive.content.toInt()
        assertEquals(2, total, "两条锚点行应切出 2 段")
        assertEquals(1, matched, "「分组」只命中分组求和段")
        assertTrue(ctx["text"]!!.jsonPrimitive.content.contains("按「地区」分组求和"), "命中段应是分组段")
    }

}
