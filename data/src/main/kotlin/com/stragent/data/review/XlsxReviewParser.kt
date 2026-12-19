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

private val CHART_XML = Regex("xl/charts/chart\\d*\\.xml")
private val COMMENTS_XML = Regex("xl/comments\\d*\\.xml")
private val CELL_REF = Regex("""^([A-Za-z]+)(\d+)$""")
private val CELL_REF_SCAN = Regex("""\b([A-Z]{1,3})(\d{1,7})\b""")

/**
 * xlsx 审阅解析器 —— 零依赖 ZIP + SAX。
 *
 * 审阅视角要拿到导入视角丢掉的四类信息：
 *  - 公式原文（`<f>`）与缓存值（`<v>`），用于「缓存没重算」检查；
 *  - 合并单元格（`<mergeCells>`）与隐藏行/列（`<row hidden>` / `<col hidden>`）；
 *  - 批注（`xl/comments*.xml`）与隐藏工作表（`<sheet state="hidden">`）；
 *  - 图表（`xl/charts/chart*.xml`）的结构化系列数据。
 *
 * 解析结果统一为 [ReviewDocument]，规则判断不在这里做。
 */
fun parseXlsxReview(file: File, source: ReviewSource? = null): ReviewDocument {
    val resolvedSource = source ?: ReviewSource(
        name = file.name,
        format = ReviewFormat.XLSX,
        uri = file.absolutePath,
        bytes = file.length(),
    )
    ZipFile(file).use { zip ->
        val budget = ZipBudget()
        val props = readCoreProps(zip, budget)
        val shared = parseSharedStrings(zip, budget)
        val workbook = parseWorkbook(zip, budget)
        val rels = readRels(zip, "xl/workbook.xml", budget)
        val blocks = mutableListOf<ReviewBlock>()
        val warnings = mutableListOf<String>()
        var commentAttached = false

        workbook.sheets.forEachIndexed { index, sheet ->
            val sheetPath = rels[sheet.rId] ?: "xl/worksheets/sheet${index + 1}.xml"
            val parsed = parseWorksheet(zip, sheetPath, shared, budget, sheet.name)
            blocks.add(parsed.table)
            blocks.addAll(parsed.formulas)
            warnings.addAll(parsed.warnings)
            if (sheet.hidden) {
                blocks.add(
                    ReviewBlock.Hidden(
                        ReviewLocator(part = "工作簿", sheet = sheet.name),
                        "sheet",
                        "隐藏工作表「${sheet.name}」含 ${parsed.nonEmptyCells} 个非空单元格",
                    ),
                )
            }
            val comments = parseCommentsForSheet(zip, sheetPath, budget, sheet.name)
            if (comments.isNotEmpty()) {
                blocks.addAll(comments)
                commentAttached = true
            }
        }
        if (!commentAttached) {
            val orphan = parseOrphanComments(zip, budget)
            if (orphan.isNotEmpty()) {
                blocks.addAll(orphan)
                warnings.add("批注未找到工作表归属，已按「未归属批注」列出。")
            }
        }
        // R-10：图表→工作表映射：sheet rels → drawing → chart。
        val chartSheets = mutableMapOf<String, String>()
        workbook.sheets.forEachIndexed { index, sheet ->
            val sheetPath = rels[sheet.rId] ?: "xl/worksheets/sheet${index + 1}.xml"
            readRels(zip, sheetPath, budget).values
                .filter { it.contains("/drawings/") }
                .forEach { drawing ->
                    readRels(zip, drawing, budget).values
                        .filter { it.matches(CHART_XML) }
                        .forEach { chart -> chartSheets[chart] = sheet.name }
                }
        }
        val charts = zip.entries().asSequence()
            .map { it.name }
            .filter { it.matches(CHART_XML) }
            .sorted()
            .mapNotNull { name ->
                parseChartData(zip, name, budget)?.let { data ->
                    ReviewBlock.Chart(
                        ReviewLocator(
                            part = "图表",
                            sheet = chartSheets[name],
                            chart = name.substringAfterLast('/'),
                        ),
                        data,
                    )
                }
            }
            .toList()
        blocks.addAll(charts)
        if (charts.isNotEmpty()) {
            warnings.add("图表由 OOXML 结构化读取；已映射 ${chartSheets.size} 张到工作表，趋势线与多轴配对未自动复核。")
        }
        if (workbook.definedNames.isNotEmpty()) {
            warnings.add("工作簿含 ${workbook.definedNames.size} 个定义名称（如 ${workbook.definedNames.keys.take(3).joinToString("、")}）。")
        }
        return ReviewDocument(
            source = resolvedSource,
            title = props.title,
            author = props.author,
            createdAt = props.created,
            modifiedAt = props.modified,
            sheetCount = workbook.sheets.size,
            blocks = blocks,
            warnings = warnings,
            metadata = workbook.definedNames.mapKeys { "definedName.${it.key}" },
        )
    }
}

