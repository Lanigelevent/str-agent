package com.stragent.data

import com.stragent.core.ports.PrefsStore
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * T-233：/ui/call 的作用域分级与限流（与 /mcp 同口径）。
 *
 * 证据结构：
 *  1. **真密码学**：桩 AS（RFC 8414 元数据 + JWKS）+ RSA 真签名 JWT，服务端走真校验；
 *  2. **越权关闭**：BASIC 令牌调 WRITE 工具 → 403 insufficient_scope
 *     （回归：此前 /ui/call 只校验令牌、不检查作用域，最低权限可调删除/导出）；
 *  3. **高权放行**：同一 WRITE 工具换 WRITE 令牌 → 非 403（进入 dispatch）；
 *  4. **限流**：远程绑定默认桶耗尽 → 429 且带 Retry-After；
 *  5. **响应头**：成功回执走统一写出（nosniff 必须在场）。
 *
 * 边界（诚实）：本地桩 AS，不是对真实 IdP 的互操作测试；限流用例依赖默认桶参数（20/10rps）。
 */
class UiCallScopeTest {

    private companion object {
        const val AUDIENCE = "http://127.0.0.1:7787/mcp"
    }

    private class MapPrefs : PrefsStore {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String, fallback: String): String = map[key] ?: fallback
        override fun set(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private data class HttpResult(val status: Int, val body: String, val retryAfter: String?, val nosniff: String?)

    /** 桩 AS：RFC 8414 元数据 + JWKS（真 RSA-2048 公钥） */
    private class StubIdp {
        val keyPair: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val issuer: String get() = "http://127.0.0.1:${server.address.port}"

        init {
            server.createContext("/.well-known/oauth-authorization-server") { ex ->
                write(ex, """{"issuer":"$issuer","jwks_uri":"$issuer/jwks"}""")
            }
            server.createContext("/jwks") { ex -> write(ex, jwksJson()) }
            server.start()
        }

        fun stop() = server.stop(0)

        private fun write(ex: com.sun.net.httpserver.HttpExchange, body: String) {
            val bytes = body.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.set("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
            ex.close()
        }

        private fun jwksJson(): String {
            val pub = keyPair.public as RSAPublicKey
            val n = b64(unsigned(pub.modulus.toByteArray()))
            val e = b64(unsigned(pub.publicExponent.toByteArray()))
            return """{"keys":[{"kty":"RSA","kid":"k1","use":"sig","alg":"RS256","n":"$n","e":"$e"}]}"""
        }

        private fun unsigned(bytes: ByteArray): ByteArray =
            if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes

        private fun b64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun resourceServer(stub: StubIdp) = OAuthResourceServer(
        OAuthConfig(issuer = stub.issuer, audience = AUDIENCE),
        clock = { System.currentTimeMillis() },
        fetcher = { url -> URL(url).readText() },
    )

    private fun claims(issuer: String, scope: String): JsonObject {
        val now = System.currentTimeMillis() / 1000
        return buildJsonObject {
            put("iss", issuer)
            put("aud", AUDIENCE)
            put("sub", "user-1")
            put("iat", now - 10)
            put("exp", now + 300)
            put("nbf", now - 10)
            put("scope", scope)
        }
    }

    private fun b64url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun mint(privateKey: PrivateKey, claims: JsonObject): String {
        val header = buildJsonObject { put("alg", "RS256"); put("typ", "JWT"); put("kid", "k1") }
        val signingInput = b64url(header.toString().toByteArray()) + "." + b64url(claims.toString().toByteArray())
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(privateKey)
        signer.update(signingInput.toByteArray(Charsets.UTF_8))
        return signingInput + "." + b64url(signer.sign())
    }

    private fun post(port: Int, path: String, bearer: String?, body: String): HttpResult {
        val conn = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 3_000
        conn.readTimeout = 5_000
        conn.doOutput = true
        bearer?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = conn.responseCode
        val text = (if (status < 400) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        val retryAfter = conn.getHeaderField("Retry-After")
        val nosniff = conn.getHeaderField("X-Content-Type-Options")
        conn.disconnect()
        return HttpResult(status, text, retryAfter, nosniff)
    }

    private val writeToolBody = """{"name":"stragent_delete_dataset","arguments":{}}"""
    private val readToolBody = """{"name":"stragent_list_rows","arguments":{}}"""

    @Test
    fun `BASIC 令牌经 ui-call 调写工具被拒 WRITE 令牌放行`() {
        val stub = StubIdp()
        val bridge = McpBridge(
            AbilityDatasets(), MapPrefs(),
            webUiHtml = "<html><body>ui</body></html>",
            oauth = resourceServer(stub),
        )
        try {
            val port = bridge.start(0)
            val basic = mint(stub.keyPair.private, claims(stub.issuer, "mcp mcp:tools-basic"))
            val write = mint(
                stub.keyPair.private,
                claims(stub.issuer, "mcp mcp:tools-basic mcp:tools-write"),
            )

            val denied = post(port, "/ui/call", basic, writeToolBody)
            assertEquals(403, denied.status, "BASIC 令牌调 WRITE 工具必须被拒（T-233 回归点）")
            assertTrue(denied.body.contains("insufficient_scope"), "403 应带 insufficient_scope：${denied.body}")

            val allowed = post(port, "/ui/call", write, readToolBody)
            assertTrue(allowed.status != 403, "WRITE 令牌不应被作用域拒绝，实际 ${allowed.status}")
            assertEquals(200, allowed.status)
            assertEquals("nosniff", allowed.nosniff, "成功回执必须走统一 respond（补安全头）")
        } finally {
            bridge.stop()
            stub.stop()
        }
    }

    @Test
    fun `ui-call 与 mcp 共用限流桶 耗尽回 429`() {
        val prefs = MapPrefs()
        val bridge = McpBridge(
            AbilityDatasets(), prefs,
            webUiHtml = "<html><body>ui</body></html>",
            bindAddress = "0.0.0.0",
        )
        try {
            val port = bridge.start(0)
            val token = McpBridge.currentToken(prefs)
            var saw429 = false
            var retryAfterSeen = false
            repeat(40) {
                val r = post(port, "/ui/call?token=$token", null, readToolBody)
                if (r.status == 429) {
                    saw429 = true
                    if (r.retryAfter != null) retryAfterSeen = true
                }
            }
            assertTrue(saw429, "连续 40 次 /ui/call 应触发限流（默认桶 20/10rps）")
            assertTrue(retryAfterSeen, "429 必须带 Retry-After")
        } finally {
            bridge.stop()
        }
    }
}