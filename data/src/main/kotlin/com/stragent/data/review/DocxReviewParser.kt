package com.stragent.data.review

import com.stragent.data.ZipBudget

import com.stragent.core.review.ChartData
import com.stragent.core.review.FormulaData
import com.stragent.core.review.MergedRange
import com.stragent.core.review.ReviewBlock
import com.stragent.core.review.ReviewDocument
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewLocator
import com.stragent.core.review.ReviewSource
import com.stragent.core.security.SafeXml
import java.io.File
import java.util.zip.ZipFile
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

private val HEADER_XML = Regex("word/header\\d*\\.xml")
private val FOOTER_XML = Regex("word/footer\\d*\\.xml")
private val CHART_XML = Regex("word/charts/chart\\d*\\.xml")
private val HEADING_STYLE = Regex("""(?:Heading|标题)\s*(\d)""", RegexOption.IGNORE_CASE)

/**
 * docx 审阅解析器 —— 零依赖 ZIP + SAX。
 *
 * 与导入用的 `DocxBodyParser` 不同：审阅要看见「正文之外」的东西——
 * 批注、修订、隐藏文字、公式、图片替代文本、页眉页脚、内嵌图表与合并单元格。
 * 解析结果统一为 [ReviewDocument]，不在这里做规则判断。
 */
fun parseDocxReview(file: File, source: ReviewSource? = null): ReviewDocument {
    val resolvedSource = source ?: ReviewSource(
        name = file.name,
        format = ReviewFormat.DOCX,
        uri = file.absolutePath,
        bytes = file.length(),
    )
    ZipFile(file).use { zip ->
        val budget = ZipBudget()
        val props = readCoreProps(zip, budget)
        val rels = readRels(zip, "word/document.xml", budget)
        val handler = DocxReviewHandler(rels)
        zip.getEntry("word/document.xml")?.let { entry ->
            SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler)
        }
        val comments = parseDocxComments(zip, budget, handler.commentAnchors)
        val headers = zip.entries().asSequence()
            .map { it.name }
            .filter { it.matches(HEADER_XML) }
            .sorted()
            .flatMap { readTextRuns(zip, it, budget) }
            .map { ReviewBlock.Paragraph(ReviewLocator(part = "页眉"), it) }
            .toList()
        val footers = zip.entries().asSequence()
            .map { it.name }
            .filter { it.matches(FOOTER_XML) }
            .sorted()
            .flatMap { readTextRuns(zip, it, budget) }
            .map { ReviewBlock.Paragraph(ReviewLocator(part = "页脚"), it) }
            .toList()
        val charts = zip.entries().asSequence()
            .map { it.name }
            .filter { it.matches(CHART_XML) }
            .sorted()
            .mapNotNull { name ->
                parseChartData(zip, name, budget)?.let { data ->
                    ReviewBlock.Chart(ReviewLocator(part = "图表", chart = name.substringAfterLast('/')), data)
                }
            }
            .toList()
        val mediaCount = zip.entries().asSequence().count { it.name.startsWith("word/media/") }
        val warnings = mutableListOf<String>()
        if (mediaCount > 0 && handler.images.size < mediaCount) {
            warnings.add("文档含 $mediaCount 张图片，其中 ${handler.images.size} 张解析到替代文本；其余图片仅计数。")
        }
        if (charts.isNotEmpty()) {
            warnings.add("图表由 OOXML 结构化读取；趋势线、误差线与多轴配对未纳入自动复核。")
        }
        if (handler.tableRowsTruncated) {
            warnings.add("表格行数超过单表 5 万行上限，超出部分已截断。")
        }
        if (handler.nestedTableSeen) {
            warnings.add("文档含嵌套表格；内层表格按独立表解析，外层单元格中的嵌套内容不参与外层表行数。")
        }
        return ReviewDocument(
            source = resolvedSource,
            title = props.title,
            author = props.author,
            createdAt = props.created,
            modifiedAt = props.modified,
            pageCount = props.pages,
            blocks = handler.blocks + comments + headers + footers + charts,
            warnings = warnings,
        )
    }
}

private data class CommentBuilder(
    val id: String?,
    val author: String?,
    val date: String?,
    val resolved: Boolean,
    val text: StringBuilder = StringBuilder(),
)

