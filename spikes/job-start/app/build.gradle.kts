plugins { alias(libs.plugins.android.application) }

android {
    namespace = "ng.tshia.tiggidytaggidy.spike.jobstart"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "ng.tshia.tiggidytaggidy.spike.jobstart"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "spike"
    }
}

dependencies { implementation(libs.work.runtime) }
