import org.gradle.testing.jacoco.tasks.JacocoReport

// 根构建脚本
// 版本对齐表：Kotlin 2.0.21 / JDK 17
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    // T-071：二进制兼容门禁（D21 Q-4）——core/str-agent 的公开 API dump 入库，
    // `apiCheck` 进 CI：改插件契约（AgentTool/StrAgentPlugin 等）签名而不显式更新
    // dump 会让 CI 变红。破坏性变更 = 有意识地更新 dump + CHANGELOG 注记。
    alias(libs.plugins.bcv)
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.cyclonedx) apply false
}

version = "1.1.0"
group = "com.stragent"

// T-071：只校验宿主集成契约层（core 与 str-agent——AgentTool/StrAgentPlugin/
// ReportEngine 等第三方宿主面）；data/host 是参考宿主实现、bench 是评测基座，不在契约内。
apiValidation {
    ignoredProjects += listOf("data", "host", "engine-duckdb", "bench")
}

// 版本号继承到子项目：:data 的 BuildInfo 从 project.version 生成，MCP initialize
// 回执的 serverInfo.version 也读它。子项目不继承会得到 "unspecified"。
subprojects {
    version = rootProject.version
    group = rootProject.group

    // T-260：detekt（复杂度/坏味道）与自研 lint.py 并存——lint.py 管中文/i18n/项目特有规则，
    // detekt 管通用坏味道。存量用 per-module baseline 一次性吸收，之后只对新增违规报红。
    apply(plugin = "io.gitlab.arturbosch.detekt")
    // T-256：每个模块产 CycloneDX SBOM（build/reports/bom.json|xml），CI 聚合上传
    apply(plugin = "org.cyclonedx.bom")
    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.files("detekt/detekt.yml"))
        baseline = rootProject.file("detekt/${project.name}-baseline.xml")
    }

    // T-102 CI 资源治理：test fork JVM 显式限并发/限堆。此前 bench:test 的 fork 在 CI
    // 容器里因页面文件耗尽（DOS 1455）反复启动失败（run 66 attempt1 实证：4 个 fork
    // 各自 reserve 512MB G1 空间时崩）。单模块单测内存需求小，768m 充裕；串行 fork
    // 消除「多 fork 同时 reserve」的峰值。判据不变，纯运维稳定。
    tasks.withType<Test>().configureEach {
        maxParallelForks = 1
        maxHeapSize = "768m"
        // T-258：JUnit 5（存量 org.junit.Test 由 vintage engine 兼容执行）
        useJUnitPlatform()
    }
}

// D15 T6: JaCoCo 覆盖率（Gradle 内置插件）
// 默认不启用：jacoco agent（org.jacoco.agent）是外部依赖，--offline 环境没有缓存时
// 会让所有 test 任务直接失败。覆盖率是「有网的 CI / 发版前」动作，不是本地门禁的前提。
// 用法：./gradlew test jacocoTestReport -Pcoverage（需可解析 org.jacoco.agent）
subprojects {
    if (providers.gradleProperty("coverage").isPresent) {
        pluginManager.apply("jacoco")
        tasks.withType<JacocoReport>().configureEach {
            classDirectories.setFrom(
                fileTree(layout.buildDirectory.dir("classes/kotlin/main")) {
                    exclude("**/model/**", "**/trace/**", "**/dto/**")
                }
            )
            sourceDirectories.setFrom(files("$projectDir/src/main/kotlin"))
            // T-258：跨模块执行数据——某模块的测试覆盖到别的模块的类时，按类所属模块计入。
            // （此前只取本模块 test.exec：SafeXml 被 data 的 XXE 测试覆盖，在 core 报告里却是 0/11。）
            executionData.setFrom(
                rootProject.fileTree(rootProject.projectDir) {
                    include("*/build/jacoco/test.exec")
                }
            )
            // T-258：跨模块 exec 聚合要求所有模块的测试先生成执行数据（否则 Gradle 判定隐式依赖缺失）
            dependsOn(rootProject.subprojects.map { "${it.path}:test" })
            reports {
                xml.required.set(true)
                html.required.set(true)
            }
        }
    }
}
