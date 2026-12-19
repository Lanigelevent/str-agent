package com.stragent.host

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R-07：HTML/链接解析的元信息、表格、相对链接、charset 与无段落回退。 */
class ReviewInputsCoverageTest {

    private fun serve(body: ByteArray, contentType: String): Pair<HttpServer, String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.responseHeaders.add("Content-Type", contentType)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        return server to "http://127.0.0.1:${server.address.port}/"
    }

    @Test
    fun `链接解析保留元信息表格与相对链接`() {
        val html = """<html><head><title>季度材料</title>
            <meta name="author" content="张三">
            <meta property="article:published_time" content="2026-12-01">
            </head><body>
            <script>ignore()</script>
            <h1>季度复盘</h1><p>销售额 100 万元。</p>
            <table><tr><th>区域</th><th>金额</th></tr><tr><td>华东</td><td>100</td></tr></table>
            <a href="/more">更多</a><a href="mailto:x@example.com">邮件</a>
            </body></html>""".trimIndent()
        val (server, url) = serve(html.toByteArray(Charsets.UTF_8), "text/html; charset=utf-8")
        ObjectStorage.testGuard = SsrfGuard(allowLoopback = true)
        try {
            val document = parseLinkReview(url)
            assertEquals("季度材料", document.title)
            assertEquals("张三", document.author)
            assertEquals("2026-12-01", document.createdAt)
            assertTrue(document.headings.any { it.text == "季度复盘" })
            assertTrue(document.tables.isNotEmpty())
            assertTrue(document.links.any { it.url.endsWith("/more") })
            assertTrue(document.links.none { it.url.startsWith("mailto:") })
            assertTrue(document.paragraphs.none { it.text.contains("ignore()") })
        } finally {
            ObjectStorage.testGuard = null
            server.stop(0)
        }
    }

    @Test
    fun `GBK charset 检测`() {
        val html = "<html><head><meta charset=\"gbk\"></head><body>中文</body></html>"
        assertEquals("GBK", detectHtmlCharset(html.toByteArray(charset("GBK"))).name())
    }

    @Test
    fun `链接解析支持 GBK 与无段落回退`() {
        val html = "<html><head><meta charset=\"gbk\"><title>GBK 材料</title></head><body><div>第一段</div><div>第二段</div></body></html>"
        val (server, url) = serve(html.toByteArray(charset("GBK")), "text/html; charset=gbk")
        ObjectStorage.testGuard = SsrfGuard(allowLoopback = true)
        try {
            val document = parseLinkReview(url)
            assertEquals("GBK 材料", document.title)
            assertTrue(document.paragraphs.any { it.text.contains("第一段") })
            assertTrue(document.paragraphs.any { it.text.contains("第二段") })
        } finally {
            ObjectStorage.testGuard = null
            server.stop(0)
        }
    }

    @Test
    fun `文本表格与标题解析`() {
        val document = parseTextReview(
            """
            # 标题
            | 区域 | 金额 |
            | --- | --- |
            | 华东 | 100 |
            """.trimIndent(),
        )
        assertEquals(1, document.headings.size)
        assertEquals(1, document.tables.size)
        assertEquals("标题", document.title)
    }
}
