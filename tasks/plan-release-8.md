# Implementation Plan: release 8, the lyrics

Status: begun on 2026-12-21, the day release 7 went out. **No intent yet:** the owner decided the theme on 2026-12-17
("für Release 8 machen wir die Lyrics"); the interview (`interview-me`) comes first, its result goes to
`docs/intent/release-8.md`, then the specs and drawings, then the tasks of the theme. This file holds until then what
was built without the interview, because the owner had decided it before, and what the interview has to settle.

- **The branch `release-8`**, from main at 1bb18b2; the tag will be `v8`.

## Built before the interview (owner, 2026-12-21: "mach mit v8 weiter, so weit du kannst ohne mich")

Both were decided by the owner on 2026-12-19 and left for release 8. Each was built by a subagent, tests first, and
reviewed by a second one with a fresh context; no must-fix in either review. Neither was seen on a phone.

- [x] **app-shell-98** (commits b66fdf5, 4bdb46b; `SPEC-write-grants.md`, "R4"): a write request is sent without
      `MANAGE_MEDIA` only at the owner's own tap. One gate in `GrantTaker` (`atTheTap`, false by default); the job, the
      alignment loop and service, the indexer, "Look for suggestions" and the automatic sweep send nothing and their
      songs wait as in the no-window case; the song view's write, the lyrics clean-up, the undo and "Accept all" send.
      Tests: `GrantTakerTest`, `NoRequestWithoutManageMediaTest`, one in `AlignmentLoopTest` (the real loop) and one in
      `AcceptAllTest` (the real sweep), each seen red but two that hold behaviour the code already had (the author's
      report); the source-reading test is a tripwire for the wiring's flags only.
- [x] **lyrics-16** (commits 546e964, cd90513; `SPEC-lyrics-artist-fallback.md`, rule 9): after three runs in which a
      song's lookup ended "try later" only because a further LRCLIB request failed, the whole tag's result is kept
      (plain lyrics go to the alignment, nothing found becomes the remembered miss, instrumental is taken). The count
      is the column `pipeline.later_failures` (database version 18), under the file's stamp; a failure of the
      whole-tag request is never counted. Tests in `PipelineMemoryTest`, `PipelineTest`, `LrclibArtistFallbackTest`,
      `LyricsGuardKeepsWholeTest`, `QueueDatabaseUpgradeTest`; eight guards were not seen red (listed in the author's
      report: they hold behaviour that already held).
- [x] **Spike: Opus decoding** (commit e811790; `spikes/opus-decoding/RESULTS.md`; facts only, no product code): it can
      be done. libopus through `symphonia-adapter-libopus` is exact on the mono and stereo files and needs cmake;
      `opus-pure` is the best pure-Rust decoder tried (largest difference 4.7e-5); `opus-decoder`, the one SPEC-audio
      names, is not usable. Tried on 16 generated files only, no real music, no phone.

## The owner's answers of 2026-12-21, and what was built from them

Claude gave a recommendation for each of six open points of the work above; the owner answered "ja." to all of them.

- [x] **app-shell-99** (commit 801c060; `SPEC-write-grants.md`, "R4"; `SPEC-suggestions.md` 10 and 17): "Look for
      suggestions" is the owner's tap and may send the write request without `MANAGE_MEDIA`; "Accept all" sends none at
      its tap without the permission (no dialog after which nothing is written), and the run ends "no write access" as
      before. The diff was read by Claude, not by a second subagent (five files, two lines of product code changed).
- [x] **lyrics-17** (commit 9b196f9; `SPEC-lyrics-artist-fallback.md`, rule 9): at most one failing run is counted per
      day, the third counted day keeps the whole tag's result (before: the fourth run), and a new title or artist
      starts the count over (the owner's edit; an accepted name suggestion too, Claude's choice). A second column,
      `pipeline.later_day`, database version 19. Reviewed by a second subagent, no must-fix; the tests were seen red by
      mutations (the author's report lists four that were not).
- [x] **Opus is not built now** (commit 5d1799c, `SPEC-audio.md`): 3 of about 1800 songs, which get tags, cover and
      LRCLIB's lyrics today. If later: libopus through `symphonia-adapter-libopus` (needs cmake in the container and
      CI). `opus-decoder` is no longer named as the candidate.

