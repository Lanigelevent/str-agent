package com.stragent.data

import com.stragent.core.csv.ColumnType
import com.stragent.core.dataset.Dataset
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** T-249：启动只预恢复最新 8 条；其余 byId 懒加载；ids() 仍完整。 */
class LazyRestoreTest {

    private fun tiny(i: Int) = Dataset(
        name = "ds-$i",
        importedAt = i.toLong(),
        columns = listOf("a"),
        rows = listOf(listOf(i.toString())),
        columnTypes = listOf(ColumnType.NUMBER),
    )

    @Test
    fun `只预恢复 8 条 其余懒加载且列表完整`() {
        val home = File(System.getProperty("java.io.tmpdir"), "str-agent-lazy-" + System.nanoTime())
        home.mkdirs()
        try {
            val store = AbilityDatasetStore(FileDatasetStore(File(home, "kv")))
            val writer = AbilityDatasets(store)
            repeat(10) { i -> writer.put("ds_$i", tiny(i)) }

            val restored = AbilityDatasets(store)
            assertEquals(AbilityDatasets.RESTORE_EAGER_LIMIT, restored.restore(), "只预恢复最新 8 条")
            assertEquals("ds_9", restored.currentId(), "最新一条成为当前数据集")
            assertEquals(10, restored.ids().size, "ids() 必须仍列出全部 10 条")
            val old = restored.byId("ds_0")
            assertNotNull(old, "未预恢复的旧条目应按需懒加载")
            assertEquals("ds-0", old.name)
        } finally {
            home.deleteRecursively()
        }
    }
}
