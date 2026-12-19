package com.stragent.core.review

/**
 * 内置规范档案 —— 把「规范对照」落成可执行的条款清单，而不是让模型自由发挥。
 *
 * 每个条款 = 编号 + 要求 + 判据枚举；判据在 [ReviewChecks.standardFindings] 中实现。
 * 自定义规范可以从 JSON 加载同样的结构（宿主负责解析），核心引擎不区分来源。
 */
object ReviewStandards {

    private fun clause(
        id: String,
        title: String,
        requirement: String,
        severity: ReviewSeverity,
        check: StandardCheck,
    ) = StandardClause(id, title, requirement, severity, check)

    val GENERAL = ReviewStandard(
        id = "general",
        name = "通用方案审阅",
        description = "适用于大多数内部方案、项目建议书、汇报材料的最低可交付标准。",
        clauses = listOf(
            clause("G-01", "材料标题", "首页或首行给出材料名称。", ReviewSeverity.MINOR, StandardCheck.HAS_TITLE),
            clause("G-02", "数据来源", "关键数据注明来源、统计期与样本口径。", ReviewSeverity.MAJOR, StandardCheck.HAS_SOURCE),
            clause("G-03", "单位", "数字带单位；表格列头注明单位。", ReviewSeverity.MINOR, StandardCheck.HAS_UNITS),
            clause("G-04", "结论", "有明确的结论/建议章节，而不是只罗列过程。", ReviewSeverity.MAJOR, StandardCheck.HAS_CONCLUSION),
            clause("G-05", "风险与假设", "列出关键假设、限制与风险。", ReviewSeverity.MAJOR, StandardCheck.HAS_RISK),
            clause("G-06", "行动项", "给出可执行的下一步或整改建议。", ReviewSeverity.MINOR, StandardCheck.HAS_ACTION),
            clause("G-07", "图表来源", "每张图表有标题与数据来源。", ReviewSeverity.MAJOR, StandardCheck.CHART_SOURCE),
            clause("G-08", "数字溯源", "正文数字能在表格/图表/公式中找到出处。", ReviewSeverity.MAJOR, StandardCheck.NUMBER_TRACE),
            clause("G-09", "修订定稿", "不存在未接受的修订。", ReviewSeverity.BLOCKER, StandardCheck.NO_PENDING_REVISION),
            clause("G-10", "批注处理", "不存在未解决的批注。", ReviewSeverity.MAJOR, StandardCheck.NO_OPEN_COMMENT),
            clause("G-11", "隐藏内容", "不存在承载数据的隐藏行/列/表/幻灯片。", ReviewSeverity.MAJOR, StandardCheck.NO_HIDDEN),
        ),
    )

    val FINANCE = ReviewStandard(
        id = "finance",
        name = "财务/经营分析",
        description = "面向经营分析、财务测算、预算与复盘材料；强调口径、合计与公式可复核。",
        clauses = listOf(
            clause("F-01", "材料标题", "给出材料名称、编制期间与版本。", ReviewSeverity.MINOR, StandardCheck.HAS_TITLE),
            clause("F-02", "编制日期", "注明编制/截止日期。", ReviewSeverity.MINOR, StandardCheck.HAS_DATE),
            clause("F-03", "数据来源", "注明数据系统、取数日期与口径。", ReviewSeverity.MAJOR, StandardCheck.HAS_SOURCE),
            clause("F-04", "单位", "金额单位统一（元/万元/亿元）且在表头注明。", ReviewSeverity.MAJOR, StandardCheck.HAS_UNITS),
            clause("F-05", "计算方法", "关键指标给出计算公式或口径说明。", ReviewSeverity.MAJOR, StandardCheck.HAS_METHOD),
            clause("F-06", "公式说明", "工作簿公式有口径说明，关键公式可复核。", ReviewSeverity.MAJOR, StandardCheck.FORMULA_EXPLAINED),
            clause("F-07", "数字溯源", "正文数字能在表格/公式中找到出处。", ReviewSeverity.BLOCKER, StandardCheck.NUMBER_TRACE),
            clause("F-08", "表头规范", "每张表有唯一、可识别的表头。", ReviewSeverity.MINOR, StandardCheck.TABLE_HEADER),
            clause("F-09", "结论", "给出经营结论与建议。", ReviewSeverity.MAJOR, StandardCheck.HAS_CONCLUSION),
            clause("F-10", "风险与假设", "列出关键假设与敏感性风险。", ReviewSeverity.MAJOR, StandardCheck.HAS_RISK),
            clause("F-11", "修订定稿", "不存在未接受的修订。", ReviewSeverity.BLOCKER, StandardCheck.NO_PENDING_REVISION),
        ),
    )

