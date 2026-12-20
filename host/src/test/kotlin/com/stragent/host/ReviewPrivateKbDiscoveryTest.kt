package com.stragent.host

import com.stragent.core.review.ReviewEngine
import com.stragent.core.review.ReviewFormat
import com.stragent.core.review.ReviewSource
import com.stragent.core.review.ReviewStandard
import com.stragent.data.review.parseDocxReview
import com.stragent.data.review.parsePptxReview
import com.stragent.data.review.parseXlsxReview
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue

/** 私有知识库抽样发现：仅本地运行，打印每份材料的 blocker/major。 */
class ReviewPrivateKbDiscoveryTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根")
    }

    @Test
    fun `打印私有知识库样本 findings`() {
        val root = repoRoot()
        val manifest = File(root, "fixtures/review-quality/private-kb/manifest.local.jsonl")
        assumeTrue(manifest.isFile, "私有样本未抽取，SKIP")
        manifest.readLines().filter { it.isNotBlank() }.forEach { line ->
            val obj = Json.parseToJsonElement(line).jsonObject
            val id = obj["id"]!!.jsonPrimitive.content
            val file = File(root, "fixtures/review-quality/materials/kb-private/$id")
            if (!file.isFile) return@forEach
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
            val outcome = ReviewEngine().review(doc, ReviewStandard("empty", "空", "", emptyList()))
            val ids = outcome.findings.filter { it.severity.name == "BLOCKER" || it.severity.name == "MAJOR" }
                .map { "${it.severity.name}:${it.id}" }
            println("CASE $id | ${ids.joinToString(",")}")
        }
        assertTrue(true)
    }
}