Left open in `SPEC-lyrics-artist-fallback.md`, "Open questions": (c) a `trying` row with a count can stay after a kept
or declined lyrics suggestion; (d) an I/O error after the count was raised delays the keeping by a day.

## The app from its user's view (owner, 2026-12-21)

The owner asked for an analysis for this release: "ob aus Nutzersicht die Oberfläche und die Features gut
funktionieren, konsistent sind und was fehlen könnte oder so. und was logisch ist". A first round, by reading only
(code, both languages' strings, specs, some screenshots; nothing seen running), is `docs/user-view-release-8.md`:
findings on consistency, logic, what is missing, dead ends, what works well, and 14 steps to check on a phone.
Nothing in it was decided by the document itself, and nothing of it is built.

- [x] The owner went through it with Claude on 2026-12-22, group by group; Claude gave a recommendation for each and
      the owner answered "ja" to every one. The decisions are below. Nothing of them is built or specified yet: each
      gets its spec first, and the owner sees the wordings and the word list before they are built. No task ids yet.
- [ ] The second round on a phone: the 14 steps of the document.

### Decided for release 8 (owner, 2026-12-22, "ja" to each of Claude's nine recommendations)

1. **A declined item gets its own state (B1, D1).** "Declined by you" with its own mark in the strip and its own text,
   instead of "cannot be filled in this version"; the song still counts as done. In the song view each declined item
   gets a way back ("suggest it after all") that takes back that one "no" only.
2. **The setup says what the app will do (B3, C6).** "Just do it" stays preselected and existing songs stay on; the
   step for the way of working gets a sentence that the songs already on the phone are worked on too and that this
   takes many nights, with the same switch as in the settings (and the number of songs, if it is known at that point:
   not checked yet). The setup step for the bar (`SPEC-setup-bar.md`, still a draft) belongs to the same work
   (Claude's reading of the "ja", told to the owner). No trial run (idea 5).
3. **The settings and the setup say what "Just do it" really changes (B2, A9).** Texts only, no change of behaviour:
   the sub-lines for title, artist, genre and cover name the cutting of additions, the more precise genre and the
   replaced small cover; the mode's note says that the app also improves what is there. The sub-lines then say in
   words what bold and grey mean today. The sentences go to the owner in German and English before they are built.
4. **The status card (C1, D4, D5, B8, B10).** `SPEC-status.md` is built in release 8; "x of y songs done" with a
   running bar (owner, 2026-12-21) is its state "working", not a display of its own. With it F4 and F6 as the owner
   decided them on 2026-12-18, a state for songs that wait for the app to be opened where the system blocks
   background writes (D4), and the empty list's sentence narrowed to the permissions that block (B8). The spec is
   still a draft; its open questions 3, 6, 7 and 8 are put to the owner when it is confirmed.
5. **One pass over the wording, with a word list first (A1 to A7, A4, B7, C7).** The list fixes one German and one
   English word per concept and is confirmed by the owner; a test holds it. Claude's proposals for it:
   "synchronisieren" only for the result ("synchronisierte Songtexte"), the button for the whole run "Jetzt
   bearbeiten", the timing "getaktet"; "Rückgängig" as the one name, "Zurücknehmen" goes. The list is drafted before
   the interview's result, the pass itself comes after the new screens, so that nothing is renamed twice. The
   interval's text (B7) and "COV" (C7) are part of the pass.
6. **What the app changed (C2, C3).** The undo card in the song view shows "before → after" per changed item, in the
   form of the suggestions (whether the app keeps enough for it is not checked yet); the dialog of "take back the last
   run" lists the run's songs. Where the lyrics' times came from (LRCLIB or timed on the phone) is a fixed point of
   the interview. No "since your last visit" digest now (idea 1): the status card and the dialog's list first.
7. **Quality and looking again (B4, D2, C5, B9).** A low-quality song gets a state and text of its own that promises
   nothing ("the app cannot change this, only a better file can"); it stays a gap. Retry moves out of the lyrics card
   to a place for the whole song and is offered whenever a miss is remembered for any item; its text says what is
   lost; it no longer takes the owner's "no" answers with it (those have 1's way back).
8. **The row and the cover switch (B5, B6, A8).** The row shows the other gaps beside the lyrics' state. The cover
   switch becomes two: fill a missing cover, and improve an existing one (replace and shrink). A8 (a change of
   Explicit, BPM or cover when the app is swiped away) is checked on a phone first (step 5); if it is lost, that is a
   fault to mend; no "Save" button.
9. **Small ones (C8, C9).** A failed model download shows a translated reason with a next step, for the three reasons
   the code has. Release 8's "what is new" entry comes with the release, as for every release.

### Drafted for those decisions (2026-12-22; the owner typed `/build auto`, which needs a spec first)

Five subagents wrote drafts the same day, each from the code; none is confirmed by the owner, nothing is built.
`SPEC-standings.md` (decisions 1, 7 and the row of 8; app-shell-100 to 115, library-63, pipeline-52),
`SPEC-says-what-it-does.md` with the updated `SPEC-setup-bar.md` (decisions 2, 3 and the cover switches of 8;
app-shell-120 to 129, pipeline-33, library-44), the updated `SPEC-status.md` (decision 4; its two new shell tasks are
app-shell-130 and 131, renumbered by Claude because 100 and 101 were taken), `SPEC-changes-shown.md` (decisions 6 and
9; library-84 to 86, models-46, app-shell-140 to 144) and the word list `docs/wording.md` (decision 5; 27 concepts, 118
of 702 keys would change). Each ends with open questions for the owner and Claude's or its author's recommendation.

The interview: the owner answered its first question on 2026-12-22 (where he notices that a song's lyrics are wrong:
"im player") and put the rest off ("das interview machen wir später").

Into the interview, as fixed points: where the lyrics' times came from (C3) and a per-song shift of the times with a
mark for uncertain timing (idea 4).

Not in release 8, candidates for release 9: picking another match or entering a name for a song that is not
recognised (D3, idea 3); excluding folders and songs (C4). Not now: a list "needs a better file" (idea 2), the digest
(idea 1), the trial run (idea 5).

## What the interview has to settle (read from the files on 2026-12-21 by a subagent; nothing here is decided)

Facts the theme rests on:

- The app plays no audio and does not know another player's position (no player, no media session, no notification
  listener in the code or the manifest). Lyrics "running along" with the music would need one of them; the intent
  (`docs/intent/tiggidy-taggidy.md`, "progress as running lyrics") only names lines falling into place **while a song
  is aligned**, as an idea.
