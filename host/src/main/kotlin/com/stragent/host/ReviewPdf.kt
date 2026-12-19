package com.stragent.host

import com.stragent.core.review.ChartData
import com.stragent.core.review.ChartPoint
import com.stragent.core.review.ChartSeries
import com.stragent.core.review.FormulaData
import com.stragent.core.review.ReviewBlock
import com.stragent.core.review.ReviewDocument
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewLocator
import com.stragent.core.review.ReviewSource
import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionImage
import com.stragent.core.ports.VisionRequest
import com.stragent.data.VisionPrompts
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper

/**
 * PDF 审阅解析器（宿主层，复用 PDFBox）。
 *
 * 纯文本 PDF：逐页抽文本，按空行/段落与「多空格分栏」启发式还原段落与表格；
 * 扫描件/位图页：在视觉可用时按页转写（默认最多 2 页，避免审阅成本失控），
 * 并尝试把图表反解成系列数据。
 *
 * 诚实边界：PDF 没有 docx/xlsx 那种结构语义，表格是启发式还原；
 * 报告会明确写「PDF 表格为文本行启发式提取」。
 */
private val PDF_TABLE_SPLIT = Regex("""\t| {2,}""")

@Suppress("CyclomaticComplexMethod", "NestedBlockDepth", "LongMethod")
internal fun parsePdfReview(
    file: File,
    source: ReviewSource? = null,
    vision: VisionClient? = null,
    useVision: Boolean = true,
    maxVisionPages: Int = 2,
    visionChartExtraction: Boolean = true,
): ReviewDocument {
    val resolved = source ?: ReviewSource(
        name = file.name,
        format = ReviewFormat.PDF,
        uri = file.absolutePath,
        bytes = file.length(),
    )
    val blocks = mutableListOf<ReviewBlock>()
    val warnings = mutableListOf<String>()
    var pageCount = 0
    var title: String? = null
    var author: String? = null
    var created: String? = null
    var modified: String? = null

    Loader.loadPDF(file).use { pdf: PDDocument ->
        pageCount = pdf.numberOfPages
        val pageLimit = minOf(pageCount, 500)
        if (pageCount > pageLimit) {
            warnings.add("PDF 共 $pageCount 页，超过 500 页上限；仅解析前 $pageLimit 页。")
        }
        val info = pdf.documentInformation
        title = info.title?.takeIf { it.isNotBlank() }
        author = info.author?.takeIf { it.isNotBlank() }
        created = info.creationDate?.toInstant()?.toString()
        modified = info.modificationDate?.toInstant()?.toString()
        val stripper = PDFTextStripper().apply { sortByPosition = true }
        val renderer = if (useVision && vision?.isAvailable() == true) PDFRenderer(pdf) else null
        val visionLimit = maxVisionPages.coerceAtLeast(0)
        var visionPages = 0

        for (pageIndex in 1..pageLimit) {
            stripper.startPage = pageIndex
            stripper.endPage = pageIndex
            val text = runCatching { stripper.getText(pdf) }.getOrElse { "" }
            val lines = text.lines().map { it.trimEnd() }
            blocks.addAll(pdfBlocks(lines, pageIndex))
            val page = pdf.getPage(pageIndex - 1)
            val annotations = runCatching { page.annotations }.getOrElse { emptyList() }
            annotations.forEach { annotation ->
                when (annotation) {
                    is PDAnnotationText -> {
                        val content = annotation.contents?.trim().orEmpty()
                        if (content.isNotEmpty()) {
                            blocks.add(
                                ReviewBlock.Comment(
                                    ReviewLocator(part = "批注", page = pageIndex),
                                    author = annotation.titlePopup,
                                    text = content,
                                    date = annotation.modifiedDate,
                                ),
                            )
                        }
                    }
                    is PDAnnotationLink -> {
                        val uri = (annotation.action as? PDActionURI)?.uri
                        if (uri != null && (uri.startsWith("http://") || uri.startsWith("https://"))) {
                            blocks.add(ReviewBlock.Link(ReviewLocator(part = "链接", page = pageIndex), uri))
                        }
                    }
                }
            }
            val imageCount = runCatching {
                val resources = page.resources
                resources?.xObjectNames?.count { name -> resources.isImageXObject(name) } ?: 0
            }.getOrElse { 0 }
            if (imageCount > 0) {
                blocks.add(
                    ReviewBlock.Image(
                        ReviewLocator(part = "页面位图", page = pageIndex),
                        altText = "第 $pageIndex 页含 $imageCount 个位图（可能是图表/扫描图）",
                    ),
                )
                if (renderer != null && visionPages < visionLimit) {
                    visionPages += 1
                    runCatching {
                        val image = renderer.renderImageWithDPI(pageIndex - 1, 110f)
                        val bytes = ByteArrayOutputStream()
                        ImageIO.write(image, "png", bytes)
                        val base64 = java.util.Base64.getEncoder().encodeToString(bytes.toByteArray())
                        val result = vision!!.describe(
                            VisionRequest(
                                image = VisionImage.Inline(base64, "image/png"),
                                prompt = VisionPrompts.reviewImage(),
                                maxTokens = 1200,
                            ),
                        )
                        blocks.add(
                            ReviewBlock.Image(
                                ReviewLocator(part = "视觉转写", page = pageIndex),
                                altText = "第 $pageIndex 页视觉转写",
                                visionText = result.text,
                            ),
                        )
                        // R-09：图表页再用抽取提示词反解一次；读不出 JSON 时保留转写，不伪造数据。
                        if (visionChartExtraction) {
                            val series = runCatching {
                                vision.describe(
                                    VisionRequest(
                                        image = VisionImage.Inline(base64, "image/png"),
                                        prompt = VisionPrompts.extractSeries(),
                                        maxTokens = 800,
                                    ),
                                ).text
                            }.getOrNull()
                            if (series != null) extractPdfChart(series, pageIndex)?.let(blocks::add)
                        }
                    }.onFailure {
                        warnings.add("第 $pageIndex 页视觉转写失败：${it.message ?: "视觉服务异常"}")
                    }
                }
            }
        }
        if (renderer != null && visionPages >= visionLimit && visionLimit > 0) {
            warnings.add("PDF 视觉转写最多处理 $visionLimit 页；其余含图页面仅计数，未转写。")
        }
    }
    warnings.add("PDF 表格为文本行启发式提取；无边框/多栏排版可能被识别为段落。")
    return ReviewDocument(
        source = resolved,
        title = title ?: blocks.filterIsInstance<ReviewBlock.Paragraph>().firstOrNull()?.text?.take(60),
        author = author,
        createdAt = created,
        modifiedAt = modified,
        pageCount = pageCount,
        blocks = blocks,
        warnings = warnings,
    )
}

