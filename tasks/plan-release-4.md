# Implementation Plan: release 4, long list, lyrics clean-up, explicit, tempo

Source specs: `SPEC-download-progress.md`, `SPEC-long-list.md`, `SPEC-explicit.md`,
`SPEC-lyrics-cleanup.md`, `SPEC-tempo.md` (approved by the owner on 2026-12-07, "Ja, freigegeben").
Intent: `docs/intent/release-4.md`. Tasks are named by their module; their state is kept in
`tasks/todo.md`, section "Release 4". `tasks/plan.md` is release 3's
plan.

Status: approved by the owner on 2026-12-07 ("build auto"), with the branch `release-4`.

## Overview

The screens are drawn first and built only after the owner's yes. Then five parts, each of which
can be used on its own when it is done, the small ones first: the bar, the long list, the "E", the
clean-up, the BPM. The BPM's spike needs the owner's music and the Pixel 6; it can run at any time
before phase 5, and nothing else waits for it.

## Architecture Decisions

- **A branch `release-4` until release 3 is out:** release 3 is cut from `main`, and nothing of
  release 4 goes into it. Afterwards the branch is merged and `main` is used as before.
- **One write for everything the owner changed in a visit** (SPEC-explicit 5, SPEC-tempo 6): the
  write on leaving, today for a cover only, becomes a set of changes (cover, explicit, BPM) with
  one `library.write` and one undo step. It is built with the "E" and gets the BPM later.
- **One place that moves the memories to the new stamp** after a write of the app: the clean-up,
  the "E" and the BPM all need it, and so a memory added later cannot be forgotten in one of them.
- **Search, folding and order are pure classes** next to `ListStateBuilder`, over the rows already
  read.
- **Which lines go is decided in Rust** (`clean_up`), the same function for LRCLIB's text, the
  sheet and the page.
- **No new dependency**, except what the tempo spike chooses.

## Task List

### Phase 0: before the code
- [x] app-shell-42: drawings for the owner, light and dark, published privately as before: the
      list (switch, search with and without hits, a folded week, A–Z), the song view ("E",
      Explicit, BPM, the clean-up's sheet), the settings (bars, "Clean up lyrics" and its page),
      the setup's model step. Size: M

### Phase 1: the bar while the models download
- [x] app-shell-43: the fraction and "still or moving" from the readings there are; the wavy bar in
      the setup's model step and the settings' model rows (SPEC-download-progress 1–8). Size: S

### Phase 2: the long list
- [x] app-shell-44: the search: matching (1, 2), the state (3, 4), the field in the top bar, what is
      kept and what is not (5). Size: M
- [x] app-shell-45: complete groups fold when the list comes to the front (6–8); no event folds one
      while it is looked at. Size: M
- [x] app-shell-46: the switch, the order, the letters (9–11, 13, 14). Size: M
- [x] app-shell-47: the letter bar: tap, drag, the large letter, a low window, TalkBack (12, 15).
      Size: M

### Checkpoint: the list
- [x] `scripts/check.sh task` green; on the emulator with 800 generated songs: search, folding, A–Z
      and the bar, screenshots read, light and dark, English and German

### Phase 3: explicit
- [x] tags-16: `SongDetails.explicit` and `write_explicit` for every format (SPEC-explicit 1, 6).
      Size: M
- [x] library-20: the write's check reads the mark back. Size: S
- [x] app-shell-48: the index's column and its read version; the "E" in rows, large cards and the
      song view, also behind a long title (2, 3). Size: S
- [x] app-shell-49: the row "Explicit"; the write on leaving as a set of changes; the list's line
      names them; the memories go along (4, 5, 7, 8). Size: M

### Phase 4: the lyrics clean-up
- [x] lyrics-11: `clean_up` with its properties (SPEC-lyrics-cleanup 1–7). Size: M
- [x] lyrics-12: `clean_up` over real lyrics, every line that would go read by hand, the lists
      corrected in the spec, the numbers recorded; no lyrics in the repository. **Needs the
      owner's music.** Nothing below is wired before it. Size: S
- [x] lyrics-13: LRC header lines go from texts without times (SPEC-lyrics-cleanup 3; owner,
      2026-12-08). Before pipeline-17. Size: S
- [x] tags-17: `write_plain_lyrics` for every format. Size: S
- [x] pipeline-16: LRCLIB's lyrics cleaned before writing and aligning, the check on the cleaned
      lines (8–10). Size: S
- [x] tags-19: `replace_synced_lyrics`: synced lyrics replaced where they stand, the lines without a time
      kept (13, changed while building). Size: S
- [x] pipeline-17: the clean-up's write: the stamp read again, one step per song, a run of its own,
      not during other work, waiting texts and checks replaced, the next run leaves the song alone
      (13–15, 17). Size: M
- [x] app-shell-50: "Clean up lyrics" in the song view with its sheet (11). Size: S
- [x] app-shell-51: the settings' row and its page: songs, ticks, progress, stop, the result
      (12, 15, 16). Size: M

### Checkpoint: explicit and the clean-up
- [x] `scripts/check.sh task` green; on the emulator: the "E" set by hand and taken back, one song
      and all songs cleaned and taken back, files compared byte for byte

### Phase 5: the tempo
- [x] tempo-1: the spike (SPEC-tempo, "The spike"), `spikes/tempo/RESULTS.md`; the method goes to the
      owner and into the spec. **Needs the owner's music and the Pixel 6.** The programs and the
      click tracks can be prepared without them. Size: L
- [x] tempo-2: `measure_tempo` and `tempo_fits` with the method chosen (2, 4). Size: M
- [x] tags-18: `write_bpm` for every format, a decimal value next to it replaced. Size: S
- [x] library-21: the write's check reads the BPM back. Size: S
- [x] tempo-3: the memory in `QueueDatabase` (a new version) and what clears it (10–12). Size: M
- [x] pipeline-18: the step in the job or the service, as the spike's timing says; only while
      plugged in; "Synchronise now"; undo and the app's own write; `fillable_items` adds `Bpm` in
      the same task, not before (1–3, 7–9, 13, 14). Size: L
- [x] app-shell-52: the BPM row with ×2 and ÷2, the deviation and "Use", its place in the write on
      leaving, the texts of 7 and 11 (5, 6). Size: M

### Phase 6: from the check of release 3 (owner, 2026-12-08)
- [x] lyrics-14: an instrumental record of LRCLIB's search counts only when no record of the answer has
      lyrics (SPEC-lyrics, "Lookup"). Size: S
- [x] identify-12: an album tag no release has gives the song no release (SPEC-identify 3). Size: S
- [x] `lofty` 0.26.0 (ADR 0003), its own commit, with the checks over real files. Size: M
- [x] tags-20: a second `ID3v2` tag no longer overwrites the first (found by those checks). Size: S
- [x] library-22: the run that waits for the charger no longer starts itself again without a pause
      (found on the emulator). Size: S
- [x] cover-5: every song gets a cover, also one whose album tag no release has ("Song - Single",
      "Album (Deluxe)"); the way there goes into SPEC-cover 4 first. Size: M
- [x] cover-6: a song whose own release has no picture at the archive takes another's too (SPEC-cover
      4). Size: S
