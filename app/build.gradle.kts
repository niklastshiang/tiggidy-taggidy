import javax.inject.Inject
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
    alias(libs.plugins.rust.android)
}

// The release number (gradle.properties), `<major>.<minor>` (ADR 0014). versionName is the number
// itself; versionCode is versionCodeOf, the same rule as in `scripts/release.py` and the app's
// `ReleaseNumber`.
val releaseName = providers.gradleProperty("tiggidy.version").get()
val releaseNumber =
    requireNotNull(Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)").matchEntire(releaseName)) {
            "tiggidy.version is not <major>.<minor>: $releaseName"
        }
        .groupValues
        .drop(1)
        .map(String::toInt)

// Releases up to 11.0 have the major number plus one, as published (Android wants a positive code
// and Day 1 is 0); every later one has major * 1000 + minor.
fun versionCodeOf(major: Int, minor: Int): Int {
    require(minor in 0..999 && (minor == 0 || major >= 12)) { "no release number: $major.$minor" }
    return if (major <= 11 && minor == 0) major + 1 else major * 1000 + minor
}

listOf((11 to 0) to 12, (12 to 0) to 12000, (12 to 1) to 12001, (12 to 34) to 12034).forEach {
    (number, code) ->
    check(versionCodeOf(number.first, number.second) == code) {
        "versionCodeOf(${number.first}, ${number.second}) is not $code"
    }
}

// A build for the x86_64 emulator (owner, 2026-11-30): `-Ptiggidy.emulator=true` adds x86_64 next
// to arm64, because the arm64-only APK crashes at start under the emulator's ARM translation
// (Berberis, SIGSEGV). `-Ptiggidy.emulator=only` leaves arm64 out, which saves compiling the core a
// second time where the APK never reaches a phone (scripts/emulator.sh). Without the property the
// build is unchanged; releases never set it.
val emulatorProperty = providers.gradleProperty("tiggidy.emulator").orNull
val emulatorOnly = emulatorProperty == "only"
val emulatorBuild = emulatorOnly || emulatorProperty.toBoolean()

// A debug build that measures on the owner's phone installs beside the owner's app and leaves its
// data alone: `-Ptiggidy.idSuffix=.bench` appends the suffix to the debug application id only.
// Without the property the build is unchanged; releases never set it. It is meant for the command
// line, not for `gradle.properties` (`scripts/run.sh` starts the app by its plain id).
val debugIdSuffix = providers.gradleProperty("tiggidy.idSuffix").orNull

// The app updates itself from GitHub (SPEC-auto-update). A build for a store, which updates its
// apps and forbids them to do it, takes the switch, the job, the receiver and the two permissions
// out: `-Ptiggidy.updates=false` (ADR 0015).
val updatesItself =
    when (val given = providers.gradleProperty("tiggidy.updates").getOrElse("true")) {
        "true" -> true
        "false" -> false
        else -> error("tiggidy.updates is neither true nor false: $given")
    }

