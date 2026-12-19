package com.stragent.data.review

import com.stragent.data.ZipBudget

import com.stragent.core.review.ChartData
import com.stragent.core.review.ChartPoint
import com.stragent.core.review.ChartSeries
import com.stragent.core.security.SafeXml
import java.io.InputStream
import java.util.zip.ZipFile
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * OOXML 审阅解析的共享底座：关系、核心属性、图表 XML。
 *
 * 这里只做「读包内的 XML」，不解释业务；业务规则在 core/review。
 * 所有解析都过 [SafeXml]（XXE 边界）与 ZipBudget（压缩炸弹边界）。
 */
internal data class OoxmlCoreProps(
    val title: String? = null,
    val author: String? = null,
    val created: String? = null,
    val modified: String? = null,
    val pages: Int? = null,
    val slides: Int? = null,
)

/** 读取 docProps/core.xml + app.xml */
internal fun readCoreProps(zip: ZipFile, budget: ZipBudget): OoxmlCoreProps {
    var title: String? = null
    var author: String? = null
    var created: String? = null
    var modified: String? = null
    zip.getEntry("docProps/core.xml")?.let { entry ->
        val values = mutableMapOf<String, String>()
        val handler = object : DefaultHandler() {
            private val buffer = StringBuilder()
            private var current: String? = null
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                current = qName
                buffer.setLength(0)
            }
            override fun characters(ch: CharArray?, start: Int, length: Int) {
                buffer.append(ch, start, length)
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) {
                if (qName != null && qName == current && buffer.isNotBlank()) values[qName] = buffer.toString().trim()
                current = null
            }
        }
        runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
        title = values["dc:title"]
        author = values["dc:creator"]
        created = values["dcterms:created"]
        modified = values["dcterms:modified"]
    }
    var pages: Int? = null
    var slides: Int? = null
    zip.getEntry("docProps/app.xml")?.let { entry ->
        val values = mutableMapOf<String, String>()
        val handler = object : DefaultHandler() {
            private val buffer = StringBuilder()
            private var current: String? = null
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                current = qName
                buffer.setLength(0)
            }
            override fun characters(ch: CharArray?, start: Int, length: Int) {
                buffer.append(ch, start, length)
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) {
                if (qName != null && qName == current && buffer.isNotBlank()) values[qName] = buffer.toString().trim()
                current = null
            }
        }
        runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
        pages = values["Pages"]?.toIntOrNull()
        slides = values["Slides"]?.toIntOrNull()
    }
    return OoxmlCoreProps(title, author, created, modified, pages, slides)
}

/** 读取一个 part 的关系表：rId → 解析后的包内路径 */
internal fun readRels(zip: ZipFile, partPath: String, budget: ZipBudget): Map<String, String> {
    val relPath = relsPathOf(partPath)
    val entry = zip.getEntry(relPath) ?: return emptyMap()
    val baseDir = partPath.substringBeforeLast('/', "")
    val result = mutableMapOf<String, String>()
    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if (qName == "Relationship") {
                val id = attributes?.getValue("Id") ?: return
                val target = attributes.getValue("Target") ?: return
                if (attributes.getValue("TargetMode").equals("External", ignoreCase = true)) {
                    result[id] = target
                } else {
                    result[id] = resolvePartPath(baseDir, target)
                }
            }
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    return result
}

/** `word/document.xml` → `word/_rels/document.xml.rels` */
internal fun relsPathOf(partPath: String): String {
    val dir = partPath.substringBeforeLast('/', "")
    val name = partPath.substringAfterLast('/')
    return if (dir.isEmpty()) "_rels/$name.rels" else "$dir/_rels/$name.rels"
}

/** 相对目标路径 → 包内绝对路径（处理 `../` 与 `/` 前缀） */
internal fun resolvePartPath(baseDir: String, target: String): String {
    if (target.startsWith("/")) return target.removePrefix("/")
    val parts = (if (baseDir.isEmpty()) mutableListOf() else baseDir.split('/').toMutableList())
    target.split('/').forEach { segment ->
        when (segment) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts.add(segment)
        }
    }
    return parts.joinToString("/")
}

/** 读取一个 XML entry 的全部文本（用于 header/footer 这种短 XML） */
internal fun readTextRuns(zip: ZipFile, entryName: String, budget: ZipBudget, tag: String = "w:t"): List<String> {
    val entry = zip.getEntry(entryName) ?: return emptyList()
    val runs = mutableListOf<String>()
    val handler = object : DefaultHandler() {
        private val buffer = StringBuilder()
        private var inTag = false
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            if (qName == tag) {
                inTag = true
                buffer.setLength(0)
            }
        }
        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (inTag) buffer.append(ch, start, length)
        }
        override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (qName == tag) {
                inTag = false
                val text = buffer.toString().trim()
                if (text.isNotEmpty()) runs.add(text)
            }
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }
    return runs
}

/**
 * OOXML 图表 XML → [ChartData]。
 *
 * 覆盖：图表类型、标题、系列名、分类、数值、图例、数据标签、纵轴 min/max、对数轴、3D。
 * 不覆盖：趋势线、误差线、复合图的多轴配对——这些在报告中以「未结构化」提示。
 */
