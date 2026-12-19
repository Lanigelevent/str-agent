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

private val SLIDE_XML = Regex("ppt/slides/slide\\d+\\.xml")
private val COMMENT_XML = Regex("ppt/comments/comment\\d*\\.xml")

/**
 * pptx 审阅解析器 —— 零依赖 ZIP + SAX。
 *
 * 覆盖：幻灯片顺序、隐藏幻灯片、正文段落、表格、图表、图片替代文本、备注、批注、公式。
 * 不覆盖：动画、切换效果、SmartArt 内部结构（这些不影响方案审阅的核心判据）。
 */
fun parsePptxReview(file: File, source: ReviewSource? = null): ReviewDocument {
    val resolvedSource = source ?: ReviewSource(
        name = file.name,
        format = ReviewFormat.PPTX,
        uri = file.absolutePath,
        bytes = file.length(),
    )
    ZipFile(file).use { zip ->
        val budget = ZipBudget()
        val props = readCoreProps(zip, budget)
        val presentation = zip.getEntry("ppt/presentation.xml")
        val rels = if (presentation != null) readRels(zip, "ppt/presentation.xml", budget) else emptyMap()
        val slideIds = mutableListOf<String>()
        if (presentation != null) {
            val handler = object : DefaultHandler() {
                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    if (qName == "p:sldId") {
                        attributes?.getValue("r:id")?.let(slideIds::add)
                    }
                }
            }
            runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(presentation)), handler) }
        }
        val slidePaths = slideIds.mapNotNull { rels[it] }.ifEmpty {
            zip.entries().asSequence().map { it.name }
                .filter { it.matches(SLIDE_XML) }
                .sortedBy { it.substringAfterLast("slide").substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE }
                .toList()
        }
        val blocks = mutableListOf<ReviewBlock>()
        val warnings = mutableListOf<String>()
        var commentCount = 0
        slidePaths.forEachIndexed { index, slidePath ->
            val parsed = parseSlide(zip, slidePath, index + 1, budget)
            blocks.addAll(parsed.blocks)
            warnings.addAll(parsed.warnings)
            if (parsed.hidden) {
                blocks.add(
                    ReviewBlock.Hidden(
                        ReviewLocator(part = "幻灯片", slide = index + 1),
                        "slide",
                        "隐藏幻灯片：第 ${index + 1} 张",
                    ),
                )
            }
            commentCount += parsed.commentCount
        }
        val comments = parsePptComments(zip, budget)
        blocks.addAll(comments)
        if (comments.isNotEmpty()) {
            warnings.add("演示文稿含 ${comments.size} 条批注；批注未映射到具体幻灯片。")
        }
        val title = props.title ?: blocks.filterIsInstance<ReviewBlock.Paragraph>().firstOrNull { it.text.isNotBlank() }?.text?.take(60)
        return ReviewDocument(
            source = resolvedSource,
            title = title,
            author = props.author,
            createdAt = props.created,
            modifiedAt = props.modified,
            slideCount = slidePaths.size,
            blocks = blocks,
            warnings = warnings,
        )
    }
}

private data class ParsedSlide(
    val blocks: List<ReviewBlock>,
    val hidden: Boolean,
    val warnings: List<String>,
    val commentCount: Int,
)

