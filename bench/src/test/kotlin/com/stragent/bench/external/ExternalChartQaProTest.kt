package com.stragent.bench.external

import com.sun.net.httpserver.HttpServer
import com.stragent.bench.external.ExternalChartQaPro.ChartQaTask
import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionImage
import com.stragent.core.ports.VisionRequest
import com.stragent.core.ports.VisionResult
import com.stragent.core.trace.VisionManifest
import com.stragent.data.OpenAiCompatibleVisionClient
import com.stragent.data.StepfunConfig
import com.stragent.bench.fixtures.MapPrefs
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * T-187 ExternalChartQaPro 负控与口径测试。
 *
 * 判据③「无 vision 端点时套件不得伪造通过」拆成四条可执行断言：
 *  ① 无后端 → SKIP（passed=0/total=0，notes 写原因）；
 *  ② 题面在、数据不在 → SKIP；
 *  ③ 配置了后端但端点不可达 → **红**（不 SKIP、不通过）；
 *  ④ 全题解析失败 → **红**（评测链没产出不能判通过）。
 * 判据②「vision 输出→manifest→verifyReport 抽样一致」：
 *  ⑤ 生产适配器经本地 HTTP 桩真发请求 → 三哈希一致 → 回灌链 → 零编造门禁通过；
 *  ⑥ 清单被改（outputHash 对不上）→ 判红。
 * 判分器真比对：⑦ 正确 gold 命中、错误 gold 不计命中。
 */
class ExternalChartQaProTest {

