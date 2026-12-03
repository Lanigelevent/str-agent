package com.stragent.data

/**
 * S2.6 · OAuth scope 分级与 step-up。
 *
 * 把「缺任一 requiredScopes 即 403」的单 scope 模型升级为按工具分级：
 * 读类工具只需 BASIC，写类工具需要 WRITE——「读够用、写才要升级」。
 *
 * 未登记的工具按写权限处理（fail-closed）：未知工具名不因遗漏而降级，
 * 宁可要求更高 scope 也不放行未分类的写操作。
 */
enum class ScopeTier(val scope: String) {
    BASIC("mcp:tools-basic"),
    WRITE("mcp:tools-write"),
}

object ToolScopePolicy {
    private val mapping: Map<String, ScopeTier> = mapOf(
        "stragent_import_table" to ScopeTier.BASIC,
        "stragent_list_rows" to ScopeTier.BASIC,
        "stragent_get_group_aggregate" to ScopeTier.BASIC,
        "stragent_generate_report" to ScopeTier.BASIC,
        "stragent_provenance" to ScopeTier.BASIC,
        "stragent_export_report" to ScopeTier.WRITE,
        "stragent_delete_dataset" to ScopeTier.WRITE,
    )

    /** 未登记的工具按写权限处理（fail-closed） */
    fun requiredFor(toolName: String): ScopeTier = mapping[toolName] ?: ScopeTier.WRITE
}
