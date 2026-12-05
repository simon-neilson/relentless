// The watch app (SPEC §8.9, D65): a Gradle build of its own beside the phone's, so the phone's
// Flutter build and this one never share plugins or settings. Built and tested in CI's Mobile
// job, and published as relentless-watch.apk by the Android APK workflow.
pluginManagement {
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

rootProject.name = "relentless-watch"
