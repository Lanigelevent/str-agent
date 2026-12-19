package com.stragent.core.review

/**
 * 审阅能力的产品文案与报告模板。
 *
 * 单独成文件的原因与 `InsightPrompt.kt` 相同：这些中文是**产品内容本体**
 * （报告章节、风险说明、规范条款），不是该走 i18n 的 UI 文案；集中放置后
 * 规则代码只负责判据，文案可被审阅者逐句校对。
 */
object ReviewText {

    const val REPORT_TITLE = "方案审阅报告"

    val SECTION_TITLES = listOf(
        "审阅范围与材料清单",
        "总体结论与风险分级",
        "结构与表达",
        "数据与数字溯源",
        "图表、公式与表格",
        "隐藏内容、批注与修订",
        "规范对照、联网核实与修订清单",
    )

    const val VERDICT_PASS = "可交付：未发现阻断或重要问题"
    const val VERDICT_REVISE = "需修订：存在重要问题，修订后可复核"
    const val VERDICT_BLOCK = "不可交付：存在阻断问题，需先处理再送审"

    const val NO_ITEMS = "本维度未发现问题。"
    const val COVERAGE_NOTE = "覆盖说明"

    // ---- 结构 ----
    const val F_EMPTY_DOC_TITLE = "材料没有可审阅的正文"
    const val F_EMPTY_DOC_SUGGEST = "确认文件是否损坏、是否扫描件、是否为空模板；补齐正文后重新送审。"
    const val F_NO_TITLE_TITLE = "缺少材料标题"
    const val F_NO_TITLE_SUGGEST = "在首页/首行给出材料名称与版本；标题是审阅范围的第一锚点。"
    const val F_NO_HEADING_TITLE = "缺少章节标题"
    const val F_NO_HEADING_SUGGEST = "按「背景—方案—数据—风险—建议」补章节标题，长文必须有可跳读的层级。"
    const val F_LONG_PARAGRAPH_TITLE = "段落过长，影响手机端阅读"
    const val F_LONG_PARAGRAPH_SUGGEST = "把超过 300 字的段落拆成 2–3 段，首句先给结论。"
    const val F_DUP_HEADING_TITLE = "章节标题重复"
    const val F_DUP_HEADING_SUGGEST = "合并同名章节或改用可区分的标题，避免读者无法定位。"

    // ---- 数字 ----
    const val F_NUMBER_UNTRACED_TITLE = "数字未在表格/图表/公式中找到出处"
    const val F_NUMBER_UNTRACED_IMPACT = "读者无法复核该数字；对外汇报时会被视为「拍脑袋」。"
    const val F_NUMBER_UNTRACED_SUGGEST = "在正文附近补表格/图表/公式出处，或改写成定性表述。"
    const val F_TOTAL_MISMATCH_TITLE = "合计行与明细加总不一致"
    const val F_TOTAL_MISMATCH_IMPACT = "合计口径错误会直接污染结论。"
    const val F_TOTAL_MISMATCH_SUGGEST = "核对合计公式与明细范围；在表下注明「合计=各明细之和」及排除项。"
    const val F_PERCENT_SUM_TITLE = "占比列合计不等于 100%"
    const val F_PERCENT_SUM_IMPACT = "占比不闭合通常意味着分母或分类口径不一致。"
    const val F_PERCENT_SUM_SUGGEST = "核对分母、四舍五入与「其他」项；在表下注明占比口径。"
    const val F_NUMBER_STRUCTURAL = "结构性数字（年份/序号/日期/版本）不计入溯源分母。"

    // ---- 图表 ----
    const val F_CHART_NO_TITLE_TITLE = "图表缺少标题"
    const val F_CHART_NO_TITLE_SUGGEST = "补「指标 + 维度 + 期间」标题，例如「2024 年各区域销售额」。"
    const val F_CHART_NO_SERIES_TITLE = "图表没有可读的数据系列"
    const val F_CHART_NO_SERIES_SUGGEST = "确认图表数据源是否断开；重新选择数据区域并刷新。"
    const val F_CHART_NO_VALUES_TITLE = "图表系列全部为空值"
    const val F_CHART_NO_VALUES_SUGGEST = "检查数据源与筛选条件；空图不应作为结论依据。"
    const val F_CHART_TRUNCATED_AXIS_TITLE = "纵轴被截断，视觉落差可能夸大"
    const val F_CHART_TRUNCATED_AXIS_IMPACT = "截断纵轴会让小幅差异看起来像大幅变化，属于误导性图表。"
    const val F_CHART_TRUNCATED_AXIS_SUGGEST = "纵轴从 0 起，或在图注中明确「纵轴起点非 0」。"
    const val F_CHART_NO_SOURCE_TITLE = "图表缺少数据来源/口径"
    const val F_CHART_NO_SOURCE_SUGGEST = "在图下补「数据来源 + 统计期 + 样本口径」。"
    const val F_CHART_MANY_SLICES_TITLE = "饼图分类过多，难以阅读"
    const val F_CHART_MANY_SLICES_SUGGEST = "合并小类为「其他」，或改用条形图。"
    const val F_CHART_3D_TITLE = "使用 3D 图表，读数易失真"
    const val F_CHART_3D_SUGGEST = "改用 2D 图表；3D 透视会扭曲面积与角度。"
    const val F_CHART_UNTRACED_TITLE = "图中数值未在表格/正文中找到对应"
    const val F_CHART_UNTRACED_IMPACT = "图表与数据源可能脱节，读者无法复核。"
    const val F_CHART_UNTRACED_SUGGEST = "补数据表或数据附录，并让图表引用同一份数据。"

