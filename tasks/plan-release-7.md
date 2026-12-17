# Implementation Plan: release 7, suggestions and the manual mode, what is new

Source specs: `SPEC-suggestions.md`, `SPEC-whats-new.md` (both approved by the owner on 2026-12-15, with the drawings in
`docs/drawings/release7/`). Intent: `docs/intent/release-7.md`. Their state is kept here and in `tasks/todo.md`, section
"Release 7".

Status: written on 2026-12-15.

## Overview

First the five small faults of release 6. Then the store and the one gate in front of every write the app makes by
itself, with the test that no byte changes: the manual mode's promise stands or falls there, so it is proven before any
screen exists. Then accepting, then the screens, then what *differs*, then the news window.

## Architecture Decisions

- **The branch `release-7`**, from main; the tag is `v7`.
- **One gate.** The app writes by itself in four places (`Pipeline.writeToItsEnd`, three in `AlignmentLoop`), each with a
  `SongResult`. They get a writer of their own type that asks the mode and either writes or stores; `MediaLibrary` itself
  is handed only to the owner's taps (song view, clean-up, "Accept"). A fifth place cannot forget to ask, because
  the type it is given asks.
- **A suggestion is a part of a `SongResult`,** so "Accept" puts one together again and takes the same way as every write:
  the copy, the check, the undo step, the memories.
- **`QueueDatabase` 16 → 17 once:** `suggestions` (song, stamp, item, kind, before, after, source, tick), `declined` (song, item,
  value, what the file said); `names_kept` moves into it. Covers as files in `filesDir/suggestions/`.
- **The suggestions move along in the one place** that moves the memories to a new stamp, with the test over every path.

## Task List

### Phase 1: the small faults of release 6
- [x] app-shell-70 (2026-12-15): new songs arriving at the top of the list are shown. Size: S
- [x] app-shell-71 (2026-12-15; not seen on the phone yet): the legend's last line is not cut off. Size: S
- [x] app-shell-72 (2026-12-15; not seen on the phone yet): the dialog of "Synchronise now" says what runs only at the charger. Size: S
- [x] quality-8 (2026-12-15; not seen on the phone yet): songs that failed or were taken back are checked too. Size: S
- [x] app-shell-73 (2026-12-15): Mornye's line in German. Size: S

### Phase 2: the store and the gate (SPEC-suggestions 1, 2, 4 to 7, 13)
- [x] library-29 (2026-12-15): version 17, the two tables and the covers' files, the migration of `names_kept` with songs in it. Size: M
- [x] pipeline-26 (2026-12-15): the gate; the mode in the settings store; fills and mends stored in the manual mode. Size: M
- [x] pipeline-27 (2026-12-15): an item that waits or was declined counts as there in every "due" list and in the job; later finds join;
      no loop, no second request. Size: M
- [x] pipeline-28 (2026-12-15): the suggestions and noes along every path that moves a stamp (the table of CLAUDE.md, "Memories"). Size: M

### Checkpoint: nothing is written
- [x] (2026-12-16) The main test of the spec over every format is green, and was seen red with the gate left open. On the Pixel 6, manual
      mode, songs copied for the test: checksums before and after a run at the charger are the same. Automatic mode: the
      files of the same songs come out as with release 6.
      Seen on the Pixel 6: debug build of 8f475e9 installed over release 6, list and settings kept; the mode set to
      manual by run-as before the first start.
      - Manual mode: six test songs (MP3 twice, FLAC, M4A, Ogg Vorbis, Opus) and the owner's 73 backed up files: the
        same sha256, size and modification time before and after a run at the charger and a second run started by
        hand; no .lrc, no request for write access. 21 suggestions for FLAC, M4A and Ogg Vorbis; the second run
        doubled none and asked nothing again for them.
      - Limit: for both MP3s and the Opus file the manual run found nothing on the phone, because identify/cover
        answered HTTP 503; that suggestions arise for these formats rests on ManualModeWritesNothingTest.
      - Automatic mode: five songs byte for byte as with release 6, .lrc included; the sixth (Swansong, MP3) was not
        reached because of the 503, so it is not compared. The audio streams of all are unchanged, the owner's files
        too.

### Phase 3: accepting (8 to 12)
- [x] library-30 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): "Accept" for one song: one write, one undo step, partly ticked, refused, changed meanwhile. Size: M
- [x] library-31 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): noes: kept, settled for the bar, ended by a change of that item and by Retry. Size: S
- [x] library-32 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): "Accept all" as a run with progress and Cancel, beside a running job or service. Size: M

### Phase 4: the screens (8, 10, 14 to 18)
- [x] app-shell-74 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): the card in the song view, in place of the names card. Size: L
- [x] app-shell-75 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): the list: rows, card, filter, "Accept all" with its question. Size: M
- [x] app-shell-76 (2026-12-16; not yet seen on the phone): the setup step and the choice in the settings, with the question when switching back. Size: M
- [x] app-shell-77 (2026-12-16; not yet seen on the phone): the notification. Size: S

