package com.stragent.host

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** T-252：`STRAGENT_IMPORT_ROOT` 允许清单的纯函数契约（此前只有 env、无单测）。 */
class ImportRootGuardTest {

    @Test
    fun `未配置放行 目录内放行 目录外拒绝 远程放行`() {
        val root = File(System.getProperty("java.io.tmpdir"), "str-agent-root-allowed")
        root.mkdirs()
        val inside = File(root, "a.csv").absolutePath
        val outside = File(System.getProperty("java.io.tmpdir"), "outside-" + System.nanoTime() + ".csv").absolutePath
        try {
            enforceImportRoot(inside, null, remote = false)   // 未配置 = 零变化
            enforceImportRoot(inside, root.absolutePath, remote = false) // 目录内
            val e = assertFailsWith<IllegalArgumentException> {
                enforceImportRoot(outside, root.absolutePath, remote = false)
            }
            assertTrue(e.message!!.contains("STRAGENT_IMPORT_ROOT"), e.message!!)
            enforceImportRoot(outside, root.absolutePath, remote = true) // 远程不适用
        } finally {
            root.deleteRecursively()
        }
    }
}
