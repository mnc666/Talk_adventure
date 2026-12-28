pluginManagement {
    // Allow builds with mirrored repositories that contain the plugins but omit marker POMs.
    resolutionStrategy.eachPlugin {
        val version = requested.version ?: return@eachPlugin
        when (requested.id.id) {
            "com.android.application" -> useModule("com.android.tools.build:gradle:$version")
            "org.jetbrains.kotlin.android", "org.jetbrains.kotlin.kapt" ->
                useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$version")
            "com.google.dagger.hilt.android" ->
                useModule("com.google.dagger:hilt-android-gradle-plugin:$version")
        }
    }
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

rootProject.name = "Talk_adventure"
if (!file("build.gradle.kts").exists()) {
    rootProject.buildFileName = "gradle/root.gradle.kts"
}
include(":app")
include(":englishwei")
