package com.stragent.host

import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionRequest
import com.stragent.core.ports.VisionResult
import com.stragent.core.trace.VisionManifest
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReviewInputTest {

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

    @Test
    fun `PDF 能抽到页文本与页数`() {
        val file = File.createTempFile("str-agent-review-", ".pdf")
        file.deleteOnExit()
        PDDocument().use { pdf ->
            val page = PDPage()
            pdf.addPage(page)
            PDPageContentStream(pdf, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                stream.newLineAtOffset(50f, 700f)
                stream.showText("Sales 100")
                stream.endText()
            }
            pdf.save(file)
        }
        val doc = parsePdfReview(file, vision = null, useVision = false)
        assertEquals(1, doc.pageCount)
        assertTrue(doc.paragraphs.any { it.text.contains("Sales 100") }, "应抽到页文本：${doc.paragraphs.map { it.text }}")
    }

    @Test
    fun `图片经视觉转写后进入审阅模型并可反解图表`() {
        val file = File.createTempFile("str-agent-review-", ".png")
        file.deleteOnExit()
        val image = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB)
        ImageIO.write(image, "png", file)
        val doc = parseImageReview(file, FakeVision())
        assertTrue(doc.images.any { it.visionText?.contains("销售额 100") == true })
        assertTrue(doc.charts.any { it.data.title == "销售图" })
    }

    @Test
    fun `链接能抽到标题段落表格与绝对链接`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val html = """
            <html><head><title>测试页面</title><meta name="author" content="张三"></head>
            <body><h1>季度复盘</h1><p>销售额 100 万元。</p>
            <table><tr><th>区域</th><th>金额</th></tr><tr><td>华东</td><td>100</td></tr></table>
            <a href="/more">更多</a></body></html>
        """.trimIndent()
        server.createContext("/") { exchange ->
            val bytes = html.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        ObjectStorage.testGuard = SsrfGuard(allowLoopback = true)
        try {
            val doc = parseLinkReview("http://127.0.0.1:${server.address.port}/")
            assertEquals("测试页面", doc.title)
            assertTrue(doc.headings.any { it.text == "季度复盘" })
            assertTrue(doc.paragraphs.any { it.text.contains("销售额 100") })
            assertTrue(doc.tables.any { it.rows.size == 2 })
            assertTrue(doc.links.any { it.url.endsWith("/more") })
        } finally {
            ObjectStorage.testGuard = null
            server.stop(0)
        }
    }
}
