package com.stragent.host

import com.stragent.core.ports.AgentTool
import com.stragent.core.ports.DatasetStore
import com.stragent.data.MetricStore
import com.stragent.data.SemanticStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S3.4：语义文件导出/导入工具（stragent_semantic_export / stragent_semantic_import）。
 *
 * 工具层控制（codec 契约由 data 模块 SemanticFileCodecTest 覆盖）：
 *  - 两条工具注册进目录、参数契约正确；
 *  - 导出返回文本 + 字节数，可直接喂回导入；
 *  - 导入回报 added/updated/skipped 计数与清单；
 *  - schema 违规 fail-fast（IllegalArgumentException，中文消息）；
 *  - 导入工具 readOnly=false（写语义存储）、导出工具 readOnly=true。
 */
class SemanticFileToolsTest {

    private class MapStore : DatasetStore {
        val map = mutableMapOf<String, String>()
        override fun put(key: String, value: String) { map[key] = value }
        override fun get(key: String): String? = map[key]
        override fun remove(key: String) { map.remove(key) }
        override fun keys(): List<String> = map.keys.toList()
    }

    private fun stores(kv: MapStore = MapStore()) =
        SemanticFileToolsTest.Stores(kv, SemanticStore(kv), MetricStore(kv))

    private data class Stores(val kv: MapStore, val semantic: SemanticStore, val metrics: MetricStore)

    private fun invoke(tool: AgentTool, args: JsonObject = buildJsonObject {}): JsonObject =
        tool.invoke(args)

    private fun textOf(out: JsonObject): String =
        out.string("text") ?: error("导出结果缺 text 字段")

    @Test
    fun `导出工具返回语义文件文本与字节数`() {
        val s = stores()
        val tool = semanticExportTool(s.semantic, s.metrics)
        assertEquals("stragent_semantic_export", tool.name)
        val out = invoke(tool)
        val text = textOf(out)
        assertTrue(text.contains("""schemaVersion"""), "导出文本应是语义文件 JSON")
        assertTrue((out["bytes"]?.jsonPrimitive?.intOrNull ?: 0) > 0)
        // 空库导出也可解析（schema 合法）
        assertTrue(text.contains("\"terms\""))
    }

    @Test
    fun `导出导入往返——工具层把导出文本喂回导入`() {
        val s = stores()
        // 先导入一份含术语+指标的语义文件
        val seed = buildJsonObject {
            put("text", """{"schemaVersion":1,"terms":[{"id":"sales","name":"销售额","definition":"不含退货"}],"metrics":[]}""")
        }
        val rep = invoke(semanticImportTool(s.semantic, s.metrics), seed)
        assertEquals(1, rep["addedCount"]?.jsonPrimitive?.intOrNull)

        // 导出 → 喂回导入（导回同一 store：术语进 updated）
        val exported = textOf(invoke(semanticExportTool(s.semantic, s.metrics)))
        val rep2 = invoke(semanticImportTool(s.semantic, s.metrics), buildJsonObject {
            put("text", exported)
        })
        assertEquals(0, rep2["addedCount"]?.jsonPrimitive?.intOrNull)
        assertEquals(1, rep2["updatedCount"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun `导入回报 added 与 skipped 清单`() {
        val s = stores()
        val file = """{"schemaVersion":1,"terms":[
            {"id":"sales","name":"销售额","definition":"不含退货"},
            {"id":"sales","name":"重复 id 的术语"}
        ]}"""
        // 文件内 id 重复 → fail-fast
        assertFailsWith<IllegalArgumentException> {
            invoke(semanticImportTool(s.semantic, s.metrics), buildJsonObject {
                put("text", file)
            })
        }
    }

    @Test
    fun `导入缺 text 参数拒绝`() {
        val s = stores()
        assertFailsWith<IllegalArgumentException> {
            invoke(semanticImportTool(s.semantic, s.metrics))
        }
    }

    @Test
    fun `导入非法 schemaVersion 拒绝`() {
        val s = stores()
        assertFailsWith<IllegalArgumentException> {
            invoke(semanticImportTool(s.semantic, s.metrics), buildJsonObject {
                put("text", """{"schemaVersion":2,"terms":[]}""")
            })
        }
    }

    @Test
    fun `check 工具一致与不一致判定`() {
        val s = stores()
        val tool = semanticCheckTool(s.semantic, s.metrics)
        assertEquals("stragent_semantic_check", tool.name)
        // 导入种子术语 → 导出运行时口径 → 落盘 → check 一致
        invoke(semanticImportTool(s.semantic, s.metrics), buildJsonObject {
            put("text", """{"schemaVersion":1,"terms":[{"id":"sales","name":"销售额","definition":"不含退货"}],"metrics":[]}""")
        })
        val exported = textOf(invoke(semanticExportTool(s.semantic, s.metrics)))
        val file = File(System.getProperty("java.io.tmpdir"), "str-agent-semantic-check-test.json")
        file.writeText(exported, Charsets.UTF_8)
        val ok = invoke(tool, buildJsonObject { put("path", file.absolutePath) })
        assertTrue(ok["match"]!!.jsonPrimitive.booleanOrNull!!, "文件与运行时一致应报 match=true")

        // 改一个 definition → 不一致（手册 S3.5 验证口径）
        val modified = exported.replace("不含退货", "含退货")
        file.writeText(modified, Charsets.UTF_8)
        val bad = invoke(tool, buildJsonObject { put("path", file.absolutePath) })
        assertFalse(bad["match"]!!.jsonPrimitive.booleanOrNull!!, "改 definition 后应报 match=false")
        assertTrue(file.delete())
    }

    @Test
    fun `check 缺 path 参数拒绝`() {
        val s = stores()
        assertFailsWith<IllegalArgumentException> {
            invoke(semanticCheckTool(s.semantic, s.metrics))
        }
    }

    @Test
    fun `check 文件不存在拒绝`() {
        val s = stores()
        assertFailsWith<IllegalArgumentException> {
            invoke(semanticCheckTool(s.semantic, s.metrics), buildJsonObject {
                put("path", "build/nope-semantic.json")
            })
        }
    }

    @Test
    fun `导出只读、导入写语义存储`() {
        val s = stores()
        assertTrue(semanticExportTool(s.semantic, s.metrics).readOnly)
        assertFalse(semanticImportTool(s.semantic, s.metrics).readOnly)
    }
}