    // ---- 公式 ----
    const val F_FORMULA_ERROR_TITLE = "公式返回错误值"
    const val F_FORMULA_ERROR_IMPACT = "错误值会沿引用链扩散到汇总与结论。"
    const val F_FORMULA_ERROR_SUGGEST = "修复 #REF!/#DIV/0!/#VALUE! 等错误后再送审。"
    const val F_FORMULA_NO_CACHE_TITLE = "公式没有缓存计算结果"
    const val F_FORMULA_NO_CACHE_SUGGEST = "打开文件重算并保存，确保审阅者看到的不是空白。"
    const val F_FORMULA_MISMATCH_TITLE = "公式重算结果与缓存值不一致"
    const val F_FORMULA_MISMATCH_IMPACT = "缓存值是旧结果，可能掩盖数据更新后的真实变化。"
    const val F_FORMULA_MISMATCH_SUGGEST = "在 Excel 中执行「全部重算」并保存；核对引用区域是否漏行。"
    const val F_FORMULA_EXTERNAL_TITLE = "公式引用外部工作簿"
    const val F_FORMULA_EXTERNAL_SUGGEST = "把外部数据固化到本工作簿，或附上外部文件与更新日期。"
    const val F_FORMULA_HIDDEN_REF_TITLE = "公式引用了隐藏行/列"
    const val F_FORMULA_HIDDEN_REF_SUGGEST = "取消隐藏或把隐藏数据移到显式附录，避免「看不见的操作数」。"
    const val F_FORMULA_UNCALCULABLE_TITLE = "公式超出确定性求值范围"
    const val F_FORMULA_UNCALCULABLE_SUGGEST = "人工复核该公式，或在报告中注明计算工具与版本。"

    // ---- 表格 ----
    const val F_MERGE_OVERLAP_TITLE = "合并单元格范围重叠"
    const val F_MERGE_OVERLAP_SUGGEST = "取消重叠合并后重新合并；重叠会让复制/筛选结果不可预测。"
    const val F_MERGE_HEADER_TITLE = "合并单元格跨越表头与数据区"
    const val F_MERGE_HEADER_SUGGEST = "表头与数据区分开合并；数据区尽量保持一格一值。"
    const val F_MERGE_LARGE_TITLE = "大面积合并影响排序与筛选"
    const val F_MERGE_LARGE_SUGGEST = "只合并标题/表头，数据区保持规整网格。"
    const val F_MERGE_NON_ANCHOR_TITLE = "合并区域内存在非锚点值"
    const val F_MERGE_NON_ANCHOR_SUGGEST = "把值移到左上角锚点单元格，其余留空。"
    const val F_TABLE_NO_HEADER_TITLE = "表格缺少表头"
    const val F_TABLE_NO_HEADER_SUGGEST = "首行补列名与单位；表头不要与数据混排。"
    const val F_TABLE_DUP_HEADER_TITLE = "表头列名重复"
    const val F_TABLE_DUP_HEADER_SUGGEST = "重名列加限定词（如「销售额-本期」「销售额-同期」）。"
    const val F_TABLE_EMPTY_TITLE = "空表或只有表头"
    const val F_TABLE_EMPTY_SUGGEST = "删除空表，或补数据并注明「暂无数据」的原因。"

