# Constraints

Last reviewed: 2026-12-05 by the project owner (the coverage numbers, ADR 0010 and ADR 0011); first set on 2026-11-28 (Day 1).

Applies to the Rust core (`core/`), the Android app (`app/`) and the scripts (`scripts/`). The
spikes under `spikes/` are finished experiments: the floor applies to them, the numbered rules do
not.

## Floor (always enforced, no setup required)

- No new suppression comments: Rust `#[allow(…)]`, `#[expect(…)]`, `#[rustfmt::skip]`, `coverage(off)`; Kotlin and Android `@Suppress(…)`, `@SuppressLint(…)`, `@SuppressWarnings(…)`, `tools:ignore=`, `// noinspection`, coverage-exclusion annotations, `abortOnError = false`, `warningsAsErrors = false`, `ignoreFailures = true`; Python `# noqa`, `# type: ignore`, `# pragma: no cover`; `gitleaks:allow` anywhere
- No unimplemented stubs: Rust `todo!()`, `unimplemented!()`; Kotlin `TODO(…)`, `NotImplementedError`, an empty `catch`; Python `raise NotImplementedError`, `except …: pass`; a `TODO` or `FIXME` comment
- No skipped or deleted tests without a reason in the commit message: Rust `#[ignore]`; JUnit `@Ignore`, `@Disabled`, `assume…(…)`; Python `unittest.skip…`, `skipTest(…)`; a deleted test file or an assertion removed from a test that stays
- No secrets in source: tokens and keys only come from the environment or the platform's credential store
- No build output or large binaries in git: build directories, `*.apk`, `*.aab`, `*.aar`, `*.so`, keystores (`*.jks`, `*.keystore`, `*.p12`), audio files and model weights (`*.onnx`, `*.ort`, `*.safetensors`) are in `.gitignore`
- This file does not get weakened to make a change pass

