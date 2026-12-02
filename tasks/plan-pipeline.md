# Implementation Plan: pipeline

Source spec: `SPEC-pipeline.md` (approved 2026-11-30; decisions 1–4: option a, 5: texts as
proposed). Module `pipeline` of `CAPABILITY-MAP.md`. Tasks are in `tasks/todo.md`, named
`pipeline-N`. Earlier plans: `tasks/plan-library.md`, `tasks/plan-tags.md`, `tasks/plan-audio.md`,
`tasks/plan-models.md`, `tasks/plan-lyrics.md`.

Status: approved by the owner on 2026-11-30.

## Overview

`pipeline` replaces `library`'s placeholder sink. In the job it reads each song's tags, asks LRCLIB
once, writes synced lyrics or the instrumental marker at once, and marks a song that needs
alignment as waiting. A `mediaProcessing` foreground service, started by the job while plugged in
and only with battery optimisation off, aligns the waiting songs one at a time and writes them. A
memory next to `library`'s queue keeps what was done, so nothing is asked twice and "nothing found"
is asked again after 7 and 30 days only.

## Architecture Decisions

- **The rules are one pure Rust function:** `next_step(SongFacts) -> Step`, table-tested over every
  combination; the retry clock (7 days, then 30, then never) is part of it, with "now" passed in.
  Kotlin only gathers the facts and carries out the step.
- **Waiting songs leave the run:** `library`'s run stops at the first `NOT_READY`, so a song that
  needs alignment is returned as `SKIPPED` and marked as waiting in the memory (spec amended
  2026-11-30). `NOT_READY` stays for "try later" (LRCLIB 429, 5xx, network) and missing models
  only.
- **Memory in the queue's database:** a second table in `QueueDatabase` (version 2, with an
  upgrade step), keyed by URI and file stamp; the waiting text is stored there. A new stamp starts
  the song over.
- **Seams for tests:** `Pipeline` takes `Library`, a lookup (`LrclibClient` behind an interface), an
  aligner (wrapping `align_lyrics`), the memory, the model state and a clock. The service's loop is
  a plain class with the plug state, the cancel signal and the notifier passed in, so Robolectric
  tests drive it without starting a real service; the `Service` itself is a thin shell.
- **The emulator before the phone:** the x86_64 emulator build (2026-11-30) checks the job, the
  service start rules, unplugging (`dumpsys battery unplug`) and the battery exemption
  (`dumpsys deviceidle whitelist`) on stock Android 17. Times, memory and heat, and GrapheneOS,
  stay phone steps.

## Task List

### Phase 1: The decision
- [x] pipeline-1: `next_step` in Rust: `SongFacts` (tags' `lyrics_done`, own plain lyrics, the
      LRCLIB answer or none yet, models ready, the memory's last outcome, attempts and date, now)
      and `Step`; the rules of the spec and the 7/30/never clock; table-driven tests; UniFFI export

### Phase 2: In the job
- [x] pipeline-2: The memory: table, `QueueDatabase` upgrade 1 → 2, read and write by URI and
      stamp, the waiting list with texts, survives a restart (Robolectric)
- [x] pipeline-3: `Pipeline : SongSink` for the job: open and read tags (the `.lrc` next to the
      song is not read, see todo), one LRCLIB lookup, write synced lyrics or the marker in one `library.write` batch (tags'
      `write_synced_lyrics`, `.lrc` from `format_lrc`), mark waiting songs, map every outcome to
      `SinkResult`; replaces `PlaceholderSongSink` in the release build, the debug sink switch stays
- [x] pipeline-4: The battery state: `isIgnoringBatteryOptimizations`, the notice "Battery setting
      needed to align <n> songs" (decision 2a), a row on the debug setup screen

### Checkpoint: Lookups (emulator)
- [x] On the emulator: a downloaded song with synced lyrics on LRCLIB gets them without a tap; a
      song with only plain lyrics is marked waiting; one without lyrics is not asked again in the
      same week (clock moved in a test, not on the emulator) — passed 2026-12-01 (tasks/todo.md)

### Phase 3: The foreground service
- [x] pipeline-5: The service's loop: waiting songs one at a time, `align_lyrics` with the models'
      directory, untimed lines written as plain text (decision 3a), the plug state re-read between
      songs, cancel; the notification "Aligning lyrics: <title> (<n> of <m>)" with Cancel; errors
      as the spec says (`NoText`, `Audio`, `Model`)
- [x] pipeline-6: The start from the job: plugged in, songs waiting, models ready, exemption
      granted; manifest (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROCESSING`, the service
      with `foregroundServiceType="mediaProcessing"`) moved from the debug manifest to the main one

### Checkpoint: Alignment (emulator)
- [x] On the emulator with the exemption: a waiting song is aligned in the service and written;
      `dumpsys battery unplug` stops it between songs; without the exemption the notice shows and
      nothing starts; a restart keeps the waiting list — passed 2026-12-01 (tasks/todo.md)

### Phase 4: The phone
- [x] lyrics-7 (before pipeline-7, owner 2026-12-01): read from the spike's predictions on the 11
      songs whether a floor on a song's mean confidence (about 0.05) separates them from silence
      (0.01, tasks/todo.md "Finding: alignment on silence"); a proposal for the owner, no code yet
- [ ] pipeline-7: Phone check on the Pixel 6 (success criteria 2, 3, 5): real downloads, time, peak
      memory and heat of one alignment in the service, unplugging, a restart

### Checkpoint: Complete
- [ ] Every success criterion of SPEC-pipeline checked (2, 3 and 5 on the phone)
- [ ] `scripts/check.sh task` green, CI green
- [ ] Review with the owner

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| JobScheduler did not start the jobs by themselves on the phone (library-6, still open) | High | The emulator shows whether it is the phone or the app; the service needs a running job, so this is looked at again in pipeline-6 |
| A `mediaProcessing` service has 6 h per 24 h for all its services; the 2.6 GB alignment may be killed under memory pressure | Medium | One song at a time; the memory keeps the song waiting, so a killed alignment starts over next time; pipeline-7 measures the peak |
| Alignment in the emulator is slow (x86_64 ONNX Runtime on the laptop's CPU) | Low | The emulator checks behaviour with one short song; times come only from the phone |
| The `QueueDatabase` upgrade loses the queue | Medium | An upgrade test from a version 1 file with songs in it |
| Many skipped songs make every run long (skipped songs are requeued at each start) | Low | A memory hit decides without a request; measured on the 724-song backlog in pipeline-7 |

## Open Questions

None.
