package com.stragent.host

import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionRequest
import com.stragent.core.ports.VisionResult
import com.stragent.core.trace.VisionManifest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** R-07：图片审阅降级、视觉失败 warning 与 PDF 图表反解。 */
class ReviewImageAndPdfVisionTest {

    private class ChartVision(private val failFirst: Boolean = false) : VisionClient {
        var calls = 0
            private set
        override val id: String = "fake-vision"
        override fun isAvailable(): Boolean = true
        override fun describe(request: VisionRequest): VisionResult {
            calls += 1
            if (failFirst && calls == 1) error("vision down")
            return VisionResult(
                """{"title":"销售图","xAxis":["1月"],"series":[{"name":"华东","points":[{"x":"1月","y":100}]}]}""",
                "fake-vision", 10, VisionManifest("i", "p", "o", "fake-vision", "test"),
            )
        }
    }

    private fun png(): File {
        val file = File.createTempFile("str-agent-review-", ".png")
        file.deleteOnExit()
        ImageIO.write(BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", file)
        return file
    }

    @Test
    fun `图片审阅在视觉关闭或不可用时明确拒绝`() {
        val file = png()
        assertFailsWith<IllegalArgumentException> { parseImageReview(file, ChartVision(), useVision = false) }
        assertFailsWith<IllegalStateException> { parseImageReview(file, null, useVision = true) }
        val document = parseImageReview(file, ChartVision(), useVision = true)
        assertTrue(document.charts.isNotEmpty())
    }

    @Test
    fun `PDF 视觉失败写 warning 且后续页继续反解图表`() {
        val pdf = File.createTempFile("str-agent-review-", ".pdf")
        pdf.deleteOnExit()
        org.apache.pdfbox.pdmodel.PDDocument().use { doc ->
            repeat(2) {
                val page = org.apache.pdfbox.pdmodel.PDPage()
                doc.addPage(page)
                org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page).use { stream ->
                    val image = org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject.createFromByteArray(
                        doc,
                        png().readBytes(),
                        "img",
                    )
                    stream.drawImage(image, 50f, 500f, 80f, 40f)
                }
            }
            doc.save(pdf)
        }
        val document = parsePdfReview(pdf, vision = ChartVision(failFirst = true), useVision = true)
        assertTrue(document.warnings.any { it.contains("视觉转写失败") })
        assertTrue(document.charts.isNotEmpty())
    }
}