- [x] app-shell-54: the cover's two buttons at the end of the swipe (SPEC-cover 12). Size: S
- [x] app-shell-55: a cover that loads by itself is chosen by a tap only (SPEC-cover 13). Size: S
- [x] tempo-4: a range in the BPM field ("120-130") is replaced by the measured whole number
      (SPEC-tempo 2). Size: S
- [x] `e48ad3a` took in release 3 but is no merge commit: its second parent, `d1d7da8` (`main`), was
      lost. Recorded by a0d8a95 before the merge to `main`. Size: S

### Checkpoint: Complete
- [x] Real files (CLAUDE.md, "Files from elsewhere"): the three new writes and their undo over the
      owner's music outside the repository, every format; the spike's songs with the app's code
- [x] On the Pixel 6 (2026-12-08): tried as far as `tasks/todo.md`, "Release 4: preparation", says; what
      was not is listed there
- [x] `scripts/check.sh full` green, CI green. A mutation run only if the owner asks (ADR 0010)
- [x] Review with the owner (2026-12-08: yes to the release); then release 4 (`docs/release-checklist.md`)

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| The clean-up takes a sung line away | High | Credits only at the edge, "in doubt, nothing", the run over real lyrics before the wiring, a preview for files, an undo step |
| No candidate reaches 90 % of the tempos | Medium | The spike comes before any building; the numbers go to the owner; the other four parts do not depend on it |
| Songs in 6/8 and 12/8 at three times the tempo | Medium | Counted apart in the spike; the owner decides whether the song view needs a way to mend it |
| The change to the write on leaving breaks release 3's cover choice | Medium | Its tests stay as they are and must pass; the other changes are added beside it |
| Release 3 needs a fix while release 4 is built | Medium | The fix goes to `main` and is merged into `release-4` |
| The new read version reads some 730 songs again after the update | Low | As with earlier versions: once, in the background |
| Typing or dragging stutters over 730 songs | Low | Only the rows already read are searched; 800 songs on the emulator, the owner's on the phone |

## Open Questions

lyrics-12 and tempo-1 are done (2026-12-07). Decided by the owner on 2026-12-08: `taktus` is used, LRC
headers go, and the song view gets no ×3 and ÷3 (SPEC-tempo, "The method"). Nothing is open.
