package com.stragent.bench.external

import com.stragent.bench.fixtures.MapPrefs
import com.stragent.bench.model.SuiteResult
import com.stragent.core.brief.buildDatasetBrief
import com.stragent.core.brief.formatNumber
import com.stragent.core.config.Config
import com.stragent.core.csv.ColumnType
import com.stragent.core.csv.Csv
import com.stragent.core.dataset.Dataset
import com.stragent.core.dataset.aggregateBy
import com.stragent.core.dataset.datasetFromParsed
import com.stragent.core.dataset.looksLikeIdColumn
import com.stragent.core.dataset.summarize
import com.stragent.core.ports.VisionClient
import com.stragent.core.ports.VisionImage
import com.stragent.core.ports.VisionRequest
import com.stragent.core.ports.VisionResult
import com.stragent.core.trace.VisionManifest
import com.stragent.core.verify.countHardIssues
import com.stragent.core.verify.verifyReport
import com.stragent.data.OpenAiCompatibleVisionClient
import com.stragent.data.StepfunConfig
import com.stragent.data.VisionPrompts
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * T-187：ChartQAPro 视觉评测子集（D11 §3 推荐尺，vision 门控）。
 *
 * 口径（与 Spider / DAB 子集同构，T-057 / T-186 先例）：
 *  - 题面与图片**不进仓**（上游未声明许可；`bench/external/data/` 已 gitignore）。
 *    `scripts/fetch-chartqapro.py` 把上游 test split 落到数据目录并生成 manifest；
 *    题面未接入、数据目录不存在 → **显式 SKIP**（退出 0、评分卡不含通过数）。
 *  - **vision 门控**：只有配置了 vision 后端（`STRAGENT_API_KEY` + `STRAGENT_VISION_MODEL`）
 *    才实跑，否则显式 SKIP 并写明原因——无端点不伪造通过（判据③）。
 *  - 每题走**产品同一条链**：`VisionPrompts.extractSeries()` → `VisionClient.describe()`
 *    （与 `stragent_analyze_image` 同一提示词与同一适配器）→ `VisionManifest` 三哈希校验 →
 *    CSV → core 分析链（summarize / aggregateBy / buildDatasetBrief）→ 报告文本 →
 *    `verifyReport` 零未溯源（判据②：vision 输出→manifest→verifyReport 抽样一致）。
 *  - **门禁只判溯源链完整性**（清单哈希一致 + 零编造门禁 + 至少一题走完回灌链）；
 *    gold 命中率是**读数不是门禁**——单后端单批次，不产出「某 VLM 图表理解好/差」的结论。
 *  - 负控（判据③）：[ExternalChartQaProTest] 钉住——无后端 SKIP、清单被改即红、
 *    端点不可达即红、错误 gold 不计命中。
 *
 * gold 命中口径（粗尺，如实登记）：
 *  - number：抽取序列里任一 y（或可解析为数字的 x 刻度）与 gold 相对误差 ≤ tolerance
 *    （默认 5%，ChartQA 系列 relaxed accuracy 口径；可按题覆盖）；
 *  - text：gold 归一化（小写、去空白与标点）后是标题 / 系列名 / 横轴刻度的子串；
 *  - list：按分隔符拆开后每一项都按上述规则命中。
 *  不命中 ≠ 模型错（例如 gold 是外推年份、事实核查的 Yes/No），只是本链路没抽到该值。
 */
