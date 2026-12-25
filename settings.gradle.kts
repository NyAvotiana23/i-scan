pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "i-scan"

include(":app")
include(":core:model")
include(":core:database")
include(":core:storage")
include(":core:backup")
include(":core:scanner")
include(":core:ocr")
include(":core:extraction")
include(":core:importer")
include(":core:export")
include(":core:ui")
include(":feature:library")
include(":feature:scan")
include(":feature:import")
include(":feature:category")
include(":feature:document")
include(":feature:export")
include(":feature:settings")
