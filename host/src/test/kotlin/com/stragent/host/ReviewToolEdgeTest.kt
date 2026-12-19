package com.stragent.host

import com.stragent.core.ports.SearchClient
import com.stragent.core.ports.SearchHit
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** R-07：审阅入口的文本/标准/搜索/降级分支。 */
class ReviewToolEdgeTest {

    private class FakeSearch : SearchClient {
        override fun search(query: String): List<SearchHit> =
            listOf(
                SearchHit("销售额来源报告", "https://example.com/1", "摘要"),
                SearchHit("销售额统计口径", "https://example.com/2", "摘要"),
                SearchHit("销售额数据来源", "https://example.com/3", "摘要"),
            )
    }

    @Test
    fun `文本入口支持名称覆盖与自定义标准`() {
        val tool = reviewDocumentTool(vision = null, search = null)
        val out = tool.invoke(
            buildJsonObject {
                put("text", "据来源显示，销售额 100 万元。")
                put("name", "自定义名称")
                put("standard", "finance")
            },
        )
        assertEquals("自定义名称", out["source"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("finance", out["standard"]!!.jsonObject["id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `联网搜索探针在可用时进入回执`() {
        val out = reviewDocumentTool(vision = null, search = FakeSearch()).invoke(
            buildJsonObject {
                put("text", "据来源显示，销售额 100 万元。")
                put("useWeb", true)
            },
        )
        val probes = out["web"]!!.jsonObject["search"]!!.jsonArray
        assertTrue(probes.isNotEmpty())
        assertEquals("verified", probes[0].jsonObject["verdict"]!!.jsonPrimitive.content)
        assertTrue(out["report"]!!.jsonPrimitive.content.contains("claim 核实"))
    }

    @Test
    fun `图片关闭视觉与未知扩展名明确拒绝`() {
        val image = File.createTempFile("review-", ".png")
        image.deleteOnExit()
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(10, 10, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", image)
        val tool = reviewDocumentTool(vision = null, search = null)
        assertFailsWith<IllegalArgumentException> {
            tool.invoke(buildJsonObject { put("path", image.absolutePath); put("useVision", false) })
        }
        val unknown = File.createTempFile("review-", ".bin")
        unknown.deleteOnExit()
        assertFailsWith<IllegalArgumentException> {
            tool.invoke(buildJsonObject { put("path", unknown.absolutePath) })
        }
    }

    @Test
    fun `纯文本扩展名按文本解析`() {
        val file = File.createTempFile("review-", ".txt")
        file.deleteOnExit()
        file.writeText("# 标题\n\n正文", Charsets.UTF_8)
        val out = reviewDocumentTool(vision = null, search = null).invoke(
            buildJsonObject { put("path", file.absolutePath) },
        )
        assertEquals("text", out["source"]!!.jsonObject["format"]!!.jsonPrimitive.content)
    }
}
