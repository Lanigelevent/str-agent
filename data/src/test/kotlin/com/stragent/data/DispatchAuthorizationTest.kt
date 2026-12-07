package com.stragent.data

import com.stragent.core.ports.AgentTool
import com.stragent.core.ports.PrefsStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** T-252：目录隐藏 ≠ 能力删除——dispatchAllowed 在调度期真正拦截。 */
class DispatchAuthorizationTest {

    private class MapPrefs : PrefsStore {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private fun probe(name: String) = object : AgentTool {
        override val name = name
        override val description = "probe"
        override val parametersSchema: JsonObject = buildJsonObject { put("type", "object") }
        override fun invoke(args: JsonObject): JsonObject = buildJsonObject { put("ok", true) }
    }

    @Test
    fun `被拦工具拒绝执行 放行工具照常`() {
        val bridge = McpBridge(
            AbilityDatasets(), MapPrefs(),
            extraTools = listOf(probe("blocked_tool"), probe("allowed_tool")),
            dispatchAllowed = { it != "blocked_tool" },
        )
        val call = { name: String ->
            buildJsonObject { put("name", name); put("arguments", JsonObject(emptyMap())) }
        }
        val e = assertFailsWith<McpInvalidParamsException> { bridge.dispatch("tools/call", call("blocked_tool")) }
        assertTrue(e.message!!.contains("未授权"), e.message!!)
        val ok = bridge.dispatch("tools/call", call("allowed_tool"))
        assertTrue(ok.containsKey("structuredContent"), "放行工具应拿到正常回执：$ok")
    }
}
