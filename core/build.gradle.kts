// core：纯 Kotlin JVM 模块——Str Agent分析逻辑的移植目标。
// 模块纪律：**禁止 import android.* 与任何 Android 依赖**（构建器层面强制，
// 比 TS 时代「约定俗成不碰浏览器 API」强一档）。分层：
//   csv/      表格解析（csv.ts）
//   dataset/  数据集与统计（dataset.ts）
//   brief/    摘要构建（dataset-brief.ts）
//   report/   报告校验与章节（report-verify.ts、report-chapters.ts）
//   ai/       编排纯逻辑（ai-insight.ts 的可测部分）
// 对外依赖通过 ports/ 接口注入（存储、LLM、检索），测试用 fake。
plugins {
    id("org.jetbrains.kotlin.jvm")
}
kotlin {
    // T-257：固定 vendor 为 Amazon Corretto——其 CDN（corretto.aws）可达性与稳定性优于
    // Temurin 的 GitHub Release（本机实测后者 HEAD 失败）；foojay 按此 vendor 自动下载。
    jvmToolchain {
        languageVersion.set(org.gradle.jvm.toolchain.JavaLanguageVersion.of(17))
        vendor.set(org.gradle.jvm.toolchain.JvmVendorSpec.AMAZON)
    }
}
dependencies {
    // kotlinx-serialization：纯 JVM 库——语义审查结果的 JSON 解析（semanticReview）
    implementation(libs.kotlinx.serialization.json)
    // coroutines：编辑部记者条线并行采访（EditorialDept）
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(kotlin("test-junit5"))
    // T-265：属性测试（ContextDigest/normalize/CSV 往返不变量）
    testImplementation(libs.kotest.property)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.vintage)
    testRuntimeOnly(libs.junit.launcher)
    testImplementation(libs.kotlinx.serialization.json)
}