private fun parseDocxComments(
    zip: ZipFile,
    budget: ZipBudget,
    anchors: Map<String, Int>,
): List<ReviewBlock.Comment> {
    val entry = zip.getEntry("word/comments.xml") ?: return emptyList()
    val comments = mutableListOf<ReviewBlock.Comment>()
    var current: CommentBuilder? = null
    val handler = object : DefaultHandler() {
        @Suppress("CyclomaticComplexMethod")
    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if (qName == "w:comment") {
                val done = attributes?.getValue("w15:done") ?: attributes?.getValue("w:done")
                current = CommentBuilder(
                    id = attributes?.getValue("w:id"),
                    author = attributes?.getValue("w:author"),
                    date = attributes?.getValue("w:date"),
                    resolved = done == "1" || done.equals("true", ignoreCase = true),
                )
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            current?.text?.append(ch, start, length)
        }

        @Suppress("CyclomaticComplexMethod")
    override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (qName == "w:comment") {
                current?.let { builder ->
                    val text = builder.text.toString().trim()
                    if (text.isNotEmpty()) {
                        comments.add(
                            ReviewBlock.Comment(
                                locator = ReviewLocator(
                                    part = "批注",
                                    line = builder.id?.toIntOrNull(),
                                    paragraph = builder.id?.let { anchors[it] },
                                ),
                                author = builder.author,
                                text = text,
                                resolved = builder.resolved,
                                date = builder.date,
                            ),
                        )
                    }
                }
                current = null
            }
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    return comments
}

internal class DocxReviewHandler(private val rels: Map<String, String>) : DefaultHandler() {

    val blocks = mutableListOf<ReviewBlock>()
    val images = mutableListOf<ReviewBlock.Image>()

    private val tableStack = ArrayDeque<TableBuilder>()
    internal var tableRowsTruncated = false
    internal var nestedTableSeen = false
    private val rowStack = ArrayDeque<RowBuilder>()
    private val cellStack = ArrayDeque<CellBuilder>()
    private val revisionStack = ArrayDeque<RevisionBuilder>()
    /** R-11：批注 id → 起锚段落号（由 w:commentRangeStart 记录）。 */
    internal val commentAnchors = mutableMapOf<String, Int>()

    private var paragraph: StringBuilder? = null
    private var paragraphStyle: String? = null
    private var paragraphIndex = 0
    private var tableIndex = 0
    private var hiddenRun = false
    private var hiddenBuffer = StringBuilder()
    private var formulaBuffer: StringBuilder? = null
    private var inFormula = false
    private var hyperlinkId: String? = null
    private var linkBuffer: StringBuilder? = null

    private val inTable: Boolean get() = tableStack.isNotEmpty()

    @Suppress("CyclomaticComplexMethod")
    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
        lastQName = qName
        when (qName) {
            "w:tbl" -> {
                if (tableStack.isNotEmpty()) nestedTableSeen = true
                tableStack.addLast(TableBuilder())
                tableIndex += 1
            }
            "w:tr" -> {
                val row = RowBuilder()
                rowStack.addLast(row)
                val table = tableStack.lastOrNull()
                if (table != null && table.rows.size >= 50_000) {
                    tableRowsTruncated = true
                } else {
                    table?.rows?.add(row)
                }
            }
            "w:tc" -> {
                val cell = CellBuilder()
                rowStack.lastOrNull()?.cells?.add(cell)
                cellStack.addLast(cell)
            }
            "w:p" -> {
                if (!inTable) {
                    paragraph = StringBuilder()
                    paragraphStyle = null
                }
            }
            "w:pStyle" -> if (!inTable) paragraphStyle = attributes?.getValue("w:val")
            "w:r" -> hiddenRun = false
            "w:vanish" -> hiddenRun = true
            "w:gridSpan" -> attributes?.getValue("w:val")?.toIntOrNull()?.let { span ->
                cellStack.lastOrNull()?.gridSpan = span.coerceAtLeast(1)
            }
            "w:vMerge" -> {
                val value = attributes?.getValue("w:val")
                cellStack.lastOrNull()?.vMerge = value ?: "continue"
            }
            "w:commentRangeStart" -> {
                attributes?.getValue("w:id")?.let { id -> commentAnchors.putIfAbsent(id, paragraphIndex) }
            }
            "w:ins", "w:del", "w:moveFrom", "w:moveTo" -> {
                revisionStack.addLast(
                    RevisionBuilder(
                        kind = qName.removePrefix("w:"),
                        author = attributes?.getValue("w:author"),
                        date = attributes?.getValue("w:date"),
                    ),
                )
            }
            "m:oMath" -> {
                inFormula = true
                formulaBuffer = StringBuilder()
            }
            "m:t" -> if (inFormula) Unit
            "w:hyperlink" -> {
                hyperlinkId = attributes?.getValue("r:id")
                linkBuffer = StringBuilder()
            }
            "w:tab" -> appendText(if (inTable) "\t" else " ")
            "w:br" -> appendText(if (inTable) "\n" else " ")
            "wp:docPr" -> {
                val alt = attributes?.getValue("descr")?.takeIf { it.isNotBlank() }
                    ?: attributes?.getValue("title")?.takeIf { it.isNotBlank() }
                val image = ReviewBlock.Image(
                    locator = ReviewLocator(part = "图片", line = images.size + 1),
                    altText = alt,
                )
                images.add(image)
                blocks.add(image)
            }
        }
    }

    override fun characters(ch: CharArray?, start: Int, length: Int) {
        if (ch == null || length <= 0) return
        val text = String(ch, start, length)
        when (lastQName) {
            "m:t" -> formulaBuffer?.append(text)
            "w:t" -> {
                appendText(text)
                if (hiddenRun && !inFormula) hiddenBuffer.append(text)
                if (linkBuffer != null && !inFormula) linkBuffer!!.append(text)
                revisionStack.lastOrNull()?.let { revision ->
                    if (revision.kind != "delete") revision.text.append(text)
                }
            }
            "w:delText" -> revisionStack.lastOrNull()?.text?.append(text)
        }
    }

    @Suppress("CyclomaticComplexMethod")
    override fun endElement(uri: String?, localName: String?, qName: String?) {
        when (qName) {
            "w:tc" -> {
                val cell = cellStack.removeLastOrNull() ?: return
                if (cellStack.isNotEmpty()) {
                    cellStack.last().text.append(cell.text).append('\t')
                }
            }
            "w:tr" -> {
                if (tableStack.size > 1 && cellStack.isNotEmpty()) cellStack.last().text.append('\n')
                rowStack.removeLastOrNull()
            }
            "w:tbl" -> {
                val table = tableStack.removeLastOrNull() ?: return
                if (tableStack.isEmpty()) {
                    blocks.add(table.toBlock(tableIndex))
                } else if (cellStack.isNotEmpty()) {
                    cellStack.last().text.append('\n')
                }
            }
            "w:p" -> {
                if (!inTable) finishParagraph()
            }
            "w:r" -> hiddenRun = false
            "w:ins", "w:del", "w:moveFrom", "w:moveTo" -> {
                revisionStack.removeLastOrNull()?.let { revision ->
                    val text = revision.text.toString().trim()
                    if (text.isNotEmpty() || revision.author != null) {
                        blocks.add(
                            ReviewBlock.Revision(
                                locator = ReviewLocator(part = "正文", paragraph = paragraphIndex + 1),
                                kind = revision.kind,
                                author = revision.author,
                                text = text,
                                date = revision.date,
                            ),
                        )
                    }
                }
            }
            "m:oMath" -> {
                val expression = formulaBuffer?.toString()?.trim().orEmpty()
                if (expression.isNotEmpty()) {
                    blocks.add(
                        ReviewBlock.Formula(
                            ReviewLocator(part = "公式", paragraph = paragraphIndex + 1),
                            FormulaData(expression = expression, spreadsheet = false),
                        ),
                    )
                }
                formulaBuffer = null
                inFormula = false
            }
            "w:hyperlink" -> {
                val id = hyperlinkId
                val text = linkBuffer?.toString()?.trim().orEmpty()
                val url = id?.let { rels[it] }
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    blocks.add(
                        ReviewBlock.Link(
                            ReviewLocator(part = "链接", paragraph = paragraphIndex + 1),
                            url = url,
                            text = text.ifBlank { null },
                        ),
                    )
                }
                hyperlinkId = null
                linkBuffer = null
            }
        }
        lastQName = null
    }

    private fun finishParagraph() {
        val text = paragraph?.toString()?.trim().orEmpty()
        paragraph = null
        if (text.isNotEmpty()) {
            paragraphIndex += 1
            val level = headingLevel(paragraphStyle)
            val locator = ReviewLocator(part = "正文", paragraph = paragraphIndex)
            if (level > 0) {
                blocks.add(ReviewBlock.Heading(locator, level, text))
            } else {
                blocks.add(ReviewBlock.Paragraph(locator, text))
            }
        }
        val hidden = hiddenBuffer.toString().trim()
        hiddenBuffer = StringBuilder()
        if (hidden.isNotEmpty()) {
            blocks.add(
                ReviewBlock.Hidden(
                    ReviewLocator(part = "正文", paragraph = paragraphIndex.coerceAtLeast(1)),
                    "text",
                    "隐藏文字：${hidden.take(120)}",
                ),
            )
        }
    }

    private fun headingLevel(style: String?): Int {
        if (style == null) return 0
        if (style.contains("Title", ignoreCase = true)) return 1
        val match = HEADING_STYLE.find(style)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun appendText(text: String) {
        when {
            cellStack.isNotEmpty() -> cellStack.last().text.append(text)
            else -> paragraph?.append(text)
        }
    }

    private var lastQName: String? = null

    internal class TableBuilder {
        val rows = mutableListOf<RowBuilder>()
    }

    internal class RowBuilder {
        val cells = mutableListOf<CellBuilder>()
    }

    internal class CellBuilder {
        val text = StringBuilder()
        var gridSpan: Int = 1
        var vMerge: String? = null
    }

    private class RevisionBuilder(
        val kind: String,
        val author: String?,
        val date: String?,
    ) {
        val text = StringBuilder()
    }
}

@Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
private fun DocxReviewHandler.TableBuilder.toBlock(index: Int): ReviewBlock.Table {
    val positioned = rows.map { row ->
        var col = 0
        row.cells.map { cell ->
            val start = col
            col += cell.gridSpan.coerceAtLeast(1)
            PositionedCell(cell, start)
        }
    }
    val maxCols = positioned.maxOfOrNull { row -> row.maxOfOrNull { it.start + it.cell.gridSpan } ?: 0 } ?: 0
    val grid = positioned.map { row ->
        val cells = MutableList(maxCols) { "" }
        row.forEach { positionedCell ->
            cells[positionedCell.start] = positionedCell.cell.text.toString().trim()
        }
        cells
    }
    val merges = mutableListOf<MergedRange>()
    positioned.forEachIndexed { rowIndex, row ->
        row.forEach { positionedCell ->
            val span = positionedCell.cell.gridSpan.coerceAtLeast(1)
            if (span > 1) {
                merges.add(
                    MergedRange(
                        rowIndex, rowIndex,
                        positionedCell.start, positionedCell.start + span - 1,
                    ),
                )
            }
        }
    }
    val openVertical = mutableMapOf<Int, Int>()
    positioned.forEachIndexed { rowIndex, row ->
        row.forEach { positionedCell ->
            when (positionedCell.cell.vMerge) {
                "restart" -> {
                    openVertical[positionedCell.start] = rowIndex
                }
                "continue" -> {
                    if (!openVertical.containsKey(positionedCell.start)) openVertical[positionedCell.start] = rowIndex
                }
                else -> {
                    openVertical.remove(positionedCell.start)?.let { start ->
                        if (rowIndex - 1 > start) merges.add(MergedRange(start, rowIndex - 1, positionedCell.start, positionedCell.start))
                    }
                }
            }
        }
    }
    val lastRow = positioned.size - 1
    openVertical.forEach { (col, start) ->
        if (lastRow > start) merges.add(MergedRange(start, lastRow, col, col))
    }
    val nonAnchor = mutableListOf<Pair<Int, Int>>()
    merges.forEach { merge ->
        for (r in merge.rowStart..merge.rowEnd) {
            for (c in merge.colStart..merge.colEnd) {
                if ((r != merge.rowStart || c != merge.colStart) && grid.getOrNull(r)?.getOrNull(c)?.isNotBlank() == true) {
                    nonAnchor.add(r to c)
                }
            }
        }
    }
    val maxColIndex = grid.maxOfOrNull { it.size } ?: 0
    return ReviewBlock.Table(
        locator = ReviewLocator(part = "表格", line = index),
        name = "表格 $index",
        rows = grid,
        merges = merges.distinct(),
        headerRows = 1,
        hiddenRows = emptySet(),
        hiddenColumns = emptySet(),
        nonAnchorValues = nonAnchor,
    )
}

private data class PositionedCell(val cell: DocxReviewHandler.CellBuilder, val start: Int)
