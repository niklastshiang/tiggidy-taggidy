# Implementation Plan: library

Source spec: `SPEC-library.md` (approved 2026-11-28). Module `library` of `CAPABILITY-MAP.md`.
Tasks are in `tasks/todo.md`, named `library-N`.

## Overview

`library` gives the app its contact with shared storage: it finds songs in `Music/` and
`Download/` (the existing library once, then new ones), opens them for reading, writes tags and
`.lrc` files back, owns the one-time setup of four permissions, and runs the background job. The
biggest unknown comes first: whether Android 17 on GrapheneOS lets a background job write without
a dialog (ADR 0007). Everything after the spike is built in vertical slices, each ending with
something visible on the phone or in a test.

## Architecture Decisions

- **Spike first, as its own Gradle build** in `spikes/background-write/`, using the root version
  catalog and wrapper (`./gradlew -p spikes/background-write …`). It stays out of the app, its
  coverage and `check.sh`, and is kept afterwards like the Day 1 spikes.
- **Decisions in plain Kotlin, Android in thin adapters** (spec, Code Style): scope rules, queue
  order, the skip rule, `.lrc` placement and the permission state are pure functions with JVM
  tests; MediaStore, WorkManager, the service and notifications are adapters around them, tested
  with Robolectric where its shadows reach.
- **The queue lives in SQLite** through Android's own `SQLiteOpenHelper` (no new dependency): one
  table of songs with their origin (new or backlog), state and generation. It survives restarts and
  gives "new before backlog" by ordering.
- **WorkManager** (`androidx.work:work-runtime-ktx`) for the content-URI trigger and the
  constraints "charging" and "unmetered"; it needs the owner's approval as a new dependency (spec,
  *Ask first*). Its version: the newest stable on Google's Maven that day.
- **`pipeline` does not exist yet.** The worker hands songs to an interface (`SongSink`) with a fake
  in the tests; `pipeline` implements it later.
- **Tag editing stays in Rust** (`tags` module, later). Until then the write path is exercised with
  a test edit that changes one known byte range of a test file, so `library` can be finished and
  measured on its own.

## Task List

### Phase 1: The open question
- [ ] library-1: Spike on the owner's phone: background write, `.lrc` creation, trigger, service

### Checkpoint: Spike
- [ ] `spikes/background-write/RESULTS.md` answers the spike's questions with measurements
- [ ] SPEC-library and ADR 0007 updated to the result (background write or notification tap)
- [ ] Review with the owner before Phase 2

### Phase 2: Finding songs
- [ ] library-2: Scope rules and the `Song` model
- [ ] library-3: The queue (SQLite): backlog once, then new songs by generation
- [ ] library-4: Reading the media index into the queue (MediaStore adapter)

### Checkpoint: Finding songs
- [ ] `scripts/check.sh task` green, Kotlin coverage ≥ 95 %
- [ ] On the phone: a debug screen lists the queued songs from `Music/` and `Download/`

### Phase 3: Setup and the job
- [ ] library-5: Permission state and the setup screen
- [ ] library-6: The background job (WorkManager trigger, constraints, hand-over to `SongSink`)
- [ ] library-7: The foreground service with progress, timeout and pause

### Checkpoint: Setup and the job
- [ ] `scripts/check.sh task` green
- [ ] On the phone: after the setup, a new song in `Download/` reaches the fake sink while charging
      on Wi-Fi; unplugging pauses the work

### Phase 4: Writing back
- [ ] library-8: Opening for reading and writing tags in a batch (with the skip rule)
- [ ] library-9: Creating and updating `.lrc` files
- [ ] library-10: Background write or notification tap, by the spike's result; a missing permission
      pauses the job with a notice

### Checkpoint: Complete
- [ ] Every success criterion of SPEC-library checked on the owner's phone (manual check in
      library-10)
- [ ] `scripts/check.sh task` green, CI green
- [ ] Review with the owner

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| The write request is blocked from the background on Android 17 / GrapheneOS | High | The spike settles it first; the notification-tap fallback is designed in ADR 0007 |
| The job may not start a `mediaProcessing` service from the background | High | Measured in the spike; else the service is started when the app is opened or from the notification tap, and the job only queues |
| The content-URI trigger does not fire for files another app writes into `Download/` | Medium | Measured in the spike; the job also runs periodically while charging and catches up by generation |
| Robolectric's MediaStore shadows are too thin for the adapters | Medium | Keep adapters thin; list what cannot run on the JVM in CONSTRAINTS.md with the reason; the phone checks cover it |
| The backlog (the whole library) takes many nights | Low | New songs go first; progress survives restarts; the 6-hour limit is respected |

## Open Questions

- Approve WorkManager (`androidx.work:work-runtime-ktx`) as a new dependency (needed from the
  spike on).
