# ADR 0006: Application id, minimum Android version, signing key, coverage threshold

- Status: accepted; the coverage number is 85 % since
  [ADR 0010](0010-rust-coverage-and-mutation.md) (Rust) and
  [ADR 0011](0011-kotlin-coverage.md) (Kotlin); the signing key also lies at GitHub since
  [ADR 0013](0013-release-by-tag.md)
- Date: 2026-11-28
- Decided by: owner

## Context

The stack from ADR 0002 adds four decisions that `lets-a-go` must not take silently: the
application id, the minimum Android version, the signing key, and the coverage threshold.

Facts read on 2026-11-28:

- An Android application id cannot change without the app becoming a new app; it is also what
  Google's developer verification would register (ADR 0001). Segments are letters, digits and
  underscores; no hyphens.
- `MANAGE_MEDIA` (modify media files without a confirmation per request) was added in API 31.
  `READ_MEDIA_AUDIO` was added in API 33; from then on, apps targeting 33 or higher use it instead of
  `READ_EXTERNAL_STORAGE` for audio.
- `onnxruntime-android` 1.31.1 declares `minSdkVersion` 24. Compose moved its default minimum to
  API 23. UniFFI 0.33 needs `java_8_compatible` below API 28.
- The accurate chain needs 2.2 to 4.4 GB of memory for separation
  (`spikes/alignment-phone/RESULTS.md`).
- Android updates an app only with the same signing certificate (ADR 0001).
- The default of `constraint-driven-development` is: changed lines at least 80 % covered, and the
  project's coverage must not fall.

## Options

As put to the owner, recommendation first in each group.

**Application id:** `ng.tshia.tiggidytaggidy` (the owner's domain, as Stickler's
`ng.tshia.Stickler`, lower case as usual on Android); `ng.tshia.TiggidyTaggidy`;
`io.github.niklastshiang.tiggidytaggidy`.

**Minimum Android version:** API 33, Android 13 (one permission path with `READ_MEDIA_AUDIO`,
`MANAGE_MEDIA` available, no Java 8 mode for UniFFI; phones with enough memory for the models run
13 or newer); API 31, Android 12 (lowest with `MANAGE_MEDIA`, needs the old read permission as
well); API 36 or 37 (newest devices only, hardly simpler).

**Signing key:** created by the owner during the scaffold with `keytool` from JDK 21 (PKCS12,
RSA 4096, valid 30 years), stored outside the repository with a backup, and used from the first
test build on the owner's phone; or created only for the first public release, with debug-signed
builds before and one reinstall at the switch.

**Coverage threshold:** changed lines at least 80 % covered and project coverage must not fall,
for Rust (cargo-llvm-cov) and Kotlin (Kover) separately; or another number.

## Decision

"Alles wie empfohlen, nur d) mit 95 %":

- Application id: `ng.tshia.tiggidytaggidy`.
- `minSdk` 33 (Android 13); `compileSdk` and `targetSdk` 37 (ADR 0003). *Superseded by ADR 0008
  (2026-11-29): `minSdk` 36.*
- Signing key: created by the owner during the scaffold (PKCS12, RSA 4096, 30 years), kept outside
  the repository with a backup, used from the first test build on.
- Coverage: **95 %**. Asked afterwards how to measure it (changed lines with a diff-coverage script
  and a baseline, or the whole project as in Stickler), the owner chose the whole project: line
  coverage of the Rust core and of the Kotlin code each at least 95 %, enforced by the tools' own
  thresholds (`cargo llvm-cov --fail-under-lines`, Kover `minBound`).

## Consequences

- The application id and the Kotlin package root are `ng.tshia.tiggidytaggidy`.
- No code path for `READ_EXTERNAL_STORAGE`; the app asks for `READ_MEDIA_AUDIO` and, once,
  `MANAGE_MEDIA`. Whether `MANAGE_MEDIA` is asked for is still open from the evaluation and goes
  into the spec.
- UniFFI's Kotlin bindings run without `java_8_compatible`.
- Found during the scaffold: Android rejects `versionCode` 0, but Day 1 is release 0 (principle
  *Release numbering*). `versionName` is the release number; `versionCode` is the release number
  plus one, so it stays positive and grows by one with every release. The tests check both.
  Confirmed by the owner on 2026-11-28 ("Ja, beides in Ordnung").
- The owner runs `keytool` himself (as a `!` command), so the password never passes through
  Claude (principle *Secrets*). The keystore path and the names of the secrets go into
  `CLAUDE.md` under *Secrets*; the values never do. CI gets the key only as a GitHub secret when
  the release workflow is built. Losing the key means a new application id: the backup is the
  owner's task.
- Checked on 2026-11-28 after the owner created the key: debug and release APKs are signed with
  it (`apksigner verify`: signer `CN=Tiggidy Taggidy`). They carry signature scheme v3 only,
  although `enableV1Signing` and `enableV2Signing` are set: with `minSdk` 33 the build leaves out
  v1 and v2, since every supported device verifies v3 (supported from Android 9, API 28). ADR
  0001's "v1, v2 and v3" is therefore met by v3 alone for this app.
- Checked again on 2026-12-03 on the APK of release 1: the signer reads `CN=Tiggidy-Taggidy`
  (with the hyphen; the line above gives it with a space), and the certificate's SHA-256 digest
  is `af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`. It is public, every
  APK carries it; the release checklist compares it at every release.
- 95 % of the whole project is a high bar. Interface code (Compose) needs Robolectric or Compose tests
  to reach it; code that cannot be tested without a device (for example, the model run on the
  phone) has to sit behind a thin layer, and anything excluded from coverage is listed in
  `CONSTRAINTS.md` with its reason, never excluded silently.
- `CONSTRAINTS.md` records both numbers; the floor guard rejects a lowered threshold.

## Sources

All read on 2026-11-28.

- Android `Manifest.permission` (`MANAGE_MEDIA`, `READ_MEDIA_AUDIO`):
  <https://developer.android.com/reference/android/Manifest.permission>
- Android `MediaStore`: <https://developer.android.com/reference/android/provider/MediaStore>
- Compose Foundation release notes (default minSdk 23):
  <https://developer.android.com/jetpack/androidx/releases/compose-foundation>
- `onnxruntime-android` 1.31.1 AAR manifest:
  <https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.31.1/>
- UniFFI 0.33.0 changelog: <https://raw.githubusercontent.com/mozilla/uniffi-rs/v0.33.0/CHANGELOG.md>
- Android app signing: <https://developer.android.com/studio/publish/app-signing>
- `constraint-driven-development` skill (agent-skills plugin), default coverage row.
- Stickler's app id: `~/Projekte/Coding/stickler` (`ng.tshia.Stickler`).
- `spikes/alignment-phone/RESULTS.md` in this repository.
