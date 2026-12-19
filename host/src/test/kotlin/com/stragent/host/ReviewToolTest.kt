package com.stragent.host

import com.stragent.core.ports.ChatResult
import com.stragent.core.ports.LlmClient
import com.stragent.core.ports.PrefsStore
import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionRequest
import com.stragent.core.ports.VisionResult
import com.stragent.core.trace.VisionManifest
import com.stragent.data.StepfunConfig
import com.sun.net.httpserver.HttpServer
import java.awt.image.BufferedImage
import java.io.File
import java.net.InetSocketAddress
import javax.imageio.ImageIO
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReviewToolTest {

    private class MemoryPrefs : PrefsStore {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = values[key] ?: fallback
        override fun set(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private class FakeVision : VisionClient {
        override val id: String = "fake-vision"
        override fun isAvailable(): Boolean = true
        override fun describe(request: VisionRequest): VisionResult {
            val text = if (request.prompt.contains("只输出一个 JSON") || request.prompt.contains("逐点")) {
                """{"title":"销售图","xAxis":["1月"],"series":[{"name":"华东","points":[{"x":"1月","y":100}]}]}"""
            } else {
                "图片转写：标题为季度复盘，销售额 100 万元。"
            }
            return VisionResult(text, "fake-vision", 10, VisionManifest("i", "p", "o", "fake-vision", "test"))
        }
    }

    private class IntentLlm(private val payload: String) : LlmClient {
        var calls = 0
            private set
        override fun chat(model: String, messages: List<Pair<String, String>>, temperature: Double, maxTokens: Int): ChatResult {
            calls += 1
            return ChatResult(payload, 10)
        }
    }

    private fun xlsx(): File {
        val file = File.createTempFile("str-agent-review-", ".xlsx")
        file.deleteOnExit()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets>
                </workbook>""".trimIndent(),
            )
            entry(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/>
                </Relationships>""".trimIndent(),
            )
            entry(
                "xl/worksheets/sheet1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="inlineStr"><is><t>区域</t></is></c><c r="B1" t="inlineStr"><is><t>销售额（万元）</t></is></c></row>
                    <row r="2"><c r="A2" t="inlineStr"><is><t>华东</t></is></c><c r="B2"><v>100</v></c></row>
                    <row r="3"><c r="A3" t="inlineStr"><is><t>华南</t></is></c><c r="B3"><v>200</v></c></row>
                    <row r="4"><c r="A4" t="inlineStr"><is><t>合计</t></is></c><c r="B4"><v>400</v></c></row>
                    <row r="5" hidden="1"><c r="A5" t="inlineStr"><is><t>隐藏</t></is></c><c r="B5"><v>50</v></c></row>
                    <row r="6"><c r="A6" t="inlineStr"><is><t>公式</t></is></c><c r="B6"><f>SUM(B2:B3)</f><v>400</v></c></row>
                  </sheetData>
                  <mergeCells count="1"><mergeCell ref="A7:B7"/></mergeCells>
                </worksheet>""".trimIndent(),
            )
            entry(
                "xl/worksheets/_rels/sheet1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="comments" Target="../comments1.xml"/>
                </Relationships>""".trimIndent(),
            )
            entry(
                "xl/comments1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <comments xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <authors><author>张三</author></authors>
                  <commentList><comment ref="B2" authorId="0"><text><t>这个口径对吗？</t></text></comment></commentList>
                </comments>""".trimIndent(),
            )
            entry(
                "docProps/core.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                  xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/">
                  <dc:title>区域销售复盘</dc:title><dc:creator>李四</dc:creator>
                </cp:coreProperties>""".trimIndent(),
            )
        }
        return file
    }

    @Test
    fun `审阅 xlsx 输出七段报告并抓到合计公式隐藏行与批注`() {
        val tool = reviewDocumentTool(vision = null, search = null)
        val result = tool.invoke(
            buildJsonObject {
                put("path", xlsx().absolutePath)
                put("useVision", false)
            },
        )
        val report = result["report"]!!.jsonPrimitive.content
        assertTrue(report.contains("## 1. 审阅范围与材料清单"), report)
        assertTrue(report.contains("## 7. 规范对照、联网核实与修订清单"), report)
        val findings = result["findings"]!!.jsonArray.map { it.jsonObject }
        val titles = findings.map { it["title"]!!.jsonPrimitive.content }
        assertTrue(titles.any { it.contains("合计") }, "应抓到合计不一致：$titles")
        assertTrue(titles.any { it.contains("公式重算") }, "应抓到公式缓存不一致：$titles")
        assertTrue(titles.any { it.contains("隐藏行") }, "应抓到隐藏行：$titles")
        assertTrue(titles.any { it.contains("未解决批注") }, "应抓到未解决批注：$titles")
        val coverage = result["coverage"]!!.jsonObject
        assertEquals(1, coverage["tables"]!!.jsonPrimitive.content.toInt())
        assertEquals(1, coverage["comments"]!!.jsonPrimitive.content.toInt())
        assertTrue(result["display"]!!.jsonObject.containsKey("mobileReport"))
    }

    @Test
    fun `自定义规范文件按条款生效`() {
        val standard = File.createTempFile("str-agent-standard-", ".json")
        standard.deleteOnExit()
        standard.writeText(
            """{"id":"custom","name":"自定义规范","description":"测试","clauses":[
              {"id":"C-1","title":"必须有标题","requirement":"材料要有标题","severity":"BLOCKER","check":"HAS_TITLE"}
            ]}""".trimIndent(),
        )
        val tool = reviewDocumentTool(vision = null, search = null)
        val result = tool.invoke(
            buildJsonObject {
                put("text", "这里只有正文，没有标题。")
                put("standardFile", standard.absolutePath)
            },
        )
        val findings = result["findings"]!!.jsonArray.map { it.jsonObject }
        assertTrue(findings.any { it["standardClause"]?.jsonPrimitive?.content?.contains("C-1") == true })
        assertEquals("custom", result["standard"]!!.jsonObject["id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `纯文本审阅能标出未溯源数字`() {
        val tool = reviewDocumentTool(vision = null, search = null)
        val result = tool.invoke(
            buildJsonObject {
                put("text", "本季度销售额 999 万元，同比增长 20%。")
                put("name", "粘贴材料")
            },
        )
        val numbers = result["numbers"]!!.jsonObject
        assertTrue(numbers["total"]!!.jsonPrimitive.content.toInt() >= 2)
        assertTrue(numbers["untraced"]!!.jsonPrimitive.content.toInt() >= 2)
    }

    @Test
    fun `四类意图清晰时不调用模型`() {
        val llm = IntentLlm("""{"intent":"review","confidence":0.9,"reason":"x"}""")
        val tool = routeIntentTool(llm, StepfunConfig(MemoryPrefs()))
        val result = tool.invoke(buildJsonObject { put("text", "帮我审阅这份方案") })
        assertEquals("review", result["intent"]!!.jsonPrimitive.content)
        assertEquals("rule", result["source"]!!.jsonPrimitive.content)
        assertEquals(0, llm.calls)
    }

    @Test
    fun `歧义输入调用后端模型并返回模型来源`() {
        val llm = IntentLlm("""{"intent":"review","confidence":0.88,"reason":"用户要看材料"}""")
        val tool = routeIntentTool(llm, StepfunConfig(MemoryPrefs()))
        val result = tool.invoke(buildJsonObject { put("text", "帮我看看这个") })
        assertEquals("review", result["intent"]!!.jsonPrimitive.content)
        assertEquals("model", result["source"]!!.jsonPrimitive.content)
        assertEquals(1, llm.calls)
    }

    @Test
    fun `模型低置信时返回澄清问题`() {
        val llm = IntentLlm("""{"intent":"analysis","confidence":0.3,"reason":"不确定"}""")
        val tool = routeIntentTool(llm, StepfunConfig(MemoryPrefs()))
        val result = tool.invoke(buildJsonObject { put("text", "帮我看看这个") })
        assertTrue(result["needsClarification"]!!.jsonPrimitive.content.toBoolean())
        assertTrue(result.containsKey("clarification"))
    }

    @Test
    fun `手机通道草稿被约束为短段落与限行表格`() {
        val llm = IntentLlm("""{"intent":"general","confidence":0.9,"reason":"x"}""")
        val tool = routeIntentTool(llm, StepfunConfig(MemoryPrefs()))
        val draft = "这是一段很长的回答。".repeat(30) + "\n\n|A|B|C|D|E|F|G|\n|---|---|---|---|---|---|---|\n" + (1..10).joinToString("\n") { "|$it|$it|$it|$it|$it|$it|$it|" }
        val result = tool.invoke(
            buildJsonObject {
                put("text", "你好")
                put("channel", "mobile")
                put("draft", draft)
            },
        )
        val display = result["display"]!!.jsonObject
        assertTrue(display["tablesTruncated"]!!.jsonPrimitive.content.toBoolean())
        assertTrue(display["text"]!!.jsonPrimitive.content.contains("表格行数/列数超出当前通道上限"))
    }

    @Test
    fun `URL 审阅带联网核实与 PDF 图片路径覆盖`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val html = """<html><head><title>链接材料</title></head><body>
            <h1>季度复盘</h1><p>销售额 100 万元。</p>
            <table><tr><th>区域</th><th>金额</th></tr><tr><td>华东</td><td>100</td></tr></table>
            <a href="/more">更多</a></body></html>""".trimIndent()
        server.createContext("/") { exchange ->
            val bytes = html.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        ObjectStorage.testGuard = SsrfGuard(allowLoopback = true)
        try {
            val tool = reviewDocumentTool(vision = null, search = null)
            val result = tool.invoke(
                buildJsonObject {
                    put("url", "http://127.0.0.1:${server.address.port}/")
                    put("useWeb", true)
                    put("useVision", false)
                },
            )
            assertEquals("link", result["source"]!!.jsonObject["format"]!!.jsonPrimitive.content)
            assertTrue(result["web"]!!.jsonObject["checks"]!!.jsonArray.isNotEmpty())
        } finally {
            ObjectStorage.testGuard = null
            server.stop(0)
        }

        val pdf = File.createTempFile("str-agent-review-", ".pdf")
        pdf.deleteOnExit()
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                stream.newLineAtOffset(50f, 700f)
                stream.showText("Sales 100")
                stream.endText()
            }
            doc.save(pdf)
        }
        val pdfResult = reviewDocumentTool(vision = null, search = null).invoke(
            buildJsonObject {
                put("path", pdf.absolutePath)
                put("useVision", false)
            },
        )
        assertEquals("pdf", pdfResult["source"]!!.jsonObject["format"]!!.jsonPrimitive.content)

        val image = File.createTempFile("str-agent-review-", ".png")
        image.deleteOnExit()
        ImageIO.write(BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB), "png", image)
        val imageResult = reviewDocumentTool(vision = FakeVision(), search = null).invoke(
            buildJsonObject {
                put("path", image.absolutePath)
                put("useVision", true)
            },
        )
        assertEquals("image", imageResult["source"]!!.jsonObject["format"]!!.jsonPrimitive.content)
        assertTrue(imageResult["coverage"]!!.jsonObject["images"]!!.jsonPrimitive.content.toInt() >= 1)
    }
}
