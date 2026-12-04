package com.stragent.data

import com.stragent.core.ports.DatasetStore
import com.stragent.core.semantic.MetricDef
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

/**
 * 语义文件编解码契约（S3.3）。
 *
 * 覆盖手册要求的五条 + 指标导入的补充控制：
 *  - 导出导入往返一致（术语 + 指标）
 *  - 连续导出字节一致（S3.5 哈希比对的前提）
 *  - 同 name 不同 id 报冲突
 *  - 超过 50 条整体拒绝（fail-fast）
 *  - 文件缺项不删除 kv（orphans 只报告）
 *  - 指标：builtin 跳过 / ratio 无分子分母拒绝 / 文件内 id 重复拒绝 / replacedBy 悬空拒绝
 */
class SemanticFileCodecTest {

    private class MapStore : DatasetStore {
        val map = mutableMapOf<String, String>()
        override fun put(key: String, value: String) { map[key] = value }
        override fun get(key: String): String? = map[key]
        override fun remove(key: String) { map.remove(key) }
        override fun keys(): List<String> = map.keys.toList()
    }

    private val fileJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private fun codec(store: MapStore = MapStore()) =
        SemanticFileCodec(SemanticStore(store), MetricStore(store))

    private fun term(id: String, name: String, definition: String = "定义") = TermEntry(
        id = id, name = name, definition = definition,
    )

    private fun metric(id: String, name: String, expression: String = "col_a") = MetricEntry(
        id = id, name = name, expression = expression,
    )

    // ---- 手册要求的五条 ----

    @Test
    fun `导出导入往返一致`() {
        val srcKv = MapStore()
        val terms = SemanticStore(srcKv)
        val metrics = MetricStore(srcKv)
        terms.upsertFromFile(term("t_sales", "销售额", "不含退货的净销售"))
        metrics.upsert(
            MetricDef(id = "m_custom", name = "客单利润", expression = "sum(col_a) - sum(col_b)", agg = "sum"),
        )

        val text = SemanticFileCodec(terms, metrics).export()
        // 导入到**空** store（手册口径）
        val dstKv = MapStore()
        val dstTerms = SemanticStore(dstKv)
        val dstMetrics = MetricStore(dstKv)
        val report = SemanticFileCodec(dstTerms, dstMetrics).import(text)

        assertTrue(report.added.containsAll(listOf("t_sales", "m_custom")))
        val sales = dstTerms.findTerm("销售额")
        assertNotNull(sales)
        assertEquals("不含退货的净销售", sales!!.definition)
        assertEquals("file", sales.source)
        assertTrue(dstMetrics.list().any { it.id == "m_custom" })
    }

    @Test
    fun `连续导出字节一致`() {
        val kv = MapStore()
        val terms = SemanticStore(kv)
        terms.upsertFromFile(term("t_sales", "销售额"))
        val src = SemanticFileCodec(terms, MetricStore(kv))
        assertEquals(src.export(), src.export())
    }

    @Test
    fun `同 name 不同 id 报冲突`() {
        val kv = MapStore()
        SemanticStore(kv).upsertFromFile(term("t_sales", "销售额"))
        val dst = codec(kv)
        val report = dst.import(
            fileJson.encodeToString(SemanticFile(1, listOf(term("t_sales_v2", "销售额")))),
        )
        assertTrue(report.nameConflicts.any { it.contains("t_sales_v2") && it.contains("t_sales") })
        // 冲突条目未入库
        assertEquals(1, SemanticStore(kv).listTerms().size)
    }

    @Test
    fun `超过 50 条整体拒绝`() {
        val src = codec()
        val many = (1..51).map { term("t_$it", "术语$it") }
        val text = fileJson.encodeToString(SemanticFile(1, many))
        assertFailsWith<IllegalArgumentException> { src.import(text) }
    }

    @Test
    fun `文件缺项不删除 kv`() {
        val kv = MapStore()
        val terms = SemanticStore(kv)
        val metrics = MetricStore(kv)
        terms.upsertFromFile(term("t_sales", "销售额"))
        metrics.upsert(MetricDef(id = "m_custom", name = "客单利润", expression = "sum(col_a)"))

        val dst = codec(kv)
        val report = dst.import(fileJson.encodeToString(SemanticFile(1, listOf(term("t_other", "其他")))))
        assertTrue(report.orphans.contains("term:t_sales"))
        // 原有术语仍在
        assertNotNull(SemanticStore(kv).findTerm("销售额"))
        assertTrue(MetricStore(kv).list().any { it.id == "m_custom" })
    }