private fun parseSlide(zip: ZipFile, slidePath: String, slideNumber: Int, budget: ZipBudget): ParsedSlide {
    val entry = zip.getEntry(slidePath) ?: return ParsedSlide(emptyList(), false, listOf("幻灯片 $slideNumber 缺失"), 0)
    val rels = readRels(zip, slidePath, budget)
    val blocks = mutableListOf<ReviewBlock>()
    val warnings = mutableListOf<String>()
    val tableStack = ArrayDeque<PptxTableBuilder>()
    var paragraphBuffer: StringBuilder? = null
    var formulaBuffer: StringBuilder? = null
    var inFormula = false
    var inPic = false
    var hidden = false
    var lastQName: String? = null

    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            lastQName = qName
            when (qName) {
                "p:sld" -> hidden = attributes?.getValue("show") == "0"
                "a:tbl" -> tableStack.addLast(PptxTableBuilder())
                "a:tr" -> tableStack.lastOrNull()?.rows?.add(PptxRowBuilder())
                "a:tc" -> {
                    val cell = PptxCellBuilder(
                        gridSpan = attributes?.getValue("gridSpan")?.toIntOrNull() ?: 1,
                        rowSpan = attributes?.getValue("rowSpan")?.toIntOrNull() ?: 1,
                    )
                    tableStack.lastOrNull()?.rows?.lastOrNull()?.cells?.add(cell)
                }
                "a:p" -> if (tableStack.isEmpty()) paragraphBuffer = StringBuilder()
                "m:oMath" -> {
                    inFormula = true
                    formulaBuffer = StringBuilder()
                }
                "p:pic" -> inPic = true
                "p:cNvPr" -> if (inPic) {
                    val alt = attributes?.getValue("descr")?.takeIf { it.isNotBlank() }
                        ?: attributes?.getValue("title")?.takeIf { it.isNotBlank() }
                    blocks.add(ReviewBlock.Image(ReviewLocator(part = "图片", slide = slideNumber), altText = alt))
                }
                "c:chart" -> {
                    val id = attributes?.getValue("r:id")
                    val chartPath = id?.let { rels[it] }
                    if (chartPath != null) {
                        parseChartData(zip, chartPath, budget)?.let { data ->
                            blocks.add(
                                ReviewBlock.Chart(
                                    ReviewLocator(part = "图表", slide = slideNumber, chart = chartPath.substringAfterLast('/')),
                                    data,
                                ),
                            )
                        } ?: warnings.add("第 $slideNumber 张幻灯片的图表 ${chartPath.substringAfterLast('/')} 解析失败。")
                    }
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (ch == null || length <= 0) return
            when (lastQName) {
                "m:t" -> formulaBuffer?.append(ch, start, length)
                "a:t" -> {
                    if (tableStack.isNotEmpty()) {
                        tableStack.last().rows.lastOrNull()?.cells?.lastOrNull()?.text?.append(ch, start, length)
                    } else {
                        paragraphBuffer?.append(ch, start, length)
                    }
                }
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (qName) {
                "a:p" -> {
                    if (tableStack.isEmpty()) {
                        val text = paragraphBuffer?.toString()?.trim().orEmpty()
                        paragraphBuffer = null
                        if (text.isNotEmpty()) {
                            blocks.add(ReviewBlock.Paragraph(ReviewLocator(part = "正文", slide = slideNumber), text))
                        }
                    }
                }
                "a:tc" -> Unit
                "a:tr" -> Unit
                "a:tbl" -> {
                    val table = tableStack.removeLastOrNull()
                    if (table != null && tableStack.isEmpty()) {
                        blocks.add(table.toBlock(slideNumber))
                    }
                }
                "m:oMath" -> {
                    val expression = formulaBuffer?.toString()?.trim().orEmpty()
                    if (expression.isNotEmpty()) {
                        blocks.add(
                            ReviewBlock.Formula(
                                ReviewLocator(part = "公式", slide = slideNumber),
                                FormulaData(expression = expression, spreadsheet = false),
                            ),
                        )
                    }
                    formulaBuffer = null
                    inFormula = false
                }
                "p:pic" -> inPic = false
            }
            lastQName = null
        }
    }
    val xml = budget.open(zip.getInputStream(entry))
    runCatching { SafeXml.newSaxParser().parse(xml, handler) }.onFailure {
        warnings.add("第 $slideNumber 张幻灯片解析失败：${it.message ?: "XML 结构异常"}")
    }

    val notes = rels.values.filter { it.contains("notesSlide", ignoreCase = true) }
        .flatMap { readTextRuns(zip, it, budget, "a:t") }
    notes.forEach { text ->
        blocks.add(ReviewBlock.Paragraph(ReviewLocator(part = "备注", slide = slideNumber), text))
    }
    return ParsedSlide(blocks, hidden, warnings, 0)
}

private fun parsePptComments(zip: ZipFile, budget: ZipBudget): List<ReviewBlock.Comment> {
    val authors = mutableMapOf<Int, String>()
    zip.getEntry("ppt/commentAuthors.xml")?.let { entry ->
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                if (qName == "p:cmAuthor") {
                    val id = attributes?.getValue("id")?.toIntOrNull() ?: return
                    val name = attributes?.getValue("name") ?: return
                    authors[id] = name
                }
            }
        }
        runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    }
    val comments = mutableListOf<ReviewBlock.Comment>()
    val paths = zip.entries().asSequence().map { it.name }
        .filter { it.matches(COMMENT_XML) }
        .sorted()
        .toList()
    paths.forEach { path ->
        val entry = zip.getEntry(path) ?: return@forEach
        var authorId: Int? = null
        var date: String? = null
        var textBuffer: StringBuilder? = null
        var inText = false
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (qName) {
                    "p:cm" -> {
                        authorId = attributes?.getValue("authorId")?.toIntOrNull()
                        date = attributes?.getValue("dt")
                        textBuffer = StringBuilder()
                    }
                    "p:text" -> inText = true
                }
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (inText && ch != null && length > 0) textBuffer?.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (qName) {
                    "p:text" -> inText = false
                    "p:cm" -> {
                        val text = textBuffer?.toString()?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            comments.add(
                                ReviewBlock.Comment(
                                    locator = ReviewLocator(part = "批注"),
                                    author = authorId?.let { authors[it] },
                                    text = text,
                                    date = date,
                                ),
                            )
                        }
                        textBuffer = null
                    }
                }
            }
        }
        runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    }
    return comments
}

