pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        // JitPack builds chesslib from its GitHub tags. Nothing else may come from it.
        maven("https://jitpack.io") {
            content {
                includeModule("com.github.bhlangonijr", "chesslib")
            }
        }
    }
}

rootProject.name = "chess-puzzles"

include(":app")
include(":core")
