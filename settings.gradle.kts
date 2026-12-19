pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content {
                includeGroup("io.coil-kt")
                includeModule("com.caverock", "androidsvg-aar")
                includeVersion("com.squareup.okio", "okio", "3.9.0")
                includeVersion("com.squareup.okio", "okio-jvm", "3.9.0")
                // Android lint dependencies that hit Maven Central's rate limit in release CI.
                includeGroup("org.apache.httpcomponents")
                includeModule("org.codehaus.groovy", "groovy")
                includeModule("org.jetbrains.kotlin", "kotlin-reflect")
            }
        }
        mavenCentral()
    }
}
rootProject.name = "MJ Bank"
include(":app")

val mjBase = file("vendor/mj-base")
check(mjBase.resolve("settings.gradle.kts").isFile) {
    "Initialize MJ Base with: git submodule update --init"
}
includeBuild(mjBase) {
    dependencySubstitution {
        substitute(module("dev.mjbase:mj-foundation")).using(project(":mj-foundation"))
        substitute(module("dev.mjbase:mj-ui")).using(project(":mj-ui"))
    }
}
