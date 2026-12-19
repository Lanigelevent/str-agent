package com.stragent.core.review

/**
 * 规范条款判据的唯一实现 —— 检查器与报告器共用，避免「报告说满足、问题清单说未满足」两套口径。
 */
object StandardEvaluator {

    private val UNIT_PATTERN = Regex("""(?:%|％|万元|亿元|元|人|次|个|户|笔|台|吨|公里|km|平方米)""")
    private val DATE_PATTERN = Regex("""(?:19|20)\d{2}\s*年|\d{4}[-/.]\d{1,2}[-/.]\d{1,2}""")
    private val VERSION_PATTERN = Regex("""(?i)(?:版本\s*[：:]?\s*[vV]?\d|v\d+(?:\.\d+)+|送审稿|定稿|草案)""")

    @Suppress("CyclomaticComplexMethod")
    fun satisfied(
        document: ReviewDocument,
        clause: StandardClause,
        numbers: NumberAnalysis,
        webChecks: List<WebCheck>,
    ): Boolean {
        val text = document.text()
        clause.params["section"]?.let { section ->
            if (document.headings.none { it.text.contains(section) }) return false
        }
        clause.params["keywords"]?.let { raw ->
            val required = raw.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
            if (required.isNotEmpty() && required.any { !text.contains(it) }) return false
        }
        clause.params["minCount"]?.toIntOrNull()?.let { min ->
            if (clause.check == StandardCheck.HAS_SOURCE) {
                val sourceWords = listOf("来源", "出处", "数据源", "资料来源", "引用", "取自", "口径")
                val count = sourceWords.sumOf { word -> Regex(Regex.escape(word)).findAll(text).count() }
                if (count < min) return false
            }
            if (clause.check == StandardCheck.CHART_SOURCE && document.charts.size < min) return false
        }
        return when (clause.check) {
            StandardCheck.HAS_TITLE -> !document.title.isNullOrBlank() || document.headings.any { it.text.isNotBlank() }
            StandardCheck.HAS_AUTHOR -> !document.author.isNullOrBlank() || containsAny(text, "作者", "编制", "起草", "单位", "部门")
            StandardCheck.HAS_DATE -> !document.createdAt.isNullOrBlank() || !document.modifiedAt.isNullOrBlank() || DATE_PATTERN.containsMatchIn(text)
            StandardCheck.HAS_VERSION -> VERSION_PATTERN.containsMatchIn(text)
            StandardCheck.HAS_SOURCE -> containsAny(text, "来源", "出处", "数据源", "资料来源", "引用", "取自", "口径")
            StandardCheck.HAS_UNITS -> UNIT_PATTERN.containsMatchIn(text) || document.tables.any { table ->
                table.rows.firstOrNull()?.any { header -> header.contains("单位") || UNIT_PATTERN.containsMatchIn(header) } == true
            }
            StandardCheck.HAS_METHOD -> containsAny(text, "方法", "口径", "算法", "模型", "计算方式", "统计口径", "测算")
            StandardCheck.HAS_CONCLUSION -> containsAny(text, "结论", "总结", "建议", "判断", "综述")
            StandardCheck.HAS_RISK -> containsAny(text, "风险", "限制", "假设", "不确定性", "注意事项", "边界")
            StandardCheck.HAS_ACTION -> containsAny(text, "建议", "下一步", "行动", "整改", "责任", "计划", "待办")
            StandardCheck.CHART_SOURCE -> document.charts.all { !it.data.sourceNote.isNullOrBlank() }
            StandardCheck.FORMULA_EXPLAINED -> document.formulas.isEmpty() || containsAny(text, "公式", "计算口径", "计算方法")
            StandardCheck.NUMBER_TRACE -> numbers.untraced.isEmpty()
            StandardCheck.TABLE_HEADER -> document.tables.all { table ->
                (table.rows.firstOrNull()?.count { it.isNotBlank() } ?: 0) >= minOf(2, table.columnCount)
            }
            StandardCheck.NO_HIDDEN -> document.hidden.isEmpty() &&
                document.tables.all { it.hiddenRows.isEmpty() && it.hiddenColumns.isEmpty() }
            StandardCheck.NO_PENDING_REVISION -> document.revisions.isEmpty()
            StandardCheck.NO_OPEN_COMMENT -> document.comments.none { !it.resolved }
            StandardCheck.LINK_REACHABLE -> document.links.isEmpty() || (webChecks.isNotEmpty() && webChecks.all { it.reachable })
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean = keywords.any { text.contains(it) }
}
