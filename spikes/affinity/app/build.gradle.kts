plugins { alias(libs.plugins.android.application) }

android {
    namespace = "ng.tshia.affinityprobe"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        // Its own id: installing or removing the probe never touches Tiggidy Taggidy.
        applicationId = "ng.tshia.affinityprobe"
        // The product's, so the process runs in the same SELinux domain.
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "spike"
    }

    // The Rust library, put there by build.sh.
    sourceSets.getByName("main").jniLibs.directories.add("../work/jniLibs")

    // arm64 only, as the product.
    packaging {
        jniLibs.excludes +=
            setOf("lib/armeabi/**", "lib/armeabi-v7a/**", "lib/x86/**", "lib/x86_64/**", "lib/mips*/**")
    }
    // NativeTest loads the computer's build of the Rust library, which test.sh builds.
    testOptions {
        unitTests.all { it.systemProperty("jna.library.path", file("../native/target/debug").path) }
    }
}

dependencies {
    implementation("${libs.jna.get()}@aar")
    // Only its libonnxruntime.so is used, as in the product.
    implementation(libs.onnxruntime.android)

    testImplementation(libs.junit)
    testImplementation(libs.jna)
}
