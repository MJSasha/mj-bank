pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "MJ Bank"
include(":app")

val mjBase = file("vendor/mj-base")
check(mjBase.resolve("settings.gradle.kts").isFile) {
    "Initialize MJ Base with: git submodule update --init"
}
includeBuild(mjBase) {
    dependencySubstitution {
        substitute(module("dev.mjbase:mj-ui")).using(project(":mj-ui"))
    }
}