private data class SheetRef(val name: String, val rId: String, val hidden: Boolean)

private data class WorkbookInfo(val sheets: List<SheetRef>, val definedNames: Map<String, String>)

private fun parseWorkbook(zip: ZipFile, budget: ZipBudget): WorkbookInfo {
    val entry = zip.getEntry("xl/workbook.xml") ?: return WorkbookInfo(emptyList(), emptyMap())
    val sheets = mutableListOf<SheetRef>()
    val names = mutableMapOf<String, String>()
    var currentName: String? = null
    val nameBuffer = StringBuilder()
    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if (qName == "sheet") {
                val name = attributes?.getValue("name") ?: "Sheet${sheets.size + 1}"
                val rId = attributes?.getValue("r:id") ?: ""
                val state = attributes?.getValue("state")
                sheets.add(SheetRef(name, rId, state == "hidden" || state == "veryHidden"))
            } else if (qName == "definedName") {
                currentName = attributes?.getValue("name")
                nameBuffer.setLength(0)
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (currentName != null) nameBuffer.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (qName == "definedName") {
                currentName?.let { names[it] = nameBuffer.toString().trim() }
                currentName = null
            }
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    return WorkbookInfo(sheets, names)
}

private fun parseSharedStrings(zip: ZipFile, budget: ZipBudget): List<String> {
    val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
    val strings = mutableListOf<String>()
    val handler = object : DefaultHandler() {
        private val buffer = StringBuilder()
        private var inSi = false
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if (qName == "si") {
                inSi = true
                buffer.setLength(0)
            }
        }
        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (inSi) buffer.append(ch, start, length)
        }
        override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (qName == "si") {
                strings.add(buffer.toString())
                inSi = false
            }
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    return strings
}

private data class FormulaCell(
    val ref: String,
    val expression: String,
    val cachedValue: String?,
    val numericValue: Double?,
)

private data class ParsedSheet(
    val table: ReviewBlock.Table,
    val formulas: List<ReviewBlock.Formula>,
    val nonEmptyCells: Int,
    val warnings: List<String> = emptyList(),
)

@Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
private fun parseWorksheet(
    zip: ZipFile,
    sheetPath: String,
    shared: List<String>,
    budget: ZipBudget,
    sheetName: String,
): ParsedSheet {
    val entry = zip.getEntry(sheetPath) ?: return ParsedSheet(
        ReviewBlock.Table(ReviewLocator(part = "工作表", sheet = sheetName), name = sheetName, rows = emptyList()),
        emptyList(),
        0,
    )
    val cells = mutableMapOf<Int, MutableMap<Int, String>>()
    val numericCells = linkedMapOf<String, Double>()
    val formulaCells = mutableListOf<FormulaCell>()
    val merges = mutableListOf<MergedRange>()
    val hiddenRows = mutableSetOf<Int>()
    val hiddenCols = mutableSetOf<Int>()

    var currentRow = -1
    var currentRef: String? = null
    var cellType: String? = null
    var valueBuffer: StringBuilder? = null
    var formulaBuffer: StringBuilder? = null
    var inlineBuffer: StringBuilder? = null
    var inValue = false
    var inFormula = false
    var inInline = false

    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            when (qName) {
                "row" -> {
                    currentRow = attributes?.getValue("r")?.toIntOrNull()?.minus(1) ?: (currentRow + 1)
                    if (attributes?.getValue("hidden") == "1" || attributes?.getValue("hidden").equals("true", true)) {
                        hiddenRows.add(currentRow)
                    }
                }
                "c" -> {
                    currentRef = attributes?.getValue("r")
                    cellType = attributes?.getValue("t")
                    valueBuffer = StringBuilder()
                    formulaBuffer = StringBuilder()
                    inlineBuffer = StringBuilder()
                    inValue = false
                    inFormula = false
                    inInline = false
                }
                "f" -> {
                    inFormula = true
                    formulaBuffer = StringBuilder()
                }
                "v" -> inValue = true
                "is" -> inInline = true
                "t" -> if (inInline) inlineBuffer = inlineBuffer ?: StringBuilder()
                "mergeCell" -> attributes?.getValue("ref")?.let { parseRange(it)?.let(merges::add) }
                "col" -> {
                    val hidden = attributes?.getValue("hidden") == "1" || attributes?.getValue("hidden").equals("true", true)
                    if (hidden) {
                        val min = attributes?.getValue("min")?.toIntOrNull() ?: return
                        val max = attributes?.getValue("max")?.toIntOrNull() ?: min
                        for (index in min..max) hiddenCols.add(index - 1)
                    }
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (ch == null || length <= 0) return
            if (inFormula) {
                formulaBuffer?.append(ch, start, length)
            } else if (inInline) {
                inlineBuffer?.append(ch, start, length)
            } else if (inValue) {
                valueBuffer?.append(ch, start, length)
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (qName) {
                "f" -> inFormula = false
                "v" -> inValue = false
                "is" -> inInline = false
                "c" -> {
                    val ref = currentRef
                    if (ref != null) {
                        val position = parseCellRef(ref)
                        if (position != null) {
                            val raw = valueBuffer?.toString()?.trim().orEmpty()
                            val display = displayValue(raw, cellType, inlineBuffer?.toString(), shared)
                            cells.getOrPut(position.first) { mutableMapOf() }[position.second] = display
                            val numeric = raw.toDoubleOrNull() ?: display.toDoubleOrNull()
                            if (numeric != null) numericCells[ref.uppercase()] = numeric
                            val expression = formulaBuffer?.toString()?.trim().orEmpty()
                            if (expression.isNotEmpty()) {
                                formulaCells.add(
                                    FormulaCell(
                                        ref = ref,
                                        expression = expression,
                                        cachedValue = display.takeIf { it.isNotBlank() },
                                        numericValue = display.toDoubleOrNull(),
                                    ),
                                )
                            }
                        }
                    }
                    currentRef = null
                    cellType = null
                    valueBuffer = null
                    formulaBuffer = null
                    inlineBuffer = null
                }
            }
        }
    }
    SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler)

    val rawMaxRow = cells.keys.maxOrNull() ?: -1
    val rawMaxCol = cells.values.flatMap { it.keys }.maxOrNull() ?: -1
    // R-14：单表 20 万单元格 / 5 万行上限；超限按上限截断，避免整表读入内存。
    val maxRow = minOf(rawMaxRow, 49_999)
    val maxCol = if (maxRow < 0) rawMaxCol else {
        val byRows = if (maxRow + 1 > 0) (200_000 / (maxRow + 1)) - 1 else rawMaxCol
        minOf(rawMaxCol, maxOf(0, byRows))
    }
    val sheetWarnings = if (maxRow < rawMaxRow || maxCol < rawMaxCol) {
        listOf("工作表「$sheetName」超过 20 万单元格/5 万行上限，已截断到 ${maxRow + 1} 行 × ${maxCol + 1} 列。")
    } else {
        emptyList()
    }
    val rows = if (maxRow >= 0 && maxCol >= 0) {
        (0..maxRow).map { row ->
            (0..maxCol).map { col -> cells[row]?.get(col).orEmpty() }
        }
    } else {
        emptyList()
    }
    val nonAnchor = mutableListOf<Pair<Int, Int>>()
    merges.forEach { merge ->
        for (r in merge.rowStart..merge.rowEnd) {
            for (c in merge.colStart..merge.colEnd) {
                if ((r != merge.rowStart || c != merge.colStart) && rows.getOrNull(r)?.getOrNull(c)?.isNotBlank() == true) {
                    nonAnchor.add(r to c)
                }
            }
        }
    }
    val boundedValues = numericCells.entries.take(5000).associate { it.key to it.value }
    val formulas = formulaCells.map { formula ->
        val position = parseCellRef(formula.ref)
        val rowHidden = position?.first?.let { it in hiddenRows } == true
        val colHidden = position?.second?.let { it in hiddenCols } == true
        val referencedHidden = CELL_REF_SCAN.findAll(formula.expression).any { match ->
            val ref = match.value
            val pos = parseCellRef(ref) ?: return@any false
            pos.first in hiddenRows || pos.second in hiddenCols
        }
        ReviewBlock.Formula(
            locator = ReviewLocator(part = "工作表", sheet = sheetName, cell = formula.ref),
            data = FormulaData(
                expression = "=${formula.expression}",
                cachedValue = formula.cachedValue,
                cell = formula.ref,
                sheet = sheetName,
                externalReference = formula.expression.contains("["),
                hiddenReference = rowHidden || colHidden || referencedHidden,
                spreadsheet = true,
                cellValues = boundedValues,
            ),
        )
    }
    val table = ReviewBlock.Table(
        locator = ReviewLocator(part = "工作表", sheet = sheetName),
        name = sheetName,
        rows = rows,
        merges = merges,
        headerRows = 1,
        hiddenRows = hiddenRows,
        hiddenColumns = hiddenCols,
        nonAnchorValues = nonAnchor,
    )
    return ParsedSheet(
        table,
        formulas,
        cells.values.sumOf { row -> row.values.count { it.isNotBlank() } },
        sheetWarnings,
    )
}

