# Implementation Plan: app-shell

Source spec: `SPEC-app-shell.md` (approved 2026-12-02, decisions 1–9: option a), with
`SPEC-quality.md`, the delta specs `SPEC-tags-bar.md` and `SPEC-library-existing-songs.md`, and
`SPEC-pipeline.md` section "For app-shell". Module `app-shell` of `CAPABILITY-MAP.md`, and the
changes it needs in `tags`, `quality`, `library` and `pipeline`. Tasks are in `tasks/todo.md`,
named by their module (`tags-9`, `quality-1`, `library-11`, `pipeline-8`, `app-shell-1`, …).
Earlier plans: `tasks/plan-pipeline.md` (its lyrics-7 and pipeline-7 are still open),
`tasks/plan-library.md`, `tasks/plan-tags.md`, `tasks/plan-audio.md`, `tasks/plan-models.md`,
`tasks/plan-lyrics.md`.

Status: written on 2026-12-02 for `/build auto`; the owner asked to go as far as possible before
the PC switches off ("Mach, so weit du kommst und committe dann"), so the run started with the
Rust tasks, which need no drawing and no decision beyond the approved specs. The owner reviews
the plan at the next session.

## Overview

The Rust side first (what a song has, the bar, the quality light), then the Kotlin data (settings,
the index, the changes in `library` and `pipeline`), then the screens' states, tested without
Compose. Then the drawings, which the owner approves before any screen is built (decision 8), then
the screens, the emulator checkpoint and the phone.

## Architecture Decisions

- **Decisions in Rust, drawing in Kotlin:** `check_bar` (`tags`) and `quality_verdict` (`quality`)
  are pure functions; Kotlin stores their results in the index and draws them.
- **One read per song:** `read_song_details` returns everything the index needs in one call; the
  cover's bytes are read separately and only for the thumbnail and the song view.
