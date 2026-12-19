package com.stragent.host

import java.io.File
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** R-07：standardFile 解析分支与入口参数校验。 */
class ReviewToolStandardFileTest {

    private val tool = reviewDocumentTool(vision = null, search = null)

    private fun call(vararg args: Pair<String, String>) = tool.invoke(
        buildJsonObject { args.forEach { (k, v) -> put(k, v) } },
    )

    @Test
    fun `自定义规范文件缺字段与非法枚举都被拒绝`() {
        val dir = File.createTempFile("review-standard-", "").apply { delete(); mkdirs() }
        try {
            assertFailsWith<IllegalArgumentException> {
                call("text" to "正文", "standardFile" to File(dir, "missing.json").absolutePath)
            }
            val invalidJson = File(dir, "bad.json").apply { writeText("not json") }
            assertFailsWith<Exception> { call("text" to "正文", "standardFile" to invalidJson.absolutePath) }
            val empty = File(dir, "empty.json").apply { writeText("""{"clauses":[]}""") }
            assertFailsWith<IllegalArgumentException> { call("text" to "正文", "standardFile" to empty.absolutePath) }
            val noCheck = File(dir, "nocheck.json").apply { writeText("""{"clauses":[{"id":"C1"}]}""") }
            assertFailsWith<IllegalArgumentException> { call("text" to "正文", "standardFile" to noCheck.absolutePath) }
            val badSeverity = File(dir, "badsev.json").apply {
                writeText("""{"clauses":[{"check":"HAS_TITLE","severity":"NOPE"}]}""")
            }
            assertFailsWith<IllegalArgumentException> { call("text" to "正文", "standardFile" to badSeverity.absolutePath) }
            val badCheck = File(dir, "badcheck.json").apply {
                writeText("""{"clauses":[{"check":"NOPE"}]}""")
            }
            assertFailsWith<IllegalArgumentException> { call("text" to "正文", "standardFile" to badCheck.absolutePath) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `自定义规范缺省字段可用且未知档案与扩展名被拒绝`() {
        val file = File.createTempFile("review-standard-", ".json")
        file.deleteOnExit()
        file.writeText(
            """{"clauses":[{"check":"has_title","severity":"major","requirement":"有标题"}]}""",
        )
        val out = call("text" to "# 标题", "standardFile" to file.absolutePath)
        assertEquals(file.nameWithoutExtension, out["standard"]!!.jsonObject["id"]!!.jsonPrimitive.content)
        assertEquals("条款 1", out["standard"]!!.jsonObject["clauses"]!!.jsonArray[0].jsonObject["title"]!!.jsonPrimitive.content)
        assertFailsWith<IllegalArgumentException> { call("text" to "正文", "standard" to "nope") }
        val unknown = File.createTempFile("review-unknown-", ".bin")
        unknown.deleteOnExit()
        assertFailsWith<IllegalArgumentException> { call("path" to unknown.absolutePath) }
    }
}
