package com.stragent.host

import com.stragent.core.ports.AgentTool
import com.stragent.data.MetricStoreLike
import com.stragent.data.SemanticFileCodec
import com.stragent.data.SemanticStore
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * S3.4：语义文件导出/导入工具（S3.3 codec 的人可执行入口）。
 *
 * 为什么需要命令层：codec 是库，文件化语义层（S3）最终要「一个人能直接执行」——
 * 导出拿当前口径、导入把文件里的口径落进运行时，两个方向都走 codec 单一入口。
 *
 * 诚实边界：
 *  - 导出 = 只读当前 SemanticStore + MetricStore（含内置指标），同内容字节一致；
 *  - 导入 = 写语义存储（upsert，version+1），schema 违规 fail-fast 抛
 *    IllegalArgumentException（中文），同名冲突/builtin/校验失败按条进 skipped；
 *  - 导入不删任何东西：文件里缺的项保留（缺项不删是 schema 口径）。
 */
fun semanticExportTool(
    semantic: SemanticStore,
    metrics: MetricStoreLike,
): AgentTool = object : AgentTool {
    override val name = "stragent_semantic_export"
    override val description =
        "导出当前语义层为语义文件 JSON 文本（术语 terms + 指标 metrics，含内置指标）。" + // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）
            "文件按 id 排序、同内容字节一致，可入库做版本管理。" + // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）
            "用途：备份口径 / 迁移到另一实例 / 审计当前定义。" // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）

    override val parametersSchema = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {})
    }

    // 术语/指标会随追问新增——同参数命中缓存等于把旧口径当当前口径
    override val cacheable = false

    override fun invoke(args: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject {
        val text = SemanticFileCodec(semantic, metrics).export()
        return buildJsonObject {
            put("text", text)
            put("bytes", text.toByteArray(Charsets.UTF_8).size)
        }
    }
}

fun semanticImportTool(
    semantic: SemanticStore,
    metrics: MetricStoreLike,
): AgentTool = object : AgentTool {
    override val name = "stragent_semantic_import"
    override val description =
        "把语义文件 JSON 文本导入运行时（术语 + 指标落库，version 递增）。" + // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）
            "schema 违规（schemaVersion/id 非法/文件内 id 重复/ratio 无分子分母/" + // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）
            "replacedBy 悬空）直接拒绝；同名冲突、内置指标、校验失败按条跳过并回报。" + // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）
            "缺项不删：文件里没有的术语/指标保留原状。" // lint:allow zh-first（工具描述=调用方引导面，用户语言定位 D19/D21）

    override val parametersSchema = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("text", buildJsonObject {
                put("type", "string")
                put("description", "语义文件 JSON 文本（stragent_semantic_export 的输出）") // lint:allow zh-first（参数描述=调用方引导面，用户语言定位 D19/D21）
            })
        })
        put("required", JsonArray(listOf(JsonPrimitive("text"))))
    }

    // 写语义存储——不是只读；重复导入会推进 version，故不可缓存
    override val readOnly = false

    override fun invoke(args: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject {
        val text = args.string("text")
            ?: throw IllegalArgumentException("缺少参数 text（语义文件 JSON 文本）") // lint:allow zh-first（用户面错误消息，D19/D21 语言定位）
        val report = SemanticFileCodec(semantic, metrics).import(text)
        return buildJsonObject {
            put("added", JsonArray(report.added.map { JsonPrimitive(it) }))
            put("updated", JsonArray(report.updated.map { JsonPrimitive(it) }))
            put("skipped", JsonArray(report.skipped.map { JsonPrimitive(it) }))
            put("orphans", JsonArray(report.orphans.map { JsonPrimitive(it) }))
            put("nameConflicts", JsonArray(report.nameConflicts.map { JsonPrimitive(it) }))
            put("addedCount", report.added.size)
            put("updatedCount", report.updated.size)
            put("skippedCount", report.skipped.size)
        }
    }
}