- **`FileFacts` lives in `tags`**, `quality` takes it as input (the map's dependency direction).
- **The index in `QueueDatabase`** (version 3), next to the queue and `pipeline`'s memory, so one
  process-wide database serves the job, the service and the app (`QueueDatabase.shared`).
- **Screen states are plain classes** (UI state in, callbacks out); Compose UI tests cover the
  drawing under Robolectric.
- **No new dependency** (no navigation or image library).

## Task List

### Phase 1: Rust
- [x] tags-9: `read_song_details` (album artist, year, track, genre, mood, BPM, the chosen cover's
      size and type, `FileFacts`) and `read_cover`; the test builders extended; UniFFI export
- [x] tags-10: `check_bar`, `BarItem`, `ItemState`, `BarResult`, `fillable_items`; the rules per
      item and the top-category list; UniFFI export
- [x] quality-1: `quality_verdict` over the threshold table; UniFFI export

### Checkpoint: Rust
- [x] `scripts/check.sh task` green; the Kotlin side can call all three through UniFFI (one JVM
      test each)

### Phase 2: Kotlin data
- [x] library-11: the setting "Also work on existing songs", the `RowListener`, one refresh at a
      time (SPEC-library-existing-songs 1–3)
- [x] pipeline-8: lyrics dropped → no lookup and no service start; new before existing in the
      service; `PipelineMemory.forget`; the service's progress state
- [x] app-shell-1: the settings store (bar items, grouping, existing songs, check interval) and its
      effects on `library` and `pipeline`
- [x] app-shell-2: the index table, `QueueDatabase` upgrade 2 → 3 with songs in it, write and read
      by URI and stamp
- [x] app-shell-3: filling the index: the first scan with progress, the `RowListener`, after
      `pipeline` writes, on return to the app; thumbnails into the cache

### Phase 3: Screen states (no Compose)
- [x] app-shell-4: the list's state: groups by week, day, month (ISO weeks across a year end), the
      folded line's numbers, the filter, the row marks, the lyrics state from the memory
- [x] app-shell-5: a song's state and Retry
- [x] app-shell-6: the setup's steps (skip, re-read on return, the settings-page fallback)

### Checkpoint: Data
- [ ] `scripts/check.sh task` green; the index filled on the emulator from the debug build
      (a debug screen lists its rows)

### Phase 4: Look
- [x] app-shell-7: drawings of every screen (setup steps, list folded and unfolded, a song, the
      settings), light and dark, English; published privately for the owner's comments.
      **Approved by the owner on 2026-12-02** (`tasks/todo.md`, app-shell-7).

### Phase 5: Screens
- [x] app-shell-8: theme (`MaterialExpressiveTheme`, `MotionScheme`), navigation with back stack
      and predictive back, insets, strings in English and German (the notification texts move in)
- [x] app-shell-9: the setup screens and the first scan's progress
- [x] app-shell-10: the list with notices and the progress card
- [x] app-shell-11: a song's screen
- [x] app-shell-12: the settings screen; the debug screen's interval control goes

### Checkpoint: Emulator
- [ ] Setup through on stock Android 17, the list with test songs, Retry, the settings' effects;
      screens against the drawings

### Phase 6: Phone
- [x] app-shell-13: phone check, SPEC-app-shell criteria 2–7 (with pipeline-7 when possible)
- [x] app-shell-14: the setup step, the notice and the settings follow the model download while it runs (found in app-shell-13)
- [x] app-shell-15: the list and the song view follow a finished run and a finished alignment (owner, 2026-12-03)
- [x] app-shell-16: an empty list says why (owner, 2026-12-03)
- [x] app-shell-17: step 2's hint names "Allow all" (owner, 2026-12-03)
- [x] app-shell-18: "Delete models" asks first and takes the consent back (owner, 2026-12-03)
- [x] app-shell-19: cover quality in four steps, "riesig" instead of "episch", new "schon okay" 500 × 500 (owner, 2026-12-03)
- [x] app-shell-23: cover quality in three steps: 1000 × 1000 gone, 800 × 800 is "riesig" (owner, 2026-12-03)
- [x] app-shell-24: the delete dialog's "Delete" in the error colour (owner, 2026-12-03)
- [x] library-12: the app's own write does not queue the song again (owner, 2026-12-03)
- [x] pipeline-10: one song never stops the others (review before release 1, 2026-12-03)
- [x] library-13: skipped songs are not queued again in follow-up runs; manual follow-ups stop at 20 % (review)
- [x] library-14: a known song that moved or was renamed (review)
- [ ] tags-11: no frame is lost by the write; ID3v2.3 with v2.4-only frames is written as v2.4 (owner, 2026-12-03)
- [x] tags-13: files from elsewhere are read and written: bytes behind the tag, an ID3 tag in front of a FLAC, a frame that cannot be parsed (owner, 2026-12-03)
- [ ] lyrics-10: a song longer than 20 minutes is not aligned (owner, 2026-12-03)
- [x] pipeline-11: three I/O errors in a row end the run, uncounted
- [x] pipeline-13: the three are set aside, the next run starts behind them (owner, 2026-12-03; finding D)
- [ ] app-shell-20: the consent names the models' licences (owner, 2026-12-03)
- [ ] library-15: a copy before every write, a check after it, the copy restored when a write did not end (owner, 2026-12-03)
- [ ] release-1: README after Stickler's (owner, 2026-12-03): badges script, screenshots and overview with free-licensed songs, a diagram

### Release 2: undo (SPEC-undo, approved by the owner on 2026-12-03)
- [x] library-16: a step per write: the part, the checksums, the `.lrc`'s state; the table (version 9); no step, no write
- [x] library-17: `takeBack`: the checksum decides, the file before is put together and written over the song, the `.lrc`; the stamp is kept as the app's own
- [x] library-18: the run counter, `takeBackLastRun`, what makes steps go, the room they take
- [x] pipeline-14: a song taken back is remembered and left alone until Retry or a change from outside
- [x] app-shell-25: the song view's "Take back change" and its results
- [x] app-shell-26: the list's "Take back the last run"; "taken back" in the list
- [x] app-shell-27: the settings' "Undo" section: room and "Delete undo data"
- [x] Checkpoint undo: the spec's success criteria on the Pixel 6; real files from several sources
      (2026-12-03, `tasks/todo.md`)

### Release 2: a louder look (SPEC-expressive-look, approved by the owner on 2026-12-03)
Numbers in brackets are the spec's items. Each task ends with its screens read on the Pixel 6.
- [x] app-shell-28: the building blocks: type roles, shapes in one call, segmented rows, the
      56 dp button with pressed corners, the motion rule's switch ("remove animations") (1-4, 7)
- [x] app-shell-29: the cookie shape through graphics-shapes; `TiggidyLoading` (5, 6)
- [x] app-shell-30: the list's loud top and the progress card (8, 9)
- [x] app-shell-31: the current group as large cards, the others as segmented rows, group
      headers (10, 11)
- [x] app-shell-32: a song becoming done; the press; rows changing place (12-14)
- [x] app-shell-33: the song view: cover, hero title, bar, lyrics card, tags, cards (16-20, 23)
- [x] app-shell-34: opening a song: the cover grows from its row, built by hand (21; owner,
      2026-12-03). Built and seen on the phone on 2026-12-04
- [x] app-shell-35: the settings, lightly (22)
- [x] spike cover-colours: three ways on twenty covers (choice 2). The owner chose (c), a
      quantiser of our own, and every scheme as strong as the app's (2026-12-04,
      `spikes/cover-colours/RESULTS.md`)
- [x] app-shell-36: colours from the cover (15). Built and seen on the phone on 2026-12-04
- [ ] Checkpoint louder look: the spec's success criteria on the Pixel 6. Criteria 2, 4 and 5
      seen on 2026-12-04; 1, 3 and 6 are the owner's (`tasks/todo.md`)

### Checkpoint: Complete
- [x] Every success criterion of SPEC-app-shell, SPEC-quality and the delta specs checked
      (2026-12-03; criterion 3, the first scan of 724 songs, is open: the Pixel 6 holds ten
      songs. `tasks/todo.md`, app-shell-13)
- [x] `scripts/check.sh task` green, CI green (2026-12-03, run on 2b0c95c)
- [x] Review with the owner (2026-12-03: "Aktuell passt es optisch für mich sehr gut"; the
      German texts stay open for changes)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| The first scan is slow for 724 songs over the media index | Medium | One `lofty` read per song, covers only for thumbnails; measured on the phone (criterion 3); it continues in the job if the app is left |
| `lofty` reports no MP4 codec or no bitrate for some files | Low | Unknown facts are yellow with `Unknown` (SPEC-quality); the API is checked when tags-9 is built |
| Compose UI tests and 95 % Kotlin coverage | Medium | Screens stateless; states tested as plain classes; UI tests under Robolectric as `MainActivityTest` does |
| The `QueueDatabase` upgrade loses the queue or the memory | Medium | An upgrade test from a version 2 file with songs, memory and waiting texts in it |
| Builds on `/mnt/c` take ~15 min per commit on the laptop | Low | Focused `cargo test` while working, the task tier once per commit |

## Open Questions

None in the specs. The plan itself is the owner's to review.
