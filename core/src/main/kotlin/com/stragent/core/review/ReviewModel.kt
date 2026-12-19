package com.stragent.core.review

/**
 * 方案审阅的领域模型 —— 与具体文件格式解耦。
 *
 * 解析器（docx / xlsx / pptx / pdf / image / link）只负责把材料翻译成
 * [ReviewDocument]；检查器与报告器只依赖本模型，不感知 OOXML / PDF 细节。
 * 这样新增一种输入格式不会牵动审阅规则，反之亦然。
 */
enum class ReviewFormat(val label: String) {
    DOCX("Word 文档"),
    XLSX("Excel 工作簿"),
    PPTX("PowerPoint 演示文稿"),
    PDF("PDF 文档"),
    IMAGE("图片"),
    LINK("网页链接"),
    TEXT("纯文本"),
    UNKNOWN("未知格式"),
}

/** 风险等级：阻断 > 重要 > 建议 > 提示 */
enum class ReviewSeverity(val rank: Int, val label: String) {
    BLOCKER(0, "阻断"),
    MAJOR(1, "重要"),
    MINOR(2, "建议"),
    INFO(3, "提示"),
}

/** 审阅发现所属维度 */
enum class ReviewCategory(val label: String) {
    SOURCE("材料"),
    STRUCTURE("结构"),
    NUMBER("数字"),
    CHART("图表"),
    FORMULA("公式"),
    TABLE("表格"),
    HIDDEN("隐藏内容"),
    COMMENT("批注"),
    REVISION("修订"),
    STANDARD("规范"),
    WEB("联网核实"),
    ACCESSIBILITY("可读性"),
}

/** 定位：页码 / 工作表 / 幻灯片 / 段落 / 单元格 / 行号，至少有一项非空 */
data class ReviewLocator(
    val part: String = "正文",
    val page: Int? = null,
    val sheet: String? = null,
    val slide: Int? = null,
    val paragraph: Int? = null,
    val cell: String? = null,
    val line: Int? = null,
    val chart: String? = null,
) {
    /** 人类可读的位置描述（如 `第 2 页 / 第 5 段 / 单元格 B3`） */
    fun label(): String = buildList {
        if (part.isNotBlank()) add(part)
        page?.let { add("第 $it 页") }
        sheet?.let { add("工作表「$it」") }
        slide?.let { add("第 $it 张幻灯片") }
        paragraph?.let { add("第 $it 段") }
        cell?.let { add("单元格 $it") }
        line?.let { add("第 $it 行") }
        chart?.let { add("图表 $it") }
    }.joinToString(" / ")
}

/** 合并单元格范围（行列均从 0 起；end 为包含端） */
data class MergedRange(
    val rowStart: Int,
    val rowEnd: Int,
    val colStart: Int,
    val colEnd: Int,
) {
    val rowSpan: Int get() = rowEnd - rowStart + 1
    val colSpan: Int get() = colEnd - colStart + 1
    val area: Int get() = rowSpan * colSpan
    fun label(): String = "${colName(colStart)}${rowStart + 1}:${colName(colEnd)}${rowEnd + 1}"

    private fun colName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + n % 26).toChar())
            n = n / 26 - 1
        }
        return sb.reverse().toString()
    }
}

/** 图表数据点 */
data class ChartPoint(val x: String, val y: Double?)

/** 图表系列 */
data class ChartSeries(val name: String, val points: List<ChartPoint>)

/** 图表的结构化信息（从 OOXML chart XML 或视觉反解得到） */
data class ChartData(
    val title: String? = null,
    val chartType: String = "unknown",
    val series: List<ChartSeries> = emptyList(),
    val hasLegend: Boolean = false,
    val hasDataLabels: Boolean = false,
    val axisMin: Double? = null,
    val axisMax: Double? = null,
    val logScale: Boolean = false,
    val threeD: Boolean = false,
    val sourceNote: String? = null,
) {
    val pointCount: Int get() = series.sumOf { it.points.size }
    val valueCount: Int get() = series.sumOf { s -> s.points.count { it.y != null } }
}

/** 公式单元格信息 */
data class FormulaData(
    val expression: String,
    val cachedValue: String? = null,
    val cell: String? = null,
    val sheet: String? = null,
    val externalReference: Boolean = false,
    val hiddenReference: Boolean = false,
    /** true = 电子表格公式（有缓存值/可重算）；false = 文档中的数学公式 */
    val spreadsheet: Boolean = true,
    /** 同一工作表内可供公式求值的数值单元格（解析器截断到有界数量） */
    val cellValues: Map<String, Double> = emptyMap(),
) {
    val errorValue: String? get() = cachedValue?.takeIf { it.trim().startsWith("#") }
}

