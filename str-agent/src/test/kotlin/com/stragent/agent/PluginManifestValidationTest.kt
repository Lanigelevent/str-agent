package com.stragent.agent

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** R-07：插件清单校验分支（用户导入与内置资产共用同一条 parse 路径）。 */
class PluginManifestValidationTest {

    private fun manifest(
        id: String = "demo",
        name: String = "示例",
        kind: String = "report",
        prompt: String = "提示词",
        temperature: Double = 0.3,
        maxSteps: Int = 10,
        writerPrompt: String? = null,
        beats: List<EditorialBeat> = emptyList(),
    ) = PluginManifest(id, name, kind, prompt, temperature = temperature, maxSteps = maxSteps, writerPrompt = writerPrompt, beats = beats)

    @Test
    fun `清单校验覆盖 id 名称类型温度步数与编辑部约束`() {
        assertFailsWith<IllegalArgumentException> { manifest(id = "Bad Id") }
        assertFailsWith<IllegalArgumentException> { manifest(name = " ") }
        assertFailsWith<IllegalArgumentException> { manifest(kind = "unknown") }
        assertFailsWith<IllegalArgumentException> { manifest(prompt = "") }
        assertFailsWith<IllegalArgumentException> { manifest(temperature = 2.1) }
        assertFailsWith<IllegalArgumentException> { manifest(maxSteps = 0) }
        assertFailsWith<IllegalArgumentException> { manifest(kind = "editorial") }
        assertFailsWith<IllegalArgumentException> {
            manifest(kind = "editorial", writerPrompt = "写", beats = (1..7).map { EditorialBeat("b$it", "p") })
        }
        assertFailsWith<IllegalArgumentException> {
            manifest(kind = "editorial", writerPrompt = null, beats = listOf(EditorialBeat("b", "p")))
        }
    }

    @Test
    fun `parse 覆盖缺省值与非法输入`() {
        assertFailsWith<IllegalArgumentException> { PluginManifest.parse("not json") }
        assertFailsWith<IllegalArgumentException> { PluginManifest.parse("[]") }
        assertFailsWith<IllegalArgumentException> { PluginManifest.parse("{}") }
        val parsed = PluginManifest.parse("""{"id":"demo","kind":"report","systemPrompt":"p"}""")
        assertEquals("demo", parsed.name)
        assertEquals(0.3, parsed.temperature)
        assertEquals(10, parsed.maxSteps)
        val editorial = PluginManifest.parse(
            """{"id":"ed","kind":"editorial","systemPrompt":"p","writerPrompt":"w","chaptered":"true","beats":[{"name":"b","prompt":"p"}]}""",
        )
        assertEquals(true, editorial.chaptered)
        assertEquals(1, editorial.beats.size)
    }

    @Test
    fun `toJson 覆盖工具模型与编辑部字段`() {
        val editorial = PluginManifest(
            id = "ed", name = "编辑部", kind = "editorial", systemPrompt = "p",
            tools = listOf("t1"), model = "m", writerPrompt = "w", chaptered = true,
            beats = listOf(EditorialBeat("beat", "prompt", listOf("tool"))),
        )
        val json = editorial.toJson()
        assertEquals("m", json["model"]!!.jsonPrimitive.content)
        assertEquals(1, json["tools"]!!.jsonArray.size)
        assertEquals(true, json["chaptered"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(1, json["beats"]!!.jsonArray.size)
        assertEquals(1, json["beats"]!!.jsonArray[0].jsonObject["tools"]!!.jsonArray.size)
    }

    @Test
    fun `parse 覆盖工具模型数值空值与非对象 beat`() {
        val parsed = PluginManifest.parse(
            """{"id":"d","kind":"report","systemPrompt":"p","tools":["a"],"model":"m","temperature":null,"maxSteps":null,"beats":[1,{"prompt":"p"}]}""",
        )
        assertEquals("m", parsed.model)
        assertEquals(1, parsed.tools!!.size)
        assertEquals(0.3, parsed.temperature)
        assertEquals(10, parsed.maxSteps)
        assertEquals(0, parsed.beats.size)
        assertEquals(listOf("report"), PluginManifest.KINDS.take(1))
    }
}