    // ---- 隐藏/批注/修订 ----
    const val F_HIDDEN_SHEET_TITLE = "存在隐藏工作表"
    const val F_HIDDEN_SHEET_IMPACT = "隐藏表可能承载未披露的数据或口径，审阅者看不到全貌。"
    const val F_HIDDEN_SHEET_SUGGEST = "取消隐藏或在材料清单中显式说明隐藏表用途。"
    const val F_HIDDEN_ROWS_TITLE = "存在隐藏行/列且包含数据"
    const val F_HIDDEN_ROWS_SUGGEST = "取消隐藏；确需隐藏的，附「隐藏内容说明」。"
    const val F_HIDDEN_SLIDE_TITLE = "存在隐藏幻灯片"
    const val F_HIDDEN_SLIDE_SUGGEST = "取消隐藏或从文件中删除，避免汇报时遗漏。"
    const val F_HIDDEN_TEXT_TITLE = "存在隐藏文字"
    const val F_HIDDEN_TEXT_SUGGEST = "删除隐藏文字或改为显式备注；隐藏文字不应承载关键信息。"
    const val F_COMMENT_OPEN_TITLE = "存在未解决批注"
    const val F_COMMENT_OPEN_IMPACT = "批注可能包含未处理的修改意见，直接送审会遗漏。"
    const val F_COMMENT_OPEN_SUGGEST = "逐条处理并标记解决；保留的批注要在封面说明。"
    const val F_REVISION_PENDING_TITLE = "存在未接受的修订"
    const val F_REVISION_PENDING_IMPACT = "修订未接受时，不同读者看到的正文可能不同。"
    const val F_REVISION_PENDING_SUGGEST = "接受/拒绝全部修订后再定稿；确需保留的用批注说明。"

    // ---- 规范 ----
    const val F_STANDARD_TITLE_PREFIX = "规范条款未满足"
    const val STANDARD_EVIDENCE_MISSING = "材料中未找到满足该条款的显式内容。"
    const val STANDARD_EVIDENCE_PRESENT = "材料中已找到满足该条款的内容。"

    // ---- 联网 ----
    const val F_LINK_BROKEN_TITLE = "引用链接不可访问"
    const val F_LINK_BROKEN_IMPACT = "读者无法核对外部来源，引用链断裂。"
    const val F_LINK_BROKEN_SUGGEST = "更新链接或改为附注「来源名称 + 发布日期 + 归档路径」。"
    const val F_LINK_UNVERIFIED_TITLE = "链接可达但未能核对内容"
    const val F_LINK_UNVERIFIED_SUGGEST = "人工打开链接核对标题、发布日期与引用结论是否一致。"
    const val WEB_NOT_ENABLED = "本次未开启联网核实（useWeb=false）；链接只做静态清单，不代表已核实。"
    const val WEB_NO_LINKS = "材料中没有可核实的 http(s) 链接。"
    const val WEB_SEARCH_UNAVAILABLE = "搜索服务不可用或未配置，本次只做了链接可达性检查。"

    // ---- 报告正文 ----
    fun sourceLine(doc: ReviewDocument): String = buildString {
        append("- 材料：").append(doc.source.name).append('\n')
        append("- 格式：").append(doc.source.format.label).append('\n')
        doc.source.uri?.let { append("- 位置：").append(it).append('\n') }
        doc.source.bytes?.let { append("- 大小：").append(it).append(" 字节\n") }
        doc.source.sha256?.let { append("- 指纹：").append(it).append('\n') }
        doc.pageCount?.let { append("- 页数：").append(it).append('\n') }
        doc.sheetCount?.let { append("- 工作表：").append(it).append('\n') }
        doc.slideCount?.let { append("- 幻灯片：").append(it).append('\n') }
    }.trimEnd()

    fun countsLine(doc: ReviewDocument): String =
        "- 正文段落 ${doc.paragraphs.size}；标题 ${doc.headings.size}；表格 ${doc.tables.size}；" +
            "图表 ${doc.charts.size}；公式 ${doc.formulas.size}；图片 ${doc.images.size}；" +
            "批注 ${doc.comments.size}；修订 ${doc.revisions.size}；隐藏项 ${doc.hidden.size}；链接 ${doc.links.size}"

    fun coverageLine(doc: ReviewDocument): String = buildString {
        append("- 已结构化：")
        append(
            listOfNotNull(
                "段落".takeIf { doc.paragraphs.isNotEmpty() },
                "表格".takeIf { doc.tables.isNotEmpty() },
                "图表".takeIf { doc.charts.isNotEmpty() },
                "公式".takeIf { doc.formulas.isNotEmpty() },
                "批注".takeIf { doc.comments.isNotEmpty() },
                "修订".takeIf { doc.revisions.isNotEmpty() },
                "隐藏项".takeIf { doc.hidden.isNotEmpty() },
                "链接".takeIf { doc.links.isNotEmpty() },
            ).joinToString("、").ifBlank { "无" },
        )
        append('\n')
        if (doc.warnings.isNotEmpty()) {
            append("- 解析提示：\n")
            doc.warnings.forEach { append("  - ").append(it).append('\n') }
        }
    }.trimEnd()