private class PptxTableBuilder {
    val rows = mutableListOf<PptxRowBuilder>()
}

private class PptxRowBuilder {
    val cells = mutableListOf<PptxCellBuilder>()
}

private class PptxCellBuilder(val gridSpan: Int, val rowSpan: Int) {
    val text = StringBuilder()
}

@Suppress("NestedBlockDepth")
private fun PptxTableBuilder.toBlock(slideNumber: Int): ReviewBlock.Table {
    val positioned = rows.map { row ->
        var col = 0
        row.cells.map { cell ->
            val start = col
            col += cell.gridSpan.coerceAtLeast(1)
            PptxPositionedCell(cell, start)
        }
    }
    val maxCols = positioned.maxOfOrNull { row -> row.maxOfOrNull { it.start + it.cell.gridSpan } ?: 0 } ?: 0
    val grid = positioned.map { row ->
        val cells = MutableList(maxCols) { "" }
        row.forEach { cells[it.start] = it.cell.text.toString().trim() }
        cells
    }
    val merges = mutableListOf<MergedRange>()
    positioned.forEachIndexed { rowIndex, row ->
        row.forEach { cell ->
            val span = cell.cell.gridSpan.coerceAtLeast(1)
            val rowSpan = cell.cell.rowSpan.coerceAtLeast(1)
            if (span > 1 || rowSpan > 1) {
                merges.add(
                    MergedRange(
                        rowIndex, (rowIndex + rowSpan - 1).coerceAtMost(grid.lastIndex),
                        cell.start, (cell.start + span - 1).coerceAtMost(maxCols - 1),
                    ),
                )
            }
        }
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
    return ReviewBlock.Table(
        locator = ReviewLocator(part = "表格", slide = slideNumber),
        name = "表格（第 $slideNumber 张）",
        rows = grid,
        merges = merges,
        headerRows = 1,
        nonAnchorValues = nonAnchor,
    )
}

private data class PptxPositionedCell(val cell: PptxCellBuilder, val start: Int)
