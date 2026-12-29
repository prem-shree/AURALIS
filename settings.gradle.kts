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

rootProject.name = "Auralis"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":protocol")     // Apple accessory protocol codecs. Pure Kotlin, no Android.
include(":device")       // Model catalogue, session engine, automations. Pure Kotlin.
include(":bluetooth")    // Android transports: L2CAP, BLE, profiles, compatibility checks.
include(":designsystem") // Theme, typography, icons and reusable Compose components.
include(":app")          // Application: service, UI, diagnostics.
include(":bridge")       // OPTIONAL separate APK for rooted phones (LSPosed). Never needed by :app.
