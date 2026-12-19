package com.stragent.host

import com.stragent.core.ports.ChatResult
import com.stragent.core.ports.LlmClient
import com.stragent.data.abilityTools
import java.io.File
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R-16：`stragent_ask_followup` 的可选前置路由；默认关闭不改既有行为。 */
class FollowupAutoRouteTest {

    private class CountingLlm : LlmClient {
        var calls = 0
            private set
        override fun chat(model: String, messages: List<Pair<String, String>>, temperature: Double, maxTokens: Int): ChatResult {
            calls += 1
            return ChatResult("回答", 1)
        }
    }

    private fun home(): File =
        File(System.getProperty("java.io.tmpdir"), "str-agent-autoroute-${System.nanoTime()}").also { it.mkdirs() }

    @Test
    fun `autoRoute 为 review 时返回建议工具且不调用模型`() {
        val llm = CountingLlm()
        val bootstrap = StrAgentHostBootstrap.create(home(), llm = llm)
        try {
            val tools = abilityTools(bootstrap.abilityDatasets) +
                pluginTools(bootstrap.plugin, bootstrap.abilityDatasets, bootstrap.memory)
            val importTool = tools.first { it.name == "stragent_import_table" }
            val datasetId = importTool.invoke(
                buildJsonObject {
                    put("csv", "区域,销售额\n华东,100")
                },
            ).jsonObject["datasetId"]!!.jsonPrimitive.content
            val tool = tools.first { it.name == "stragent_ask_followup" }
            val out = tool.invoke(
                buildJsonObject {
                    put("datasetId", datasetId)
                    put("question", "请审阅这份方案，检查批注")
                    put("autoRoute", true)
                },
            )
            assertEquals("review", out["route"]!!.jsonObject["intent"]!!.jsonPrimitive.content)
            assertEquals("stragent_review_document", out["suggestedTool"]!!.jsonPrimitive.content)
            assertEquals(0, llm.calls)
        } finally {
            bootstrap.close()
        }
    }

    @Test
    fun `autoRoute 为 analysis 时返回建议工具且不调用模型`() {
        val llm = CountingLlm()
        val bootstrap = StrAgentHostBootstrap.create(home(), llm = llm)
        try {
            val tools = abilityTools(bootstrap.abilityDatasets) +
                pluginTools(bootstrap.plugin, bootstrap.abilityDatasets, bootstrap.memory)
            val datasetId = tools.first { it.name == "stragent_import_table" }.invoke(
                buildJsonObject { put("csv", "区域,销售额\n华东,100") },
            ).jsonObject["datasetId"]!!.jsonPrimitive.content
            val out = tools.first { it.name == "stragent_ask_followup" }.invoke(
                buildJsonObject {
                    put("datasetId", datasetId)
                    put("question", "分析销售额同比并生成报告")
                    put("autoRoute", true)
                },
            )
            assertEquals("analysis", out["route"]!!.jsonObject["intent"]!!.jsonPrimitive.content)
            assertEquals("stragent_generate_report", out["suggestedTool"]!!.jsonPrimitive.content)
            assertEquals(0, llm.calls)
        } finally {
            bootstrap.close()
        }
    }

    @Test
    fun `autoRoute 低置信返回澄清且不调用模型`() {
        val llm = CountingLlm()
        val bootstrap = StrAgentHostBootstrap.create(home(), llm = llm)
        try {
            val tools = abilityTools(bootstrap.abilityDatasets) +
                pluginTools(bootstrap.plugin, bootstrap.abilityDatasets, bootstrap.memory)
            val datasetId = tools.first { it.name == "stragent_import_table" }.invoke(
                buildJsonObject { put("csv", "区域,销售额\n华东,100") },
            ).jsonObject["datasetId"]!!.jsonPrimitive.content
            val out = tools.first { it.name == "stragent_ask_followup" }.invoke(
                buildJsonObject {
                    put("datasetId", datasetId)
                    put("question", "这个怎么样")
                    put("autoRoute", true)
                },
            )
            assertEquals(true, out["autoRouted"]!!.jsonPrimitive.content.toBoolean())
            assertTrue(out["clarification"]!!.jsonPrimitive.content.isNotBlank())
            assertEquals(0, llm.calls)
        } finally {
            bootstrap.close()
        }
    }

    @Test
    fun `autoRoute 默认关闭时仍正常回答`() {
        val llm = CountingLlm()
        val bootstrap = StrAgentHostBootstrap.create(home(), llm = llm)
        try {
            val tools = abilityTools(bootstrap.abilityDatasets) +
                pluginTools(bootstrap.plugin, bootstrap.abilityDatasets, bootstrap.memory)
            val datasetId = tools.first { it.name == "stragent_import_table" }.invoke(
                buildJsonObject { put("csv", "区域,销售额\n华东,100") },
            ).jsonObject["datasetId"]!!.jsonPrimitive.content
            val out = tools.first { it.name == "stragent_ask_followup" }.invoke(
                buildJsonObject { put("datasetId", datasetId); put("question", "华东销售额多少") },
            )
            assertTrue(out["answer"]!!.jsonPrimitive.content.isNotBlank())
            assertTrue(llm.calls > 0)
        } finally {
            bootstrap.close()
        }
    }
}