internal fun parseChartData(zip: ZipFile, entryName: String, budget: ZipBudget): ChartData? {
    val entry = zip.getEntry(entryName) ?: return null
    val state = ChartState()
    val stack = ArrayDeque<String>()
    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            stack.addLast(qName ?: "")
            when (qName) {
                "c:ser" -> state.startSeries()
                "c:tx" -> state.inSeriesName = true
                "c:val", "c:yVal" -> state.inSeriesValues = true
                "c:cat", "c:xVal" -> state.inCategories = true
                "c:valAx" -> state.inValueAxis = true
                "c:scaling" -> state.inScaling = true
                "c:min" -> if (state.inValueAxis) state.currentAxisField = "min"
                "c:max" -> if (state.inValueAxis) state.currentAxisField = "max"
                "c:logBase" -> if (state.inValueAxis) state.currentAxisField = "log"
                "c:legend" -> state.hasLegend = true
                "c:dLbls" -> state.hasDataLabels = true
                "c:view3D" -> state.threeD = true
                "c:pt" -> state.startPoint(attributes?.getValue("idx")?.toIntOrNull() ?: -1)
                "c:chart" -> Unit
            }
            if (qName != null && qName in CHART_TYPES && state.chartType == "unknown") {
                state.chartType = qName.removePrefix("c:")
                if (qName.contains("3D", ignoreCase = true)) state.threeD = true
            }
            if (qName == "c:title" && !state.inValueAxis && state.seriesDepth == 0) {
                state.inChartTitle = true
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (stack.lastOrNull() == "c:v" || stack.lastOrNull() == "a:t") {
                state.appendText(ch, start, length)
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (qName) {
                "c:tx" -> state.inSeriesName = false
                "c:val", "c:yVal" -> state.inSeriesValues = false
                "c:cat", "c:xVal" -> state.inCategories = false
                "c:pt" -> state.endPoint()
                "c:title" -> {
                    if (state.inChartTitle) {
                        state.title = state.titleText.toString().trim().ifBlank { null }
                        state.inChartTitle = false
                    }
                }
                "c:ser" -> state.endSeries()
                "c:valAx" -> state.inValueAxis = false
                "c:scaling" -> state.inScaling = false
                "c:min", "c:max", "c:logBase" -> state.currentAxisField = null
                "c:v" -> state.flushText()
                "a:t" -> state.flushText()
            }
            stack.removeLastOrNull()
        }
    }
    runCatching { SafeXml.newSaxParser().parse(budget.open(zip.getInputStream(entry)), handler) }.getOrElse { return null }
    return state.build()
}

private val CHART_TYPES = setOf(
    "c:barChart", "c:bar3DChart", "c:lineChart", "c:line3DChart", "c:pieChart", "c:pie3DChart",
    "c:doughnutChart", "c:scatterChart", "c:areaChart", "c:area3DChart", "c:radarChart", "c:bubbleChart",
)

private class ChartState {
    var chartType: String = "unknown"
    var title: String? = null
    var hasLegend = false
    var hasDataLabels = false
    var threeD = false
    var inChartTitle = false
    var inSeriesName = false
    var inSeriesValues = false
    var inCategories = false
    var inValueAxis = false
    var inScaling = false
    var currentAxisField: String? = null
    var axisMin: Double? = null
    var axisMax: Double? = null
    var logScale = false
    var titleText = StringBuilder()
    var seriesDepth = 0

    private val series = mutableListOf<SeriesBuilder>()
    private var current: SeriesBuilder? = null
    private var pointIndex = -1

    fun startSeries() {
        seriesDepth += 1
        current = SeriesBuilder()
        series.add(current!!)
    }

    fun endSeries() {
        seriesDepth = (seriesDepth - 1).coerceAtLeast(0)
        pointIndex = -1
        current = null
    }

    fun startPoint(idx: Int) {
        pointIndex = idx
    }

    fun endPoint() {
        pointIndex = -1
    }

    fun appendText(ch: CharArray?, start: Int, length: Int) {
        if (inChartTitle) titleText.append(ch, start, length)
        else if (inSeriesName) current?.nameBuffer?.append(ch, start, length)
        else if (inSeriesValues) pointText.append(ch, start, length)
        else if (inCategories) pointText.append(ch, start, length)
        else if (inValueAxis) pointText.append(ch, start, length)
    }

    private var pointText = StringBuilder()

    fun flushText() {
        val text = pointText.toString().trim()
        pointText = StringBuilder()
        if (text.isEmpty()) return
        val idx = pointIndex
        when {
            inSeriesValues -> {
                val key = if (idx >= 0) idx else current!!.values.size
                current!!.values[key] = text.toDoubleOrNull()
            }
            inCategories -> {
                val key = if (idx >= 0) idx else current!!.categories.size
                current!!.categories[key] = text
            }
            inValueAxis -> {
                val numeric = text.toDoubleOrNull()
                when (currentAxisField) {
                    "min" -> axisMin = numeric
                    "max" -> axisMax = numeric
                    "log" -> logScale = numeric != null && numeric > 0
                }
            }
        }
    }

    fun build(): ChartData {
        val built = series.mapIndexed { index, builder ->
            val points = mutableListOf<ChartPoint>()
            val max = maxOf(builder.values.keys.maxOrNull() ?: -1, builder.categories.keys.maxOrNull() ?: -1)
            for (i in 0..max) {
                points.add(ChartPoint(builder.categories[i].orEmpty(), builder.values[i]))
            }
            ChartSeries(builder.nameBuffer.toString().trim().ifBlank { "系列 ${index + 1}" }, points)
        }
        return ChartData(
            title = title,
            chartType = chartType,
            series = built,
            hasLegend = hasLegend,
            hasDataLabels = hasDataLabels,
            axisMin = axisMin,
            axisMax = axisMax,
            logScale = logScale,
            threeD = threeD,
        )
    }

    private class SeriesBuilder {
        val nameBuffer = StringBuilder()
        val values = mutableMapOf<Int, Double?>()
        val categories = mutableMapOf<Int, String>()
    }
}
