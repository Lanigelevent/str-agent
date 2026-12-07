package com.stragent.data

import com.stragent.core.ports.PrefsStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals

/** T-245：会话分析工具的结果必须回带数据集身份；显式 datasetId 优先于会话当前。 */
class SessionToolIdentityTest {

    private class MapPrefs : PrefsStore {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    @Test
    fun `缺省=会话当前 显式 datasetId 覆盖 且回带名称`() {
        val datasets = AbilityDatasets()
        val prefs = MapPrefs()
        val session = AnalysisToolSession(datasets, prefs)
        val a = StrAgentAbilities.importTable(datasets, "门店,销售额\n东店,1200", "A表")
            .getValue("datasetId").jsonPrimitive.content
        val b = StrAgentAbilities.importTable(datasets, "门店,销售额\n西店,900", "B表")
            .getValue("datasetId").jsonPrimitive.content

        val overview = session.tools().first { it.name.contains("overview") }
        val byDefault = overview.invoke(JsonObject(emptyMap()))
        assertEquals(b, byDefault["datasetId"]!!.jsonPrimitive.content, "缺省应取会话当前（最近导入的 B）")
        assertEquals("B表", byDefault["datasetName"]!!.jsonPrimitive.content)

        val explicit = overview.invoke(buildJsonObject { put("datasetId", a) })
        assertEquals(a, explicit["datasetId"]!!.jsonPrimitive.content, "显式 datasetId 必须优先")
        assertEquals("A表", explicit["datasetName"]!!.jsonPrimitive.content)
    }
}
