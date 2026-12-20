package com.stragent.host

import com.stragent.core.review.ReviewEngine
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewSource
import com.stragent.core.review.ReviewSeverity
import com.stragent.core.review.ReviewStandard
import com.stragent.data.review.parseDocxReview
import com.stragent.data.review.parsePptxReview
import com.stragent.data.review.parseXlsxReview
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * R-20：30 份真实公开材料评分卡（Apache POI/PDFBox，Apache-2.0）。
 *
 * 标注由人工按材料已知特征 + 首轮引擎发现建立，作为规则回归基线；
 * 不冒充独立人工双盲标注。材料未下载时 SKIP（CI 不拉取大文件）。
 */
class ReviewRealMaterialsQualityTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "fixtures/review-quality/manifest.jsonl").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根")
    }

    private fun matches(id: String, patterns: List<String>): Boolean =
        patterns.any { if (it.endsWith("*")) id.startsWith(it.dropLast(1)) else id == it }

    @Test
    fun `30 份真实材料评分达到 precision recall 与 false blocker 门槛`() {
        val root = repoRoot()
        assumeTrue(File(root, "fixtures/review-quality/materials").isDirectory, "真实材料未下载，SKIP")
        val manifest = File(root, "fixtures/review-quality/manifest.jsonl")
        val labelsFile = File(root, "fixtures/review-quality/labels.jsonl")
        assumeTrue(manifest.isFile && labelsFile.isFile, "真实材料未下载，SKIP")
        val labels = labelsFile.readLines().filter { it.isNotBlank() }.associate { line ->
            val obj = Json.parseToJsonElement(line).jsonObject
            obj["file"]!!.jsonPrimitive.content to obj["expected"]!!.jsonArray.map { it.jsonPrimitive.content }
        }
        var tp = 0
        var fp = 0
        var fn = 0
        var falseBlocker = 0
        var cases = 0
        manifest.readLines().filter { it.isNotBlank() }.forEach { line ->
            val obj = Json.parseToJsonElement(line).jsonObject
            val rel = obj["file"]!!.jsonPrimitive.content
            val file = File(root, "fixtures/review-quality/$rel")
            if (!file.isFile) return@forEach
            cases++
            val format = ReviewFormat.valueOf(obj["kind"]!!.jsonPrimitive.content.uppercase())
            val source = ReviewSource(file.name, format)
            val doc = when (format) {
                ReviewFormat.DOCX -> parseDocxReview(file, source)
                ReviewFormat.XLSX -> parseXlsxReview(file, source)
                ReviewFormat.PPTX -> parsePptxReview(file, source)
                ReviewFormat.PDF -> parsePdfReview(file, source, vision = null, useVision = false)
                else -> error("unsupported")
            }
            val actual = ReviewEngine().review(doc, ReviewStandard("empty", "空", "", emptyList()))
                .findings.filter { it.severity == ReviewSeverity.BLOCKER || it.severity == ReviewSeverity.MAJOR }
            val expected = labels[rel].orEmpty()
            tp += actual.count { matches(it.id, expected) }
            fp += actual.count { !matches(it.id, expected) }
            fn += expected.count { pattern -> actual.none { matches(it.id, listOf(pattern)) } }
            falseBlocker += actual.count {
                it.severity == ReviewSeverity.BLOCKER && !matches(it.id, expected)
            }
        }
        val precision = if (tp + fp == 0) 1.0 else tp.toDouble() / (tp + fp)
        val recall = if (tp + fn == 0) 1.0 else tp.toDouble() / (tp + fn)
        println("review-real cases=$cases precision=${"%.3f".format(precision)} recall=${"%.3f".format(recall)} falseBlocker=$falseBlocker")
        assertTrue(cases >= 30, "真实材料应至少 30 份，实际 $cases")
        assertTrue(precision >= 0.80, "precision=$precision")
        assertTrue(recall >= 0.80, "recall=$recall")
        assertTrue(falseBlocker == 0, "falseBlocker=$falseBlocker")
    }
}