    val GOVERNMENT = ReviewStandard(
        id = "government",
        name = "公文/汇报材料",
        description = "面向请示、报告、汇报稿；强调标题、发文信息、版本与定稿状态。",
        clauses = listOf(
            clause("V-01", "标题", "标题完整、事由清楚。", ReviewSeverity.MAJOR, StandardCheck.HAS_TITLE),
            clause("V-02", "落款/作者", "有起草单位或作者信息。", ReviewSeverity.MAJOR, StandardCheck.HAS_AUTHOR),
            clause("V-03", "日期", "有成文日期或汇报日期。", ReviewSeverity.MAJOR, StandardCheck.HAS_DATE),
            clause("V-04", "版本", "有版本号或「送审稿/定稿」标识。", ReviewSeverity.MINOR, StandardCheck.HAS_VERSION),
            clause("V-05", "数据来源", "引用数据注明来源与统计期。", ReviewSeverity.MAJOR, StandardCheck.HAS_SOURCE),
            clause("V-06", "结论", "有明确的结论或请示事项。", ReviewSeverity.MAJOR, StandardCheck.HAS_CONCLUSION),
            clause("V-07", "行动项", "有下一步安排或责任分工。", ReviewSeverity.MAJOR, StandardCheck.HAS_ACTION),
            clause("V-08", "修订定稿", "不存在未接受的修订。", ReviewSeverity.BLOCKER, StandardCheck.NO_PENDING_REVISION),
            clause("V-09", "批注处理", "不存在未解决的批注。", ReviewSeverity.MAJOR, StandardCheck.NO_OPEN_COMMENT),
            clause("V-10", "隐藏内容", "不存在隐藏文字或隐藏页。", ReviewSeverity.MAJOR, StandardCheck.NO_HIDDEN),
        ),
    )

    val RESEARCH = ReviewStandard(
        id = "research",
        name = "研究报告",
        description = "面向行业研究、调研报告、专题分析；强调来源、方法、图表与外部可核实性。",
        clauses = listOf(
            clause("R-01", "标题", "标题说明研究对象与期间。", ReviewSeverity.MINOR, StandardCheck.HAS_TITLE),
            clause("R-02", "作者", "注明作者/机构。", ReviewSeverity.MINOR, StandardCheck.HAS_AUTHOR),
            clause("R-03", "日期", "注明发布日期。", ReviewSeverity.MINOR, StandardCheck.HAS_DATE),
            clause("R-04", "来源", "引用注明来源、发布时间与链接。", ReviewSeverity.MAJOR, StandardCheck.HAS_SOURCE),
            clause("R-05", "方法", "说明研究方法、样本与局限。", ReviewSeverity.MAJOR, StandardCheck.HAS_METHOD),
            clause("R-06", "结论", "结论与证据对应。", ReviewSeverity.MAJOR, StandardCheck.HAS_CONCLUSION),
            clause("R-07", "风险", "列出反例、限制与不确定性。", ReviewSeverity.MAJOR, StandardCheck.HAS_RISK),
            clause("R-08", "图表来源", "图表有标题、来源与口径。", ReviewSeverity.MAJOR, StandardCheck.CHART_SOURCE),
            clause("R-09", "数字溯源", "正文数字能回到表格/图表/来源。", ReviewSeverity.MAJOR, StandardCheck.NUMBER_TRACE),
            clause("R-10", "链接可核实", "引用链接可访问。", ReviewSeverity.MINOR, StandardCheck.LINK_REACHABLE),
        ),
    )

    val BI = ReviewStandard(
        id = "bi",
        name = "数据看板/报表",
        description = "面向 BI 看板、周月报、经营驾驶舱；强调表头、单位、图表口径与数字溯源。",
        clauses = listOf(
            clause("B-01", "标题", "看板/报表有明确名称与期间。", ReviewSeverity.MINOR, StandardCheck.HAS_TITLE),
            clause("B-02", "单位", "指标单位统一并在表头/图注注明。", ReviewSeverity.MAJOR, StandardCheck.HAS_UNITS),
            clause("B-03", "口径", "关键指标有计算口径。", ReviewSeverity.MAJOR, StandardCheck.HAS_METHOD),
            clause("B-04", "图表来源", "每张图有标题、数据来源与统计期。", ReviewSeverity.MAJOR, StandardCheck.CHART_SOURCE),
            clause("B-05", "表头规范", "每张表有唯一表头。", ReviewSeverity.MINOR, StandardCheck.TABLE_HEADER),
            clause("B-06", "数字溯源", "看板数字可回到明细或公式。", ReviewSeverity.MAJOR, StandardCheck.NUMBER_TRACE),
            clause("B-07", "隐藏内容", "不存在隐藏数据页/隐藏列。", ReviewSeverity.MAJOR, StandardCheck.NO_HIDDEN),
            clause("B-08", "结论", "有结论/异常提示。", ReviewSeverity.MINOR, StandardCheck.HAS_CONCLUSION),
        ),
    )

    val ALL: List<ReviewStandard> = listOf(GENERAL, FINANCE, GOVERNMENT, RESEARCH, BI)

    /** 按 id 取档案；未知 id 返回 null（由调用方决定报错还是回落 general） */
    fun byId(id: String?): ReviewStandard? {
        val key = id?.trim()?.lowercase().orEmpty()
        if (key.isEmpty()) return null
        return ALL.firstOrNull { it.id == key }
    }
}
