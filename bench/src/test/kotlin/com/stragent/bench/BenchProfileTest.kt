package com.stragent.bench

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * runner 类别 profile 的解析与门限单测（方案 1，2026-12-14）。
 *
 * 钉三件事：
 *  ①路径口径——默认 profile 指回仓库既有基线（字节兼容），命名 profile 落
 *    `bench/baseline/<name>/`；
 *  ②非法名必须拒绝（`../` 之类的路径逃逸不能进文件系统）；
 *  ③large-data 门限只在命名 profile 下被 limits.json 覆盖，缺文件/坏 JSON/非正值
 *    一律回默认 2s（不静默放宽）。
 */
class BenchProfileTest {

    private fun tempRoot(): File = createTempDirectory("bench-profile").toFile()

    @Test
    fun `默认 profile——路径与门限保持既有口径`() {
        val root = tempRoot()
        try {
            assertEquals(File(root, "bench/baseline"), BenchProfile.baselineDir(root, ""))
            assertEquals(
                File(root, "bench/baseline/concurrency-baseline.json"),
                BenchProfile.concurrencyBaselineFile(root, ""),
            )
            assertEquals(
                File(root, "bench/baseline/perf-baseline.json"),
                BenchProfile.perfBaselineFile(root, ""),
            )
            // 默认 profile 不读 limits.json：即便存在也不生效
            val defaultLimits = File(root, "bench/baseline/limits.json")
            defaultLimits.parentFile.mkdirs()
            defaultLimits.writeText("""{"largeDataAggregateLimitMs": 99999}""")
            assertEquals(BenchProfile.DEFAULT_LARGE_DATA_LIMIT_MS, BenchProfile.largeDataLimitMs(root, ""))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `命名 profile——基线落独立目录，门限读 limits_json`() {
        val root = tempRoot()
        try {
            assertEquals(File(root, "bench/baseline/github-hosted"), BenchProfile.baselineDir(root, "github-hosted"))
            assertEquals(
                File(root, "bench/baseline/github-hosted/concurrency-baseline.json"),
                BenchProfile.concurrencyBaselineFile(root, "github-hosted"),
            )
            assertEquals(
                File(root, "bench/baseline/github-hosted/perf-baseline.json"),
                BenchProfile.perfBaselineFile(root, "github-hosted"),
            )
            // 缺 limits.json → 默认 2s（若仍过慢，CI 会以带门限值的失败信息显式转红）
            assertEquals(BenchProfile.DEFAULT_LARGE_DATA_LIMIT_MS, BenchProfile.largeDataLimitMs(root, "github-hosted"))

            val limits = BenchProfile.limitsFile(root, "github-hosted")
            limits.parentFile.mkdirs()
            limits.writeText("""{"largeDataAggregateLimitMs": 8000}""")
            assertEquals(8000L, BenchProfile.largeDataLimitMs(root, "github-hosted"))

            // 坏 JSON / 非正值 → 回默认，不伪造放宽
            limits.writeText("not-json")
            assertEquals(BenchProfile.DEFAULT_LARGE_DATA_LIMIT_MS, BenchProfile.largeDataLimitMs(root, "github-hosted"))
            limits.writeText("""{"largeDataAggregateLimitMs": 0}""")
            assertEquals(BenchProfile.DEFAULT_LARGE_DATA_LIMIT_MS, BenchProfile.largeDataLimitMs(root, "github-hosted"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `profile 名校验——合法通过，路径逃逸与大写被拒`() {
        assertEquals("", BenchProfile.validate("  "))
        assertEquals("github-hosted", BenchProfile.validate("github-hosted"))
        assertEquals("win11", BenchProfile.validate("win11"))
        assertFailsWith<IllegalArgumentException> { BenchProfile.validate("../etc") }
        assertFailsWith<IllegalArgumentException> { BenchProfile.validate("GitHub-Hosted") }
        assertFailsWith<IllegalArgumentException> { BenchProfile.validate("a b") }
        assertFailsWith<IllegalArgumentException> { BenchProfile.validate("x".repeat(41)) }
    }
}
