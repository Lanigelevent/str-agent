package com.stragent.core.review

import kotlin.math.max

/**
 * 审阅规则的内容组（R-05 从 [ReviewChecks] 拆出）：
 * 表格/合并单元格、隐藏内容、批注修订、规范条款、联网核实。
 *
 * 行为与原实现一致；finding 的 id/severity/顺序不变，构造统一走
 * [ReviewChecks.finding]。
 */
internal object ReviewChecksContent {

    // 拆分后仍是单表全部规则；复杂度来自规则数量而非嵌套，保留方法级抑制并记录理由。
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun tableFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        document.tables.forEachIndexed { index, table ->
            val suffix = index + 1
            if (table.rows.isEmpty()) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "table-empty-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_TABLE_EMPTY_TITLE,
                        table.locator,
                        "表格 ${table.name ?: suffix} 没有行。",
                        "空表占篇幅且没有信息量。",
                        ReviewText.F_TABLE_EMPTY_SUGGEST,
                    ),
                )
                return@forEachIndexed
            }
            val header = table.rows.firstOrNull().orEmpty()
            val nonBlankHeader = header.count { it.isNotBlank() }
            if (nonBlankHeader == 0 || (header.size >= 2 && nonBlankHeader == 1)) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "table-header-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_TABLE_NO_HEADER_TITLE,
                        table.locator,
                        "表格 ${table.name ?: suffix} 首行有效列名为 $nonBlankHeader 个。",
                        "没有表头时，列含义依赖读者猜测。",
                        ReviewText.F_TABLE_NO_HEADER_SUGGEST,
                    ),
                )
            }
            val duplicates = header.filter { it.isNotBlank() }.groupingBy { it }.eachCount().filter { it.value > 1 }
            if (duplicates.isNotEmpty()) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "table-dup-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_TABLE_DUP_HEADER_TITLE,
                        table.locator,
                        "重复列名：${duplicates.keys.joinToString("、")}。",
                        "同名列表无法区分口径。",
                        ReviewText.F_TABLE_DUP_HEADER_SUGGEST,
                    ),
                )
            }
            table.merges.forEachIndexed { mergeIndex, merge ->
                if (table.merges.drop(mergeIndex + 1).any { other -> ReviewCheckSupport.intersects(merge, other) }) {
                    findings.add(
                        ReviewCheckSupport.finding(
                            "table-merge-overlap-$suffix-$mergeIndex",
                            ReviewSeverity.BLOCKER,
                            ReviewCategory.TABLE,
                            ReviewText.F_MERGE_OVERLAP_TITLE,
                            ReviewLocator(part = table.name ?: "表格", sheet = table.locator.sheet, cell = merge.label()),
                            "合并范围 ${merge.label()} 与其他合并区域重叠。",
                            "重叠合并会让复制、筛选、公式引用结果不可预测。",
                            ReviewText.F_MERGE_OVERLAP_SUGGEST,
                        ),
                    )
                }
                if (merge.rowStart < table.headerRows && merge.rowEnd >= table.headerRows) {
                    findings.add(
                        ReviewCheckSupport.finding(
                            "table-merge-header-$suffix-$mergeIndex",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.TABLE,
                            ReviewText.F_MERGE_HEADER_TITLE,
                            ReviewLocator(part = table.name ?: "表格", sheet = table.locator.sheet, cell = merge.label()),
                            "合并范围 ${merge.label()} 跨越表头（前 ${table.headerRows} 行）与数据区。",
                            "表头与数据混并后，排序/筛选会错位。",
                            ReviewText.F_MERGE_HEADER_SUGGEST,
                        ),
                    )
                }
                val tableArea = max(1, table.rowCount * table.columnCount)
                if (merge.area > 50 || merge.area > tableArea * 0.25) {
                    findings.add(
                        ReviewCheckSupport.finding(
                            "table-merge-large-$suffix-$mergeIndex",
                            ReviewSeverity.MINOR,
                            ReviewCategory.TABLE,
                            ReviewText.F_MERGE_LARGE_TITLE,
                            ReviewLocator(part = table.name ?: "表格", sheet = table.locator.sheet, cell = merge.label()),
                            "合并范围 ${merge.label()} 覆盖 ${merge.area} 个单元格（表面积 $tableArea）。",
                            "大面积合并会影响排序、筛选与程序读取。",
                            ReviewText.F_MERGE_LARGE_SUGGEST,
                        ),
                    )
                }
            }
            if (table.nonAnchorValues.isNotEmpty()) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "table-merge-nonanchor-$suffix",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.TABLE,
                        ReviewText.F_MERGE_NON_ANCHOR_TITLE,
                        table.locator,
                        "合并区域内有 ${table.nonAnchorValues.size} 个非锚点值，例如 ${table.nonAnchorValues.take(3).joinToString("、") { (r, c) -> ReviewNumbers.cellName(r, c) }}。",
                        "非锚点值在复制/导出时可能丢失。",
                        ReviewText.F_MERGE_NON_ANCHOR_SUGGEST,
                    ),
                )
            }
            if (table.confidence == "low") {
                findings.add(
                    ReviewCheckSupport.finding(
                        "table-low-confidence-$suffix",
                        ReviewSeverity.MINOR,
                        ReviewCategory.TABLE,
                        "表格由文本行启发式还原，需人工核对",
                        table.locator,
                        "表格 ${table.name ?: suffix} 的列数不一致（method=${table.method ?: "unknown"}）。",
                        "无边框/多栏排版可能把正文误识别为列，数字位置未必与原件一致。",
                        "对照原件核对列边界、合并单元格与单位；关键数字以原件为准。",
                    ),
                )
            }
            table.hiddenRows.filter { row -> table.rows.getOrNull(row)?.any { it.isNotBlank() } == true }
                .take(1)
                .forEach {
                    findings.add(
                        ReviewCheckSupport.finding(
                            "table-hidden-rows-$suffix",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.HIDDEN,
                            ReviewText.F_HIDDEN_ROWS_TITLE,
                            table.locator,
                            "表格 ${table.name ?: suffix} 有 ${table.hiddenRows.size} 个隐藏行且包含非空数据。",
                            ReviewText.F_HIDDEN_SHEET_IMPACT,
                            ReviewText.F_HIDDEN_ROWS_SUGGEST,
                        ),
                    )
                }
            table.hiddenColumns.filter { col -> table.rows.any { row -> row.getOrNull(col)?.isNotBlank() == true } }
                .take(1)
                .forEach {
                    findings.add(
                        ReviewCheckSupport.finding(
                            "table-hidden-cols-$suffix",
                            ReviewSeverity.MAJOR,
                            ReviewCategory.HIDDEN,
                            ReviewText.F_HIDDEN_ROWS_TITLE,
                            table.locator,
                            "表格 ${table.name ?: suffix} 有 ${table.hiddenColumns.size} 个隐藏列且包含非空数据。",
                            ReviewText.F_HIDDEN_SHEET_IMPACT,
                            ReviewText.F_HIDDEN_ROWS_SUGGEST,
                        ),
                    )
                }
        }
        return findings
    }

    fun hiddenFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        document.hidden.forEachIndexed { index, hidden ->
            val (title, severity, suggestion) = when (hidden.kind.lowercase()) {
                "sheet", "worksheet" -> Triple(ReviewText.F_HIDDEN_SHEET_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_SHEET_SUGGEST)
                "slide" -> Triple(ReviewText.F_HIDDEN_SLIDE_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_SLIDE_SUGGEST)
                "text" -> Triple(ReviewText.F_HIDDEN_TEXT_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_TEXT_SUGGEST)
                else -> Triple(ReviewText.F_HIDDEN_ROWS_TITLE, ReviewSeverity.MAJOR, ReviewText.F_HIDDEN_ROWS_SUGGEST)
            }
            findings.add(
                ReviewCheckSupport.finding(
                    "hidden-${index + 1}",
                    severity,
                    ReviewCategory.HIDDEN,
                    title,
                    hidden.locator,
                    hidden.detail,
                    "隐藏内容可能承载未披露的数据或口径。",
                    suggestion,
                ),
            )
        }
        return findings
    }

    fun commentRevisionFindings(document: ReviewDocument): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        val openComments = document.comments.filter { !it.resolved }
        if (openComments.isNotEmpty()) {
            findings.add(
                ReviewCheckSupport.finding(
                    "comment-open",
                    ReviewSeverity.MAJOR,
                    ReviewCategory.COMMENT,
                    ReviewText.F_COMMENT_OPEN_TITLE,
                    openComments.first().locator,
                    "共 ${openComments.size} 条未解决批注；例如「${openComments.first().text.take(80)}」（${openComments.first().author ?: "未知作者"}）。",
                    ReviewText.F_COMMENT_OPEN_IMPACT,
                    ReviewText.F_COMMENT_OPEN_SUGGEST,
                ),
            )
        }
        if (document.revisions.isNotEmpty()) {
            val kinds = document.revisions.groupingBy { it.kind }.eachCount().entries.joinToString("、") { "${it.key} ${it.value}" }
            findings.add(
                ReviewCheckSupport.finding(
                    "revision-pending",
                    ReviewSeverity.BLOCKER,
                    ReviewCategory.REVISION,
                    ReviewText.F_REVISION_PENDING_TITLE,
                    document.revisions.first().locator,
                    "共 ${document.revisions.size} 处修订（$kinds），作者：${document.revisions.mapNotNull { it.author }.distinct().take(5).joinToString("、").ifBlank { "未知" }}。",
                    ReviewText.F_REVISION_PENDING_IMPACT,
                    ReviewText.F_REVISION_PENDING_SUGGEST,
                ),
            )
        }
        return findings
    }

    fun standardFindings(
        document: ReviewDocument,
        standard: ReviewStandard,
        numbers: NumberAnalysis,
        webChecks: List<WebCheck>,
    ): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        standard.clauses.forEach { clause ->
            val satisfied = StandardEvaluator.satisfied(document, clause, numbers, webChecks)
            if (!satisfied) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "standard-${clause.id}",
                        clause.severity,
                        ReviewCategory.STANDARD,
                        "${ReviewText.F_STANDARD_TITLE_PREFIX}：${clause.title}",
                        null,
                        "${clause.id} 要求：${clause.requirement}",
                        "该条款未满足会影响材料的可交付性。",
                        "按条款补齐：${clause.requirement}",
                        standardClause = "${clause.id} ${clause.title}",
                    ),
                )
            }
        }
        return findings
    }

    fun webFindings(checks: List<WebCheck>): List<ReviewFinding> {
        val findings = mutableListOf<ReviewFinding>()
        checks.forEachIndexed { index, check ->
            if (!check.reachable) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "web-broken-$index",
                        ReviewSeverity.MAJOR,
                        ReviewCategory.WEB,
                        ReviewText.F_LINK_BROKEN_TITLE,
                        null,
                        "${check.url} ${check.status?.let { "HTTP $it" } ?: "无法访问"}${check.note?.let { "：$it" } ?: ""}",
                        ReviewText.F_LINK_BROKEN_IMPACT,
                        ReviewText.F_LINK_BROKEN_SUGGEST,
                        sources = listOf(check.url),
                    ),
                )
            } else if (check.title.isNullOrBlank()) {
                findings.add(
                    ReviewCheckSupport.finding(
                        "web-unverified-$index",
                        ReviewSeverity.INFO,
                        ReviewCategory.WEB,
                        ReviewText.F_LINK_UNVERIFIED_TITLE,
                        null,
                        "${check.url} 可访问，但没有读到页面标题。",
                        "无法确认链接内容与引用结论一致。",
                        ReviewText.F_LINK_UNVERIFIED_SUGGEST,
                        sources = listOf(check.url),
                    ),
                )
            }
        }
        return findings
    }
}