### Phase 5: what differs (3, 14, 17)
- [ ] identify-17 (built 2026-12-17, the fixes after the first review not reviewed again yet): album, year and track number that differ; the real answers saved as fixtures, the owner's library
      counted on the PC: how many songs would get one, and a sample read by hand before it goes in. Size: M
- [ ] genre-mood-11: MusicBrainz's genre beside another one in the file. Size: S
- [ ] app-shell-78: the quiet sign, and "Look for suggestions". Size: M

- [ ] Found on the Pixel 6 on 2026-12-17 (build bea4969; app-shell-76 and 77 seen there, but not the notification
      itself: "Do not disturb" hid it): (1) "Take back the last run" while the alignment service worked said only "4
      could not be taken back", without the reason; a second try after the service had ended worked. (2) The end card
      of a cancelled "Accept all" still said that 4 songs wait after the automatic sweep had written them.
- [ ] Open question to the owner (identify-17): an album tag set on purpose (bootleg, mixtape, own compilation) gets
      an ALBUM suggestion too, for the rule cannot tell it from a mistake; keep album suggestions or drop them?

### Phase 6: what is new (SPEC-whats-new)
- [ ] app-shell-79: the window, the tick, the settings, the check for a missing entry. Size: M

### Checkpoint: release 7
- [ ] The success criteria of both specs on the Pixel 6; a review of the whole range by a fresh subagent; the checklist.
- [ ] To be tried on the Pixel 6 (library-30): does closing a write descriptor that wrote nothing change the media index's stamp? The library opens the file before it compares the stamps (also at 0ccce83, for the job's writes). Partly answered on 2026-12-16 (evening): closing an unwritten descriptor left the stamp unchanged for the shell user; the app's own access was not tested.
- [ ] To be tried on the Pixel 6 (library-32): "Accept all" over several songs with the app closed (expedited quota used up and not, no write dialog per song, the run ends and "Take back the last run" takes it back as one run). Partly answered on 2026-12-16 (evening): with the app closed it is answered for four songs (no dialog); the expedited quota was not read.

## Open in phase 2 (2026-12-15, review gaps, day ended)

- A (a cover's bookkeeping kept with its suggestion): done, commit 813ffa4.
- D (races): done 2026-12-16. The follow of a song's rows runs inside the song's claim (`moved`, before the song is let go); the safety
  copy goes after the check passed, and when the follow cannot be done at once a small `following` row stays until it has happened, never
  writing to the file; `store()` is one transaction that never replaces a newer stamp's row. `WriteFollowTest`, `SuggestionStoreRaceTest`,
  spec text in SPEC-suggestions ("Review of phase 2, races") and SPEC-library.
- C (repair at start after a switch to manual, a really interrupted write in each state, spec text): done 2026-12-16. The repair reads the file first and asks for write access only for a copy that goes back; a late media index keeps a small `following` row; owner's decision of 2026-12-16: an edit whose undo step was not kept whole is put back at the next start, in both modes. `RepairAtStartInManualModeTest`, spec text in SPEC-suggestions ("Release 7, the repair at start"), SPEC-library and SPEC-undo.
- B (`ManualModeWritesNothingTest` over M4A, Ogg Vorbis and Opus as well, seen red with the gate open): done 2026-12-16. Seven formats of songs through the job, the alignment, the check and the hearing; checksum, length and time of change, no request for write access, no file opened for writing; suggestions asserted per song; the automatic counterpart changes every song's file (the check's song: the file or its `.lrc`). Seen red in a scratch worktree with the manual mode routed to the automatic write.
- Three proofs that tests can fail (quality check beginnings, noes kept in `onGone`, `Declined.nameSaid`): done 2026-12-16. Run in a scratch worktree against the state before bb2807d (`QualityStep`, `QualityMemory`, `Declined.nameSaid` as they were, `goneFollow` forgetting the noes whatever the flag): `QualityLeftAloneTest` (2 tests), `DeclinedTest` and `SuggestionsAlongTheStampTest` all seen red at run time, not at compile time; `SongIndexerTest` gained a test that the indexer says whether the file is really gone.

## Risks

| Risk | Impact | Mitigation |
|---|---|---|
| A write that goes past the gate | High | The type of the gate; the test over every caller; checksums on the phone |
| A song worked on again and again, because its file never gets better | High | pipeline-27 before the screens; a test that counts requests over ten runs |
| So many differences that nobody reads them | Medium | Counted on the real library in Phase 5 before it goes in |
| A night's suggestions lost by a stamp that is behind | Medium | pipeline-28; nothing deleted on the word of such a stamp (CLAUDE.md) |
