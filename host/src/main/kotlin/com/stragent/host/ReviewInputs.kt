package com.stragent.host

import com.stragent.core.review.ChartData
import com.stragent.core.review.ChartPoint
import com.stragent.core.review.ChartSeries
import com.stragent.core.review.ReviewBlock
import com.stragent.core.review.ReviewDocument
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewLocator
import com.stragent.core.review.ReviewSource
import com.stragent.core.review.WebCheck
import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionImage
import com.stragent.core.ports.VisionRequest
import com.stragent.data.VisionPrompts
import java.io.File
import java.net.URI
import java.nio.charset.Charset
import java.nio.file.Files
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val CHARSET = Regex("""charset=["']?([\w-]+)""", RegexOption.IGNORE_CASE)
private val HTML_TITLE = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
private val META_AUTHOR = Regex("""<meta[^>]+name=["']author["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
private val META_DATE = Regex("""<meta[^>]+(?:property|name)=["'](?:article:published_time|date)["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
private val SCRIPT_BLOCK = Regex("""<(script|style|noscript|head|nav|footer)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
private val HTML_HEADING = Regex("""<h([1-3])[^>]*>([\s\S]*?)</h\1>""", RegexOption.IGNORE_CASE)
private val HTML_PARAGRAPH = Regex("""<p[^>]*>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
private val HTML_TABLE = Regex("""<table[^>]*>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
private val HTML_ROW = Regex("""<tr[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
private val HTML_CELL = Regex("""<t[hd][^>]*>([\s\S]*?)</t[hd]>""", RegexOption.IGNORE_CASE)
private val HTML_LINK = Regex("""<a[^>]+href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
private val DOUBLE_NEWLINE = Regex("""\n{2,}""")
private val MD_HEADING = Regex("""^#{1,6}\s+(.*)$""")

private val BR = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val BLOCK_END = Regex("""</(?:p|div|li|tr|h[1-6])>""", RegexOption.IGNORE_CASE)
private val TAG = Regex("""<[^>]+>""")
private val SPACES = Regex("""[ \t]+""")
private val TRIPLE_NEWLINE = Regex("""\n{3,}""")

/** 链接 / 纯文本 / 图片三种输入的审阅适配（宿主层，负责网络与视觉）。 */

internal fun detectHtmlCharset(bytes: ByteArray): Charset {
    // R-07：charset 声明可能出现在 2KB 之后（长 head/注释）；整段按 Latin-1 扫，
    // 只用于找 ASCII 的 charset=，真正的正文仍按检测到的字符集解码。
    val head = String(bytes, Charsets.ISO_8859_1)
    return CHARSET.find(head)?.groupValues?.get(1)
        ?.let { runCatching { Charset.forName(it) }.getOrNull() }
        ?: Charsets.UTF_8
}

internal fun fetchText(url: String): String {
    val tempDir = Files.createTempDirectory("str-agent-review-").toFile()
    try {
        val fetched = ObjectStorage.fetch(url, tempDir)
        val bytes = fetched.file.readBytes()
        // R-12：单页 5MB 上限；ObjectStorage 的通用上限更宽，审阅侧单独收紧。
        if (bytes.size > 5 * 1024 * 1024) {
            throw IllegalArgumentException("链接内容超过 5MB 审阅上限：${bytes.size / 1024 / 1024}MB")
        }
        return String(bytes, detectHtmlCharset(bytes))
    } finally {
        tempDir.deleteRecursively()
    }
}

@Suppress("CyclomaticComplexMethod")
internal fun parseLinkReview(url: String): ReviewDocument {
    val html = fetchText(url)
    val title = HTML_TITLE
        .find(html)?.groupValues?.get(1)?.let(HtmlText::stripTags)?.trim()?.takeIf { it.isNotBlank() }
    val author = META_AUTHOR
        .find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    val date = META_DATE
        .find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    val clean = html
        .replace(SCRIPT_BLOCK, "")
    val blocks = mutableListOf<ReviewBlock>()
    var index = 1
    HTML_HEADING.findAll(clean).forEach { match ->
        val text = HtmlText.stripTags(match.groupValues[2]).trim()
        if (text.isNotEmpty()) blocks.add(ReviewBlock.Heading(ReviewLocator(part = "正文", paragraph = index++), match.groupValues[1].toInt(), text))
    }
    HTML_PARAGRAPH.findAll(clean).forEach { match ->
        val text = HtmlText.stripTags(match.groupValues[1]).trim()
        if (text.isNotEmpty()) blocks.add(ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = index++), text))
    }
    HTML_TABLE.findAll(clean).forEach { tableMatch ->
        val rows = mutableListOf<List<String>>()
        HTML_ROW.findAll(tableMatch.groupValues[1]).forEach { rowMatch ->
            val cells = HTML_CELL
                .findAll(rowMatch.groupValues[1])
                .map { HtmlText.stripTags(it.groupValues[1]).trim() }
                .toList()
            if (cells.isNotEmpty()) rows.add(cells)
        }
        if (rows.isNotEmpty()) {
            blocks.add(
                ReviewBlock.Table(
                    ReviewLocator(part = "表格", paragraph = index++),
                    name = "网页表格 ${rows.size} 行",
                    rows = rows,
                    headerRows = 1,
                ),
            )
        }
    }
    val base = runCatching { URI(url) }.getOrNull()
    HTML_LINK.findAll(clean).forEach { match ->
        val href = match.groupValues[1].trim()
        val absolute = runCatching { base?.resolve(href)?.toString() }.getOrNull() ?: href
        if (absolute.startsWith("http://") || absolute.startsWith("https://")) {
            blocks.add(ReviewBlock.Link(ReviewLocator(part = "链接", paragraph = index++), absolute, HtmlText.stripTags(match.groupValues[2]).trim()))
        }
    }
    if (blocks.none { it is ReviewBlock.Paragraph } && blocks.none { it is ReviewBlock.Heading }) {
        val text = HtmlText.stripTags(clean)
        text.split(DOUBLE_NEWLINE).filter { it.isNotBlank() }.take(80).forEach {
            blocks.add(ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = index++), it.trim()))
        }
    }
    return ReviewDocument(
        source = ReviewSource(name = title ?: url, format = ReviewFormat.LINK, uri = url),
        title = title,
        author = author,
        createdAt = date,
        blocks = blocks,
        warnings = listOf("网页正文由 HTML 标签抽取；脚本动态渲染的内容可能缺失。"),
    )
}

internal fun parseTextReview(text: String, name: String? = null): ReviewDocument {
    val blocks = mutableListOf<ReviewBlock>()
    var paragraph = 0
    var tableIndex = 0
    var lines = text.lines()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if (line.trimStart().startsWith("|")) {
            val table = mutableListOf<String>()
            while (i < lines.size && lines[i].trimStart().startsWith("|")) {
                table.add(lines[i])
                i++
            }
            val rows = table.map { row ->
                row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
            }.filter { !it.all { cell -> cell.all { ch -> ch == '-' || ch == ':' || ch == ' ' } } }
            if (rows.isNotEmpty()) {
                blocks.add(
                    ReviewBlock.Table(
                        ReviewLocator(part = "表格", line = ++tableIndex),
                        name = "文本表格 $tableIndex",
                        rows = rows,
                        headerRows = 1,
                    ),
                )
            }
            continue
        }
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        paragraph += 1
        val heading = MD_HEADING.find(trimmed)
        if (heading != null) {
            blocks.add(
                ReviewBlock.Heading(
                    ReviewLocator(part = "正文", paragraph = paragraph),
                    trimmed.takeWhile { it == '#' }.length,
                    heading.groupValues[1].trim(),
                ),
            )
        } else {
            blocks.add(ReviewBlock.Paragraph(ReviewLocator(part = "正文", paragraph = paragraph), trimmed))
        }
        i++
    }
    val title = blocks.filterIsInstance<ReviewBlock.Heading>().firstOrNull()?.text ?: name
    return ReviewDocument(
        source = ReviewSource(name = name ?: "粘贴文本", format = ReviewFormat.TEXT),
        title = title,
        blocks = blocks,
    )
}

internal fun parseImageReview(file: File, vision: VisionClient?, useVision: Boolean = true): ReviewDocument {
    if (!useVision) throw IllegalArgumentException("审阅图片需要开启视觉转写（useVision=true）")
    if (vision == null || !vision.isAvailable()) {
        throw IllegalStateException("视觉能力不可用：请先配置支持视觉的模型与 Key，或改为提供文档/表格")
    }
    val review = vision.describe(
        VisionRequest(
            image = VisionImage.LocalFile(file.absolutePath),
            prompt = VisionPrompts.reviewImage(),
            maxTokens = 1600,
        ),
    )
    val blocks = mutableListOf<ReviewBlock>(
        ReviewBlock.Image(
            ReviewLocator(part = "图片", line = 1),
            altText = file.name,
            visionText = review.text,
        ),
    )
    runCatching {
        val series = vision.describe(
            VisionRequest(
                image = VisionImage.LocalFile(file.absolutePath),
                prompt = VisionPrompts.extractSeries(),
                maxTokens = 1200,
                temperature = 0.1,
            ),
        )
        val json = VisionPrompts.parseSeries(series.text)
        val title = runCatching { json["title"]?.jsonPrimitive?.content }.getOrNull()
        val seriesArray = json["series"] as? JsonArray ?: return@runCatching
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
        if (parsed.isNotEmpty()) {
            blocks.add(
                ReviewBlock.Chart(
                    ReviewLocator(part = "图表", chart = "视觉反解"),
                    ChartData(title = title, chartType = "vision", series = parsed),
                ),
            )
        }
    }
    return ReviewDocument(
        source = ReviewSource(name = file.name, format = ReviewFormat.IMAGE, uri = file.absolutePath, bytes = file.length()),
        title = file.nameWithoutExtension,
        blocks = blocks,
        warnings = listOf("图片内容由视觉模型转写；数字与图表读数需人工复核。"),
    )
}

internal fun verifyWebLinks(urls: List<String>): List<WebCheck> =
    urls.map { it.trim() }.filter { it.startsWith("http://") || it.startsWith("https://") }.distinct().take(10).map { url ->
        runCatching {
            val html = fetchText(url)
            val title = HTML_TITLE
                .find(html)?.groupValues?.get(1)?.let(HtmlText::stripTags)?.trim()
            WebCheck(
                url = url,
                reachable = true,
                title = title,
                note = "已读取正文",
                level = if (title.isNullOrBlank()) "link" else "title",
            )
        }.getOrElse { error ->
            WebCheck(url = url, reachable = false, note = error.message?.take(160) ?: "访问失败")
        }
    }

internal object HtmlText {
    fun stripTags(html: String): String = html
        .replace(BR, "\n")
        .replace(BLOCK_END, "\n")
        .replace(TAG, " ")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
        .replace(SPACES, " ")
        .replace(TRIPLE_NEWLINE, "\n\n")
        .trim()
}

private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
