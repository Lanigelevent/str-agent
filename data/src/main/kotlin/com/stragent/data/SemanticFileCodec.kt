package com.stragent.data

import com.stragent.core.semantic.Additivity
import com.stragent.core.semantic.MetricCatalog
import com.stragent.core.semantic.MetricDef
import com.stragent.core.semantic.MetricTest
import com.stragent.core.semantic.SEMANTIC_MAX_TERMS
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 语义层文件编解码（S3.3）—— kv ⇄ 文件 的唯一入口。
 *
 * 文件格式契约 = `docs/semantic-file-schema.md`（S3.2 定义，本文件是其可执行形态）。
 * 两条纪律：
 *  - **导出确定性**：terms/metrics 都按 id 排序后序列化——同内容必同字节，
 *    S3.5 的文件哈希比对才成立；
 *  - **导入只增不删**：缺项不删 kv（orphans 仅报告），冲突按条跳过不炸整批，
 *    非法输入 fail-fast（抛异常）而不是静默半导入。
 *
 * 与手册 sketch 的两处扩展（偏离留证于 PROGRESS.md）：
 *  1. **指标也导入**：sketch 的 import() 只循环 terms；只导出不导入的编解码器
 *     无法支撑「文件即语义层真源」的目标。指标导入复用 [MetricStore.upsert]
 *     （自带 validate/冲突检测），失败按条进 skipped。
 *  2. **导出含内置指标**：`listAll()` = `MetricCatalog.BUILTINS` + 用户指标。
 *     内置指标编译在引擎里、不可覆盖，导入时跳过（builtin=true 条目）。
 */
@Serializable
data class SemanticFile(
    val schemaVersion: Int = 1,
    val terms: List<TermEntry> = emptyList(),
    val metrics: List<MetricEntry> = emptyList(),
)

/** 术语的文件形态（schema：docs/semantic-file-schema.md terms[]） */
@Serializable
data class TermEntry(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val definition: String = "",
    val unit: String? = null,
    val constraints: List<String> = emptyList(),
    val owner: String? = null,
    val deprecatedAt: Long? = null,
    val replacedBy: String? = null,
)

/** 定义自检的文件形态（避免改动 core 的 MetricTest 公开签名） */
@Serializable
data class MetricTestEntry(
    val kind: String,
    val value: Double? = null,
    val upper: Double? = null,
    val note: String = "",
)

/** 指标的文件形态（schema：docs/semantic-file-schema.md metrics[]） */
@Serializable
data class MetricEntry(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val definition: String = "",
    val expression: String,
    val agg: String = "sum",
    val metricType: String = "simple",
    val unit: String = "",
    val dimensions: List<String> = emptyList(),
    val grain: String = "total",
    val additivity: String = "additive",
    val tests: List<MetricTestEntry> = emptyList(),
    val version: Int = 1,
    val owner: String = "builtin",
    val builtin: Boolean = false,
    val deprecatedAt: Long? = null,
    val replacedBy: String? = null,
    /** 规范字段名 → 别名（含维度名）；列名匹配的依据，导出必须带上 */
    val fields: Map<String, List<String>> = emptyMap(),
)

/** 导入结果（按 id 记账；orphans/skipped 只报告不动作） */
data class ImportReport(
    val added: MutableList<String> = mutableListOf(),
    val updated: MutableList<String> = mutableListOf(),
    val skipped: MutableList<String> = mutableListOf(),
    var orphans: List<String> = emptyList(),
    val nameConflicts: MutableList<String> = mutableListOf(),
)

/** 指标存储的最小接口（[MetricStore] 实现之；导出视角 = 内置 + 用户全量） */
interface MetricStoreLike {
    fun listAll(): List<MetricDef>
    fun upsert(def: MetricDef): MetricDef
}

