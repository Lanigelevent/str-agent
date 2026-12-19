package com.stragent.host

import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionRequest
import com.stragent.core.ports.VisionResult
import com.stragent.core.trace.VisionManifest
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import kotlin.test.Test
import kotlin.test.assertTrue

/** R-07：PDF 批注、链接、表格、公式、位图与视觉页上限。 */
class ReviewPdfCoverageTest {

    private class FakeVision : VisionClient {
        override val id: String = "fake-vision"
        override fun isAvailable(): Boolean = true
        override fun describe(request: VisionRequest): VisionResult =
            VisionResult("视觉转写：图表销售额 100 万元。", "fake-vision", 10, VisionManifest("i", "p", "o", "fake-vision", "test"))
    }

    private fun imageBytes(): ByteArray {
        val image = BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB)
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }

    @Test
    fun `PDF 解析覆盖批注链接表格公式与视觉页上限`() {
        val pdf = File.createTempFile("str-agent-review-", ".pdf")
        pdf.deleteOnExit()
        PDDocument().use { doc ->
            val page1 = PDPage()
            doc.addPage(page1)
            PDPageContentStream(doc, page1).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 11f)
                stream.newLineAtOffset(50f, 720f)
                stream.showText("Region    Amount")
                stream.newLineAtOffset(0f, -16f)
                stream.showText("East      100")
                stream.newLineAtOffset(0f, -16f)
                stream.showText("West      200")
                stream.newLineAtOffset(0f, -16f)
                stream.showText("Total = 300")
                stream.endText()
            }
            val note = PDAnnotationText().apply {
                contents = "请核对合计"
                titlePopup = "审稿人"
            }
            page1.annotations.add(note)
            val link = PDAnnotationLink().apply {
                action = PDActionURI().apply { uri = "https://example.com/source" }
            }
            page1.annotations.add(link)

            repeat(2) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    stream.drawImage(
                        PDImageXObject.createFromByteArray(doc, imageBytes(), "img"),
                        50f, 500f, 120f, 60f,
                    )
                }
            }
            doc.save(pdf)
        }
        val document = parsePdfReview(pdf, vision = FakeVision(), useVision = true)
        assertTrue(document.comments.any { it.text.contains("请核对合计") })
        assertTrue(document.links.any { it.url == "https://example.com/source" })
        assertTrue(document.tables.isNotEmpty(), "连续多列文本应识别为表格")
        assertTrue(document.formulas.any { it.data.expression.contains("Total") })
        assertTrue(document.images.size >= 3, "3 页均应有位图或视觉转写")
        assertTrue(document.warnings.any { it.contains("最多处理 2 页") })
        assertTrue(document.pageCount == 3)
    }

    @Test
    fun `空 PDF 与无效批注链接不产生假内容`() {
        val pdf = File.createTempFile("str-agent-review-", ".pdf")
        pdf.deleteOnExit()
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val emptyNote = PDAnnotationText().apply { contents = "  " }
            page.annotations.add(emptyNote)
            val badLink = PDAnnotationLink().apply {
                action = PDActionURI().apply { uri = "mailto:x@example.com" }
            }
            page.annotations.add(badLink)
            doc.save(pdf)
        }
        val document = parsePdfReview(pdf, vision = null, useVision = true)
        assertTrue(document.comments.isEmpty())
        assertTrue(document.links.isEmpty())
        assertTrue(document.pageCount == 1)
        assertTrue(document.warnings.any { it.contains("表格为文本行启发式提取") })
    }

    @Test
    fun `首段文本在无标题时作为标题回退`() {
        val pdf = File.createTempFile("str-agent-review-", ".pdf")
        pdf.deleteOnExit()
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                stream.newLineAtOffset(50f, 700f)
                stream.showText("Quarterly review")
                stream.endText()
            }
            doc.save(pdf)
        }
        val document = parsePdfReview(pdf, vision = null, useVision = false)
        assertTrue(document.title?.contains("Quarterly review") == true)
    }

    @Test
    fun `视觉图表抽取与可配置页上限`() {
        val pdf = File.createTempFile("str-agent-review-", ".pdf")
        pdf.deleteOnExit()
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    stream.drawImage(
                        PDImageXObject.createFromByteArray(doc, imageBytes(), "img"),
                        50f, 500f, 80f, 40f,
                    )
                }
            }
            doc.save(pdf)
        }
        var calls = 0
        val vision = object : com.stragent.core.ports.VisionClient {
            override val id: String = "chart-vision"
            override fun isAvailable(): Boolean = true
            override fun describe(request: com.stragent.core.ports.VisionRequest): com.stragent.core.ports.VisionResult {
                calls += 1
                val text = if (calls % 2 == 0) {
                    """{"title":"图","xAxis":["1月"],"series":[{"name":"s","points":[{"x":"1月","y":10}]}]}"""
                } else {
                    "视觉转写"
                }
                return com.stragent.core.ports.VisionResult(
                    text, "chart-vision", 1,
                    com.stragent.core.trace.VisionManifest("i", "p", "o", "chart-vision", "t"),
                )
            }
        }
        val document = parsePdfReview(pdf, vision = vision, useVision = true, maxVisionPages = 1)
        assertTrue(document.charts.isNotEmpty())
        assertTrue(document.warnings.any { it.contains("最多处理 1 页") })
    }
}
