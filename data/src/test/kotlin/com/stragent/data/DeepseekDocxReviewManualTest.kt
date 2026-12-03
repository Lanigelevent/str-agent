package com.stragent.data

import com.stragent.core.ai.semanticReview
import com.stragent.core.ports.PrefsStore
import org.junit.Assume
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * T-213 · 12 万字级 docx 语义审查实测（opt-in 手动任务，:host:test/:data:test 默认跳过）。
 *
 * 跳过条件（任一不满足即静默跳过，不假绿）：
 *  - env `STRAGENT_REAL_LLM_KEY` 未设置；
 *  - env `STRAGENT_REVIEW_DOCX` 未指向存在的 docx 文件。
 *
 * 运行（本机实测 2026-11-29，基坑安全监测总结报告 V3.16 = 138,537 字符 / 98,694 prompt tokens）：
 * ```
 * STRAGENT_REAL_LLM_KEY=... STRAGENT_REVIEW_DOCX=<docx 路径> \
 *   ./gradlew :data:test --tests "com.stragent.data.DeepseekDocxReviewManualTest" --rerun
 * ```
 *
 * 判据：65,536 输出预算下审查调用返回结构化 issues（不再出现「输出预算被推理耗尽」的空 content）。
 */
class DeepseekDocxReviewManualTest {

    private class MapPrefs : PrefsStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    @Test
    fun `docx 全文语义审查——65K 预算端到端`() {
        val key = System.getenv("STRAGENT_REAL_LLM_KEY")?.trim().orEmpty()
        Assume.assumeTrue("无 STRAGENT_REAL_LLM_KEY，跳过", key.isNotEmpty())
        val docxPath = System.getenv("STRAGENT_REVIEW_DOCX")?.trim().orEmpty()
        Assume.assumeTrue("无 STRAGENT_REVIEW_DOCX，跳过", docxPath.isNotEmpty())
        val file = File(docxPath)
        Assume.assumeTrue("docx 不存在：" + docxPath, file.isFile)

        val full = readDocxText(file)
        assertTrue(full.length > 50_000, "本测试面向 12 万字级文件，当前仅 ${full.length} 字符")

        val prefs = MapPrefs()
        val config = StepfunConfig(prefs)
        config.setVendorId("deepseek")
        config.setApiKey(key)
        val llm = HttpLlmClient(prefs, baseUrlOverride = "https://api.deepseek.com")

        val outcome = semanticReview(
            llm = llm,
            prefs = prefs,
            report = full,
            brief = "基坑安全监测总结报告（工程监测领域，含测点布置/监测频率/报警值/成果表格）",
            model = "deepseek-flash",
        )

        assertTrue(outcome.failure == null, "审查不应再因输出预算耗尽失败：${outcome.failure}")
        val issues = outcome.issues
        println("semanticReview: issues=${issues.size} failure=${outcome.failure} repairRounds=${outcome.repairRounds}")
    }

    private fun readDocxText(file: File): String {
        java.util.zip.ZipFile(file).use { z ->
            val xml = z.getInputStream(z.getEntry("word/document.xml")).readBytes().decodeToString()
            val paras = Regex("<w:p[ >].*?</w:p>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            val out = StringBuilder()
            for (para in paras) {
                val t = Regex("<w:t[^>]*>([^<]*)</w:t>").findAll(para.value)
                    .joinToString("") { it.groupValues[1] }
                if (t.isNotBlank()) out.append(t.trim()).append('\n')
            }
            return out.toString()
        }
    }
}
