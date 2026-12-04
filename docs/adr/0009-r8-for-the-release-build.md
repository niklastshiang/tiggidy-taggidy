# ADR 0009: R8 for the release build

- Status: accepted
- Date: 2026-12-04
- Decided by: owner (R8 on); Claude (names stay), for the owner to confirm

## Context

The owner saw the app stutter when going back and while loading (2026-12-04). Measured on the
Pixel 6 (`tasks/todo.md`, "Jank when a song opens"): most of it was the debug build, which runs
interpreted, and one date format worked out at every composition. What stayed is the release
build itself: it was built without R8 (`isMinifyEnabled = false`), so Compose's code reached the
phone as written, not inlined and not optimised. Android's guidance for Compose has "Build in
Release Mode with R8" among its key points: "You should also enable optimizing and shrinking
with the R8 compiler to ensure a performant and efficient release build"
(https://developer.android.com/develop/ui/compose/performance, read on 2026-12-04).

R8 removes and renames what it does not see used. The Rust core is reached in ways it cannot
see: JNA binds the `external fun`s of the generated UniFFI bindings to the core by name, reads
the fields of structures by name and is called back from native code. Read on 2026-12-04:

- JNA's FAQ, "JNA on Android", gives keep rules for ProGuard
  (https://github.com/java-native-access/jna/blob/master/www/FrequentlyAskedQuestions.md). The
  AAR in use (5.19.1) carries no rules of its own (its contents listed).
- UniFFI's Kotlin pages (gradle, configuration, lifetimes at
  https://mozilla.github.io/uniffi-rs/latest/kotlin/) say nothing about R8 or ProGuard.

## Options

- **R8 on, names kept** (chosen): `isMinifyEnabled = true` with `proguard-android-optimize.txt`
  and `-dontobfuscate`. The optimisation is what the frames need; names as written keep a stack
  trace from a phone readable without a mapping file, and the code is public anyway. Costs a
  little size against renaming.
- **R8 on, names shortened:** the default. Every release would need its mapping file kept to
  read a crash.
- **R8 off:** as before; no rules to get wrong, the slowest build.

## Decision

Owner, 2026-12-04, asked "R8 für den Release-Build einschalten?": "ja". The release build is
minified with R8's optimising defaults. Names are not obfuscated (Claude's choice, open to the
owner). Resources nothing refers to are removed as well (`isShrinkResources = true`): Lint's
`NotShrinkingResources` makes it an error to minify without, and Lint's warnings are errors
(CONSTRAINTS.md). The debug build stays as it is.

## Consequences

- `app/proguard-rules.pro`: JNA's rules from its FAQ, widened to its subpackages, and the whole
  generated package `ng.tshia.tiggidytaggidy.core`.
- A keep rule that stops holding shows only on a phone, as a crash at the first call into the
  core. `scripts/release_keeps.py` reads the release APK's dex files instead and fails when a
  function of the bindings or a class of JNA is gone; it runs in the full tier after
  `assembleRelease` (CONSTRAINTS.md, *Release build*). Seen red on a build without the core's
  rule: 57 functions named.
- The release APK went from 66.5 MB to 42.1 MB; its dex is 3.1 MB now.
- Before a release, the release build is the one walked through on the phone: a song found,
  looked up, aligned and written (first done on 2026-12-04, `tasks/todo.md`).
- `scripts/run.sh` keeps installing the debug build (owner, 2026-12-04: "braucht es nicht").
  Smoothness is judged on a release build only.