Checked by `python3 scripts/floor_guard.py` (diff-based, exit 0 clean / 1 violation / 2 guard could not run), ported from the reference in `agent-skills/constraint-driven-development/references/floor-guard.md` by way of Stickler's port. The reason for a deleted test file is a line in the commit message, one per file: `Test-deleted: <path> - <reason>`. The pre-commit check runs before the message exists, so `.githooks/commit-msg` checks deleted test files against it, and CI against the messages of the pushed commits (owner, 2026-11-30). Tests removed from a test file that stays (the file loses assertions on balance) pass the same way, one line per file: `Tests-removed: <path> - <reason>` (owner, 2026-12-02). A new row in *Exceptions* passes the same way, only after the owner agreed to it in the session: one line per row, `Exception-approved: <ID> - <the owner's decision and date>` (owner, 2026-12-01).

## Enforced with numbers

| Dimension | Rule | Checked by | Runs at |
|-----------|------|-----------|---------|
| Lint | Zero errors and zero warnings | `cargo clippy --workspace --all-targets --all-features -- -D warnings`; `./gradlew :app:lintDebug` (warnings are errors); Kotlin compiler warnings are errors | fast (clippy), task, full |
| Format | Zero files needing reformat | `cargo fmt --all --check`; `./gradlew spotlessCheck` (ktfmt, Kotlin style) | fast, task, full |
| Floor | Zero floor violations in the diff | `python3 scripts/floor_guard.py` (CI: `--base` = the state before the push) | fast, task, full |
| Tests | All tests pass | `cargo llvm-cov` (runs `cargo test`); `./gradlew :app:testDebugUnitTest` (JUnit 4, Robolectric); `python3 -m unittest discover -s scripts/tests` | task, full |
| Rust coverage | Line coverage of `core/` >= 85 % | `cargo llvm-cov --workspace --fail-under-lines 85` | task, full |
| Kotlin coverage | Line coverage of `app/` >= 85 % (generated code excluded, see below) | `./gradlew :app:koverVerifyDebug` (Kover `minBound(85)`) | task, full |
| Licences | Every Rust dependency under a licence from the allow list in `deny.toml` (compatible with GPL-3.0-or-later) | `cargo deny check licenses bans sources` | task, full |
| Licence texts | `app/src/main/assets/licences/` names every library in the app with its version, licence and text | `./gradlew :app:runtimeLibraries`, then `python3 scripts/licences.py --check` | task, full |
| Advisories | No known advisory or yanked crate among the Rust dependencies | `cargo deny check advisories` | full |
| Advisories of the Android libraries | No known vulnerability among the libraries in the release build | `./gradlew :app:runtimeLibraries`, then `python3 scripts/advisories.py` (asks osv.dev) | full |
| Checksums | Every file Gradle downloads has the SHA-256 in `gradle/verification-metadata.xml` | Gradle itself, in every build | fast, task, full |
| Version | The version is `<major>.<minor>` and the same everywhere it appears (Cargo: `<major>.<minor>.0`); `versionCode` is `major * 1000 + minor`, up to 11.0 the major number plus one (ADR 0014) | `core/tests/version.rs`, `app/src/test/…/VersionTest.kt` | task, full |
| Release build | The release APK builds with R8 and still names every function the Rust core is reached through, and JNA (ADR 0009) | `./gradlew :app:assembleRelease`; `python3 scripts/release_keeps.py` | full |
| Secrets | No secrets anywhere in the git history | `gitleaks git . --redact --no-banner` | full (CI) |

Reasons:
- **Rust coverage 85 %** (2026-12-05, ADR 0010): the owner's number, lowered from the 95 % of ADR 0006 after the first mutation run of the core: line coverage stays as a net against a module without tests, and the mutation run shows what the tests check (below, "Measured, not yet enforced").
- **Kotlin coverage 85 %** (2026-12-05, ADR 0011): the owner's number, lowered from the 95 % of ADR 0006 like Rust's: most of the app is interface code, where the last points of coverage ask for tests that only run lines. Excluded from Kotlin coverage, and only these: the bindings `uniffi-bindgen` generates (`ng.tshia.tiggidytaggidy.core`), because the code behind them is the Rust core and is measured there, and `BuildConfig`, which the Android build generates. Anything else that cannot be tested without a device sits behind a thin layer and is added here with its reason, never excluded silently.
- **Android Lint version checks off** (2026-11-28, ADR 0003): `AndroidGradlePluginVersion`, `GradleDependency` and `NewerVersionAvailable` are disabled in `app/build.gradle.kts`. Versions are chosen as the newest that every core dependency supports, not simply the newest (Gradle 9.7.1 and AGP 9.3.3 on purpose), and are checked again before every release.
- **`linker_messages` allowed** (2026-11-28) in `core/Cargo.toml`: rust-android-gradle's Android linker call echoes its full command line, which rustc reports as a multi-kilobyte warning per target; it carries no diagnostic.
- **Violations block:** `.githooks/pre-commit` runs `scripts/check.sh task`; a red check prevents the commit. CI runs `scripts/check.sh full` on every push and pull request, its three parts (`core`, `tests`, `build`) side by side. A push to a branch whose open pull request can be merged runs the floor guard and the secrets scan; the full tier for that commit is the pull request's own run. A newer push to a branch or pull request ends the older run, never on `main` or for a tag.
- **Time budget:** `fast` < 30 s, `task` < 4 min.

## Measured, not yet enforced

| Metric | Today | Direction |
|--------|-------|-----------|
| Mutants of the Rust core that the tests catch (cargo-mutants, by hand: ADR 0010) | 97.1 % (955 of the 984 that build, 2026-12-05) | must not fall; measured only when the owner asks for a run (owner, 2026-12-07; before: before every release) |

## Exceptions

| ID | Rule | Path | Reason | Owner | Expires |
|----|------|------|--------|-------|---------|
| E1 | No `unsafe` (`unsafe_code = "forbid"` in `core/Cargo.toml`) | `core/fd/` (its own crate; `tiggidy-core` keeps `forbid`) | Stock Android 17 refuses to reopen `/proc/self/fd/<n>` (`spikes/proc-fd/RESULTS.md`), so the core duplicates the descriptor Kotlin keeps open: one `unsafe` call, `BorrowedFd::borrow_raw`, with a `SAFETY` comment (SPEC-tags decision 1) | owner, 2026-12-01 | 2027-12-01 (renewed or removed then) |
