package com.stragent.host

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * T-246：口径记忆接线验收。
 *
 * 覆盖三件事：
 *  1. 三个口径工具（list/add/remove）按 datasetId 分组 CRUD；
 *  2. 报告生成前**真的**把口径块注入了提示词（用 FakeLlmClient 捕获 prompt）；
 *  3. 口径不进数字白名单（本测试只验注入；白名单隔离由 T-008 纪律 a 的既有测试守）。
 */
class CaliberWiringTest {

    private fun call(b: StrAgentHostBootstrap, name: String, args: kotlinx.serialization.json.JsonObject) =
        b.mcpBridge.dispatch("tools/call", buildJsonObject { put("name", name); put("arguments", args) })

    private fun structured(result: kotlinx.serialization.json.JsonObject) =
        result["structuredContent"]!!.jsonObject

    @Test
    fun `口径 CRUD 与报告提示词注入`() {
        val fake = FakeLlmClient()
        val b = StrAgentHostBootstrap.create(
            File(System.getProperty("java.io.tmpdir"), "str-agent-caliber-" + System.nanoTime()).also { it.mkdirs() },
            llm = fake,
        )
        try {
            val dsId = structured(
                call(b, "stragent_import_table", buildJsonObject { put("csv", "门店,销售额\n东店,1200") }),
            ).getValue("datasetId").jsonPrimitive.content

            val added = structured(
                call(b, "stragent_add_caliber", buildJsonObject {
                    put("datasetId", dsId)
                    put("text", "销售额指不含退货的净销售")
                }),
            )
            assertTrue(added.getValue("added").jsonPrimitive.content.toBoolean(), "口径应入库")

            val listed = structured(call(b, "stragent_list_caliber", buildJsonObject { put("datasetId", dsId) }))
            assertEquals(1, listed.getValue("count").jsonPrimitive.content.toInt())
            val noteId = listed.getValue("notes").jsonArray[0].jsonObject.getValue("id").jsonPrimitive.content

            // 报告：即使生成因假模型文本被门禁拦下，第一次提示词已发出——断言口径块在场
            fake.prompts.clear()
            runCatching { call(b, "stragent_generate_report", buildJsonObject { put("datasetId", dsId) }) }
            assertTrue(
                fake.prompts.any { it.contains("不含退货的净销售") },
                "报告提示词应注入口径块；实际提示词数=${fake.prompts.size}",
            )

            val removed = structured(
                call(b, "stragent_remove_caliber", buildJsonObject { put("datasetId", dsId); put("id", noteId) }),
            )
            assertTrue(removed.getValue("removed").jsonPrimitive.content.toBoolean(), "删除应成功")
            val after = structured(call(b, "stragent_list_caliber", buildJsonObject { put("datasetId", dsId) }))
            assertEquals(0, after.getValue("count").jsonPrimitive.content.toInt())
        } finally {
            b.close()
        }
    }
}
