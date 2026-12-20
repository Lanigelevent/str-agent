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

/** 真实材料发现：打印每份材料的 blocker/major，用于建立 R-20 标注。 */
class ReviewRealMaterialsDiscoveryTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "fixtures/review-quality/manifest.jsonl").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根")
    }

    @Test
    fun `打印真实材料 findings`() {
        val root = repoRoot()
        assumeTrue(File(root, "fixtures/review-quality/materials").isDirectory, "真实材料未下载，SKIP")
        val manifest = File(root, "fixtures/review-quality/manifest.jsonl")
        assumeTrue(manifest.isFile, "真实材料未下载，SKIP")
        manifest.readLines().filter { it.isNotBlank() }.forEach { line ->
            val obj = Json.parseToJsonElement(line).jsonObject
            val rel = obj["file"]!!.jsonPrimitive.content
            val file = File(root, "fixtures/review-quality/$rel")
            val source = ReviewSource(file.name, ReviewFormat.valueOf(obj["kind"]!!.jsonPrimitive.content.uppercase()))
            val doc = when (source.format) {
                ReviewFormat.DOCX -> parseDocxReview(file, source)
                ReviewFormat.XLSX -> parseXlsxReview(file, source)
                ReviewFormat.PPTX -> parsePptxReview(file, source)
                ReviewFormat.PDF -> parsePdfReview(file, source, vision = null, useVision = false)
                else -> error("unsupported")
            }
            val outcome = ReviewEngine().review(doc, ReviewStandard("empty", "空", "", emptyList()))
            val ids = outcome.findings.filter { it.severity.name == "BLOCKER" || it.severity.name == "MAJOR" }
                .map { "${it.severity.name}:${it.id}" }
            println("CASE ${file.name} | ${ids.joinToString(",")}")
        }
        assertTrue(true)
    }
}