android {
    namespace = "ng.tshia.tiggidytaggidy"
    // 37.1: the Compose BOM from ADR 0003 requires it.
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "ng.tshia.tiggidytaggidy"
        minSdk = 36
        targetSdk = 37
        versionCode = versionCodeOf(releaseNumber[0], releaseNumber[1])
        versionName = releaseName
        // The app's own AcoustID key (SPEC-identify decision 2), from ~/.gradle/gradle.properties
        // outside the repository like the signing key; empty without it (CI, a fresh clone),
        // which hides the settings' AcoustID section. Never printed.
        buildConfigField(
            "String",
            "ACOUSTID_CLIENT",
            "\"" + providers.gradleProperty("tiggidy.acoustid.client").getOrElse("") + "\"",
        )
        buildConfigField("boolean", "UPDATES", "$updatesItself")
    }

    // The owner's signing key (ADR 0006), from ~/.gradle/gradle.properties outside the repository.
    // Without it (CI, a fresh clone) builds are signed with the debug key and cannot update an
    // owner-signed install.
    val signingStore = providers.gradleProperty("tiggidy.signing.storeFile").orNull
    val ownerSigning = signingStore?.let {
        signingConfigs.create("owner") {
            storeFile = file(it)
            storeType = "pkcs12"
            storePassword = providers.gradleProperty("tiggidy.signing.storePassword").get()
            keyAlias = providers.gradleProperty("tiggidy.signing.keyAlias").get()
            keyPassword = providers.gradleProperty("tiggidy.signing.keyPassword").get()
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            ownerSigning?.let { signingConfig = it }
            debugIdSuffix?.let { applicationIdSuffix = it }
        }
        release {
            // R8 with the optimising defaults (ADR 0009); what it must keep is in the rules file.
            // Resources nothing refers to go with it (Lint's NotShrinkingResources asks for it).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ownerSigning?.let { signingConfig = it }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The languages of `res/values-*` as the list Android offers under "App languages"
    // (SPEC-languages 2); `res/resources.properties` names the one without a qualifier.
    androidResources { generateLocaleConfig = true }

    lint {
        abortOnError = true
        warningsAsErrors = true
        checkDependencies = true
        // Versions are decided in ADR 0003 (newest that every core dependency supports, not
        // simply the newest) and checked again before every release; see CONSTRAINTS.md.
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
    }

    // Only 64-bit ARM ships (SPEC-models): every phone the owner targets has it, and any other ABI
    // would add about 40 MB of ONNX Runtime and the other native libraries. Not `ndk.abiFilters`:
    // Lint's ChromeOsAbiSupport rejects it for lacking an x86 library, and the rule stays on.
    // The emulator build (see `emulatorBuild`) keeps x86_64 as well.
    packaging {
        jniLibs.excludes +=
            setOf(
                "lib/armeabi/**",
                "lib/armeabi-v7a/**",
                "lib/mips/**",
                "lib/mips64/**",
                "lib/x86/**",
            )
        if (!emulatorBuild) jniLibs.excludes += "lib/x86_64/**"
        if (emulatorOnly) jniLibs.excludes += "lib/arm64-v8a/**"
    }

    testOptions { unitTests.isIncludeAndroidResources = true }
}

// The Rust core, built for the phone's architecture (arm64-v8a only, see packaging above; the
// emulator build adds x86_64). The build for this computer, which the JVM unit tests load, comes
// from the uniffiBindings task below.
cargo {
    module = "../core"
    libname = "tiggidy_core"
    targets =
        when {
            emulatorOnly -> listOf("x86_64")
            emulatorBuild -> listOf("arm64", "x86_64")
            else -> listOf("arm64")
        }
    profile = "release"
    // The workspace builds into the repository's target/, not core/target/.
    targetDirectory = "../target"
}

// rust-android-gradle does not run cargoBuild by itself: without this the APK carries no
// libtiggidy_core.so and the core fails to load on the phone (found 2026-11-29).
tasks
    .matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }
    .configureEach { dependsOn("cargoBuild") }

/** Generates the Kotlin bindings of the Rust core with uniffi-bindgen. */
abstract class UniffiBindings : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val coreDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @get:Inject abstract val execOperations: ExecOperations

    @TaskAction
    fun generate() {
        val core = coreDir.get().asFile
        val out = outputDir.get().asFile
        out.deleteRecursively()
        execOperations.exec {
            workingDir = core
            commandLine("cargo", "build", "--lib")
        }
        execOperations.exec {
            workingDir = core
            commandLine(
                "cargo",
                "run",
                "--features",
                "bindgen",
                "--bin",
                "uniffi-bindgen",
                "--",
                "generate",
                "--library",
                core.resolve("../target/debug/libtiggidy_core.so").path,
                "--language",
                "kotlin",
                "--no-format",
                "--out-dir",
                out.path,
            )
        }
    }
}

val uniffiBindings =
    tasks.register<UniffiBindings>("uniffiBindings") {
        coreDir.set(rootProject.layout.projectDirectory.dir("core"))
        outputDir.set(layout.buildDirectory.dir("generated/uniffi"))
    }

