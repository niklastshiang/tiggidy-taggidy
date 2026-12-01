# ADR 0002: Stack

- Status: accepted
- Date: 2026-11-28
- Decided by: owner

## Context

ADR 0001 makes Android the only platform. The owner decided on 2026-11-28, before this ADR, that
the interface is written in Kotlin with Jetpack Compose (for Material 3 Expressive) and that a
Rust core beneath it carries tags, models and logic, as much of it as works. Flutter was ruled
out (`docs/intent/tiggidy-taggidy.md`).

The principle *More than one OS* (one interface in Flutter for every system) does not apply
while Android is the only system. If a second system is ever added, the project needs either a
second interface or a recorded deviation from that principle. The Rust core is written so that
it does not depend on Android and could sit under another interface.

The evaluation (`docs/evaluation.md`, section 8) found that Rust can carry tags, decoding,
fingerprints, the service clients, the alignment logic and the model runs, while queries to the
media index, the write-permission dialog and folder access stay in Kotlin. The timing spike
(`spikes/alignment-phone/RESULTS.md`) showed the `ort` crate driving the official Android build of
ONNX Runtime on the owner's phone without changes.

This ADR records the rest of the stack. Versions follow in ADR 0003.

## Options

As put to the owner, recommendation first:

| Part | Recommended | Alternative | Reason given |
|---|---|---|---|
| Kotlin ↔ Rust | UniFFI (0.33.0, MPL-2.0) | Hand-written JNI with the `jni` crate (0.22.4) | Generated bindings; Rust `async fn` becomes a Kotlin `suspend fun`; callback interfaces carry progress. No cancellation (an own flag instead). Files arrive as an `i32` file descriptor. JNI would be hand work for every function. |
| Rust in the Gradle build | mozilla/rust-android-gradle (v0.11.0, 2026-11-16) | cargo-ndk (4.1.2, last release 2025-08) as its own build step | Maintained, requires AGP 9 and Gradle 9.1 or newer. |
| Build tool | Gradle with Kotlin DSL and a version catalog | none | The Android standard. Material 3 Expressive theming is stable in compose-material3 1.5.0 (2026-11-18); a few components (e.g. `LoadingIndicator`, `MaterialShapes`, `AppBarWithSearch`) are still experimental. |
| ONNX Runtime | `ort` with `load-dynamic` and the official `onnxruntime-android` AAR from Maven Central (MIT) | Build ONNX Runtime from source | Proven in the spike. `ort` 2.0 is still a release candidate (rc.15). F-Droid allows freely licensed binaries from Maven Central in principle; no F-Droid app shipping ONNX Runtime was found. |
| Audio decoding | Symphonia in Rust (0.6.1, MPL-2.0) for MP3, FLAC, Vorbis and AAC/M4A | Android MediaCodec in Kotlin for everything | Keeps decoding testable on Linux without a phone. Symphonia has no Opus decoder; Opus goes through MediaCodec or libopus, to be settled by a short spike. |
| Tests | Rust: `cargo test` with cargo-llvm-cov. Kotlin: JUnit 4, Robolectric, Kover | none | All run on a plain Linux runner without an emulator. Instrumented tests only where needed. |
| Lint and format | Rust: rustfmt, clippy. Kotlin: Spotless with ktfmt, Android Lint | ktlint; detekt | Actively released. detekt's stable 1.23.8 is built for Kotlin 2.0 and AGP 8; detekt 2.0 is alpha only. |

Tags (`lofty`), fingerprints (Chromaprint or `rusty-chromaprint`) and the service clients were
named in the evaluation and are not changed here; `lofty`'s `SYLT` support and the fingerprint
library are checked when those features are specified.

## Decision

The owner accepted every recommendation as put ("klingt super"):

- Interface: Kotlin, Jetpack Compose, Material 3 (Expressive).
- Core: Rust, bound to Kotlin with UniFFI.
- Build: Gradle (Kotlin DSL, version catalog) with the Android Gradle Plugin; Rust built through
  rust-android-gradle.
- Models: `ort` with `load-dynamic` on the official `onnxruntime-android` AAR.
- Decoding: Symphonia; Opus through MediaCodec or libopus after a spike.
- Tests: `cargo test` and cargo-llvm-cov; JUnit 4, Robolectric and Kover.
- Lint and format: rustfmt, clippy; Spotless with ktfmt; Android Lint.