    private val tempDirs = mutableListOf<Path>()

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { it.toFile().deleteRecursively() }
    }

    private fun tempDir(): Path = Files.createTempDirectory("chartqapro-test").also { tempDirs.add(it) }

    /** 合成图片：适配器只看扩展名与体积、不解码像素，任意字节即可 */
    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)

    private val seriesText =
        """{"title":"Quarterly Sales","xAxis":["Q1","Q2","Q3"],"series":[{"name":"Sales","points":[{"x":"Q1","y":10},{"x":"Q2","y":20.5},{"x":"Q3","y":null}]}]}"""

    private fun task(id: String, answer: String, type: String = "number") = ChartQaTask(
        id = id, image = "images/chart.png", question = "q", answer = answer,
        answerType = type, tolerance = ExternalChartQaPro.DEFAULT_TOLERANCE, questionType = "Factoid",
    )

    /** 写合成夹具：图片 + manifest；[withData]=false 时不建数据目录（题面在、数据不在） */
    private fun fixture(tasks: List<ChartQaTask>, withData: Boolean = true): Pair<Path, Path> {
        val dir = tempDir()
        val data = dir.resolve("data")
        if (withData) {
            Files.createDirectories(data.resolve("images"))
            Files.write(data.resolve("images/chart.png"), pngBytes)
        }
        val manifest = buildString {
            append("{\"suite\":\"external-chartqapro-vision\",\"tasks\":[")
            append(tasks.joinToString(",") { t ->
                "{\"id\":\"${t.id}\",\"image\":\"${t.image}\",\"question\":\"q\",\"answer\":\"${t.answer}\"," +
                    "\"answerType\":\"${t.answerType}\",\"tolerance\":${t.tolerance},\"questionType\":\"Factoid\"}"
            })
            append("]}")
        }
        val manifestPath = dir.resolve("manifest.json")
        Files.writeString(manifestPath, manifest)
        return dir to data
    }

    private fun suite(dir: Path, data: Path, vision: VisionClient?) = ExternalChartQaPro(
        repoRoot = dir.toFile(),
        datasetDir = data.toFile(),
        manifestFile = dir.resolve("manifest.json").toFile(),
        vision = vision,
    )

    /** 桩后端：按真实口径自算三哈希（可按需破坏 outputHash），证明清单校验真的在对拍 */
    private class StubVision(
        private val text: String,
        private val corruptOutputHash: Boolean = false,
    ) : VisionClient {
        override val id = "stub-vision"
        override fun isAvailable(): Boolean = true
        override fun describe(request: VisionRequest): VisionResult {
            val bytes = when (val image = request.image) {
                is VisionImage.LocalFile -> File(image.path).readBytes()
                is VisionImage.Inline -> Base64.getDecoder().decode(image.base64)
            }
            return VisionResult(
                text = text,
                model = "stub-model",
                totalTokens = 42,
                manifest = VisionManifest(
                    imageHash = VisionManifest.hashOfBytes(bytes),
                    promptHash = VisionManifest.hashOf(request.prompt),
                    outputHash = if (corruptOutputHash) "deadbeefdeadbeef" else VisionManifest.hashOf(text),
                    model = "stub-model",
                    env = "stub",
                ),
            )
        }
    }

    // ------------------------------------------------------------ 门控与负控

    @Test
    fun `无 vision 后端——显式 SKIP，不伪造通过`() {
        val (dir, data) = fixture(listOf(task("n1", "20.5")))
        val suite = suite(dir, data, vision = null).run()
        assertTrue(suite.skipped, "无后端必须 SKIP：${suite.notes}")
        assertEquals(0, suite.passed)
        assertEquals(0, suite.total)
        assertTrue(suite.notes.contains("vision 后端未配置"), suite.notes)
    }

    @Test
    fun `空题集（仓内 stub）——SKIP`() {
        val dir = tempDir()
        Files.writeString(dir.resolve("manifest.json"), "{\"tasks\": []}")
        val suite = suite(dir, dir.resolve("data"), vision = StubVision(seriesText)).run()
        assertTrue(suite.skipped, suite.notes)
        assertTrue(suite.notes.contains("题面未接入"), suite.notes)
    }

    @Test
    fun `题面在、数据目录不在——SKIP`() {
        val (dir, data) = fixture(listOf(task("n1", "20.5")), withData = false)
        val suite = suite(dir, data, vision = StubVision(seriesText)).run()
        assertTrue(suite.skipped, suite.notes)
        assertTrue(suite.notes.contains("数据目录"), suite.notes)
    }

    @Test
    fun `配置了后端但端点不可达——红，不 SKIP 不通过`() {
        val (dir, data) = fixture(listOf(task("n1", "20.5")))
        val closedPort = ServerSocket(0).use { it.localPort }
        val client = OpenAiCompatibleVisionClient(
            config = StepfunConfig(prefs = MapPrefs(), decrypt = { "test-key" }),
            model = "stub-vision",
            timeoutMs = 5_000,
            baseUrlOverride = "http://127.0.0.1:$closedPort",
        )
        val suite = suite(dir, data, vision = client).run()
        assertFalse(suite.skipped, "端点不可达不是「没数据」，不得 SKIP")
        assertFalse(suite.ok, "端点不可达必须红：${suite.notes}")
        assertTrue(suite.failures.any { it.contains("视觉调用失败") }, "${suite.failures}")
        assertEquals(0, suite.passed)
    }

    @Test
    fun `全题解析失败——红（评测链没产出不能判通过）`() {
        val (dir, data) = fixture(listOf(task("n1", "20.5"), task("n2", "10")))
        val suite = suite(dir, data, vision = StubVision("图中没有可读的数据系列。")).run()
        assertFalse(suite.skipped)
        assertFalse(suite.ok, "${suite.notes}")
        assertTrue(suite.failures.any { it.contains("没有任何一题走完回灌链") }, "${suite.failures}")
        assertTrue(suite.notes.contains("解析失败 2"), suite.notes)
        assertEquals(0, suite.passed)
    }

    // ------------------------------------------------------------ 判分器与溯源链

    @Test
    fun `桩后端——正确 gold 命中、错误 gold 不计命中；溯源链全过门禁绿`() {
        val tasks = listOf(
            task("n1", "20.5"),
            task("n1-bad", "99"),
            task("t1", "Quarterly Sales", type = "text"),
            task("l1", "Q1, Q2", type = "list"),
            task("l1-bad", "Q1, Q9", type = "list"),
        )
        val (dir, data) = fixture(tasks)
        val suite = suite(dir, data, vision = StubVision(seriesText)).run()
        assertFalse(suite.skipped, suite.notes)
        assertEquals(5, suite.total)
        assertEquals(3, suite.passed, "只有正确 gold 计命中：${suite.notes}")
        assertTrue(suite.ok, "溯源链完整时门禁应绿（命中率是读数）：${suite.failures}")
        assertTrue(suite.notes.contains("溯源清单一致 5/5"), suite.notes)
        assertTrue(suite.notes.contains("零编造门禁通过 5/5"), suite.notes)
        assertTrue(suite.notes.contains("gold 命中 3/5"), suite.notes)
    }

    @Test
    fun `溯源清单被改（outputHash 对不上）——判红，不计命中`() {
        val (dir, data) = fixture(listOf(task("n1", "20.5")))
        val suite = suite(dir, data, vision = StubVision(seriesText, corruptOutputHash = true)).run()
        assertFalse(suite.ok, "清单与输出不一致必须红")
        assertEquals(0, suite.passed)
        assertTrue(suite.failures.any { it.contains("溯源清单不一致") && it.contains("outputHash") }, "${suite.failures}")
    }

    @Test
    fun `生产适配器经本地 HTTP 桩——真请求→清单→回灌链→零编造门禁`() {
        val (dir, data) = fixture(listOf(task("n1", "20.5")))
        val received = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/chat/completions") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            received += body
            val content = JsonPrimitive(seriesText).toString()
            val resp = """{"id":"stub","choices":[{"message":{"role":"assistant","content":$content}}],"usage":{"total_tokens":77}}"""
            val bytes = resp.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val port = server.address.port
            val client = OpenAiCompatibleVisionClient(
                config = StepfunConfig(prefs = MapPrefs(), decrypt = { "test-key" }),
                model = "stub-vision",
                timeoutMs = 5_000,
                baseUrlOverride = "http://127.0.0.1:$port",
            )
            val suite = suite(dir, data, vision = client).run()
            assertEquals(1, suite.passed, "生产适配器链路应命中：${suite.failures} ${suite.notes}")
            assertTrue(suite.ok, "${suite.failures}")
            assertTrue(suite.notes.contains("后端 ${OpenAiCompatibleVisionClient.ID}"), suite.notes)
            // 真请求形状：模型名与 data URL 图片都到达了端点（与 VisionTool 同一协议）
            assertEquals(1, received.size)
            assertTrue(received[0].contains("\"model\":\"stub-vision\""), received[0].take(200))
            assertTrue(received[0].contains("data:image/png;base64,"), "图片应以 data URL 内联")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `gold 判定口径——数值容差、文本归一化、列表全命中`() {
        val (dir, data) = fixture(emptyList())
        val s = suite(dir, data, vision = null)
        val series = Json.parseToJsonElement(seriesText) as JsonObject
        assertTrue(s.goldHit(task("a", "20.5"), series))
        assertTrue(s.goldHit(task("a", "21"), series), "相对误差 2.4% ≤ 5% 应命中（relaxed）")
        assertFalse(s.goldHit(task("a", "30"), series))
        assertTrue(s.goldHit(task("a", "Q2", type = "text"), series), "x 刻度文本参与标签命中")
        val yearSeries = Json.parseToJsonElement(
            """{"title":"","series":[{"name":"S","points":[{"x":"2023","y":5}]}]}""",
        ) as JsonObject
        assertTrue(s.goldHit(task("a", "2023"), yearSeries), "可解析为数字的 x 刻度（年份）参与数值命中")
        assertTrue(s.goldHit(task("a", "quarterly   sales!", type = "text"), series), "归一化后子串命中")
        assertFalse(s.goldHit(task("a", "Yearly", type = "text"), series))
        assertTrue(s.goldHit(task("a", "Q1, Q2, 10", type = "list"), series), "列表每项按数值或文本命中")
        assertFalse(s.goldHit(task("a", "Q1, 99", type = "list"), series), "列表任一项未命中即不命中")
        assertEquals(20.5, s.parseGoldNumber(" 20.5 "))
        assertEquals(0.45, s.parseGoldNumber("0.45%"))
        assertEquals(null, s.parseGoldNumber("2037-38"))
    }

    @Test
    fun `manifest 缺字段即失败，不静默`() {
        val dir = tempDir()
        Files.writeString(dir.resolve("manifest.json"), "{\"tasks\": [{\"id\": \"x\"}]}")
        val suite = suite(dir, dir.resolve("data"), vision = StubVision(seriesText)).run()
        assertFalse(suite.skipped)
        assertFalse(suite.ok)
        assertTrue(suite.failures.any { it.contains("manifest 读取失败") }, "${suite.failures}")
    }
}
