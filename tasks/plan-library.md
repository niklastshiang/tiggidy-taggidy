# Implementation Plan: library

Source spec: `SPEC-library.md` (approved 2026-11-28, updated 2026-11-29 after the spike). Module `library` of `CAPABILITY-MAP.md`.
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
- **WorkManager** (`androidx.work:work-runtime-ktx`, approved 2026-11-28, ADR 0003) for the
  content-URI trigger, the periodic run at the user's interval and follow-up runs, with the
  constraint "unmetered" only. The job reads the plug state itself; it does not use "charging",
  which did not start the job on its own in the spike.
- **No foreground service.** The spike showed the job may not start one from the background; long
  work runs in job pieces well under 10 minutes, each queueing the next while songs are left.
- **`pipeline` does not exist yet.** The worker hands songs to an interface (`SongSink`) with a fake
  in the tests; `pipeline` implements it later.
- **Tag editing stays in Rust** (`tags` module, later). Until then the write path is exercised with
  a test edit that changes one known byte range of a test file, so `library` can be finished and
  measured on its own.

## Task List

### Phase 1: The open question
- [x] library-1: Spike on the owner's phone: background write, `.lrc` creation, trigger, service

### Checkpoint: Spike
- [x] `spikes/background-write/RESULTS.md` answers the spike's questions with measurements
- [x] SPEC-library and ADR 0007 updated to the result (background write, no foreground service,
      job timing with a check interval as a setting)
- [x] Review with the owner before Phase 2 (2026-11-29)

### Phase 2: Finding songs
- [x] library-2: Scope rules and the `Song` model
- [x] library-3: The queue (SQLite): backlog once, then new songs by generation
- [x] library-4: Reading the media index into the queue (MediaStore adapter)

### Checkpoint: Finding songs
- [x] `scripts/check.sh task` green, Kotlin coverage ≥ 95 %
- [x] On the phone: a debug screen lists the queued songs from `Music/` and `Download/`

### Phase 3: Setup and the job
- [x] library-5: Permission state and a debug setup screen (the real screen is `app-shell`'s,
      owner 2026-11-29)
- [x] library-6: The background job (trigger, periodic run at the check interval, plug state,
      hand-over to `SongSink`) and the interval setting
- [x] library-7: Work in job pieces with follow-up runs, progress notification and pause on unplug

### Checkpoint: Setup and the job
- [x] `scripts/check.sh task` green
- [x] On the phone: after the setup, a new song in `Download/` is queued while unplugged and
      reaches the fake sink within the check interval after plugging in on Wi-Fi; unplugging stops
      the work after the current song

### Phase 4: Writing back
- [x] library-8: Opening for reading and writing tags in a batch (with the skip rule)
- [x] library-9: Creating and updating `.lrc` files
- [x] library-10: A missing permission pauses the job with a notice; the manual check of every
      success criterion
      (code done 2026-11-29; the check is in `docs/checks/library-manual-check.md` and runs on the
      phone)

### Checkpoint: Complete
- [x] Every success criterion of SPEC-library checked on the owner's phone (manual check in
      library-10)
- [x] `scripts/check.sh task` green, CI green
- [x] Review with the owner (2026-11-29: accepted, criterion 5 by JVM tests only; first-version
      texts approved)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| A later GrapheneOS or Android update blocks the background write request | High | The spike's steps are in RESULTS.md to repeat; the manual check in library-10 covers it; a tap path would come back as a delta spec |
| JobScheduler delays or throttles the periodic and follow-up runs (standby buckets, quotas) | Medium | Measured on the phone at the checkpoint after library-7; the queue survives, so delays cost time, not songs |
| The content-URI trigger misses a file | Low | The spike saw it fire for a browser download; the periodic run catches up by generation |
| Robolectric's MediaStore shadows are too thin for the adapters | Medium | Keep adapters thin; list what cannot run on the JVM in CONSTRAINTS.md with the reason; the phone checks cover it |
| The backlog (the whole library) takes many nights | Low | New songs go first; progress survives restarts |

## Open Questions

None. WorkManager was approved on 2026-11-28; the job timing and the check interval on 2026-11-29.