## Consequences

- Two languages, two test suites, two coverage reports; the check tiers run both.
- Kotlin unit tests that call into the Rust core through UniFFI need a Rust library built for the
  host (x86_64 Linux) as well as for Android; the build provides both.
- UniFFI 0.x and `ort` rc change their APIs between releases: both are pinned exactly, and an
  update is its own commit (principle *Runtime versions*).
- UniFFI has no cancellation: long Rust jobs (separation, alignment) take a cancel token and check
  it between windows.
- Files are opened in Kotlin; Rust receives a detached file descriptor and owns it from then on.
  *Amended 2026-11-29 (owner, SPEC-tags): Kotlin keeps and closes the descriptor; Rust reopens
  the file by `/proc/self/fd/<n>`, so the core needs no `unsafe`. Checked by the spike `tags-1`.*
  *Amended 2026-12-01 (owner, SPEC-tags decision 1): stock Android 17 refuses that reopen (spike
  `proc-fd`). Kotlin still keeps and closes its descriptor; Rust takes its own duplicate and owns
  that, one `unsafe` call in the crate `core/fd` (CONSTRAINTS.md, exception E1).*
- Opus needs a short spike before the decoding module is specified.
- F-Droid: whether the prebuilt ONNX Runtime from Maven Central passes F-Droid's review is asked
  early (forum or draft merge request) before that channel is taken up (ADR 0001); building ONNX
  Runtime from source is the fallback.
- UniFFI and Symphonia are MPL-2.0; their effect on the project licence is checked in ADR 0004.
- A second operating system later means a second interface or a deviation from *More than one OS*.

## Sources

All read on 2026-11-28; the versions marked * were checked a second time on crates.io or GitHub the
same day.

- UniFFI: <https://crates.io/api/v1/crates/uniffi>*, <https://mozilla.github.io/uniffi-rs/latest/futures.html>,
  <https://github.com/mozilla/uniffi-rs/blob/main/docs/manual/src/kotlin/configuration.md>,
  <https://raw.githubusercontent.com/mozilla/uniffi-rs/main/CHANGELOG.md>
- `jni` crate: <https://crates.io/api/v1/crates/jni>
- rust-android-gradle: <https://github.com/mozilla/rust-android-gradle>*,
  <https://api.github.com/repos/mozilla/rust-android-gradle/releases/latest>*
- cargo-ndk: <https://crates.io/api/v1/crates/cargo-ndk>, <https://github.com/bbqsrc/cargo-ndk>
- Android Gradle Plugin: <https://developer.android.com/build/releases/gradle-plugin>,
  <https://developer.android.com/build/releases/about-agp>
- Compose Material 3: <https://developer.android.com/jetpack/androidx/releases/compose-material3>,
  <https://developer.android.com/jetpack/compose/bom/bom-mapping>
- `ort`: <https://crates.io/api/v1/crates/ort>*, <https://github.com/pykeio/ort/releases>
- ONNX Runtime for Android:
  <https://central.sonatype.com/artifact/com.microsoft.onnxruntime/onnxruntime-android>
- F-Droid Inclusion Policy: <https://f-droid.org/docs/Inclusion_Policy/>
- Symphonia: <https://crates.io/api/v1/crates/symphonia>*, <https://github.com/pdeljanov/Symphonia>*
- Android local tests: <https://developer.android.com/training/testing/local-tests>
- Robolectric: <https://api.github.com/repos/robolectric/robolectric/releases/latest>
- Kover: <https://github.com/Kotlin/kotlinx-kover>
- cargo-llvm-cov: <https://crates.io/api/v1/crates/cargo-llvm-cov>
- detekt: <https://github.com/detekt/detekt/releases>
- Spotless: <https://api.github.com/repos/diffplug/spotless/releases/latest>; ktfmt:
  <https://api.github.com/repos/facebook/ktfmt/releases/latest>
- `docs/evaluation.md`, `docs/intent/tiggidy-taggidy.md`, `spikes/alignment-phone/RESULTS.md` in
  this repository.