// The JVM unit tests load, through JNA, the core that uniffiBindings built for this computer.
tasks.withType<Test>().configureEach {
    dependsOn(uniffiBindings)
    // The suite (over 4,000 tests in one JVM, with Robolectric's sandboxes and native-graphics
    // pictures) died of OutOfMemoryError at Gradle's default of 512 MB (2026-12-23, twice in a
    // row); the task tier stays under its time budget with this.
    maxHeapSize = "1g"
    systemProperty(
        "jna.library.path",
        rootProject.layout.projectDirectory.dir("target/debug").asFile.path,
    )
    // Gradle's build cache hands out an earlier result when no input it knows of has changed. It
    // does not see into the core behind the path above, nor what tests read as text from `src`.
    inputs
        .dir(rootProject.layout.projectDirectory.dir("core"))
        .withPropertyName("rustCore")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs
        .files(
            listOf("Cargo.toml", "Cargo.lock", "rust-toolchain.toml").map {
                rootProject.layout.projectDirectory.file(it)
            },
        )
        .withPropertyName("rustBuild")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs
        .dir(layout.projectDirectory.dir("src"))
        .withPropertyName("sourcesReadAsText")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // CI's machine has four cores and nothing else to do, and one JVM uses about one of them.
    if (providers.environmentVariable("CI").isPresent) maxParallelForks = 3
    // A failed test is named in the log with its message: CI keeps no report (2026-12-03, a run
    // failed with "1130 tests completed, 1 failed" and nothing said which).
    // Under `--quiet`, which scripts/check.sh uses, only the `quiet` level's settings count: the
    // first try set the default level and CI stayed silent (2026-12-04, again one unnamed).
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        quiet {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(
            uniffiBindings,
            UniffiBindings::outputDir,
        )
        if (updatesItself) {
            variant.sources.manifests.addStaticManifestFile("src/updates/AndroidManifest.xml")
        }
    }
}

/** Lists the libraries in the release build, for scripts/licences.py (SPEC-app-shell, *About*). */
abstract class RuntimeLibraries : DefaultTask() {
    @get:Input abstract val libraries: SetProperty<String>

    @get:OutputFile abstract val list: RegularFileProperty

    @TaskAction
    fun write() {
        list.get().asFile.writeText(libraries.get().sorted().joinToString("") { "$it\n" })
    }
}

/** Every module below [root] in the resolved graph, as `group:artifact:version`. */
fun modulesBelow(root: ResolvedComponentResult): Set<String> {
    val seen = mutableSetOf<ResolvedComponentResult>()
    val waiting = ArrayDeque(listOf(root))
    while (waiting.isNotEmpty()) {
        val component = waiting.removeFirst()
        if (seen.add(component)) {
            component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach {
                waiting.add(it.selected)
            }
        }
    }
    return seen
        .mapNotNull { it.id as? ModuleComponentIdentifier }
        .map { "${it.group}:${it.module}:${it.version}" }
        .toSet()
}

val runtimeLibraries =
    tasks.register<RuntimeLibraries>("runtimeLibraries") {
        list.set(layout.buildDirectory.file("licences/android.txt"))
    }

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val root = variant.runtimeConfiguration.incoming.resolutionResult.rootComponent
        runtimeLibraries.configure { libraries.set(root.map(::modulesBelow)) }
    }
}

kotlin { compilerOptions { allWarningsAsErrors = true } }

kover {
    reports {
        filters {
            excludes {
                // Generated by uniffi-bindgen; the code behind it is tested and measured in Rust.
                packages("ng.tshia.tiggidytaggidy.core")
                // Generated by the Android build.
                classes("ng.tshia.tiggidytaggidy.BuildConfig")
            }
        }
        verify { rule { minBound(85) } }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.graphics.shapes)
    implementation(libs.activity.compose)
    implementation(libs.work.runtime)
    implementation("${libs.jna.get()}@aar")
    // Only its libonnxruntime.so is used: the Rust core loads it by name (`ort`, load-dynamic).
    // Its telemetry provider is removed in the manifest (NoTelemetryTest).
    implementation(libs.onnxruntime.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.jna)
    testImplementation(libs.work.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
