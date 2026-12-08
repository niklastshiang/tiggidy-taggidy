# Implementation Plan: release 3, identify and cover

Source specs: `SPEC-identify.md` and `SPEC-cover.md` (approved by the owner on 2026-12-06:
identify all a; cover 1a, 2c, 3b, 4b, 5b), with their deltas to `tags`, `library`, `pipeline`
and `app-shell`. Intent: `docs/intent/cover.md`. Tasks are named by their module; their state
is kept in `tasks/todo.md`, section "Release 3". Earlier plan: `tasks/plan-app-shell.md` (its
open items stay there).

Status: written on 2026-12-06, approved by the owner the same day ("freigegeben").

## Overview

The Rust rules first (recognising, choosing a release, filling tags, judging pictures), each over
saved real answers; then the Kotlin side (the three clients with their pacing, the memories, the
picture work, the job's one write per song); then the screens, drawn first for the owner; then
the real files, the phone and the release. The fingerprint is a spike before any code, and the
release does not wait for it.

## Architecture Decisions

- **Decisions in Rust, requests and pictures in Kotlin:** as for LRCLIB (SPEC-lyrics decision 2);
  Android decodes and encodes pictures, so no picture library joins the core.
- **One write per song and run** (SPEC-cover rule 8): lyrics, basic tags and cover in one
  `library.write`, one undo step.
- **One process-wide pacer per service:** MusicBrainz 1 request per second, AcoustID 2 per
  second, shared by the job, the service and the song view.
- **The memories in `QueueDatabase` version 11:** `identity` and `cover` next to `pipeline`'s,
  moved to the new stamp on the app's own writes.
- **No new dependency** except the fingerprint library, and that only if identify-1 passes.

## Task List

### Phase 0: before the code
- [x] Owner: register the application on acoustid.org; its key into `~/.gradle/gradle.properties`
      as `tiggidy.acoustid.client` (a secret, CLAUDE.md). Needed for identify-1 and identify-9,
      not for anything else.
- [x] identify-1: spike chromaprint: `rusty-chromaprint` 0.3.0 against `fpcalc` over 20 of the
      owner's files (MP3, FLAC, M4A, Opus); passes when AcoustID returns the same top recording
      for both at least 19 times; its licence read from its sources.
      `spikes/chromaprint/RESULTS.md`. Size: S
- [x] identify-2: saved answers: MusicBrainz searches and release lookups, AcoustID lookups and
      Cover Art Archive listings for a dozen songs of the kinds SPEC-identify's testing strategy
      names, as test fixtures (`core/tests/data/identify/`). Size: S

### Phase 1: Rust
- [x] identify-3: `SongClues`, the normalising rules, the file name split, `search_query`
      (SPEC-identify 1, 2). Size: S
- [x] identify-4: `parse_recordings`, `parse_acoustid` over the saved answers, broken answers.
      Size: S
- [x] identify-5: `choose`: the recording (2, 4), the release (3), `Unsure`, `Via`; table-driven
      over the saved answers. Size: M
- [x] identify-6: `fill_empty` (6). Size: S
- [x] tags-14: `write_basic_tags` for every format; nothing over a filled field; other fields and
      pictures unchanged; `fillable_items` adds the five (moved to pipeline-15: the list would
      say "the app fills it" before the job does). Size: M
- [x] cover-1: `is_good`, `is_better`, `is_too_large`, `picture_hash`, `same_picture` (SPEC-cover
      1, 2, 5, 6) at their edges; hashes of real covers saved for the "same picture" cases
      (moved to cover-3: the grey version comes from Android's decoder, so real covers are
      checked where they are decoded). Size: S
- [x] cover-2: `parse_listing`, `plan` over every combination of facts (3–6, the kept cover of
      13). Size: M
- [x] tags-15: `write_cover`: the chosen picture replaced or a front cover added, the others
      kept, JPEG and PNG only; `fillable_items` adds `Cover` (moved to pipeline-15). Size: M

### Checkpoint: Rust
- [x] `scripts/check.sh task` green; one JVM test each reaches `choose`, `plan`,
      `write_basic_tags` and `write_cover` through UniFFI (`IdentifyCoverCoreTest`; the
      picture bytes cross as `ByteArray`, so `write_cover` and `picture_hash` take a `Vec`)

### Phase 2: Kotlin
- [x] identify-7: `MusicBrainzHttp` and `AcoustIdHttp` (query encoding, User-Agent, the pacers,
      503, 429, error 21, `request_link` and `link_status`) with a fake connection. Size: M
- [x] identify-8: `IdentityMemory` (`QueueDatabase` 10 → 11 with songs in it), `Identifier`
      (order of 5, memory of 8, errors of 9); the app's own write does not start over. Size: M
- [x] cover-3: `CoverArchiveHttp` (redirect, 404 thumbnail, the original up to 10 MB, 503) and
      `Pictures` (facts, the grey 9 × 8 version, shrink) in native graphics mode; real covers
      (the same cover at 250 and 500 px, a sampler's and the album's) through `same_picture`
      (in the repository built cover-like pictures; real covers are not committed, being
      others' pictures in a public repository: they go to the pre-release check, todo.md).
      Size: M
- [x] cover-4: `Coverer`: the album's songs from the index (tags, and the release when both are
      recognised), the archive, the wrong cover replaced, shrinking; `CoverMemory`; the cover
      before the app in `filesDir/covers/before/`, counted and deleted with the undo data.
      Size: L
- [x] library-19: the write check reads back the five fields and the chosen picture; one batch
      carries lyrics, tags and cover. Size: S
- [x] pipeline-15: `fillable_items` adds the five basic tags and `Cover` (from tags-14, tags-15);
      the job: lyrics, then `Identifier`, then `Coverer`, one write per song; the
      album's other songs after a cover is written; Retry clears all three memories. (The key
      entered or changed giving songs not found a new chance moved to app-shell-38, where the
      key is stored; `IdentityMemory.newChanceForNotFound` is ready.) Size: M