    // ---- 指标导入补充控制 ----

    @Test
    fun `builtin 指标导出但导入跳过`() {
        val src = codec()
        val text = src.export()
        // 内置指标在导出里（builtin=true）
        val file = fileJson.decodeFromString<SemanticFile>(text)
        assertTrue(file.metrics.any { it.builtin })
        // 导入到空库：builtin 进 skipped（消息形态：id（原因））
        val dst = codec()
        val report = dst.import(text)
        assertTrue(report.skipped.any { it.startsWith("metric_sales") && it.contains("内置指标") })
        assertTrue(report.added.isEmpty())
    }

    @Test
    fun `ratio 无分子分母拒绝`() {
        val src = codec()
        val bad = metric("m_ratio", "比率", expression = "sum(col_a)").copy(metricType = "ratio")
        val text = fileJson.encodeToString(SemanticFile(1, metrics = listOf(bad)))
        assertFailsWith<IllegalArgumentException> { src.import(text) }
    }

    @Test
    fun `文件内 id 重复拒绝`() {
        val src = codec()
        val text = fileJson.encodeToString(SemanticFile(1, listOf(term("t_dup", "甲"), term("t_dup", "乙"))))
        assertFailsWith<IllegalArgumentException> { src.import(text) }
    }

    @Test
    fun `弃用术语 replacedBy 悬空拒绝`() {
        val src = codec()
        val bad = term("t_old", "旧术语").copy(deprecatedAt = 1L, replacedBy = "t_missing")
        val text = fileJson.encodeToString(SemanticFile(1, listOf(bad)))
        assertFailsWith<IllegalArgumentException> { src.import(text) }
    }

    @Test
    fun `非法 id 拒绝`() {
        val src = codec()
        val bad = term("Bad ID!", "非法")
        val text = fileJson.encodeToString(SemanticFile(1, listOf(bad)))
        assertFailsWith<IllegalArgumentException> { src.import(text) }
    }

    @Test
    fun `schemaVersion 不支持拒绝`() {
        val src = codec()
        val text = fileJson.encodeToString(SemanticFile(schemaVersion = 2))
        assertFailsWith<IllegalArgumentException> { src.import(text) }
    }

    @Test
    fun `指标校验失败按条跳过不炸整批`() {
        val kv = MapStore()
        val entries = listOf(
            metric("m_ok", "合法指标"),
            metric("m_bad", "非法指标").copy(agg = "bogus_agg"),
        )
        val dst = codec(kv)
        val report = dst.import(fileJson.encodeToString(SemanticFile(1, metrics = entries)))
        assertTrue(report.added.contains("m_ok"))
        assertTrue(report.skipped.any { it.startsWith("m_bad") })
        assertFalse(MetricStore(kv).list().any { it.id == "m_bad" })
    }

    @Test
    fun `导入后术语版本递增`() {
        val kv = MapStore()
        val terms = SemanticStore(kv)
        terms.upsertFromFile(term("t_sales", "销售额", "第一版定义"))
        val text = SemanticFileCodec(terms, MetricStore(kv)).export()
        val dstTerms = SemanticStore(kv)
        SemanticFileCodec(dstTerms, MetricStore(kv)).import(text)
        val entry = dstTerms.findTerm("销售额")!!
        assertEquals(2, entry.version) // 二次导入 version+1
        assertEquals("file", entry.source)
    }

    @Test
    fun `导出确定性排序`() {
        val kv = MapStore()
        val terms = SemanticStore(kv)
        // 乱序写入，导出按 id 排序
        terms.upsertFromFile(term("t_z", "丙"))
        terms.upsertFromFile(term("t_a", "甲"))
        terms.upsertFromFile(term("t_m", "乙"))
        val file = fileJson.decodeFromString<SemanticFile>(SemanticFileCodec(terms, MetricStore(kv)).export())
        assertEquals(listOf("t_a", "t_m", "t_z"), file.terms.map { it.id })
    }
}
