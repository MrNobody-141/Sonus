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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// Module graph — see ARCHITECTURE.md §3. Rules enforced by construction:
// features depend on core interfaces only; implementation modules sit behind them.
rootProject.name = "ProjectSonus"
include(":app")
include(":core:common")
include(":core:model")
include(":core:text")
include(":core:audio")
include(":core:data")
include(":core:engine-api")
include(":core:engine-neutts")
include(":feature:speak")
include(":feature:voices")
include(":feature:clone")
include(":feature:settings")
include(":feature:monitor")