/** 正文块：解析器按文档顺序输出 */
sealed interface ReviewBlock {
    val locator: ReviewLocator

    data class Heading(override val locator: ReviewLocator, val level: Int, val text: String) : ReviewBlock

    data class Paragraph(override val locator: ReviewLocator, val text: String) : ReviewBlock

    data class Table(
        override val locator: ReviewLocator,
        val name: String? = null,
        val rows: List<List<String>> = emptyList(),
        val merges: List<MergedRange> = emptyList(),
        val headerRows: Int = 1,
        val hiddenRows: Set<Int> = emptySet(),
        val hiddenColumns: Set<Int> = emptySet(),
        /** 合并区域内非左上角锚点却带值的单元格（行, 列） */
        val nonAnchorValues: List<Pair<Int, Int>> = emptyList(),
        /** 表格还原置信度：high / medium / low；PDF 文本行启发式会标 low。 */
        val confidence: String? = null,
        /** 还原方法：text-lines / ooxml / html 等。 */
        val method: String? = null,
    ) : ReviewBlock {
        val rowCount: Int get() = rows.size
        val columnCount: Int get() = rows.maxOfOrNull { it.size } ?: 0
    }

    data class Chart(override val locator: ReviewLocator, val data: ChartData) : ReviewBlock

    data class Formula(override val locator: ReviewLocator, val data: FormulaData) : ReviewBlock

    data class Image(
        override val locator: ReviewLocator,
        val altText: String? = null,
        val caption: String? = null,
        val visionText: String? = null,
    ) : ReviewBlock

    data class Comment(
        override val locator: ReviewLocator,
        val author: String? = null,
        val text: String,
        val resolved: Boolean = false,
        val date: String? = null,
    ) : ReviewBlock

    data class Revision(
        override val locator: ReviewLocator,
        val kind: String,
        val author: String? = null,
        val text: String,
        val date: String? = null,
    ) : ReviewBlock

    data class Hidden(override val locator: ReviewLocator, val kind: String, val detail: String) : ReviewBlock

    data class Link(override val locator: ReviewLocator, val url: String, val text: String? = null) : ReviewBlock
}

/** 材料来源 */
data class ReviewSource(
    val name: String,
    val format: ReviewFormat,
    val uri: String? = null,
    val bytes: Long? = null,
    val sha256: String? = null,
)

/** 一份待审阅材料 */
data class ReviewDocument(
    val source: ReviewSource,
    val title: String? = null,
    val author: String? = null,
    val createdAt: String? = null,
    val modifiedAt: String? = null,
    val pageCount: Int? = null,
    val sheetCount: Int? = null,
    val slideCount: Int? = null,
    val blocks: List<ReviewBlock> = emptyList(),
    val warnings: List<String> = emptyList(),
    val metadata: Map<String, String> = emptyMap(),
) {
    val paragraphs: List<ReviewBlock.Paragraph> get() = blocks.filterIsInstance<ReviewBlock.Paragraph>()
    val headings: List<ReviewBlock.Heading> get() = blocks.filterIsInstance<ReviewBlock.Heading>()
    val tables: List<ReviewBlock.Table> get() = blocks.filterIsInstance<ReviewBlock.Table>()
    val charts: List<ReviewBlock.Chart> get() = blocks.filterIsInstance<ReviewBlock.Chart>()
    val formulas: List<ReviewBlock.Formula> get() = blocks.filterIsInstance<ReviewBlock.Formula>()
    val images: List<ReviewBlock.Image> get() = blocks.filterIsInstance<ReviewBlock.Image>()
    val comments: List<ReviewBlock.Comment> get() = blocks.filterIsInstance<ReviewBlock.Comment>()
    val revisions: List<ReviewBlock.Revision> get() = blocks.filterIsInstance<ReviewBlock.Revision>()
    val hidden: List<ReviewBlock.Hidden> get() = blocks.filterIsInstance<ReviewBlock.Hidden>()
    val links: List<ReviewBlock.Link> get() = blocks.filterIsInstance<ReviewBlock.Link>()

    /** 纯文本视图（用于关键词/结构检查） */
    fun text(): String = blocks.joinToString("\n") { block ->
        when (block) {
            is ReviewBlock.Heading -> block.text
            is ReviewBlock.Paragraph -> block.text
            is ReviewBlock.Table -> block.rows.joinToString("\n") { it.joinToString(" | ") }
            is ReviewBlock.Chart -> block.data.title ?: ""
            is ReviewBlock.Formula -> block.data.expression
            is ReviewBlock.Image -> listOfNotNull(block.altText, block.caption, block.visionText).joinToString(" ")
            is ReviewBlock.Comment -> block.text
            is ReviewBlock.Revision -> block.text
            is ReviewBlock.Hidden -> block.detail
            is ReviewBlock.Link -> listOfNotNull(block.text, block.url).joinToString(" ")
        }
    }
}

