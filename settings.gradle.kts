pluginManagement {
    repositories {
        mavenCentral()
        maven("https://repo.maven.apache.org/maven2")
        google()
        gradlePluginPortal()
    }
}

// T-257：JDK 17 工具链自动供给（本机只有 JDK 21 时也能构建；CI 换机不再手工装 JDK）
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        maven("https://repo.maven.apache.org/maven2")
        google()
    }
}

rootProject.name = "str-agent"
include(":core", ":str-agent", ":data", ":bench", ":engine-duckdb", ":host")
