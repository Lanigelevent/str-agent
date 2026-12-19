package com.stragent.core.review

/**
 * 审阅流水线：解析后的 [ReviewDocument] → 规则检查 → 7 段报告。
 *
 * 不依赖 LLM、不联网；联网核实结果由宿主以 [WebCheck] 传入。
 * 这样同一份材料在任何部署下都能得到同一份确定性基线，模型只负责解读与改写。
 */
class ReviewEngine {

    fun review(
        document: ReviewDocument,
        standard: ReviewStandard = ReviewStandards.GENERAL,
        webChecks: List<WebCheck> = emptyList(),
        webEnabled: Boolean = false,
    ): ReviewOutcome {
        val numbers = ReviewNumbers.analyze(document)
        val findings = buildList {
            addAll(ReviewChecks.structureFindings(document))
            addAll(numbers.findings)
            addAll(ReviewChecks.chartFindings(document))
            addAll(ReviewChecks.formulaFindings(document))
            addAll(ReviewChecks.tableFindings(document))
            addAll(ReviewChecks.hiddenFindings(document))
            addAll(ReviewChecks.commentRevisionFindings(document))
            addAll(ReviewChecks.standardFindings(document, standard, numbers, webChecks))
            addAll(ReviewChecks.webFindings(webChecks))
            if (webEnabled && document.links.isNotEmpty() && webChecks.isEmpty()) {
                add(
                    ReviewFinding(
                        id = "web-unavailable",
                        severity = ReviewSeverity.INFO,
                        category = ReviewCategory.WEB,
                        title = "联网核实未返回结果",
                        locator = null,
                        evidence = ReviewText.WEB_SEARCH_UNAVAILABLE,
                        impact = "引用链接未被核实，不代表链接一定失效。",
                        suggestion = "检查搜索/网络配置后重试，或人工打开链接核对。",
                    ),
                )
            }
            if (document.links.isNotEmpty() && !webEnabled) {
                add(
                    ReviewFinding(
                        id = "web-disabled",
                        severity = ReviewSeverity.INFO,
                        category = ReviewCategory.WEB,
                        title = "未开启联网核实",
                        locator = document.links.first().locator,
                        evidence = ReviewText.WEB_NOT_ENABLED,
                        impact = "链接只做了静态清单，未验证可达性与内容。",
                        suggestion = "需要核实外部来源时，以 useWeb=true 重新审阅。",
                    ),
                )
            }
        }.distinctBy { it.id }

        val report = ReviewReportBuilder.build(document, findings, numbers, standard, webChecks, webEnabled)
        return ReviewOutcome(document, findings.sortedWith(compareBy({ it.severity.rank }, { it.id })), numbers, standard, webChecks, report)
    }
}