/** 一条审阅发现 */
data class ReviewFinding(
    val id: String,
    val severity: ReviewSeverity,
    val category: ReviewCategory,
    val title: String,
    val locator: ReviewLocator?,
    val evidence: String,
    val impact: String,
    val suggestion: String,
    val standardClause: String? = null,
    val verified: Boolean = false,
    val sources: List<String> = emptyList(),
)

/** 数字溯源状态 */
enum class TraceStatus(val label: String) {
    TRACED("已溯源"),
    UNTRACED("未溯源"),
    STRUCTURAL("结构性数字"),
}

/** 一次数字出现 */
data class NumberOccurrence(
    val raw: String,
    val value: Double,
    val unit: String?,
    val locator: ReviewLocator,
    val context: String,
)

/** 数字溯源结果 */
data class NumberTrace(
    val occurrence: NumberOccurrence,
    val status: TraceStatus,
    val sources: List<String> = emptyList(),
)

/** 数字统计与问题 */
data class NumberAnalysis(
    val traces: List<NumberTrace> = emptyList(),
    val tableFindings: List<ReviewFinding> = emptyList(),
) {
    val untraced: List<NumberTrace> get() = traces.filter { it.status == TraceStatus.UNTRACED }
    val traced: List<NumberTrace> get() = traces.filter { it.status == TraceStatus.TRACED }
    val structural: List<NumberTrace> get() = traces.filter { it.status == TraceStatus.STRUCTURAL }
    val findings: List<ReviewFinding> get() = tableFindings
}

/** 联网核实结果（由宿主实现，core 只消费） */
data class WebCheck(
    val url: String,
    val reachable: Boolean,
    val status: Int? = null,
    val title: String? = null,
    val note: String? = null,
    /** 核实级别：link（可达）/ title（读到标题）/ claim（检索到独立来源） */
    val level: String = "title",
    /** claim 级核实命中的关键词；空 = 未命中 */
    val matchedTerms: List<String> = emptyList(),
)

/** 规范检查项类型 */
enum class StandardCheck {
    HAS_TITLE,
    HAS_AUTHOR,
    HAS_DATE,
    HAS_VERSION,
    HAS_SOURCE,
    HAS_UNITS,
    HAS_METHOD,
    HAS_CONCLUSION,
    HAS_RISK,
    HAS_ACTION,
    CHART_SOURCE,
    FORMULA_EXPLAINED,
    NUMBER_TRACE,
    TABLE_HEADER,
    NO_HIDDEN,
    NO_PENDING_REVISION,
    NO_OPEN_COMMENT,
    LINK_REACHABLE,
}

/** 一条规范条款 */
data class StandardClause(
    val id: String,
    val title: String,
    val requirement: String,
    val severity: ReviewSeverity,
    val check: StandardCheck,
    /** R-19：可选参数（minCount / keywords / section），不执行任意代码。 */
    val params: Map<String, String> = emptyMap(),
)

/** 一个规范档案（内置或自定义） */
data class ReviewStandard(
    val id: String,
    val name: String,
    val description: String,
    val clauses: List<StandardClause>,
)

/** 审阅报告的一段 */
data class ReviewSection(val title: String, val body: String)

/** 7 段审阅报告 */
data class ReviewReport(
    val title: String,
    val verdict: String,
    val riskLevel: ReviewSeverity,
    val sections: List<ReviewSection>,
) {
    fun markdown(): String = buildString {
        append("# ").append(title).append("\n\n")
        append("**结论：**").append(verdict).append("　**风险等级：**").append(riskLevel.label).append("\n\n")
        sections.forEachIndexed { index, section ->
            append("## ").append(index + 1).append(". ").append(section.title).append("\n\n")
            append(section.body.trim()).append("\n\n")
        }
    }.trimEnd()
}

/** 审阅的完整结果 */
data class ReviewOutcome(
    val document: ReviewDocument,
    val findings: List<ReviewFinding>,
    val numbers: NumberAnalysis,
    val standard: ReviewStandard,
    val webChecks: List<WebCheck>,
    val report: ReviewReport,
) {
    val blockerCount: Int get() = findings.count { it.severity == ReviewSeverity.BLOCKER }
    val majorCount: Int get() = findings.count { it.severity == ReviewSeverity.MAJOR }
    val minorCount: Int get() = findings.count { it.severity == ReviewSeverity.MINOR }
    val infoCount: Int get() = findings.count { it.severity == ReviewSeverity.INFO }
}
