# ADR 0003: Versions

- Status: accepted
- Date: 2026-11-28
- Decided by: owner

## Context

The principle *Runtime versions* asks for the newest stable release of each component that every
core dependency supports, checked on the web on Day 1. ADR 0002 fixed the components.

One conflict came up. Kotlin's compatibility table fully supports Kotlin Gradle Plugin
2.4.20–2.4.21 only with Gradle 7.6.3–9.7.0 and the Android Gradle Plugin (AGP) 8.5.2–9.3.1. The
newest releases, Gradle 9.9.3 (2026-11-27) and AGP 9.5.3 (2026-11-25), lie outside that range.
Nothing forbids the combination, but nothing confirms it either. AGP 9.3 already supports API
level 37 and needs Gradle 9.5.0 or newer.

## Options

- **A (recommended):** Gradle 9.7.1 and AGP 9.3.3. Follows the principle: every pair is inside the
  range its makers support, and API 37 is available.
- **B:** Gradle 9.9.3 and AGP 9.5.3, the newest releases, outside Kotlin's tested range.

The other versions were put to the owner as one table and are the same under both options.

## Decision

Option A, and the rest as proposed ("Option A. Passt sonst").

| Component | Version | Released | Support confirmed by |
|---|---|---|---|
| JDK | 21 (LTS) | — | AGP needs 17 or newer; Robolectric needs 21 or newer for SDK 36 and 37; JDK 25 is not confirmed for Kotlin 2.4 and Robolectric 4.18.1 |
| Gradle | 9.8.2 | 2026-10-19 | Kotlin table (2.5.0: 8.14 to 9.8.1; 9.8.2 is the patch release above the listed maximum, as 9.7.1 was above 9.7.0); AGP 9.3 minimum 9.5.0; from 9.7.1 on 2026-12-21 (owner) |
| Android Gradle Plugin | 9.3.3 | 2026-09-17 | Kotlin table (2.5.0: 8.8.2 to 9.4.1); AGP 9.3 release notes |
| Kotlin and Compose compiler plugin | 2.5.0 | 2026-12-02 | Kotlin releases; compose plugin 2.5.0 on Maven Central; from 2.4.21 on 2026-12-05 (owner) |
| Compose BOM | 2026.12.00 (Compose 1.13.1, material3 1.5.0) | 2026-12-02 | its POM; from 2026.11.01 on 2026-12-08 |
| compileSdk | 37.1 | — | AGP 9.3: maximum API level 37. Raised from 37 during the scaffold on 2026-11-28: the libraries of the Compose BOM 2026.11.01 require compiling against 37.1, and AGP 9.3.3 builds with it |
| targetSdk | 37 (Android 17) | — | AGP 9.3: maximum API level 37 |
| Build Tools | 36.0.0 | — | AGP 9.3 default |
| NDK | r30, 30.0.16248370 | 2026-09-08 | Newest in the stable SDK channel; AGP defaults to 28.2, so it is set explicitly |
| Rust | 1.100.1, edition 2024 | 2026-11-25 | Highest MSRV among the crates: 1.92 (`ort`) |
| `ort` | =2.0.0-rc.15 (no stable 2.0 exists) | 2026-10-19 | MSRV 1.92 |
| ONNX Runtime (`onnxruntime-android`) | 1.31.1 | 2026-10-26 | `ort-sys` rc.15 targets ONNX Runtime 1.31; 1.31.1 ran in the spike; 1.32.0 untested with rc.15 |
| UniFFI | 0.33.0 | 2026-11-25 | Supports edition 2024; Kotlin bindings need JNA 5.12.0 or newer |
| JNA (`@aar`) | 5.19.1 | 2026-06-12 | Maven Central latest |
| `androidx.graphics:graphics-shapes` | 1.0.1 | — | Named in the catalog on 2026-12-03 for the louder look's shapes; the version material3 1.5.0 brings along, so no new library; its manifest declares no component and no permission (read 2026-12-05) |
| lofty | 0.26.0 | 2026-12-05 | MSRV 1.89; from 0.25.5 on 2026-12-08 |
| Symphonia | 0.6.1 | 2026-08-13 | Decoding for the `audio` module (ADR 0002); MPL-2.0, MSRV 1.85; features `aac`, `flac`, `id3v2`, `isomp4`, `mp3`, `ogg`, `vorbis` only; no released Opus decoder; read on 2026-11-29 |
| rubato | 5.1.1 | 2026-12-10 | Resampling for the `audio` module, approved by the owner on 2026-11-29; MIT OR Apache-2.0, MSRV 1.87; default feature `fft_resampler` only; read on 2026-11-29; from 5.1.0 (2026-11-12) on 2026-12-21 (owner) |
| rustfft | 6.4.1 | 2025-09-18 | FFT for the STFT around the separation in `lyrics` (`lyrics-2`; since release 10 for HTD_16k, `lyrics-18`) and, since release 6, for the spectrogram of `quality`'s check of the audio (`core/src/quality/check.rs`); newest on crates.io, MIT OR Apache-2.0, MSRV 1.61; already in `Cargo.lock` through rubato, so no new crate; plain complex FFT chosen over `realfft` (3.5.1, MIT, a wrapper around it) to keep one direct dependency, the cost is negligible next to the network; read on 2026-11-29 |
| Symphonia | 0.6.1 | 2026-08-13 | MSRV 1.85 |
| `ort` (in `core`, for the `models` module) | =2.0.0-rc.15 | 2026-10-19 | Added to `core/Cargo.toml` for `models-1`; MIT OR Apache-2.0, MSRV 1.92; features `load-dynamic`, `std`, `api-24` only (no nnapi, no xnnpack, no download of binaries); `Cargo.lock` adds libloading, ndarray, tracing and their small dependencies; read on 2026-11-29 |
| `serde_json` (in `core`, for `lyrics`' LRCLIB answers) | =1.0.157 | 2026-12-07 | Added to `core/Cargo.toml` for `lyrics-5`, approved by the owner in SPEC-lyrics decision 2; newest on crates.io and already the locked version through UniFFI, so no new crate; MIT OR Apache-2.0, MSRV 1.71; default features; answers are read as `serde_json::Value`, so `serde` with `derive` is not needed as a direct dependency; read on 2026-11-29; raised from 1.0.154 on 2026-12-07 for RUSTSEC-2026-0649 and RUSTSEC-2026-0650 (`cargo deny check advisories`) |
| `onnxruntime-android` (AAR, `com.microsoft.onnxruntime`) | 1.31.1 | 2026-10-26 | Gradle dependency through the version catalog for `models-1`; MIT; only its `arm64-v8a` `libonnxruntime.so` ships (`packaging.jniLibs.excludes`, not `abiFilters`, which Lint's ChromeOsAbiSupport rejects; the Rust target list is arm64 only); newest on Maven Central is 1.32.0, kept at 1.31.1 as above; read on 2026-11-29 |
| ONNX Runtime for Linux x64 (host tests only) | 1.31.1 | 2026-10-26 | The `ai/onnxruntime/native/linux-x64/libonnxruntime.so` inside the official `com.microsoft.onnxruntime:onnxruntime:1.31.1` jar on Maven Central (MIT), fetched by `scripts/onnxruntime.sh` into `~/.cache/tiggidy-taggidy/` and checked against the jar's pinned SHA-256 `854b4fae…b518b62` (Maven Central's own SHA-1 matched); the GitHub release asset `onnxruntime-linux-x64-1.31.1.tgz` named in the plan answered 404 on 2026-11-29 (the repository `microsoft/onnxruntime` as a whole), so it was not used |
| `rusty-chromaprint` (in `core`, for `identify`'s fingerprint) | =0.3.0 | 2024-10-26 | Added for identify-9, SPEC-identify decision 1 (owner, 2026-12-06: the crate if spike identify-1 passes; it passed, `spikes/chromaprint/RESULTS.md`); newest on crates.io; `license = "MIT"` in its `Cargo.toml`, no licence file in the crate or its repository; brings `rubato` 0.16.2 (it asks for `^0.16`; MIT, a second version next to the core's 5.1.0) and uses the core's `rustfft` 6.4.1; read on 2026-12-06 |
| `taktus` (in `core`, for `tempo`) | =0.1.0 | 2026-10-09 | Chosen by the spike tempo-1, used at the pinned version (owner, 2026-12-08, SPEC-tempo); the only release on crates.io, read again on 2026-12-08; Apache-2.0; one file, no dependencies |
| `rustix` (in `core`, for `lyrics`) | =1.1.7 | 2026-12-22 | Direct dependency for lyrics-21, approved by the owner on 2026-12-28 (SPEC-lyrics-speed): a safe call to read and set a thread's CPUs, since the core forbids `unsafe`; features `std` and `thread` only; already in `Cargo.lock` as 1.1.6 through UniFFI's `tempfile`, so no new crate; newest on crates.io, Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT, MSRV 1.65; read on 2026-12-29 |
| rust-android-gradle | 0.11.0 | 2026-11-16 | Requires AGP 9 and Gradle 9.1 or newer |
| Robolectric | 4.18.1 | 2026-11-18 | SDK 37 supported since 4.17; needs Java 21 for it |
| Kover | 0.9.11 | 2026-09-29 | AGP 9 supported since an earlier 0.9 release |
| cargo-llvm-cov | 0.9.4 | 2026-12-06 | MSRV 1.87; from 0.9.3 on 2026-12-08 |
| cargo-deny | 0.22.3 | 2026-12-03 | Added in the scaffold (licence check, ADR 0004); from 0.22.2 on 2026-12-05 (owner) |
| androidx.activity:activity-compose | 1.13.0 | — | Added in the scaffold; newest stable on Google's Maven on 2026-11-28 |
| JUnit | 4.13.2 | — | The framework Android's local tests document |
| WorkManager (`androidx.work`) | 2.12.0 | — | Added for the `library` module with the owner's approval on 2026-11-28; newest stable on Google's Maven that day |
| proptest (dev-dependency) | 1.12.0 | — | Added for the `tags` module's LRC round trip with the owner's approval on 2026-11-29; newest on crates.io that day |
| lofty | 0.26.0 | 2026-12-05 | Tags for the `tags` module (ADR 0002); MIT OR Apache-2.0, MSRV 1.89; several write-corruption fixes in 0.24–0.25.5, so pinned exactly; read on 2026-11-29; from 0.25.5 on 2026-12-08, see below |
| Spotless Gradle plugin | 8.12.0 | 2026-11-21 | Default ktfmt 0.65 |
| ktfmt | 0.65.1 | 2026-11-25 | — |

CI, for the scaffold:

| Component | Version | Pin |
|---|---|---|
| Runner image | ubuntu-26.04 (GA, `ubuntu-latest`) | pinned by name |
| actions/checkout | v7.0.1 | `3d3c42e5aac5ba805825da76410c181273ba90b1` |
| actions/setup-java | v6.3.0 | `d1374f8ac74474200d16ef8ecee22c7ae7a51880` |
| gradle/actions (setup-gradle) | v6.4.1 | `8da46b539cd8fe6ab27ca75128919a18d757604c` |
| actions/upload-artifact | v7.0.2 | `cf430e030ddbb5b0abf93d22962f4752f3646cd9` (released 2026-10-07, the newest on 2026-12-05; uploads the test reports when the checks fail) |
| actions-rust-lang/setup-rust-toolchain | v2.0.1 | `a188e68d0fd2bd36ad51dccb2b07ba6e75105f30` |
| gitleaks | v8.30.1 | by version; the download is checked against the release's own checksums file |

## Checked again

- **2026-12-03, before release 1** (registries and release pages read that day; the full table
  with its sources is in `tasks/todo.md`, "release 1"). Every pinned version is the newest stable
  one except: Kotlin 2.5.0 (released 2026-12-02, one day old; it would also allow Gradle up to
  9.8.1 and AGP up to 9.4.1), Compose BOM 2026.12.00 (2026-12-02; its material3 is still 1.5.0),
  Gradle 9.9.3 and AGP 9.5.3 (outside what Kotlin 2.4.21 and 2.5.0 support), `onnxruntime-android`
  1.32.0 (`ort` has no release after rc.15, which targets 1.31; its telemetry files are the same
  as in 1.31.1) and SDK platform 37.2. Nothing is updated for release 1: the two new ones are a
  day old, the others are held for the reasons above. No advisory in OSV for any pinned version;
  two crates in `Cargo.lock` are marked unmaintained (`basic-toml`, RUSTSEC-2026-0374; `paste`,
  RUSTSEC-2024-0436); the full tier with `cargo deny` is green in CI all the same. Rust 1.100.1 was released on
  2026-11-27, not on 2026-11-25 as the table says.
- **2026-12-05, before release 2** (a Sonnet subagent read Google Maven, Maven Central, the
  Gradle and Rust release channels, crates.io, GitHub releases, the Kotlin compatibility table
  on kotlinlang.org and the SDK repository that day; OSV queried for the direct crates and the
  Maven artifacts). Every pinned version is the newest stable one except: Kotlin 2.5.0
  (2026-12-02; supports Gradle 8.14 to 9.8.1 and AGP 8.8.2 to 9.4.1), Compose BOM 2026.12.00
  (2026-12-02; its material3 is still 1.5.0), Gradle 9.8.x and 9.9.3, AGP 9.5.3,
  `onnxruntime-android` 1.32.0 (no `ort` after rc.15), SDK platform 37.2, `graphics-shapes`
  1.1.0 (the pin follows what material3 1.5.0 brings), cargo-llvm-cov 0.9.3 and cargo-deny
  0.22.3 (both 2026-12-03). Claude proposed to update nothing for release 2; **the owner chose
  on 2026-12-05 to take Kotlin 2.5.0, cargo-llvm-cov 0.9.3 and cargo-deny 0.22.3 now**, as
  their own commit with a green full run. Gradle 9.7.1 and AGP 9.3.3 stay (both inside Kotlin
  2.5.0's range); the others are held for the reasons above. Kotlin's table had named Gradle
  9.7.0 and AGP 9.3.1 as the newest that Kotlin 2.4.21 was tested with; the pinned Gradle 9.7.1
  and AGP 9.3.3 were patch releases above that, which the table allows with possible warnings.
  No advisory in OSV for a pinned version; `cargo deny` (the full tier in CI) covers the whole
  `Cargo.lock`.
- **2026-12-08, before release 3** (crates.io, Google Maven, Maven Central, the Gradle and Rust
  release channels and GitHub releases read that day). Newer than the pinned ones: those held on
  2026-12-05 (Compose BOM 2026.12.00, Gradle 9.9.3, AGP 9.5.3, `onnxruntime-android` 1.32.0 with no
  `ort` after rc.15, `graphics-shapes` 1.1.0), and new since then `lofty` 0.26.0 (2026-12-05) and
  cargo-llvm-cov 0.9.4 (2026-12-06). Claude's proposal: update nothing for release 3. `lofty` writes the
  owner's files; 0.26.0 is three days old and changes how ID3v2, Vorbis comments and MP4 are read
  and written, so the checks over real files would have to be made again. It belongs at the start
  of the work after release 3, with those checks. What speaks for it: it ends an endless loop on
  damaged raw AAC files; until then such a song is left alone after three attempts
  (SPEC-pipeline, "One song never stops the others"). `serde_json` went to 1.0.157 on 2026-12-07 for
  two advisories (f397b7c). `cargo deny check` is clean (advisories, licences, bans, sources).
  **Decided by the owner on 2026-12-08:** as proposed.
- **2026-12-08, `lofty` 0.26.0 for release 4.** Every write of the app was made in memory with both
  versions over 2,161 files (1,800 of the owner's, the rest test files of Rust crates). Where the
  results differ, only the order of the fields does, and every audio stream is the same: `lofty` no
  longer shuffles the other fields when it takes one out. Three things in the code changed with it:
  - `VorbisComments::remove` takes only the exact case since 0.26.0 (not in its changelog), so a
    `bpm` would have stayed beside the new `BPM`. The app takes out every case itself
    (`remove_comments`).
  - Lyrics3 tags are read now. Their lyrics do not count (SPEC-tags).
  - The app's own way around the link addresses (`WXXX`) is gone: `lofty` writes them right.
- **2026-12-08, before release 4** (Google Maven, Maven Central, the Gradle plugin portal, the Gradle and
  Rust release channels, crates.io and the actions' GitHub releases read that day). Taken: the Compose BOM
  2026.12.00 (Compose 1.13.1, a patch release: one fix in foundation, material3 unchanged; the merged
  manifest is the same as before) and cargo-llvm-cov 0.9.4. Held as before: Gradle 9.9.3 and AGP 9.5.3
  (outside Kotlin 2.5.0's range), `onnxruntime-android` 1.32.0 (no `ort` after rc.15),
  `graphics-shapes` 1.1.0. Everything else is the newest stable release. No open security alert in the
  repository, `cargo deny` green.
- **2026-12-11, before release 5** (crates.io, Google Maven, Maven Central, services.gradle.org, the Rust release
  channel, Adoptium and the actions' GitHub releases read that day, by a Sonnet subagent). Nothing taken (owner:
  hold for the release, then perhaps move up). Held: Gradle 9.9.4 and AGP 9.5.3 (outside Kotlin 2.5.0's range;
  9.8.2 would be inside), `onnxruntime-android` and the host's ONNX Runtime 1.32.0 (no `ort` after rc.15),
  `graphics-shapes` 1.1.0, and `rubato` 5.1.1 (2026-12-10, a patch; its changelog not reachable that day, and a
  change of the resampler moves what the models hear). Everything else is the newest stable release. No open
  Dependabot alert; the code-scanning alerts were not readable with the token's scopes.
- **2026-12-15, before release 6.** Every pinned version is the newest stable one except these, all held: Gradle
  9.7.1 (9.8.2 and 9.9.4 exist; Kotlin 2.5.0's documented range ends at 9.8.1), AGP 9.3.3 (9.5.3 exists; Kotlin
  2.5.0's documented maximum is 9.4.1), ONNX Runtime 1.31.1 (1.32.0 exists; `ort` 2.0.0-rc.15 is still the newest
  `ort`), `rubato` 5.1.0 (5.1.1 of 2026-12-10, a patch), `graphics-shapes` 1.0.1 (follows material3 1.5.0) and
  `gradle/actions` v6.4.1 (v6.5.0 of 2026-12-11). No RustSec advisory and no yanked crate (`cargo deny check
  advisories` ok; serde 1.0.229 was yanked and replaced in 32d7347). Advisories for the items that are not
  crates and for the Android SDK, NDK and build-tools were not checked that day.
- **2026-12-21, before release 7: `rubato` 5.1.1 and Gradle 9.8.2** (owner, 2026-12-21: the version updates are made
  before release 7; each is its own commit). `rubato` 5.1.1 (2026-12-10, MSRV 1.87, not yanked) changes only
  documentation: the GitHub release notes name a fix of the `chunk_size` documentation of the `Async`
  constructors and a clarified `process_into_buffer` (PR 149) and release housekeeping (PR 150), and a diff of the
  crates' sources shows only comments in `asynchro.rs` and `lib.rs`. Nothing else in `Cargo.lock` moved. `hear_songs`
  over 60 of the owner's songs (`spikes/genre-mood/work/app-list.tsv`) gave the same 56 mood and the same style
  numbers with 5.1.0 and 5.1.1 (every number, to the six decimals the example prints), and `cargo deny check` is
  clean. Gradle 9.8.2 (2026-10-19; the one fix over 9.8.1 is a false "graph wasn't stable enough" warning with a
  virtual platform; 9.8.1 had closed three high-rated security advisories) is the patch release above the
  maximum 9.8.1 in Kotlin 2.5.0's table (8.14 to 9.8.1) and far above the minimum 9.5.0 of AGP 9.3, which names no
  maximum; the page says newer versions work with possible warnings. Wrapper properties: URL and SHA-256 from
  gradle.org's checksum page. Held as before: Gradle 9.9.4 and AGP 9.5.3 (outside Kotlin 2.5.0's range), ONNX
  Runtime 1.32.0 (no `ort` after rc.15). Sources, read on 2026-12-21: <https://crates.io/api/v1/crates/rubato/5.1.1>,
  <https://github.com/HEnquist/rubato/releases>, <https://kotlinlang.org/docs/gradle-configure-project.html>,
  <https://developer.android.com/build/releases/agp-9-3-0-release-notes>,
  <https://docs.gradle.org/9.8.2/release-notes.html>, <https://services.gradle.org/versions/all>,
  <https://downloads.gradle.org/distributions/gradle-9.8.2-bin.zip.sha256>, <https://gradle.org/release-checksums/>.

- **2026-12-28, before release 8** (crates.io, Maven Central, services.gradle.org and the Rust release channel, read
  that day). Nothing is updated; newer versions exist for these, all held: Rust 1.101.0 (released 2026-12-22; pinned
  1.100.1), `rubato` 5.2.0 (released the same day; pinned 5.1.1), Gradle 9.9.4 (outside Kotlin 2.5.0's range), ONNX
  Runtime 1.32.0 (no `ort` after rc.15). The release's code was tried on the phone with the pinned versions, and an
  update of the compiler or of the resampling now would come after those tries. The other crates, Kover, Spotless and
  JNA are the newest stable ones; for Kotlin, Robolectric and the coroutines Maven names only pre-releases as newest.
  **Not checked:** AGP, Compose and the other AndroidX libraries, the SDK, NDK and build tools (Google's hosts could not
  be reached from that machine) and the GitHub Actions. No open Dependabot alert.
  Release 9 follows on the same day with the same versions; it adds no library to the app.
  Release 10 is prepared on the same day with the same versions and adds the crate `ebur128` 0.1.11; if it is released on a later
  day, the versions are checked again first.
- **2026-12-29, before release 10** (crates.io, Maven Central, services.gradle.org and the Rust release channel, read that day).
  Nothing is updated; the same newer versions as the day before exist and stay held for the same reasons (Rust 1.101.0,
  `rubato` 5.2.0, Gradle 9.9.4, ONNX Runtime 1.32.0). **Not checked:** what lies on Google's hosts, ktfmt, the coroutines, Spotless
  and the GitHub Actions. No open Dependabot alert.
- **2026-12-29, for release 11** (the same sources, read again in the afternoon; also Robolectric, Kover, JNA and Spotless on Maven
  Central). Nothing is updated; Rust 1.101.0, `rubato` 5.2.0, Gradle 9.9.4 and ONNX Runtime 1.32.0 stay held for the same reasons, and
  Kotlin 2.5.20 and Robolectric 4.19 are betas. Release 11 adds no library. **Not checked:** what lies on Google's hosts, ktfmt after
  0.64 and the GitHub Actions. No open Dependabot alert. If it is released on a later day, the versions are checked again first.
- **2026-12-29, for release 12** (crates.io, Rust, Gradle and Maven Central, read once more that evening). Nothing is updated, for the same reasons
  as in release 11. Release 12 adds no library, only the font file of Nunito. **Not checked:** ONNX Runtime on Maven Central, which gave no
  answer, what lies on Google's hosts and the GitHub Actions. No open Dependabot alert. Checked again if it is released on a later day.
- **2026-12-30, for release 13** (crates.io, Rust, Gradle, Maven Central and the Gradle plugin portal, read that afternoon). Nothing is updated; Rust 1.101.0, `rubato` 5.2.0,
  Gradle 9.9.4 and ONNX Runtime 1.32.0 stay held for the same reasons, and what was tried on the phone was built with the pinned versions. Kotlin 2.5.20 and Robolectric 4.19 are betas.
  Release 13 adds no library. **Not checked:** what lies on Google's hosts (AGP, Compose, the AndroidX libraries, the SDK and NDK), ktfmt and the GitHub Actions. No open Dependabot alert.
- **2026-12-31, for release 15** (crates.io, the Rust release channel, services.gradle.org and Maven Central, read that afternoon). Nothing is updated; Rust 1.101.0, `rubato` 5.2.0,
  Gradle 9.9.4 and ONNX Runtime 1.32.0 stay held for the same reasons. New since the day before: `serde_json` 1.0.158 (pinned 1.0.157), held because the release was tried on the phone with
  the pinned version. The other crates, JNA and Spotless are the newest. Release 15 adds no library. **Not checked:** Kotlin, Robolectric and Kover, for which Maven
  Central gave no answer, what lies on Google's hosts, ktfmt and the GitHub Actions. No open Dependabot alert. Checked again if it is released on a later day.
- **2027-01-01, for release 16** (crates.io, the Rust release channel, services.gradle.org and Maven Central). Nothing is updated, and nothing came out since the day before; Rust 1.101.0,
  `rubato` 5.2.0, `serde_json` 1.0.158, Gradle 9.9.4 and ONNX Runtime 1.32.0 stay held for the same reasons, because the parts of the release were tried on the phone with the pinned versions. Kotlin
  2.5.20 and Robolectric 4.19 are betas. Release 16 adds no library. **Not checked:** what lies on Google's hosts and the GitHub Actions. No open Dependabot alert.
- **2027-01-02, for release 16.1** (crates.io, the Rust release channel, services.gradle.org and Maven Central). Nothing is updated. New since the day before: Robolectric 4.19 (pinned 4.18.1), held because it came
  out the day before the release. Rust 1.101.0, `rubato` 5.2.0, `serde_json` 1.0.158, Gradle 9.9.4 and ONNX Runtime 1.32.0 stay held for the same reasons. Release 16.1 adds no library. **Not checked:** what lies on
  Google's hosts, Spotless, ktfmt and the GitHub Actions. No open Dependabot alert.

## Consequences

- Each version is pinned in the file its tool reads: `gradle/wrapper/gradle-wrapper.properties`
  (with the distribution's SHA-256), the version catalog `gradle/libs.versions.toml`,
  `rust-toolchain.toml`, `Cargo.toml` with `Cargo.lock`, and `ndkVersion` in the app's build file.
- `ort` is pinned with `=`; ONNX Runtime stays at 1.31.1 until a spike shows 1.32 or newer working
  with the `ort` version in use.
- Moving to AGP 9.5 or a newer Gradle waits until Kotlin's table covers it (or a newer Kotlin
  does); that update is its own commit.
- Not confirmed and settled by the first green `scripts/check.sh` run: Kover with AGP 9.3 and
  Kotlin 2.4; ktfmt 0.65.1 inside Spotless 8.12.0.
- The local toolchain needs a JDK 21, the Android SDK (platform 37, Build Tools 36.0.0) and the
  Rust host target for the Kotlin tests, in addition to what the spikes set up.
- Versions are checked again before every release (principle *Runtime versions*).

## Sources

All read on 2026-11-28; those marked * were checked a second time the same day.

- Kotlin, compatibility table: <https://kotlinlang.org/docs/gradle-configure-project.html>*
- Kotlin releases: <https://api.github.com/repos/JetBrains/kotlin/releases/latest>
- Compose compiler plugin 2.4.21:
  <https://repo1.maven.org/maven2/org/jetbrains/kotlin/plugin/compose/org.jetbrains.kotlin.plugin.compose.gradle.plugin/2.4.21/>
- AGP versions: <https://dl.google.com/android/maven2/com/android/tools/build/gradle/maven-metadata.xml>*;
  release notes: <https://developer.android.com/build/releases/agp-9-3-0-release-notes>*,
  <https://developer.android.com/build/releases/agp-9-5-0-release-notes>*
- Built-in Kotlin in AGP: <https://developer.android.com/build/migrate-to-built-in-kotlin>
- Gradle: <https://services.gradle.org/versions/current>*, <https://services.gradle.org/versions/all>*,
  <https://docs.gradle.org/current/userguide/compatibility.html>
- Compose BOM mapping: <https://developer.android.com/jetpack/compose/bom/bom-mapping>
- Android SDK repository: <https://dl.google.com/android/repository/repository2-3.xml>; API levels:
  <https://developer.android.com/guide/topics/manifest/uses-sdk-element>
- NDK releases: <https://api.github.com/repos/android/ndk/releases>
- Rust: <https://static.rust-lang.org/dist/channel-rust-stable.toml>*
- crates.io: <https://crates.io/api/v1/crates/ort/versions>, `uniffi`, `symphonia`, `lofty`,
  `cargo-llvm-cov` (same pattern)
- `ort` and ONNX Runtime: <https://ort.pyke.io/misc/version-mapping>,
  <https://raw.githubusercontent.com/pykeio/ort/v2.0.0-rc.15/ort-sys/Cargo.toml>*,
  <https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/>
- UniFFI: <https://raw.githubusercontent.com/mozilla/uniffi-rs/v0.33.0/CHANGELOG.md>,
  <https://raw.githubusercontent.com/mozilla/uniffi-rs/v0.33.0/docs/manual/src/kotlin/gradle.md>
- JNA: <https://repo1.maven.org/maven2/net/java/dev/jna/jna/maven-metadata.xml>
- rust-android-gradle: <https://api.github.com/repos/mozilla/rust-android-gradle/releases>
- Robolectric: <https://api.github.com/repos/robolectric/robolectric/releases>,
  <https://raw.githubusercontent.com/robolectric/robolectric/robolectric-4.18.1/robolectric/src/main/java/org/robolectric/plugins/DefaultSdkProvider.java>
- Kover: <https://raw.githubusercontent.com/Kotlin/kotlinx-kover/v0.9.11/CHANGELOG.md>
- Spotless: <https://plugins.gradle.org/m2/com/diffplug/spotless/spotless-plugin-gradle/maven-metadata.xml>;
  ktfmt: <https://api.github.com/repos/facebook/ktfmt/releases>
- Runner images: <https://raw.githubusercontent.com/actions/runner-images/main/README.md>
- Action pins: GitHub API `repos/{actions/checkout, actions/setup-java, gradle/actions,
  actions-rust-lang/setup-rust-toolchain, gitleaks/gitleaks}/releases`