    fun findingLine(finding: ReviewFinding, index: Int): String = buildString {
        append(index).append(". **[").append(finding.severity.label).append("] ")
        append(finding.title).append("**")
        finding.locator?.let { append("（").append(it.label()).append("）") }
        append('\n')
        append("   - 证据：").append(finding.evidence.ifBlank { "—" }).append('\n')
        append("   - 影响：").append(finding.impact.ifBlank { "—" }).append('\n')
        append("   - 建议：").append(finding.suggestion.ifBlank { "—" })
        finding.standardClause?.let { append("\n   - 对应条款：").append(it) }
    }

    fun standardLine(clause: StandardClause, satisfied: Boolean): String =
        "- [${if (satisfied) "✓" else "✗"}] ${clause.id} ${clause.title}：${clause.requirement}"

    fun webLine(check: WebCheck): String = buildString {
        append("- ").append(if (check.reachable) "✓" else "✗").append(' ').append(check.url)
        check.status?.let { append("（HTTP ").append(it).append("）") }
        append("（").append(check.level).append("）")
        check.title?.let { append("：").append(it) }
        if (check.matchedTerms.isNotEmpty()) append("；命中：").append(check.matchedTerms.take(3).joinToString("、"))
        check.note?.let { append("；").append(it) }
    }

    fun actionLine(finding: ReviewFinding, index: Int): String =
        "${index}. [${finding.severity.label}] ${finding.suggestion}（${finding.locator?.label() ?: "全文"}）"

    // ---- 工具描述（MCP 调用方模型引导面）----
    const val TOOL_REVIEW_DESCRIPTION =
        "独立审阅一份方案/报告/演示/表格/图片/网页，输出固定 7 段审阅报告与结构化问题清单。" +
            "支持 docx、pdf、xlsx、pptx、图片、http(s) 链接与纯文本；覆盖图表、公式、合并单元格、" +
            "隐藏内容、批注/修订、规范对照、联网核实与数字溯源。只读材料，不改原文件。"
    const val TOOL_REVIEW_PATH_DESC = "本地文件路径（docx/pdf/xlsx/pptx/png/jpg/webp 等）；可读范围由宿主 STRAGENT_REVIEW_ROOT 策略决定"
    const val TOOL_REVIEW_URL_DESC = "要审阅的 http(s) 链接；与 path 二选一"
    const val TOOL_REVIEW_TEXT_DESC = "直接给出的纯文本材料；与 path/url 三选一"
    const val TOOL_REVIEW_STANDARD_DESC =
        "规范档案 id：general（通用方案，默认）、finance（财务/经营）、government（公文/汇报）、" +
            "research（研究报告）、bi（数据看板）"
    const val TOOL_REVIEW_STANDARD_FILE_DESC = "自定义规范 JSON 文件路径（clauses 数组，字段 id/title/requirement/severity/check）"
    const val TOOL_REVIEW_WEB_DESC = "是否联网核实引用链接（默认 false；开启后只访问公网 http/https）"
    const val TOOL_REVIEW_VISION_DESC = "图片/扫描 PDF 是否调用视觉模型转写（默认 true，视觉不可用时降级）"

    const val TOOL_ROUTE_DESCRIPTION =
        "对话前置路由：把用户输入分到四类意图（review 审阅 / analysis 数据分析 / followup 追问 / general 一般咨询），" +
            "歧义时可按需调用后端模型识别；低置信度返回一个澄清问题；同时给一次提示词强化与手机/语音/表格呈现约束。" +
            "不执行任何业务工具，只返回路由与呈现建议。"
    const val TOOL_ROUTE_TEXT_DESC = "用户原话"
    const val TOOL_ROUTE_CHANNEL_DESC = "呈现通道：desktop（默认）/ mobile / voice"
    const val TOOL_ROUTE_HAS_DATASET_DESC = "当前会话是否已有数据集（帮助区分 analysis 与 followup）"
    const val TOOL_ROUTE_HAS_DOCUMENT_DESC = "当前会话是否已附材料（帮助区分 review 与 general）"
    const val TOOL_ROUTE_USE_MODEL_DESC = "歧义时是否调用后端模型识别（默认 true；无模型 Key 时自动降级为规则结果）"
    const val TOOL_ROUTE_MODEL_DESC = "识别使用的模型名（缺省用宿主当前模型）"
    const val TOOL_ROUTE_DRAFT_DESC = "可选的回答草稿；给出时按 channel 返回手机/语音可读版本"

    const val CLARIFY_TEMPLATE =
        "我需要先确认一下：你是想①审阅一份方案/文档，②分析一份数据并出报告，③继续追问当前数据，还是④一般咨询？" +
            "回复序号或直接补充对象即可。"
}