- Only line times exist. The alignment works over characters inside but keeps each line's start only; word times are
  out of scope in `SPEC-lyrics.md`, and nothing writes enhanced LRC.
- The song view's lyrics card: three lines folded, a time pill and the text, a timed and an untimed line look the
  same but for "—" in the pill (`shell/song/SongParts.kt`).
- Nothing was measured for "a text that is incomplete" since the owner's example of 2026-12-02 ("Trillionaire
  Club"); the length of the stretches without a line does not leave the core today.

Candidates, with who brought them:

- The synced lyrics in Material 3 Expressive style (owner, 2026-12-02); a drawing first.
- Noticing a text that is incomplete (owner, 2026-12-02); needs measuring on songs with known repeats before a rule.
- Asking LRCLIB again earlier after a remembered miss, or a "look again" by hand (owner, 2026-12-19); changes
  SPEC-pipeline decision 4.
- "x of y songs done" with a running bar (owner, 2026-12-21, "für nächstes Release"); near the draft `SPEC-status.md`.
- The rest of the suggestions, moved from release 7 (owner, 2026-12-18): the status card (`SPEC-status.md`) and the
  setup step for the bar (`SPEC-setup-bar.md`), both unconfirmed drafts. Open there: SPEC-status questions 3 (F3), 6,
  7 and 8; SPEC-setup-bar question 2 and the German lines. library-36 (the follow-ups F1, F2, F5; owner, "5. ja")
  waits for the spec's confirmation.
- ~~Opus decoding~~: not built now (owner, 2026-12-21, see above).
- Lyrics beside lyrics in another language (found 2026-12-11; whether it is a bug is not decided).
- Publishing aligned lyrics back to LRCLIB (an open owner question of `SPEC-lyrics.md`).
- Kept from release 7's reviews: R8 and Qa in `tasks/plan-release-7.md`.