@Suppress("CyclomaticComplexMethod")
private fun pdfBlocks(lines: List<String>, page: Int): List<ReviewBlock> {
    val blocks = mutableListOf<ReviewBlock>()
    val tableGroups = mutableListOf<MutableList<List<String>>>()
    var currentTable: MutableList<List<String>>? = null
    var paragraph = StringBuilder()
    var paragraphStart = 0

    fun flushParagraph() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) {
            blocks.add(ReviewBlock.Paragraph(ReviewLocator(part = "正文", page = page, paragraph = paragraphStart), text))
        }
        paragraph = StringBuilder()
    }

    lines.forEachIndexed { index, raw ->
        val line = raw.trim()
        if (line.isEmpty()) {
            flushParagraph()
            currentTable?.let { tableGroups.add(it) }
            currentTable = null
            return@forEachIndexed
        }
        val cells = line.split(PDF_TABLE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        if (cells.size >= 2) {
            if (currentTable == null) {
                flushParagraph()
                currentTable = mutableListOf()
                paragraphStart = index + 1
            }
            currentTable!!.add(cells)
            return@forEachIndexed
        }
        currentTable?.let { tableGroups.add(it) }
        currentTable = null
        if (line.contains("=") && line.any { it.isDigit() } && line.length <= 200) {
            flushParagraph()
            blocks.add(
                ReviewBlock.Formula(
                    ReviewLocator(part = "公式", page = page, line = index + 1),
                    FormulaData(expression = line, spreadsheet = false),
                ),
            )
        } else {
            if (paragraph.isEmpty()) paragraphStart = index + 1
            paragraph.append(line).append(' ')
        }
    }
    flushParagraph()
    currentTable?.let { tableGroups.add(it) }
    tableGroups.forEachIndexed { tableIndex, rows ->
        if (rows.size >= 2 && rows.maxOf { it.size } >= 2) {
            val widths = rows.map { it.size }.toSet()
            blocks.add(
                ReviewBlock.Table(
                    locator = ReviewLocator(part = "表格", page = page, line = tableIndex + 1),
                    name = "PDF 表格 ${tableIndex + 1}（第 $page 页）",
                    rows = rows,
                    headerRows = 1,
                    confidence = if (widths.size == 1) "medium" else "low",
                    method = "text-lines",
                ),
            )
        }
    }
    return blocks
}

private fun extractPdfChart(text: String, page: Int): ReviewBlock.Chart? {
    val series = runCatching { VisionPrompts.parseSeries(text) }.getOrNull() ?: return null
    val title = runCatching { series["title"]?.jsonPrimitive?.content }.getOrNull()
    val seriesArray = series["series"] as? JsonArray ?: return null
    val parsed = seriesArray.mapNotNull { item ->
        val obj = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
        val name = runCatching { obj["name"]?.jsonPrimitive?.content }.getOrNull().orEmpty()
        val points = (obj["points"] as? JsonArray).orEmpty().mapNotNull { point ->
            val p = runCatching { point.jsonObject }.getOrNull() ?: return@mapNotNull null
            val x = runCatching { p["x"]?.jsonPrimitive?.content }.getOrNull().orEmpty()
            val y = runCatching { p["y"]?.jsonPrimitive?.content?.toDoubleOrNull() }.getOrNull()
            ChartPoint(x, y)
        }
        ChartSeries(name.ifBlank { "系列" }, points)
    }
    if (parsed.isEmpty()) return null
    return ReviewBlock.Chart(
        ReviewLocator(part = "图表", page = page, chart = "视觉反解"),
        ChartData(title = title, chartType = "vision", series = parsed),
    )
}

private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
