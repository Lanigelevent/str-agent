package com.stragent.data

import com.stragent.core.ai.StepError
import com.stragent.core.ports.PrefsStore
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * T-251：取消语义——线程中断必须映射为「请求已取消」，不得报成网络故障。
 *
 * 场景：调用方线程在等待模型响应时被中断（用户取消 / hedge 收尾）。
 * 判据：StepError.code == STEP_ERR_CANCELLED 且 retryable=false。
 */
class HttpLlmClientCancelTest {

    private class MapPrefs : PrefsStore {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    @Test
    fun `等待响应时中断映射为已取消 不是网络异常`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/chat/completions") { exchange ->
            // 永不及时响应：让调用方一直等到被中断
            Thread.sleep(5_000)
            runCatching {
                exchange.sendResponseHeaders(200, 0)
                exchange.close()
            }
        }
        server.start()
        try {
            val prefs = MapPrefs().apply { set("stepfun.apiKey", "sk-test") }
            val client = HttpLlmClient(prefs, baseUrlOverride = "http://127.0.0.1:${server.address.port}")
            var failure: Throwable? = null
            val caller = thread(name = "cancel-caller") {
                runCatching { client.chat("m", listOf("user" to "你好"), 0.0, 8) }
                    .onFailure { failure = it }
            }
            Thread.sleep(300)
            caller.interrupt()
            caller.join(8_000)
            val error = failure as? StepError ?: error("应抛 StepError，实际=$failure")
            assertEquals(com.stragent.core.ai.STEP_ERR_CANCELLED, error.code, "中断必须映射为已取消")
            assertFalse(error.retryable, "取消不是可重试错误")
        } finally {
            server.stop(0)
        }
    }
}
