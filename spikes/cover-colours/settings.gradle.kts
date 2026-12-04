// The louder look's spike on colours from the cover (SPEC-expressive-look, 15 and choice 2): a
// throwaway project, built on its own with the root wrapper and version catalog:
//   ./gradlew -p spikes/cover-colours :app:testDebugUnitTest   (the report over work/covers)
//   ./gradlew -p spikes/cover-colours :app:installDebug        (the timing on the phone)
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
    versionCatalogs { create("libs") { from(files("../../gradle/libs.versions.toml")) } }
}

rootProject.name = "spike-cover-colours"

include(":app")
