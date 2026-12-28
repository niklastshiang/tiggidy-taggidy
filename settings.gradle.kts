pluginManagement {
    repositories {
        google()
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

rootProject.name = "tiggidy-taggidy"

include(":app")

// The journeys in an Android emulator (SPEC-emulator-tests.md); not part of the app.
include(":emulator-tests")
