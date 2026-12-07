package com.stragent.host

import com.stragent.core.ports.AgentTool
import com.stragent.data.AbilityDatasets
import com.stragent.data.CaliberStore
import com.stragent.data.SessionRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * T-246：口径记忆的 MCP 工具面（list / add / remove）。
 *
 * 口径按**数据集**分组（projectId = datasetId）：MCP 语义里没有「项目」抽象，
 * 报告与追问都是对着某份数据发生的，与宿主 UI 的项目口径同源。
 * 报告路径（`stragent_generate_report`）在生成前按同一键召回并注入 `<user_caliber>` 块。
 */
internal fun caliberTools(
    caliber: CaliberStore,
    datasets: AbilityDatasets,
    registry: SessionRegistry? = null,
): List<AgentTool> = listOf(
    caliberListTool(caliber, datasets, registry),
    caliberAddTool(caliber, datasets, registry),
    caliberRemoveTool(caliber, datasets, registry),
)

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun resolveProjectId(datasets: AbilityDatasets, registry: SessionRegistry?, explicit: String?): String {
    val id = explicit?.takeIf { it.isNotBlank() }
        ?: registry?.currentId(com.stragent.data.McpSessionContext.current())
        ?: datasets.currentId()
    return id ?: throw IllegalArgumentException(
        "尚未导入数据：请先导入数据集，再用口径工具",  // lint:allow zh-first（用户面中文输出，D19/D21）
    )
}

private fun datasetIdSchema() = buildJsonObject {
    put("type", "string")
    put("description", "数据集编号（缺省取会话当前数据集）")  // lint:allow zh-first（用户面中文输出，D19/D21）
}

private fun caliberListTool(caliber: CaliberStore, datasets: AbilityDatasets, registry: SessionRegistry?) =
    object : AgentTool {
        override val name = "stragent_list_caliber"
        override val description =
            "列出某数据集（缺省会话当前）已确认的口径修正备注。报告生成会自动注入这些备注；" +  // lint:allow zh-first（用户面中文输出，D19/D21）
                "本工具用于让 agent 查明「这份数据有哪些口径约定」。"  // lint:allow zh-first（用户面中文输出，D19/D21）
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject { put("datasetId", datasetIdSchema()) })
            put("additionalProperties", false)
        }

        override fun invoke(args: JsonObject): JsonObject {
            val projectId = resolveProjectId(datasets, registry, args.str("datasetId"))
            val notes = caliber.listCaliberNotes(projectId)
            return buildJsonObject {
                put("datasetId", projectId)
                put("count", notes.size)
                put("notes", JsonArray(notes.map { n ->
                    buildJsonObject {
                        put("id", n.id)
                        put("text", n.text)
                        put("source", n.source)
                        put("savedAt", n.savedAt)
                    }
                }))
            }
        }
    }

private fun caliberAddTool(caliber: CaliberStore, datasets: AbilityDatasets, registry: SessionRegistry?) =
    object : AgentTool {
        override val name = "stragent_add_caliber"
        override val description =
            "记录一条用户确认过的口径修正（如「销售额指不含退货的净销售」）。空文本、超长、完全重复不入库。"  // lint:allow zh-first（用户面中文输出，D19/D21）
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("datasetId", datasetIdSchema())
                put("text", buildJsonObject {
                    put("type", "string")
                    put("description", "口径说明原文（≤ 300 字）")  // lint:allow zh-first（用户面中文输出，D19/D21）
                })
            })
            put("required", JsonArray(listOf(JsonPrimitive("text"))))
            put("additionalProperties", false)
        }
        override val cacheable = false
        override val readOnly = false

        override fun invoke(args: JsonObject): JsonObject {
            val projectId = resolveProjectId(datasets, registry, args.str("datasetId"))
            val text = args.str("text")?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("text 不能为空")  // lint:allow zh-first（用户面中文输出，D19/D21）
            val added = caliber.addCaliberNote(projectId, text, "manual")
            return buildJsonObject {
                put("datasetId", projectId)
                put("added", added)
                if (!added) {
                    put("reason", "空文本 / 超长 / 与已有备注完全重复——未入库")  // lint:allow zh-first（用户面中文输出，D19/D21）
                }
            }
        }
    }

private fun caliberRemoveTool(caliber: CaliberStore, datasets: AbilityDatasets, registry: SessionRegistry?) =
    object : AgentTool {
        override val name = "stragent_remove_caliber"
        override val description = "删除一条口径备注（按 id；id 不存在时如实返回 removed=false）"  // lint:allow zh-first（用户面中文输出，D19/D21）
        override val parametersSchema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("datasetId", datasetIdSchema())
                put("id", buildJsonObject { put("type", "string"); put("description", "口径备注 id（list 返回）") })  // lint:allow zh-first（用户面中文输出，D19/D21）
            })
            put("required", JsonArray(listOf(JsonPrimitive("id"))))
            put("additionalProperties", false)
        }
        override val cacheable = false
        override val readOnly = false

        override fun invoke(args: JsonObject): JsonObject {
            val projectId = resolveProjectId(datasets, registry, args.str("datasetId"))
            val id = args.str("id")?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("id 不能为空")  // lint:allow zh-first（用户面中文输出，D19/D21）
            val removed = caliber.removeCaliberNote(projectId, id)
            return buildJsonObject {
                put("datasetId", projectId)
                put("removed", removed)
            }
        }
    }
