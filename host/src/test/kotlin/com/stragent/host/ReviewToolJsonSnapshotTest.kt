package com.stragent.host

import com.stragent.core.config.Config
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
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
            setOf("source", "summary", "report", "sections", "findings", "numbers", "formulaEvaluations", "coverage", "standard", "web", "display", "qualityGate"),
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

    @Test
    fun `手机七段摘要与语音摘要不整篇截断`() {
        val text = (1..7).joinToString("\n\n") { i ->
            "# 第 $i 节\n\n" + ("销售额 100 万元，正文说明。".repeat(400)) + "\n"
        }
        val out = reviewDocumentTool(vision = null, search = null).invoke(
            buildJsonObject { put("text", text); put("name", "长报告") },
        )
        val display = out["display"]!!.jsonObject
        val sections = display["mobileSections"]!!.jsonArray
        assertEquals(7, sections.size)
        assertTrue(sections.joinToString("") { it.jsonPrimitive.content }.length <= 1200)
        val voice = display["voiceSummary"]!!.jsonPrimitive.content
        assertTrue(voice.length <= 120)
        assertTrue(voice.contains("风险等级"))
        assertTrue(!voice.contains("##") && !voice.contains("http"))
    }

    @Test
    fun `审阅 span 只带计数不带正文与文件名`() {
        val spans = mutableListOf<com.stragent.core.observability.OtelSpan>()
        val traces = com.stragent.core.observability.OtelTraces(
            object : com.stragent.core.observability.SpanExporter {
                override fun export(
                    resource: Map<String, String>,
                    batch: List<com.stragent.core.observability.OtelSpan>,
                ): Boolean {
                    spans += batch
                    return true
                }
            },
        )
        try {
            reviewDocumentTool(vision = null, search = null, otel = traces).invoke(
                buildJsonObject { put("text", "销售额 100 万元。") },
            )
            assertTrue(traces.drain(2_000))
            val span = spans.single { it.name == "review.document" }
            val attrs = span.attributesSnapshot()
            assertTrue(attrs.containsKey("review.format"))
            assertTrue(attrs.containsKey("review.findings.major"))
            assertTrue(attrs.keys.none { it.contains("text") || it.contains("name") })
        } finally {
            traces.close()
        }
    }

    @Test
    fun `审阅指标记录调用与耗时`() {
        val bodies = mutableListOf<String>()
        val metrics = com.stragent.core.observability.OtelMetrics(
            object : com.stragent.core.observability.OtelMetrics.MetricsExporter {
                override fun export(resource: Map<String, String>, body: ByteArray): Boolean {
                    bodies += String(body, Charsets.UTF_8)
                    return true
                }
            },
        )
        try {
            reviewDocumentTool(vision = null, search = null, otelMetrics = metrics).invoke(
                buildJsonObject { put("text", "销售额 100 万元。") },
            )
        } finally {
            metrics.close()
        }
        assertTrue(bodies.any { it.contains("str_agent.review.calls") })
        assertTrue(bodies.any { it.contains("str_agent.review.duration") })
    }
}
