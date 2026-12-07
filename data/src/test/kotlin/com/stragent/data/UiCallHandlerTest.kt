package com.stragent.data

import com.stragent.core.observability.StructuredLogger
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * T-238 配套：`/ui/call` 与 `/ui/data` 处理器的分支覆盖（此前只有成功路径与 403 被覆盖）。
 *
 * 直构 [McpUiEndpoints]（internal，同模块可见）注入假 dispatcher / 假数据源，
 * 走真 loopback HTTP：405 / 401 / 400 / 413 / 500 各自可观测；
 * 其中「dispatcher 抛异常」正是 T-233 期间发现的真实缺陷（无兜底时连接直接断开）。
 */
class UiCallHandlerTest {

    private data class Res(val status: Int, val body: String, val nosniff: String?)

    private fun withServer(
        dispatcher: ((String, JsonObject) -> JsonObject)?,
        provider: UiDataProvider? = null,
        block: (port: Int) -> Unit,
    ) {
        val endpoints = McpUiEndpoints(
            webUiHtml = "<html><body>ui</body></html>",
            uiDataProvider = provider,
            authGate = McpAuthGate(null) { "127.0.0.1:0" },
            tryAcquireRate = null,
            running = { true },
            uiCallDispatcher = dispatcher,
            sseSlots = Semaphore(1),
            sseActive = AtomicInteger(0),
            sseRejected = AtomicLong(0),
            sseDroppedFrames = AtomicLong(0),
            log = StructuredLogger.getLogger("test"),
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        endpoints.registerInto(server, "t0k")
        server.executor = Executors.newFixedThreadPool(2)
        server.start()
        try {
            block(server.address.port)
        } finally {
            server.stop(0)
        }
    }

    private fun request(
        port: Int,
        path: String,
        method: String,
        body: ByteArray? = null,
        withToken: Boolean = true,
    ): Res {
        val conn = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 3_000
        conn.readTimeout = 15_000
        if (withToken) conn.setRequestProperty("Authorization", "Bearer t0k")
        if (body != null) {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        }
        val status = conn.responseCode
        val text = (if (status < 400) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        val nosniff = conn.getHeaderField("X-Content-Type-Options")
        conn.disconnect()
        return Res(status, text, nosniff)
    }

    private val nameBody = """{"name":"stragent_list_rows","arguments":{}}""".toByteArray()

    @Test
    fun `方法-鉴权-请求体错误分别回 405-401-400`() {
        withServer({ _, _ -> buildJsonObject { put("ok", true) } }) { port ->
            assertEquals(405, request(port, "/ui/call", "GET").status)
            assertEquals(401, request(port, "/ui/call", "POST", nameBody, withToken = false).status)
            assertEquals(400, request(port, "/ui/call", "POST", "not json".toByteArray()).status)
        }
    }

    @Test
    fun `dispatcher 抛参数错误回 400 抛普通异常回 500`() {
        val badParams: (String, JsonObject) -> JsonObject = { _, _ -> throw McpInvalidParamsException("bad") }
        withServer(badParams) { port ->
            assertEquals(400, request(port, "/ui/call", "POST", nameBody).status)
        }
        val boom: (String, JsonObject) -> JsonObject = { _, _ -> throw IllegalStateException("boom") }
        withServer(boom) { port ->
            val r = request(port, "/ui/call", "POST", nameBody)
            assertEquals(500, r.status)
            assertTrue(r.body.contains("internal_error"))
        }
    }

    @Test
    fun `超大请求体回 413`() {
        withServer({ _, _ -> buildJsonObject { put("ok", true) } }) { port ->
            val big = ByteArray(16 * 1024 * 1024) { ' '.code.toByte() }
            assertEquals(413, request(port, "/ui/call", "POST", big).status)
        }
    }

    @Test
    fun `ui-data 正常回 200 带安全头 非 GET 回 405 数据源异常回 500`() {
        val ok = object : UiDataProvider {
            override fun overview() = buildJsonObject { put("ok", true) }
            override fun datasets() = buildJsonObject { put("ok", true) }
            override fun reports() = buildJsonObject { put("ok", true) }
        }
        withServer({ _, _ -> buildJsonObject { } }, ok) { port ->
            val r = request(port, "/ui/data/overview", "GET")
            assertEquals(200, r.status)
            assertEquals("nosniff", r.nosniff)
            assertEquals(405, request(port, "/ui/data/overview", "POST", ByteArray(0)).status)
            assertEquals(401, request(port, "/ui/data/overview", "GET", withToken = false).status)
        }
        val bad = object : UiDataProvider {
            override fun overview(): JsonObject = throw IllegalStateException("boom")
            override fun datasets() = buildJsonObject { }
            override fun reports() = buildJsonObject { }
        }
        withServer({ _, _ -> buildJsonObject { } }, bad) { port ->
            assertEquals(500, request(port, "/ui/data/overview", "GET").status)
        }
    }
}