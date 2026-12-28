// The journeys in an Android emulator (SPEC-emulator-tests.md). An APK of its own in a process of
// its own, so that a test can kill the app and start it again. Run with scripts/emulator.sh.
plugins { alias(libs.plugins.android.test) }

android {
    namespace = "ng.tshia.tiggidytaggidy.emulator"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        minSdk = 36
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"
    // The tests instrument themselves instead of the app: without this they would run in the app's
    // process and die with it.
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

kotlin { compilerOptions { allWarningsAsErrors = true } }

dependencies {
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.junit)
    implementation(libs.uiautomator)
}
