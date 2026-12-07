package com.stragent.data

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-244：Origin 校验（DNS rebinding 防护）与 GET /mcp 405。
 *
 * 判据：无 Origin（非浏览器）放行；同源/回环 Origin 放行；外部 Origin 一律 403；
 * GET 在任何情况下都是 405（鉴权仍先行：无 token 的 GET 回 401）。
 */
class OriginGuardTest {

    private class MapPrefs : com.stragent.core.ports.PrefsStore {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private val client = HttpClient.newHttpClient()

    private fun post(port: Int, path: String, origin: String?, token: String?, body: String): Pair<Int, String> {
        // 必须用 java.net.http：HttpURLConnection 把 Origin 当受限头静默丢弃
        val builder = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
        origin?.let { builder.header("Origin", it) }
        token?.let { builder.header("Authorization", "Bearer $it") }
        val resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        return resp.statusCode() to resp.body()
    }

    private fun get(port: Int, path: String, origin: String?, token: String?): Int {
        val builder = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).GET()
        origin?.let { builder.header("Origin", it) }
        token?.let { builder.header("Authorization", "Bearer $it") }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString()).statusCode()
    }

    @Test
    fun `外部 Origin 被拒 同源与回环放行 无 Origin 放行`() {
        val prefs = MapPrefs()
        val bridge = McpBridge(AbilityDatasets(), prefs, webUiHtml = "<html><body>ui</body></html>")
        val port = bridge.start(0)
        val token = McpBridge.currentToken(prefs)
        val ping = """{"jsonrpc":"2.0","id":1,"method":"ping"}"""
        try {
            val evil = post(port, "/mcp", "http://evil.example", token, ping)
            assertEquals(403, evil.first, "外部 Origin 必须 403：${evil.second}")
            val sameOrigin = post(port, "/mcp", "http://127.0.0.1:$port", token, ping)
            assertEquals(200, sameOrigin.first, "同源 Origin 应放行")
            val localhost = post(port, "/mcp", "http://localhost:$port", token, ping)
            assertEquals(200, localhost.first, "localhost Origin 应放行")
            val none = post(port, "/mcp", null, token, ping)
            assertEquals(200, none.first, "无 Origin（非浏览器）应放行")

            // UI 写侧同样受 Origin 闸保护
            val uiEvil = post(port, "/ui/call", "http://evil.example", token, """{"name":"stragent_list_rows","arguments":{}}""")
            assertEquals(403, uiEvil.first, "/ui/call 外部 Origin 必须 403")
        } finally {
            bridge.stop()
        }
    }

    @Test
    fun `GET mcp 无 token 仍 401 有 token 回 405`() {
        val prefs = MapPrefs()
        val bridge = McpBridge(AbilityDatasets(), prefs)
        val port = bridge.start(0)
        val token = McpBridge.currentToken(prefs)
        try {
            assertEquals(401, get(port, "/mcp", null, null))
            assertEquals(405, get(port, "/mcp", null, token))
        } finally {
            bridge.stop()
        }
    }
}
