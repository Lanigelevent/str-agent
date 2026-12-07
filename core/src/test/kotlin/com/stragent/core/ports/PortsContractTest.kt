package com.stragent.core.ports

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-259：core/ports 的契约面补测（此前覆盖率 6.6%）。
 *
 * 覆盖三块纯逻辑：JSON Schema 构造器、ToolRegistry 的解析/排序/重名拒绝、ErrorActions 的错误族映射。
 */
class PortsContractTest {

    private fun tool(name: String) = object : AgentTool {
        override val name = name
        override val description = "desc-$name"
        override val parametersSchema: JsonObject = schemaObject()
        override fun invoke(args: JsonObject): JsonObject = JsonObject(emptyMap())
    }

    @Test
    fun `schema 构造器——字段与必需项与数组项`() {
        val field = schemaField("string", "说明")
        assertEquals("string", field["type"]!!.jsonPrimitive.content)
        assertEquals("说明", field["description"]!!.jsonPrimitive.content)
        val obj = schemaObject("a" to field, "b" to schemaField("number"), required = listOf("a"))
        assertEquals("object", obj["type"]!!.jsonPrimitive.content)
        assertEquals(2, obj["properties"]!!.jsonObject.size)
        assertEquals(listOf("a"), obj["required"]!!.jsonArray.map { it.jsonPrimitive.content })
        val arr = schemaArrayField(field, "数组")
        assertEquals("array", arr["type"]!!.jsonPrimitive.content)
        assertEquals("string", arr["items"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(0, schemaAnyField()["type"]?.let { 1 } ?: 0, "任意值字段不带 type")
    }

    @Test
    fun `ToolRegistry——按名取-排序-白名单保序-未知忽略`() {
        val registry = ToolRegistry.of(listOf(tool("b"), tool("a"), tool("c")))
        assertEquals(listOf("a", "b", "c"), registry.all().map { it.name })
        assertNotNull(registry.get("a"))
        assertNull(registry.get("missing"))
        assertEquals(listOf("c", "a"), registry.resolve(listOf("c", "zzz", "a")).map { it.name })
        assertEquals(3, registry.resolve(null).size)
    }

    @Test
    fun `ToolRegistry——重名与空名拒绝`() {
        assertFailsWith<IllegalStateException> { ToolRegistry.of(listOf(tool("x"), tool("x"))) }
        assertFailsWith<IllegalArgumentException> { ToolRegistry.of(listOf(tool(" "))) }
    }

    @Test
    fun `ErrorActions——网络族命中给出专属动作 未命中回落兜底`() {
        val network = ErrorActions.nextAction("网络异常：连接被拒")
        val fallback = ErrorActions.nextAction(null)
        assertTrue(network.isNotBlank())
        assertTrue(fallback.isNotBlank())
        assertEquals(fallback, ErrorActions.nextAction("完全无关的奇怪错误"))
        assertEquals(fallback, ErrorActions.nextAction("   "))
    }
}
