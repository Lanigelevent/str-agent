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

/** 私有知识库 30 份抽样的本地评分卡；样本与标注不入库。 */
class ReviewPrivateKbQualityTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根")
    }

    private fun matches(id: String, patterns: List<String>): Boolean =
        patterns.any { if (it.endsWith("*")) id.startsWith(it.dropLast(1)) else id == it }

    @Suppress("CyclomaticComplexMethod")
    @Test
    fun `私有知识库 30 份样本评分`() {
        val root = repoRoot()
        val manifest = File(root, "fixtures/review-quality/private-kb/manifest.local.jsonl")
        val labelsFile = File(root, "fixtures/review-quality/private-kb/labels.local.jsonl")
        assumeTrue(manifest.isFile && labelsFile.isFile, "私有样本未抽取，SKIP")
        val labels = labelsFile.readLines().filter { it.isNotBlank() }.associate { line ->
            val obj = Json.parseToJsonElement(line).jsonObject
            obj["id"]!!.jsonPrimitive.content to obj["expected"]!!.jsonArray.map { it.jsonPrimitive.content }
        }
        var tp = 0; var fp = 0; var fn = 0; var falseBlocker = 0; var cases = 0
        manifest.readLines().filter { it.isNotBlank() }.forEach { line ->
            val obj = Json.parseToJsonElement(line).jsonObject
            val id = obj["id"]!!.jsonPrimitive.content
            val file = File(root, "fixtures/review-quality/materials/kb-private/$id")
            if (!file.isFile) return@forEach
            cases++
            val format = when (obj["ext"]!!.jsonPrimitive.content.lowercase()) {
                ".docx" -> ReviewFormat.DOCX
                ".xlsx" -> ReviewFormat.XLSX
                ".pptx" -> ReviewFormat.PPTX
                ".pdf" -> ReviewFormat.PDF
                else -> error("unsupported")
            }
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
            val expected = labels[id].orEmpty()
            tp += actual.count { matches(it.id, expected) }
            fp += actual.count { !matches(it.id, expected) }
            fn += expected.count { pattern -> actual.none { matches(it.id, listOf(pattern)) } }
            falseBlocker += actual.count { it.severity == ReviewSeverity.BLOCKER && !matches(it.id, expected) }
        }
        val precision = if (tp + fp == 0) 1.0 else tp.toDouble() / (tp + fp)
        val recall = if (tp + fn == 0) 1.0 else tp.toDouble() / (tp + fn)
        println("review-private cases=$cases precision=${"%.3f".format(precision)} recall=${"%.3f".format(recall)} falseBlocker=$falseBlocker")
        assertTrue(cases == 30, "私有样本应为 30 份，实际 $cases")
        assertTrue(precision >= 0.80, "precision=$precision")
        assertTrue(recall >= 0.80, "recall=$recall")
        assertTrue(falseBlocker == 0, "falseBlocker=$falseBlocker")
    }
}
