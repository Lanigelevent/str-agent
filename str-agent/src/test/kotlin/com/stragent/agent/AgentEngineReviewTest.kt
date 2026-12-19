package com.stragent.agent

import com.stragent.core.ports.PrefsStore
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R-07：审查插件选择分支（classic 回落与 review kind）。 */
class AgentEngineReviewTest {

    private class MapPrefs : PrefsStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    @Test
    fun `审查插件选择覆盖 classic 与 review`() {
        val dir = Files.createTempDirectory("plugin-registry-").toFile()
        try {
            val prefs = MapPrefs()
            val registry = PluginRegistry(dir)
            assertNull(AgentEngine.selectedReviewPlugin(prefs, registry))
            registry.import("""{"id":"review-x","kind":"review","systemPrompt":"p"}""")
            AgentEngine.setEngineId(prefs, "review-x")
            assertEquals("review-x", AgentEngine.selectedReviewPlugin(prefs, registry)?.id)
        } finally {
            dir.deleteRecursively()
        }
    }
}
