package com.stragent.bench

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * runner 类别 profile：性能基线按机器类别隔离，**只在同类环境内对比**。
 *
 * 背景（2026-12-14）：`bench/baseline/` 的并发基线录制于本机/自托管 runner
 * （fastP95 1–4ms、QPS 264–3702）；公开镜像 heavy-gates 跑在 GitHub 托管共享
 * runner 上，单线程微延迟慢 4–10 倍（run #1/#2 实测 fastP95 42–49ms、QPS 83–318），
 * 同一份基线把「机器更慢」判成了「代码回归」。
 *
 * 口径：`-Pbench.profile=<name>` 指定 runner 类别后，基线读写走
 * `bench/baseline/<name>/`，large-data 绝对门限读 `<name>/limits.json`；
 * 不指定时保持仓库既有基线与 2s 门限（路径与判据字节不变）。
 * 门禁规则（3×/1-3 宽倍数）一字不动——变的只是「和谁比」。
 */
internal object BenchProfile {
    /** Gradle `-Pbench.profile=<name>` 由 build.gradle.kts 透传至此系统属性。 */
    private const val PROP = "stragent.bench.profile"

    /** 小写字母/数字/连字符，防路径逃逸（如 `../`）。 */
    private val NAME_RE = Regex("[a-z0-9][a-z0-9-]{0,39}")

    /** large-data 聚合耗时默认门限（ms）；profile 可在 limits.json 里按 runner 类别缩放。 */
    const val DEFAULT_LARGE_DATA_LIMIT_MS = 2000L

    /** 当前进程的 profile 名；空串表示默认（不分环境）。非法名在启动时显式失败。 */
    val name: String = validate(System.getProperty(PROP).orEmpty())

    /** 校验 profile 名；空串合法（默认基线），其余必须匹配 [NAME_RE]。 */
    fun validate(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        require(NAME_RE.matches(trimmed)) {
            "非法 bench profile 名：$trimmed（只允许小写字母、数字、连字符，最长 40）"
        }
        return trimmed
    }

    /** 基线目录：默认 `bench/baseline`；profile 下 `bench/baseline/<name>`。 */
    fun baselineDir(root: File, profile: String = name): File =
        if (profile.isEmpty()) File(root, "bench/baseline") else File(root, "bench/baseline/$profile")

    /** 并发基线文件（目录口径同 [baselineDir]）。 */
    fun concurrencyBaselineFile(
        root: File = File(System.getProperty("user.dir") ?: "."),
        profile: String = name,
    ): File = File(baselineDir(root, profile), "concurrency-baseline.json")

    /** 性能回归基线文件（perf-baseline 套件；目录口径同 [baselineDir]）。 */
    fun perfBaselineFile(
        root: File = File(System.getProperty("user.dir") ?: "."),
        profile: String = name,
    ): File = File(baselineDir(root, profile), "perf-baseline.json")

    /** profile 门限文件（large-data 等绝对门随 runner 类别缩放）。 */
    fun limitsFile(root: File, profile: String = name): File =
        File(baselineDir(root, profile), "limits.json")

    /**
     * large-data 聚合耗时门限（ms）。
     *
     * 默认 profile 恒为 [DEFAULT_LARGE_DATA_LIMIT_MS]；命名 profile 读
     * `<baselineDir>/limits.json` 的 `largeDataAggregateLimitMs`。
     * 文件缺失/损坏/值非正时回默认值——若因此仍过慢，CI 会以带门限值的
     * 失败信息显式转红（不静默放宽）。
     */
    fun largeDataLimitMs(
        root: File = File(System.getProperty("user.dir") ?: "."),
        profile: String = name,
    ): Long {
        if (profile.isEmpty()) return DEFAULT_LARGE_DATA_LIMIT_MS
        val parsed = runCatching {
            val obj = Json.parseToJsonElement(limitsFile(root, profile).readText(Charsets.UTF_8)).jsonObject
            (obj["largeDataAggregateLimitMs"] as? JsonPrimitive)?.longOrNull
        }.getOrNull()
        return parsed?.takeIf { it > 0 } ?: DEFAULT_LARGE_DATA_LIMIT_MS
    }
}
