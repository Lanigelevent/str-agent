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
    api(project(":core"))
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    testImplementation(kotlin("test-junit5"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.vintage)
    testRuntimeOnly(libs.junit.launcher)
    testImplementation(libs.kotlinx.serialization.json)
}