class SemanticFileCodec(
    private val termStore: SemanticStore,
    private val metricStore: MetricStoreLike,
) {
    private val idPattern = Regex("^[a-z][a-z0-9_]{0,63}$")

    /** 导出：terms/metrics 按 id 排序，同内容字节一致（S3.5 哈希比对的前提）。S3.6：含弃用链（历史面保留） */
    fun export(): String {
        val terms = termStore.listTerms(includeDeprecated = true).sortedBy { it.id }.map { it.toEntry() }
        val metrics = metricStore.listAll().sortedBy { it.id }.map { it.toEntry() }
        return JSON.encodeToString(SemanticFile(1, terms, metrics))
    }

    companion object {
        /** 与实例方法同口径的序列化配置（导出确定性：同内容必同字节） */
        private val JSON = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

        /**
         * 纯解析（S3.8 双读的文件读入口）：解码 + schemaVersion 门控。
         * 与 [import] 共用同一解析路径——文件→运行时的口径只有一处。
         * fail-fast：非法 JSON / schemaVersion != 1 抛 IllegalArgumentException。
         */
        fun parse(text: String): SemanticFile {
            val file = runCatching { JSON.decodeFromString<SemanticFile>(text) }
                .getOrElse { throw IllegalArgumentException("语义文件不是合法 JSON：${it.message}") } // lint:allow zh-first（文件格式校验消息）
            require(file.schemaVersion == 1) { "不支持的 schemaVersion：${file.schemaVersion}" } // lint:allow zh-first（文件格式校验消息）
            return file
        }

        /**
         * 纯序列化（S3.8 双读的文件写入口）：terms 按 id 排序（导出确定性），
         * metrics 段原样保留（SemanticStore 写文件时不得吞掉指标面）。
         */
        fun serialize(terms: List<com.stragent.core.semantic.SemanticTerm>, metrics: List<MetricEntry>): String =
            JSON.encodeToString(
                SemanticFile(
                    1,
                    terms.sortedBy { it.id }.map { t ->
                        TermEntry(
                            id = t.id, name = t.name, aliases = t.aliases, definition = t.definition,
                            unit = t.unit, constraints = t.constraints, owner = t.owner,
                            deprecatedAt = t.deprecatedAt, replacedBy = t.replacedBy,
                        )
                    },
                    metrics,
                ),
            )
    }

    /**
     * 导入：只 upsert，不删除。
     *
     * fail-fast（抛 IllegalArgumentException）：schemaVersion 非法、术语超上限、
     * id 不合正则、同文件内 id 重复、弃用未声明 replacedBy、ratio 无分子分母。
     * 按条跳过（进 report 不抛）：同名不同 id 冲突、builtin 指标、指标校验失败。
     */
    fun import(text: String): ImportReport {
        val file = parse(text)
        require(file.terms.size <= SEMANTIC_MAX_TERMS) {
            "术语条数 ${file.terms.size} 超过上限 $SEMANTIC_MAX_TERMS" // lint:allow zh-first（文件格式校验消息）
        }

        // schema 规则 2：id 唯一（文件内重复 = 半导入的根源，fail-fast）
        val termIds = file.terms.map { it.id }
        require(termIds.toSet().size == termIds.size) { "文件内术语 id 重复" } // lint:allow zh-first（文件格式校验消息）
        val metricIds = file.metrics.map { it.id }
        require(metricIds.toSet().size == metricIds.size) { "文件内指标 id 重复" } // lint:allow zh-first（文件格式校验消息）

        val existingTerms = termStore.listTerms(includeDeprecated = true).associateBy { it.id }
        val fileTermIdSet = termIds.toSet()
        // schema 规则 4：replacedBy 指向已存在的 id（文件内优先，其次库内）
        val knownTermIds = fileTermIdSet + existingTerms.keys
        val report = ImportReport()

        for (entry in file.terms) {
            if (!idPattern.matches(entry.id)) {
                throw IllegalArgumentException("非法 id：${entry.id}（须匹配 $idPattern）") // lint:allow zh-first（文件格式校验消息）
            }
            require(entry.name.isNotBlank()) { "术语 ${entry.id} 的 name 不能为空" } // lint:allow zh-first（文件格式校验消息）
            if (entry.deprecatedAt != null && entry.replacedBy == null) {
                throw IllegalArgumentException("${entry.id} 已弃用但未声明 replacedBy") // lint:allow zh-first（文件格式校验消息）
            }
            if (entry.deprecatedAt != null && entry.replacedBy !in knownTermIds) {
                throw IllegalArgumentException("${entry.id} 的 replacedBy=${entry.replacedBy} 不存在") // lint:allow zh-first（文件格式校验消息）
            }

            val sameName = termStore.findTerm(entry.name)
            if (sameName != null && sameName.id != entry.id) {
                report.nameConflicts += "${entry.name}: 文件 id=${entry.id}，现有 id=${sameName.id}" // lint:allow zh-first（冲突报告消息）
                continue
            }

            val added = termStore.upsertFromFile(entry)
            if (!added) {
                report.skipped += "${entry.id}（术语数达上限）" // lint:allow zh-first（导入报告消息）
                continue
            }
            if (existingTerms.containsKey(entry.id)) report.updated += entry.id else report.added += entry.id
        }

        report.orphans = (existingTerms.keys - fileTermIdSet).map { "term:$it" }.sorted()

        // ---- 指标导入（手册 sketch 未覆盖，此处补全）----
        val existingMetrics = metricStore.listAll().associateBy { it.id }
        for (entry in file.metrics) {
            if (!idPattern.matches(entry.id)) {
                throw IllegalArgumentException("非法指标 id：${entry.id}（须匹配 $idPattern）") // lint:allow zh-first（文件格式校验消息）
            }
            if (entry.builtin) {
                report.skipped += "${entry.id}（内置指标，编译在引擎内不可覆盖）" // lint:allow zh-first（导入报告消息）
                continue
            }
            if (entry.metricType == "ratio" && entry.expression.indexOf('/').let { it < 0 }) {
                throw IllegalArgumentException("指标 ${entry.id} 声明 ratio 但 expression 无分子/分母（无 '/'）") // lint:allow zh-first（文件格式校验消息）
            }
            try {
                metricStore.upsert(entry.toDef())
                if (existingMetrics.containsKey(entry.id)) report.updated += entry.id else report.added += entry.id
            } catch (e: IllegalArgumentException) {
                report.skipped += "${entry.id}（${e.message ?: "校验失败"}）" // lint:allow zh-first（文件格式校验消息）
            }
        }
        report.orphans = (report.orphans + (existingMetrics.keys - file.metrics.map { it.id })
            .filter { existingMetrics[it]?.builtin != true }.map { "metric:$it" }).sorted()

        return report
    }

    private fun com.stragent.core.semantic.SemanticTerm.toEntry() = TermEntry(
        id = id,
        name = name,
        aliases = aliases,
        definition = definition,
        unit = unit,
        constraints = constraints,
        owner = owner,
        deprecatedAt = deprecatedAt,
        replacedBy = replacedBy,
    )

    private fun MetricDef.toEntry() = MetricEntry(
        id = id,
        name = name,
        aliases = aliases,
        definition = definition,
        expression = expression,
        agg = agg,
        metricType = metricType,
        unit = unit,
        dimensions = dimensions,
        grain = grain,
        additivity = additivity.name.lowercase(),
        tests = tests.map { MetricTestEntry(it.kind, it.value, it.upper, it.note) },
        version = version,
        owner = owner,
        builtin = builtin,
        deprecatedAt = deprecatedAt,
        replacedBy = replacedBy,
        fields = fields,
    )

    private fun MetricEntry.toDef() = MetricDef(
        id = id,
        name = name,
        aliases = aliases,
        definition = definition,
        expression = expression,
        agg = agg,
        metricType = metricType,
        unit = unit,
        dimensions = dimensions,
        grain = grain,
        tests = tests.map { MetricTest(it.kind, it.value, it.upper, it.note) },
        version = version,
        owner = owner.ifBlank { "user" },
        fields = fields,
        builtin = false,
        additivity = runCatching { Additivity.valueOf(additivity.uppercase()) }.getOrDefault(Additivity.ADDITIVE),
        deprecatedAt = deprecatedAt,
        replacedBy = replacedBy,
    )
}
