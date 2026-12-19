package com.stragent.host

import com.stragent.core.config.Config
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

/** R-06/R-12：审阅 JSON 字段契约与本地路径策略。 */
class ReviewToolJsonSnapshotTest {

    private fun textFile(dir: File, name: String, body: String): File {
        val file = File(dir, name)
        file.writeText(body, Charsets.UTF_8)
        return file
    }

    @Test
    fun `文本审阅 JSON 顶层字段与七段报告稳定`() {
        val out = reviewDocumentTool(vision = null, search = null).invoke(
            buildJsonObject {
                put("text", "# 季度复盘\n\n销售额 100 万元，较上季增长 20%。")
                put("name", "季度复盘")
            },
        )
        assertEquals(
            setOf("source", "summary", "report", "sections", "findings", "numbers", "coverage", "standard", "web", "display", "qualityGate"),
            out.keys,
        )
        assertEquals("text", out.getValue("source").jsonObject.getValue("format").jsonPrimitive.content)
        assertEquals(7, out.getValue("sections").jsonArray.size)
        val summary = out.getValue("summary").jsonObject
        assertEquals(
            summary.getValue("findings").jsonPrimitive.content,
            summary.getValue("reportFindings").jsonPrimitive.content,
        )
        assertEquals("false", summary.getValue("reportTruncated").jsonPrimitive.content)
        assertTrue(out.getValue("findings").jsonArray.isNotEmpty())
    }

    @Test
    fun `配置审阅根目录后根外路径被拒绝且 allowAnyPath 放行`() {
        val root = Files.createTempDirectory("review-root-").toFile()
        val outsideDir = Files.createTempDirectory("review-outside-").toFile()
        val outside = textFile(outsideDir, "outside.txt", "正文：销售额 10 万元。")
        val previous = Config.source
        try {
            Config.source = { name -> if (name == "STRAGENT_REVIEW_ROOT") root.absolutePath else null }
            val tool = reviewDocumentTool(vision = null, search = null)
            assertFailsWith<IllegalArgumentException> {
                tool.invoke(buildJsonObject { put("path", outside.absolutePath) })
            }
            val allowed = tool.invoke(
                buildJsonObject {
                    put("path", outside.absolutePath)
                    put("allowAnyPath", true)
                },
            )
            assertEquals("text", allowed.getValue("source").jsonObject.getValue("format").jsonPrimitive.content)
            assertFailsWith<IllegalArgumentException> {
                tool.invoke(buildJsonObject { put("path", root.absolutePath) })
            }
        } finally {
            Config.source = previous
            root.deleteRecursively()
            outsideDir.deleteRecursively()
        }
    }
}