class ExternalChartQaPro(
    private val repoRoot: File = ExternalDab.resolveRepoRoot(),
    private val datasetDir: File = resolveDatasetDir(repoRoot),
    private val manifestFile: File = resolveManifestFile(repoRoot, datasetDir),
    private val vision: VisionClient? = resolveVision(),
) {

    /** 溯源链完整性问题（清单不一致 / 零编造门禁未过）——进 failures，门禁转红 */
    internal class TraceabilityException(message: String) : Exception(message)

    private sealed interface ItemResult {
        class Extracted(val series: JsonObject) : ItemResult
        object Unparsable : ItemResult
    }

    fun run(): SuiteResult {
        val manifest = runCatching { loadManifest() }.getOrElse { error ->
            return failed("manifest 读取失败：${error.message}")
        }
        if (manifest.tasks.isEmpty()) {
            return skip(
                "ChartQAPro 题面未接入：manifest 无题（题面与图片不进仓）；" +
                    "运行 python scripts/fetch-chartqapro.py 生成题面与图片后再跑",
            )
        }
        if (!datasetDir.isDirectory) {
            return skip(
                "ChartQAPro 数据目录 ${datasetDir.absolutePath} 不存在；" +
                    "运行 python scripts/fetch-chartqapro.py 或设置 $DATASET_ENV",
            )
        }
        val client = vision
            ?: return skip(
                "vision 后端未配置（需 STRAGENT_API_KEY 与 $VISION_MODEL_ENV；" +
                    "评测须门控，无端点不伪造通过）",
            )
        if (!client.isAvailable()) {
            return skip("vision 后端不可用（Key 或模型名为空）：${client.id}")
        }

        val limit = Config.get(LIMIT_ENV)?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: manifest.tasks.size
        val tasks = manifest.tasks.take(limit)
        val failures = mutableListOf<String>()
        var hits = 0
        var traced = 0
        var gated = 0
        var parseFailures = 0
        val byType = linkedMapOf<String, IntArray>()
        val started = System.nanoTime()
        for (task in tasks) {
            val counter = byType.getOrPut(task.answerType) { IntArray(2) }
            counter[1]++
            val result = try {
                extract(task, client)
            } catch (e: TraceabilityException) {
                failures += "${task.id}: ${e.message}"
                continue
            } catch (e: Exception) {
                failures += "${task.id}: 视觉调用失败：${e.message ?: e::class.simpleName}"
                continue
            }
            traced++
            when (result) {
                is ItemResult.Extracted -> {
                    gated++
                    if (goldHit(task, result.series)) {
                        hits++
                        counter[0]++
                    }
                }
                ItemResult.Unparsable -> parseFailures++
            }
        }
        if (gated == 0) {
            failures += "没有任何一题走完回灌链（解析失败 $parseFailures / 清单或调用异常 ${failures.size}）——评测链未产出，不得判通过"
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        val typeNotes = byType.entries.joinToString(" / ") { "${it.key} ${it.value[0]}/${it.value[1]}" }
        val notes = buildString {
            append("ChartQAPro 子集：${tasks.size} 题（命中/题数：$typeNotes），后端 ${client.id}；")
            append("溯源清单一致 $traced/${tasks.size}，零编造门禁通过 $gated/$traced，解析失败 $parseFailures；")
            append("gold 命中 $hits/${tasks.size}；耗时 ${elapsedMs}ms；")
            append("门禁只判溯源链完整性（清单哈希一致 + 零未溯源），命中率是读数不是门禁")
            append("（单后端单批次，不产出 VLM 质量结论）；数据目录 ${datasetDir.absolutePath}")
            if (limit < manifest.tasks.size) append("；本次只跑前 $limit 题（$LIMIT_ENV）")
        }
        return SuiteResult(
            name = SUITE_NAME,
            passed = hits,
            total = tasks.size,
            failures = failures,
            notes = notes,
            gatePassed = failures.isEmpty(),
        )
    }

    // ---------------------------------------------------------------- 单题链路

    /**
     * 视觉抽取 → 清单校验 → 解析。清单不一致抛 [TraceabilityException]；
     * 模型没按格式输出 / 没抽出数值点返回 [ItemResult.Unparsable]（计为读数，不判红）。
     */
    private fun extract(task: ChartQaTask, client: VisionClient): ItemResult {
        val image = File(datasetDir, task.image)
        if (!image.isFile) throw TraceabilityException("图片缺失：${image.absolutePath}")
        val prompt = VisionPrompts.extractSeries()
        val result = client.describe(
            VisionRequest(image = VisionImage.LocalFile(image.absolutePath), prompt = prompt, maxTokens = MAX_TOKENS),
        )
        verifyManifest(image, prompt, result)
        val series = try {
            VisionPrompts.parseSeries(result.text)
        } catch (e: IllegalArgumentException) {
            return ItemResult.Unparsable
        }
        if (numericPoints(series).isEmpty()) return ItemResult.Unparsable
        val csv = VisionPrompts.seriesToCsv(series)
        val dataset = datasetFromParsed(task.id, 0L, Csv.parseDelimited(csv))
        // 分析链真跑（与 brief 同一组 core 函数）；聚合只验证可执行，报告不引用其数值
        val numericIndex = dataset.columnTypes.indexOfFirst { it == ColumnType.NUMBER }
        if (numericIndex >= 0 && dataset.rows.isNotEmpty()) aggregateBy(dataset, 0, numericIndex, "sum")
        val brief = buildDatasetBrief(dataset, MapPrefs())
        val report = reportOf(dataset)
        val issues = countHardIssues(verifyReport(report, brief))
        if (issues > 0) {
            throw TraceabilityException("零编造门禁未通过：hardIssues=$issues（回灌链报告含白名单外数字）")
        }
        return ItemResult.Extracted(series)
    }

    /** 判据②前半：vision 输出 ↔ manifest——图像/提示词/输出三哈希与模型名逐项对拍 */
    private fun verifyManifest(image: File, prompt: String, result: VisionResult) {
        val m = result.manifest
        val expectedImage = VisionManifest.hashOfBytes(image.readBytes())
        val expectedPrompt = VisionManifest.hashOf(prompt)
        val expectedOutput = VisionManifest.hashOf(result.text)
        val problems = buildList {
            if (m.imageHash != expectedImage) add("imageHash ${m.imageHash} ≠ 图片文件哈希 $expectedImage")
            if (m.promptHash != expectedPrompt) add("promptHash ${m.promptHash} ≠ 抽取提示词哈希 $expectedPrompt")
            if (m.outputHash != expectedOutput) add("outputHash ${m.outputHash} ≠ 输出文本哈希 $expectedOutput")
            if (m.model.isBlank() || m.model != result.model) add("manifest.model「${m.model}」与回执 model「${result.model}」不一致")
        }
        if (problems.isNotEmpty()) throw TraceabilityException("溯源清单不一致（${problems.joinToString("；")}）")
    }

    /**
     * 回灌链的报告文本：只引用 brief 统计段里**确实出现**的数字（规模行 + 数值列统计），
     * 且与 brief 同一格式化口径（[formatNumber]）——这是 verifyReport 抽样一致的前提。
     * 不写任务 id（含数字，会被数字门禁当成未溯源数字）。
     */
    internal fun reportOf(dataset: Dataset): String {
        val stats = summarize(dataset)
            .filter { it.type == ColumnType.NUMBER && it.count > 0 && !looksLikeIdColumn(it.name) }
        return buildString {
            append("图表经视觉反解为数据表，共 ${dataset.rows.size} 行 × ${dataset.columns.size} 列。")
            for (s in stats.take(MAX_CITED_COLUMNS)) {
                append(
                    "列「${s.name}」有效样本 ${s.count} 个，最小 ${formatNumber(s.min ?: 0.0)}，" +
                        "最大 ${formatNumber(s.max ?: 0.0)}，均值 ${formatNumber(s.mean ?: 0.0)}，" +
                        "合计 ${formatNumber(s.sum ?: 0.0)}。",
                )
            }
        }
    }

    // ---------------------------------------------------------------- gold 判定

    private fun numericPoints(series: JsonObject): List<Double> {
        val out = mutableListOf<Double>()
        for (item in (series["series"] as? JsonArray) ?: JsonArray(emptyList())) {
            val points = (item.jsonObject["points"] as? JsonArray) ?: continue
            for (p in points) {
                (p.jsonObject["y"] as? JsonPrimitive)?.doubleOrNull?.let { out += it }
            }
        }
        return out
    }

    internal fun goldHit(task: ChartQaTask, series: JsonObject): Boolean {
        val labels = mutableListOf<String>()
        (series["title"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }?.let { labels += it }
        val numbers = mutableListOf<Double>()
        for (item in (series["series"] as? JsonArray) ?: JsonArray(emptyList())) {
            val obj = item.jsonObject
            (obj["name"] as? JsonPrimitive)?.content?.let { labels += it }
            for (p in (obj["points"] as? JsonArray) ?: continue) {
                val point = p.jsonObject
                (point["x"] as? JsonPrimitive)?.content?.let { x ->
                    labels += x
                    x.toDoubleOrNull()?.let { numbers += it }
                }
                (point["y"] as? JsonPrimitive)?.doubleOrNull?.let { numbers += it }
            }
        }
        return when (task.answerType) {
            "number" -> parseGoldNumber(task.answer)?.let { g -> numbers.any { close(it, g, task.tolerance) } } ?: false
            "text" -> labelMatches(labels, task.answer)
            "list" -> {
                val parts = splitList(task.answer)
                parts.isNotEmpty() && parts.all { part ->
                    parseGoldNumber(part)?.let { g -> numbers.any { close(it, g, task.tolerance) } }
                        ?: labelMatches(labels, part)
                }
            }
            else -> false
        }
    }

    private fun close(value: Double, gold: Double, tolerance: Double): Boolean =
        Math.abs(value - gold) <= Math.max(Math.abs(gold) * tolerance, 1e-9)

    private fun labelMatches(labels: List<String>, text: String): Boolean {
        val needle = normalizeLabel(text)
        if (needle.isEmpty()) return false
        return labels.any { normalizeLabel(it).contains(needle) }
    }

    internal fun parseGoldNumber(text: String): Double? =
        text.trim().trim('%', '￥', '$', '元').replace(",", "").toDoubleOrNull()

    private fun splitList(text: String): List<String> =
        LIST_SEPARATORS.split(text).map { it.trim() }.filter { it.isNotEmpty() }

    // ---------------------------------------------------------------- manifest

    data class ChartQaManifest(val tasks: List<ChartQaTask>)

    data class ChartQaTask(
        val id: String,
        val image: String,
        val question: String,
        val answer: String,
        /** number / text / list（见类注释的命中口径） */
        val answerType: String,
        /** number 型的相对容差（默认 [DEFAULT_TOLERANCE]） */
        val tolerance: Double,
        /** 上游 Question Type（只进 notes 分组，不参与判分） */
        val questionType: String?,
    )

    fun loadManifest(): ChartQaManifest {
        val root = Json.parseToJsonElement(manifestFile.readText(Charsets.UTF_8)) as? JsonObject
            ?: error("manifest 顶层必须是对象")
        val arr = root["tasks"] as? JsonArray ?: error("manifest 缺少 tasks 数组")
        val tasks = arr.map { el ->
            val o = el as? JsonObject ?: error("tasks 元素必须是对象")
            fun str(key: String): String? = (o[key] as? JsonPrimitive)?.content
            ChartQaTask(
                id = str("id") ?: error("字段 id 缺失"),
                image = str("image") ?: error("字段 image 缺失"),
                question = str("question") ?: "",
                answer = str("answer") ?: error("字段 answer 缺失"),
                answerType = str("answerType") ?: DEFAULT_ANSWER_TYPE,
                tolerance = str("tolerance")?.toDoubleOrNull() ?: DEFAULT_TOLERANCE,
                questionType = str("questionType"),
            )
        }
        require(tasks.map { it.id }.toSet().size == tasks.size) { "manifest 中 id 重复" }
        return ChartQaManifest(tasks)
    }

    private fun skip(reason: String): SuiteResult = SuiteResult(
        name = SUITE_NAME,
        passed = 0,
        total = 0,
        skipped = true,
        notes = "SKIP：$reason",
    )

    private fun failed(message: String): SuiteResult = SuiteResult(
        name = SUITE_NAME,
        passed = 0,
        total = 1,
        failures = listOf(message),
        notes = "manifest：${manifestFile.absolutePath}",
    )

    companion object {
        const val SUITE_NAME = "external-chartqapro-vision"
        const val DATASET_ENV = "STRAGENT_BENCH_CHARTQAPRO_DIR"
        const val VISION_MODEL_ENV = "STRAGENT_VISION_MODEL"
        const val VISION_BASE_URL_ENV = "STRAGENT_VISION_BASE_URL"
        const val LIMIT_ENV = "STRAGENT_BENCH_CHARTQAPRO_LIMIT"
        const val DEFAULT_TOLERANCE = 0.05
        const val DEFAULT_ANSWER_TYPE = "text"

        /** 抽取模式输出上限：图表点多时 1024 不够（产品工具用默认值；评测口径放宽到 4096） */
        const val MAX_TOKENS = 4096

        /** 报告文本最多引用的数值列数（brief 列预算外的不引用，避免白名单外数字） */
        const val MAX_CITED_COLUMNS = 8

        private val LIST_SEPARATORS = Regex("[,，;；、|]")

        private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")

        internal fun normalizeLabel(text: String): String = NON_ALNUM.replace(text.lowercase(), "")

        fun resolveDatasetDir(repoRoot: File): File {
            val env = Config.get(DATASET_ENV)?.trim()?.takeIf { it.isNotEmpty() }
            return if (env != null) File(env).absoluteFile else File(repoRoot, "bench/external/data/chartqapro")
        }

        /**
         * manifest 位置：数据目录里由取数脚本生成的优先（题面不进仓）；
         * 没有则回落仓内 stub（`bench/external/chartqapro/manifest.json`，空题集 → SKIP）。
         */
        fun resolveManifestFile(repoRoot: File, datasetDir: File): File {
            val generated = File(datasetDir, "manifest.json")
            return if (generated.isFile) generated else File(repoRoot, "bench/external/chartqapro/manifest.json")
        }

        /**
         * 生产同款判据：`OpenAiCompatibleVisionClient.isAvailable()`（Key 非空且模型名非空）。
         * Key 走 `STRAGENT_API_KEY`（与宿主 env 注入同一变量、同一「env 优先」语义）；
         * 模型名必须显式给 `STRAGENT_VISION_MODEL`（评测不猜模型）；可选 `STRAGENT_VISION_BASE_URL`
         * 覆盖服务商地址（自建网关 / 其他厂商 / 本地桩）。任一缺失 → null → 显式 SKIP。
         */
        fun resolveVision(): VisionClient? {
            val apiKey = Config.get("STRAGENT_API_KEY")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val model = Config.get(VISION_MODEL_ENV)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val baseUrl = Config.get(VISION_BASE_URL_ENV)?.trim()?.takeIf { it.isNotEmpty() }
            val prefs = MapPrefs()
            val config = StepfunConfig(prefs = prefs, decrypt = { stored -> apiKey.ifEmpty { stored } })
            return OpenAiCompatibleVisionClient(config = config, model = model, baseUrlOverride = baseUrl)
        }
    }
}
