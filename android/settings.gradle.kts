pluginManagement {
    repositories {
        google { content { includeGroupByRegex("androidx.*"); includeGroup("com.google.testing.platform"); includeGroupByRegex("com\\.android.*") } }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google { content { includeGroupByRegex("androidx.*"); includeGroupByRegex("com\\.android.*"); includeGroup("com.google.testing.platform") } }
        mavenCentral()
    }
}
rootProject.name = "Chuan"
include(":app")
include(":shared")
project(":shared").projectDir = file("../shared")
