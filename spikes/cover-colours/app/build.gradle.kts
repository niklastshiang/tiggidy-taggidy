plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The app's own scheme generator (hue in, scheme out) is one of the things compared: its three
// files are compiled into the spike as they are, not copied into git.
val appTheme =
    tasks.register<Sync>("appTheme") {
        from("../../../app/src/main/kotlin/ng/tshia/tiggidytaggidy/shell/theme") {
            include("Colors.kt", "Oklch.kt", "SchemeFor.kt")
        }
        into(layout.buildDirectory.dir("generated/appTheme"))
    }

android {
    namespace = "ng.tshia.tiggidytaggidy.spike.colours"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "ng.tshia.tiggidytaggidy.spike.covercolours"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "spike"
    }

    sourceSets.getByName("main").kotlin.directories.add(
        layout.buildDirectory.dir("generated/appTheme").get().asFile.path
    )
    testOptions { unitTests.isIncludeAndroidResources = true }
}

tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }
    .configureEach { dependsOn(appTheme) }

tasks.withType<Test>().configureEach {
    // The covers and the report live in work/, outside git.
    systemProperty("spike.work", rootProject.layout.projectDirectory.dir("work").asFile.path)
    outputs.upToDateWhen { false }
    testLogging { showStandardStreams = true }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    // The two outside candidates, versions read on 2026-12-04 (RESULTS.md).
    implementation("com.materialkolor:material-color-utilities:6.1.0")
    implementation("androidx.palette:palette:1.1.0")

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
