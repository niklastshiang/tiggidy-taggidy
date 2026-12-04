plugins {
    alias(libs.plugins.android.application) apply false
    // Brings the project's Kotlin version; without it AGP compiles with its older built-in one,
    // which cannot read the candidates' metadata.
    alias(libs.plugins.kotlin.compose) apply false
}
