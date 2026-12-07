package com.stragent.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * S2.6 · ToolScopePolicy 映射锁。
 *
 * 钉住的语义：
 *  1. 已登记工具的 tier 正确（BASIC / WRITE）；
 *  2. 未登记工具 fail-closed → WRITE；
 *  3. scope 字符串与 tier 一一对应。
 */
class ToolScopePolicyTest {

    @Test
    fun `已登记工具 tier 正确`() {
        assertEquals(ScopeTier.BASIC, ToolScopePolicy.requiredFor("stragent_import_table"))
        assertEquals(ScopeTier.BASIC, ToolScopePolicy.requiredFor("stragent_list_rows"))
        assertEquals(ScopeTier.BASIC, ToolScopePolicy.requiredFor("stragent_get_group_aggregate"))
        assertEquals(ScopeTier.BASIC, ToolScopePolicy.requiredFor("stragent_generate_report"))
        assertEquals(ScopeTier.BASIC, ToolScopePolicy.requiredFor("stragent_provenance"))
        assertEquals(ScopeTier.WRITE, ToolScopePolicy.requiredFor("stragent_export_report"))
        assertEquals(ScopeTier.WRITE, ToolScopePolicy.requiredFor("stragent_delete_dataset"))
    }

    @Test
    fun `未登记工具 fail-closed 默认 WRITE`() {
        assertEquals(ScopeTier.WRITE, ToolScopePolicy.requiredFor("stragent_unknown_tool"))
        assertEquals(ScopeTier.WRITE, ToolScopePolicy.requiredFor("stragent_session_overview"))
        assertEquals(ScopeTier.WRITE, ToolScopePolicy.requiredFor(""))
    }

    @Test
    fun `scope 字符串与 tier 对应`() {
        assertEquals("mcp:tools-basic", ScopeTier.BASIC.scope)
        assertEquals("mcp:tools-write", ScopeTier.WRITE.scope)
    }
}