private fun displayValue(raw: String, type: String?, inline: String?, shared: List<String>): String = when (type) {
    "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
    "inlineStr" -> inline.orEmpty()
    "b" -> if (raw == "1") "TRUE" else "FALSE"
    else -> raw
}

private fun parseCellRef(ref: String): Pair<Int, Int>? {
    val match = CELL_REF.find(ref.trim()) ?: return null
    var col = 0
    for (ch in match.groupValues[1].uppercase()) col = col * 26 + (ch - 'A' + 1)
    val row = match.groupValues[2].toIntOrNull() ?: return null
    return (row - 1) to (col - 1)
}

private fun parseRange(ref: String): MergedRange? {
    val parts = ref.split(':')
    if (parts.size != 2) return null
    val start = parseCellRef(parts[0]) ?: return null
    val end = parseCellRef(parts[1]) ?: return null
    return MergedRange(start.first, end.first, start.second, end.second)
}

private fun parseCommentsForSheet(zip: ZipFile, sheetPath: String, budget: ZipBudget, sheetName: String): List<ReviewBlock.Comment> {
    val rels = readRels(zip, sheetPath, budget)
    val commentPaths = rels.values.filter { it.contains("comments", ignoreCase = true) && it.endsWith(".xml") }
    if (commentPaths.isEmpty()) return emptyList()
    return commentPaths.flatMap { parseCommentsFile(zip, it, budget, sheetName) }
}

private fun parseOrphanComments(zip: ZipFile, budget: ZipBudget): List<ReviewBlock.Comment> {
    val paths = zip.entries().asSequence().map { it.name }
        .filter { it.matches(COMMENTS_XML) }
        .toList()
    return paths.flatMap { parseCommentsFile(zip, it, budget, null) }
}

private fun parseCommentsFile(zip: ZipFile, path: String, budget: ZipBudget, sheetName: String?): List<ReviewBlock.Comment> {
    val entry = zip.getEntry(path) ?: return emptyList()
    val authors = mutableListOf<String>()
    var inAuthors = false
    var authorBuffer: StringBuilder? = null
    var currentRef: String? = null
    var currentAuthor: String? = null
    var commentBuffer: StringBuilder? = null
    val comments = mutableListOf<ReviewBlock.Comment>()
    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            when (qName) {
                "authors" -> inAuthors = true
                "author" -> if (inAuthors) authorBuffer = StringBuilder()
                "comment" -> {
                    currentRef = attributes?.getValue("ref")
                    currentAuthor = attributes?.getValue("authorId")?.toIntOrNull()?.let { authors.getOrNull(it) }
                    commentBuffer = StringBuilder()
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (ch == null || length <= 0) return
            if (authorBuffer != null) authorBuffer!!.append(ch, start, length)
            else if (commentBuffer != null && currentRef != null) commentBuffer!!.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (qName) {
                "authors" -> inAuthors = false
                "author" -> {
                    if (inAuthors) {
                        authorBuffer?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(authors::add)
                    }
                    authorBuffer = null
                }
                "comment" -> {
                    val text = commentBuffer?.toString()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        comments.add(
                            ReviewBlock.Comment(
                                locator = ReviewLocator(part = "批注", sheet = sheetName, cell = currentRef),
                                author = currentAuthor,
                                text = text,
                            ),
                        )
                    }
                    currentRef = null
                    currentAuthor = null
                    commentBuffer = null
                }
            }
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    return comments
}
