plugins { alias(libs.plugins.android.application) }

android {
    namespace = "ng.tshia.tiggidytaggidy.spike"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "ng.tshia.tiggidytaggidy.spike.backgroundwrite"
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "spike"
    }
}

dependencies { implementation(libs.work.runtime) }