- [x] identify-9 (only if identify-1 passed): `fingerprint` from `audio`'s decoder, the first
      120 s; `Both` and `Unsure` from the two ways. Size: M

### Checkpoint: Emulator
- [x] On the emulator with test songs (no cover, a small one, a 3000 px one, a sampler's cover, an
      album of three songs, a song with an empty album and year): every rule that needs no
      timing, the network log, an undo of each kind of write

### Phase 3: Screens
- [x] app-shell-37: drawings for the owner (light and dark, published privately as before): the
      swipe with its tiles and the line "used when you leave", the song view's new lines, the
      settings' AcoustID section. The screens are built after the owner's yes. Size: S
- [x] app-shell-38: settings, "AcoustID": connect by link, paste a key, the key's state, remove
      it (`docs/drawings/release3/Settings.dc.html`, `AcoustId.dc.html`: connected names how many
      songs not found get a new chance, so `newChanceForNotFound` returns that number);
      hidden without the app's key (a `BuildConfig` field from `tiggidy.acoustid.client`);
      with both keys the job's `Identifier` gets its `lookUp` (`ExtrasWiring`, identify-9); a key entered or changed calls
      `IdentityMemory.newChanceForNotFound` (SPEC-identify rule 8). Size: M
- [x] app-shell-39: the song view: how the song was recognised, "Cover replaced: …", "Cover
      from …"; the item "Cover" and the basic tags marked "the app fills it", in the settings'
      sub-lines too (they still say "shown only", emulator checkpoint). Size: S
- [x] app-shell-40: the swipe: `Candidates` (loaded at the first swipe, the order of 12, the same
      picture once), `HorizontalPager`, the picture picker, COV in the browser with its name
      shown, offline and not-recognised lines. Size: L
- [x] app-shell-41: the write on leaving (13): written once, nothing after a swipe back, nothing
      in the background, the result line in the list. Size: M

### Checkpoint: Complete
- [ ] Real files (CLAUDE.md, "Files from elsewhere"): the cover write, the tags write and their
      undo over the owner's music outside the repository, every format, with no cover, a small,
      a huge and several pictures; `choose` over the owner's music at one request per second,
      a sample of 50 checked by hand (2026-12-07: 98 real files written on the phone and 78 covers
      looked at, MP3, FLAC and MP4; 2026-12-08: several pictures in a FLAC and an MP3, tags and cover
      into an Ogg Vorbis, lyrics into an Opus; open: a cover into a real Opus file)
- [ ] On the Pixel 6: the success criteria of both specs (2026-12-07: checked and recorded in
      `tasks/todo.md`, "Phone check of release 3"; 2026-12-08: AcoustID with the owner's key, which found identify-11)
- [ ] `scripts/check.sh task` green, CI green; the mutation run over the changed Rust files
      (ADR 0010), the last one before a release: from 2026-12-07 only when the owner asks
- [ ] Review with the owner; then release 3 (`docs/release-checklist.md`)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| A wrong match writes wrong tags and a wrong cover | High | Strict rules (SPEC-identify 2), `Unsure` leaves the song alone, empty fields only, an undo step per write; the sample of 50 before the release |
| The first run over some 730 songs at 1 MusicBrainz request per second | Medium | About two requests per song, so some 25 minutes, spread over the job's runs; the job's budget already continues across runs |
| Decision 4b rewrites every song with a cover over 1200 px or 1 MB | Medium | Each is one write with its undo step and the room check of SPEC-undo; counted on the owner's music before the release, so the size of the first run is known |
| A FLAC's write moves the whole file (`splice`), so its undo part is large | Medium | The room check of SPEC-undo 2 already asks for it; measured over real files |
| The picture hash calls two different covers the same, or misses a recompressed copy | Medium | The threshold checked over saved real covers (cover-1); a wrong replacement can be taken back |
| `rusty-chromaprint` does not match the C library | Low | identify-1 first; release 3 recognises by text only if it fails |
| The archive's 1200 thumbnails are missing for new uploads (backlog) | Low | The original up to 10 MB, then shrunk |
| The write on leaving surprises the owner | Low | The line under the cover; a swipe back cancels; an undo step |

## Open Questions

None.
