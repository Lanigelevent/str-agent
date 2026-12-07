package com.stragent.host

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** T-252：db_connect 的路径收口与 URL 配置参数拒绝（黑名单之外的第二道边界）。 */
class DatabaseGuardTest {

    @Test
    fun `数据库文件必须位于 STRAGENT_HOME 或临时目录`() {
        val outside = "jdbc:duckdb:C:/Windows/str-agent-forbidden-${System.nanoTime()}.duckdb"
        val e = assertFailsWith<IllegalArgumentException> {
            DatabaseConnectionStore.connect(outside, null, null)
        }
        assertTrue(e.message!!.contains("STRAGENT_HOME") || e.message!!.contains("临时目录"), e.message!!)
    }

    @Test
    fun `连接串不得携带配置参数`() {
        val e = assertFailsWith<IllegalArgumentException> {
            DatabaseConnectionStore.connect("jdbc:duckdb:?access_mode=read_only", null, null)
        }
        assertTrue(e.message!!.contains("配置参数"), e.message!!)
    }
}
