# Implementation Plan: tags

Source spec: `SPEC-tags.md` (approved 2026-11-29). Module `tags` of `CAPABILITY-MAP.md`.
Tasks are in `tasks/todo.md`, named `tags-N`. The `library` plan is in `tasks/plan-library.md`.

## Overview

`tags` reads title, artist, album, duration and lyrics from the seven formats, finds synced
lyrics that are already there, writes `SYLT` into MP3 only, makes and parses `.lrc` text
(including the instrumental marker) and decides the lyrics part of the owner's bar. It lives in
the Rust core and is called through UniFFI. The one unknown is the owner's decision 1C: Rust
reopens the file by `/proc/self/fd/<n>`; whether that works behind Android's media FUSE layer is
measured first, on the owner's new phone (Android 17, GrapheneOS).

## Architecture Decisions

- **Spike first, as its own Gradle build** in `spikes/proc-fd/`, like the earlier spikes. A
  Kotlin `RandomAccessFile` on `/proc/self/fd/<n>` does the same `open(2)` as Rust's
  `std::fs::OpenOptions`, so the spike needs no Rust.
- **Pure logic apart from `lofty`:** LRC parsing and formatting, the "synced found" rules and
  `lyrics_done` are plain functions on values; `lofty` and the reopen stay at the edges.
- **Test files are built in code** (`core/tests/support/`), because audio files stay out of git
  (CONSTRAINTS.md, floor). One builder per container: MP3 (silent MPEG frames), FLAC
  (STREAMINFO and a frame), Ogg Vorbis and Opus (pages with CRC and their headers), MP4 (the
  smallest atom tree `lofty` accepts), AAC (ADTS frames).
- **Dependencies:** `lofty` =0.25.5 (named in ADR 0002); `proptest` as a dev-dependency for the
  LRC round trip (approved by the owner, 2026-11-29). Both go into ADR 0003's table.
- **Pieces that need the phone wait for it:** if the phone is not at the PC, `tags-2` to `tags-5`
  run first; `tags-1` and the phone steps follow when it is.

## Task List

### Phase 1: The open question
- [x] tags-1: Spike on the phone: reopen `/proc/self/fd/<n>` for reading and, after a write
      request, for writing, from the foreground and from a background job

### Checkpoint: Spike
- [x] `spikes/proc-fd/RESULTS.md` answers it; if the reopen fails, the owner chooses A or B
      (SPEC-tags, decision 1) before `tags-6`

### Phase 2: The core
- [x] tags-2: LRC: `parse_lrc`, `format_lrc`, `instrumental_lrc` (with property tests)
- [x] tags-3: Test-file builders for the seven formats
- [x] tags-4: `read_tags`: basic tags, duration, lyrics state for every format; `lyrics_done`
- [x] tags-5: `write_synced_lyrics`: `SYLT` in MP3, round trips, audio bytes unchanged

### Checkpoint: Core
- [x] `scripts/check.sh task` green, Rust line coverage ≥ 95 %

### Phase 3: On the phone
- [x] tags-6: Reopen by `/proc/self/fd/<n>` (`fd.rs`), the UniFFI exports, a Kotlin test through
      UniFFI
- [x] tags-7: `library` uses it: `SongResult.edit` writes `SYLT` for MP3; the debug sink writes
      two real lines; the manual check on the phone

- [x] tags-8: LRC text in the lyrics field of every format (`USLT`, `LYRICS`, `©lyr`) besides `SYLT`;
      `library` calls it for every song; the phone check with the owner's player (owner, 2026-11-29)

### Checkpoint: Complete
- [x] Every success criterion of SPEC-tags checked (6 on the phone)
- [x] `scripts/check.sh task` green, CI green
- [x] Review with the owner (2026-11-29: accepted)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Reopening `/proc/self/fd/<n>` is refused behind the media FUSE layer | High | `tags-1` settles it first; A and B are written down in the spec |
| `lofty` corrupts a file on write | High | Pinned 0.25.5 (several write fixes in 2026); round trips that compare the audio bytes; MP3 only in V1 |
| Building a minimal MP4 or Ogg in code is more work than expected | Medium | If one format cannot be built reasonably, ask the owner for one registered exception for a tiny self-made fixture |
| `lofty` rewrites the whole file when the tag outgrows its padding | Low | Measured in the round trips; the write happens on the "rw" descriptor `library` already handles |

## Open Questions

None. `proptest` as a dev-dependency approved by the owner on 2026-11-29; plan approved the same day.
