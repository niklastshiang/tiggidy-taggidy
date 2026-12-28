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
   the interview's result. (Changed at the checkpoint of 2026-12-22, see "The build of 2026-12-22": the new strings use the
   list from the start and the pass over the existing strings is the last build step, so that nothing is renamed twice.) The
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
of 702 keys would change). Each ends with open questions for the owner and Claude's or its author's recommendation. **All five were confirmed on 2026-12-22
at one checkpoint, see the next section;** the closing parts of app-shell-129, 113, 114 and 144 are now the one task app-shell-150, and the word-list pass is app-shell-145 to 149.

The interview: the owner answered its first question on 2026-12-22 (where he notices that a song's lyrics are wrong:
"im player") and put the rest off ("das interview machen wir später").

Into the interview, as fixed points: where the lyrics' times came from (C3) and a per-song shift of the times with a
mark for uncertain timing (idea 4).

Not in release 8, candidates for release 9: picking another match or entering a name for a song that is not
recognised (D3, idea 3); excluding folders and songs (C4). Not now: a list "needs a better file" (idea 2), the digest
(idea 1), the trial run (idea 5).

## The build of 2026-12-22 (owner: Ja at one checkpoint)

**What the owner did.** A reviewer found contradictions between the five drafts (two database versions, the renumbered
status tasks, two names for the song-level Retry, keys with two proposed texts, banned words, the order of the tasks
that edit `standingOf`). The owner was shown one checkpoint and answered "Ja" on 2026-12-22 to: fix the contradictions,
then build all tasks in the proposed order, with the recommendations as the answers to the open questions. So **every
open question of the five documents is answered with the recommendation written next to it** (said in exactly that
sense: "Ja" to the recommendations as a whole at one checkpoint; there is no quote per question). The Status lines of
`SPEC-status.md`, `SPEC-says-what-it-does.md`, `SPEC-setup-bar.md`, `SPEC-standings.md`, `SPEC-changes-shown.md` and
`docs/wording.md` say so. Nothing is built yet; the contradictions are fixed in the six documents.

**Two deviations the owner accepted (recorded as asked):**

1. **The single sentences were not read one by one.** The English and German strings of the specs and the word list are
   confirmed as a block. He sees them in screenshots after the build and may change them (the specs' own rule, "the owner
   approves the sentences before they are built", is thereby replaced by "the owner sees them afterwards").
2. **The drawing for the strip's mark "declined" is made during the build** (task app-shell-116 draws it into
   `docs/drawings/`, read by Claude as an image; app-shell-102 builds it), not approved before. He sees it in screenshots
   and may change it.

**What the owner decided explicitly at the checkpoint:**

- (a) New strings use the word list (`docs/wording.md`) from the start; the pass over the existing strings is the LAST
  build step (phase 7), replacing "the pass comes after the new screens".
- (b) Words: the whole run is "Jetzt bearbeiten" (EN "Work on songs now"); the timing is "takten / getaktet" (EN
  "time / timed"); "Rückgängig" / "Undo" is the one name; "Handy", not "Telefon"; "Ladegerät", not "Ladekabel"; "about 10
  minutes" / "etwa 10 Minuten" per song everywhere in the app; the song-level Retry is "Start over" / "Neu beginnen"; every
  other row of the list as its author picked it.
- (c) Exception to the list: the status card and the progress notification say "x of y songs done" / "x von y Songs
  fertig" (his own words of 2026-12-21). "done / fertig" is allowed for a run's progress (what the app has finished
  handling), "meets the bar / erfüllt die Messlatte" is the word for the bar (`docs/wording.md`, concept 10).
- (d) Two database steps, built in this order: the run journal of `SPEC-status.md` is **version 20** (library-33), the undo
  change record of `SPEC-changes-shown.md` is **version 21** (library-84). Changes written by releases 2 to 7 show "what
  exactly changed was not kept".
- (e) "Suggest it after all" works at the next run, not at once; for an item whose switch is off (for the cover the matching
  one of the two new switches) the card has no line and no button (rule 12a of `SPEC-standings.md`, with its test).
- (f) "Start over" gets a confirm dialog, stays its own menu entry next to "Look for suggestions", and keeps the owner's
  "no" answers.
- (g) Cover switches: whoever has the one switch off today has both off after the update (`SPEC-says-what-it-does.md` 18).
- (h) `SPEC-status.md` open questions 3, 6, 7, 8 as recommended; the switch for a network with a data limit lives in the
  settings, off by default.
- (i) The bar step comes after the mode step; "This takes many nights" is said from 100 songs.
- (j) Model download failures: six groups.

**The order.** Everything is built one task after the other (no two tasks run in parallel), each with its tests first and
the diff read before the commit. The order below respects every "After" column of the specs and the rule that tasks which
touch the same files do not run in parallel. In particular **app-shell-122 is built before app-shell-100 and 101**:
all three edit `standingOf`, `shownOn` and the `BarViews` cache (`BarStanding.kt`, `BarView.kt`, `list/BarViews.kt`).
No task waits for an owner's answer any more; what needs a phone or the owner's eyes stands in the last list and blocks
nothing. Sizes are those of the specs.

### Phase 1: status, part 1 (the journal, the permission rule, the numbers)

- [x] library-33 (S): `run_journal` table and store, **database version 20**; `SPEC-status.md` 9 to 11 — done: The app can now keep a journal of its last 100 runs of the job and the service, without a song, title or address in it (database version 20).
- [x] library-37b (S): a missing notification permission no longer stops the run (F4); the specs SPEC-library and SPEC-app-shell first; `SPEC-status.md` — done: The app now keeps working when notifications are switched off, and its pause notice and empty list name only the permissions that really stop it.
- [x] library-34 (M): `SongQueue.toHandOver`, `RunProgress`, `Progress` with x and y, the notification "x of y songs done" with a bar from the start of the hand-over, the journal row in the job's `finally`; `SPEC-status.md` 2a to 2d, 12 — done: The progress notification now says "x of y songs done" with a bar from the start of a run, the run publishes the same numbers for the status card, and every run of the job writes a row into the run journal.
- [x] pipeline-29 (S): hearing kind in `AligningNow`, the service's journal row; `SPEC-status.md` 13 — done: The status card can now tell a song that is heard for its genre from one that is timed, and the alignment service writes a row into the run journal when its loop is over.
- [x] library-35 (S): process-wide holder of `ServiceBreaker` and `LyricsLater` with a "closed until" accessor; `SPEC-status.md` 7 — done: The job's service doors and the songs that wait for LRCLIB now live in one place for the whole process, so the app can say which service did not answer and for how long.

### Phase 2: honest texts and the two cover switches

- [x] app-shell-120 (S): the honest texts of Part C, the legend line, the notes name the control by its string; `SPEC-says-what-it-does.md` 13 to 16 — done: The settings and the mode texts now say what "Just do it" changes in something that is already there (cut upload words, a broad genre, a BPM range), a legend says what bold means, and the notes name the undo button by its own name.
- [x] app-shell-121 (S): the store of the two cover switches, the migration (item g), `SettingsSnapshot`; `SPEC-says-what-it-does.md` 17, 18, 23 to 25 — done: The cover now has two switches in the settings store, fill missing covers and improve existing ones, and whoever had the one cover switch off before the update has both off after it.
- [x] pipeline-33 (S): the gate in `TagsAndCover` by `CoverSwitches.wants`; `SPEC-says-what-it-does.md` 19, 24 — done: The job now works on a song's cover only when the matching cover switch is on, fill for a song without a cover and improve for one with a cover, and remembers nothing for a song the switches keep it from.
- [x] app-shell-122 (S): `barView`, the `BarViews` cache key, `standingOf`'s waiting set, list counts; **built before app-shell-100 and 101**; `SPEC-says-what-it-does.md` 20, 22 — done: The list, the song view and the counts now read the cover item by the two switches: a song without a cover is not asked for it while fill is off, any cover meets it while improve is off, and a waiting cover suggestion of a kind the switches do not want no longer counts as waiting.
- [x] app-shell-123 (M): the settings screen with the two cover rows, the disabled quality buttons and note; `SPEC-says-what-it-does.md` 21, 26 — done: The settings now show the two cover switches, fill in missing covers and improve existing covers, with the cover size buttons switched off and a note while improving is off.

### Phase 3: standings (the declined item, the way back, low quality, Start over, the row)

- [x] app-shell-116 (S): draw the strip's segment and dot for "declined" and `ic_declined` into `docs/drawings/`, read as an image, before it is built; `SPEC-standings.md` 3 — done: The mark for a declined item is drawn (two short filled halves with a gap; a filled dot with a minus) in docs/drawings/release8/, read as an image, ready to be built.
- [x] app-shell-100 (S): `MarkState.DECLINED` and `shownOn`, after app-shell-122; `SPEC-standings.md` 1, 2 — done: A declined item now has its own mark state, declined, instead of reading as missing and not fillable; it is still no gap and the song still meets the bar.
- [x] app-shell-101 (S): `MarkState.LOW_QUALITY` from the verdict; `SPEC-standings.md` 16 — done: A song whose sound quality is red now has its own mark state, low quality, instead of reading as not fillable, and it stays a gap.
- [x] app-shell-102 (S): strip segment, dot, legend lines, spoken texts, `ic_declined` from the drawing; `SPEC-standings.md` 3, 4 — done: The strip now draws a declined item as two short halves with a gap, the song view shows it as a grey disc with a minus, and the legend and the spoken texts call it "declined by you" in both languages.
- [x] app-shell-103 (S): `barSummary` and the quality card's line, the "no yet" string test; `SPEC-standings.md` 5, 17, 18 — done: The summary of the song view now says "declined by you" by name and "sound quality is low" in its own words, never "yet" or "in this version", and the quality card says the app cannot change a red light.
- [x] app-shell-104 (S): `SongRow.declined`, `moreGaps` and the pure row resolver; `SPEC-standings.md` 26, 27 — done: Each row of the list now knows how many items were declined and how many gaps its first words leave unnamed, and one pure function picks the lead and the tail of its line by the twelve rows of the table.
- [x] app-shell-105 (M): `RowNote` with the tail that is never cut, texts, native graphics at font scale 2.0; `SPEC-standings.md` 26, 27 — done: The line under a song's strip now says "· 1 declined", "· 2 more missing" or "· low quality" after its first words, whole even at twice the font size where the first words give way, and "Sound quality is low" has its own words.
- [x] library-63 (S): `Declined.takeBackIn` and the requeue inside a caller's transaction; `SPEC-standings.md` 9, 15 — done: The app can now delete one item's declined answers for a song, only those given while the file said what the view was shown, and put the song back in the queue in the same transaction, so both go or neither does.
- [x] pipeline-52 (S): the one-item "ask again" for the way back; `SPEC-standings.md` 11 — done: The app can now forget, for one declined item and one file only, the remembered miss that would stop the next run from suggesting it again (name, album, year, track number, cover, lyrics, genre); a found value, a failure and every other item's memory stay.
- [x] app-shell-106 (M): `TakeBack`: claim, stamp comparison, one transaction, the results; `SPEC-standings.md` 9, 10, 14, 15 — done: The app can now take back one declined item for a song under the song's claim, only when the file is still the one the view showed, and deletes the no, forgets what held its suggestion back and queues the song in one transaction, ending as done, already gone, changed, gone, busy or no room, without writing the file or asking for write access.
- [x] app-shell-107 (M): the card "Declined by you" with "Suggest it after all", the rule that an item whose switch is off has no line (12a); `SPEC-standings.md` 8, 12a, 13. done: `SongState.declined` from the standings, `SongDeclinedCard`, `SongController.suggestAfterAll`, the real `TakeBack` in `SongWiring`, strings in both languages; tests for every bar item and each cover switch pair, both languages, the work-left test over the real wiring.
- [x] app-shell-108 (S): the follow-up after the commit, the charger text; `SPEC-standings.md` 12, 15. done: `TakeBack` asks for one follow-up run after the commit, `Done.waitsForCharger` from the plug state (the job hands songs over only while plugged in), the kill test; the charger text follows the plug state, not the item.
- [x] app-shell-109 (S): Start over keeps the noes; `SPEC-suggestions.md` 9, 12, 181 and the pipeline-28 table first; `SPEC-standings.md` 20. done: `SongRetry` no longer forgets the noes (and takes no `Declined`); the suggestions that wait still go; the spec says so in rules 9 and 12, the line at 181 and the pipeline-28 table, `SongRetryTest` changed with it (the two tests that said the noes go were seen red).
- [x] app-shell-110 (S): `RememberedMisses` replaces `canRetry`; `SPEC-standings.md` 23. done: one function over the lyric line, the taken-back note, identify, cover, tempo and genre/mood; `SongState.rememberedMisses` (Claude's choice: a tempo "no beat" is a miss, a tempo format the core cannot decode is not, as for the quality; a cover "from another release" is not; the pipeline part still reads the lyric line, so with the lyrics off the bar a failed memory offers nothing, as before).
- [x] app-shell-111 (M): Start over moves to the menu with the confirm dialog and the claim; `SPEC-standings.md` 21, 22, 25. done: `SongRetry.startOver` under the song's claim, the stamp compared, one transaction, ends done/changed/gone/busy/no room (written up as built in `SPEC-standings.md` D); the menu entry, the question, the note; the button left the lyrics card (and `ic_retry`); layout tests in native graphics (en/de, scale 1.0 and 2.0), pictures in `app/build/pictures/app-shell-111/`.
- [x] app-shell-112 (S): the texts that name Start over and the hints; `SPEC-standings.md` 24, 25. done: `song_fact_not_recognised_text` and `song_look_left_alone` name "Start over" in the menu (German "Interpret"), a hint line under each menu entry; the layout test reads both hints at font scale 1.0 and 2.0 in both languages (the dialog strings of table 25 came with app-shell-111).

### Phase 4: status, part 2 (the card)

- [x] app-shell-130 (S): the pass state (none yet, going, ended with n); `SPEC-status.md` 2g
- [x] app-shell-131 (S): the empty list's sentence names the blocking permissions (B8); `SPEC-status.md` 2f
- [x] app-shell-80 (M): first slice: the facts, the resolver with states 1, 2, 3, 5, 6, 10, 11, the card, the refresh; `SPEC-status.md` 1 to 8
- [x] app-shell-81 (M): states 4, 7, 8, 9, the button, the dialog's "running" line for hearing; `SPEC-status.md`
- [x] app-shell-92 (S): states 12 and 13, the card replaces `GrantsLeftNotice`, the edit of SPEC-write-grants 7; `SPEC-status.md` 2h
- [x] app-shell-82 (M): settings, "What the app is doing"; `SPEC-status.md` 14
- [x] app-shell-84 (S): F4's notice text; `SPEC-status.md` F4
- [x] app-shell-84b (S): the settings switch for the manual run on a network with a data limit (off by default) and the dialog line; `SPEC-status.md` F6
- [x] app-shell-83 (S): native-graphics tests of the card in every state, both languages, font scale 2.0; `SPEC-status.md`
- [x] app-shell-93 (S): German strings and native-graphics tests of states 12 and 13; `SPEC-status.md`
- [x] library-36 (S): the follow-ups F1 and F5, each with its table of ways to end; `SPEC-status.md` F1, F5
- [x] pipeline-30 (S): F2 (follow-up after the service) and F3 (journal and card line); `SPEC-status.md` F2, F3

### Phase 5: setup (the count, the mode step, the bar step)

- [x] library-44 (S): `MediaSource.countInScope`; `SPEC-says-what-it-does.md` 3
- [x] app-shell-124 (M): the mode step's existing-songs switch and the sentence (from 100 songs "many nights"); `SPEC-says-what-it-does.md` 1, 2, 4 to 6, 8
- [x] app-shell-125 (S): `SetupStep.BAR` after the mode step, state, `bar_chosen`, the model steps follow the bar; `SPEC-setup-bar.md` 1 to 9
- [x] app-shell-126 (S): `selectBar` and `confirmBar`, the hand-over, the update path; `SPEC-setup-bar.md`
- [x] app-shell-127 (M): the bar step's screen with twelve rows, the strings, the icon; `SPEC-setup-bar.md`
- [x] app-shell-128 (S): pictures and native layout of both steps, both languages, font scale 1.0 and 2.0; `SPEC-setup-bar.md`, `SPEC-says-what-it-does.md`

### Phase 6: changes shown (the undo card, the run's songs, the model download failures)

- [x] library-84 (S): column `undo.changes`, **database version 21** (after version 20), the pin of `INDEX_READ_VERSION`, the thumbnail measured; `SPEC-changes-shown.md` 10, 12
- [x] library-85 (M): `ChangeRecord` and its builder, stored in the step's transaction; `SPEC-changes-shown.md` 1, 2, 10, 13
- [x] library-86 (S): the read side: the newest step with its record, the older steps, the run's songs in one query; `SPEC-changes-shown.md` 5, 8, 14
- [x] models-46 (S): `ModelProblem.of` (six groups) and the short stored reasons; `SPEC-changes-shown.md` 18, 20, 21
- [x] app-shell-140 (S): the strings of A, B, C and the card's state; `SPEC-changes-shown.md` 3 to 9
- [x] app-shell-141 (M): the undo card in the song view; `SPEC-changes-shown.md` 3, 4, 11
- [x] app-shell-142 (M): the dialog of "Undo the last run" with the list of songs; `SPEC-changes-shown.md` 14 to 17
- [x] app-shell-143 (S): the model rows and the setup line say the reason and the next step; `SPEC-changes-shown.md` 19, 22

### Phase 7: the wording pass over the existing strings (the last build step)

- [x] app-shell-145 (S): the test that holds the list first (`docs/wording.md`, last section): banned words per language with their allow-lists (including the owner's exception for "done"), the allow-list's keys must exist, the quoted names equal the buttons they quote; red against the current files (run once without its list of known violations to see it red), committed with that list of the 118 old keys, which the next tasks empty
- [x] app-shell-146 (M): the pass, part 1: `channel_*`, `notification_*`, `setup_*`, `sync_*` (timing, "Work on songs now", "about 10 minutes", Herunterladen, Stecke/Zeige/Prüfe, Handy); `docs/wording.md`
- [x] app-shell-147 (M): the pass, part 2: `list_*` (not `list_accept_*`), `notice_*`, `row_*`, `search_hint`, `settings_*`, `licences_*`; `docs/wording.md`
- [x] app-shell-148 (M): the pass, part 3: `song_*`, `last_run_*`, `clean_up_*`, `list_accept_*`, `cover_*` ("Undo", "Start over", "Use", "Accept fills and repairs", COV); `docs/wording.md`
- [x] app-shell-149 (S): the rest of the list: the sentence that explains the bar, the card text with two numbers (A7) if the code gives both numbers, the voice section; the test's list of known violations is empty and the test is green; `docs/wording.md` — done: the 24 old settings keys now use the word list, the three settings texts of the list that no rule can read (the check title, the mode question, the two AcoustID imperatives) follow it, and the test has no list of known violations any more. Two things came in a later commit (2026-12-23): the sentence that explains the bar is the first line of the legend dialog (`marks_bar_sentence`, `MarksDialog`; no new place at the top of the list, the status card sits there; Claude's choice of wording, as `docs/wording.md` gives only its start), and the suggestions card says both numbers where they differ (`list_sugg_title_both`, from `ListState.suggestionSongs` and `writableSongs`, the same counts the accept dialog writes by; where writable is 0 the old title stays and the line `list_sugg_differs` follows; where the numbers are equal the card is unchanged; the notification keeps `list_sugg_title`). Tested with the real `ListStateBuilder` over real rows, and in German at font scale 2.0 (picture `app/build/pictures/app-shell-75/de-manual-light-scale2.png` read).

### Phase 8: closing

- [x] app-shell-150 (M): the one closing task (part 1, the entry for release 8, is built as a DRAFT for the owner to approve, in `NEWS_ENTRIES` and `SPEC-whats-new.md`, not shown before the number is raised to 8; part 2 follows): (1) the release's "what is new" entry (`SPEC-whats-new.md`: the declined mark and its way back, the status card, the setup's two steps, the two cover switches, "what the app changed", the download reasons), (2) the paragraphs of `SPEC-app-shell.md` (strip, row, legend, setup, settings, song view, the status card, the dialogs) and `SPEC-quality-check.md` 4, "about 10 minutes" in `SPEC-app-shell.md` and `SPEC-pipeline.md`, (3) the strings parity check (`StringsTest`: both languages carry the same keys; German proofread: umlauts, "die App"), (4) the README text the work needs (the cover warning of README line 134 and the others) **drafted into `tasks/`, not into README.md**: the owner approves README text. It takes over what was in app-shell-129, app-shell-113 and 114 and app-shell-144, and `SPEC-setup-bar.md`'s entry. — done (2026-12-23): (1) release 8's entry is in `NEWS_ENTRIES` and `SPEC-whats-new.md` as a **draft for the owner to approve** (five points, English and German; `MAX_POINTS` is five now; the window shows it only when the release number is raised to 8, the settings' button already shows the newest entry); (2) `SPEC-app-shell.md` has the section "Since release 8" and the corrected names (Work on songs now, Undo, about 10 minutes), `SPEC-quality-check.md` 4, `SPEC-library.md`, `SPEC-pipeline.md`, `SPEC-suggestions.md` 15 and `CAPABILITY-MAP.md` have their short paragraphs, `SPEC-status.md` table row 13 follows the built strings (its German text was never used), and the Status lines of the five delta specs say "built on 2026-12-22 and 23, not yet seen on a phone"; (3) `StringsTest` held both languages to the same keys and the same placeholders for strings only: it now holds plurals too (the same forms and placeholders; seen red by a temporary mismatch) and numbered or plain placeholders; the new keys are pinned; (4) the README text is drafted into `tasks/release-8-readme-draft.md`, README.md untouched. **Dead code checked, nothing removed:** `ic_retry` and `settings_sub_cover` were already gone; `settings_sub_fills` is read (`SettingsTexts.kt`, `HonestTextsTest`); `GrantsLeftNotice` is still reached while the status card's state is null (`ListScreen`, `ListGrantsCardTest`); `ListController.takeBackLastRun` has no caller on the screen (the top bar's button asks a question that `confirmTakeBackRun` answers), but its constructor parameter, `LastRunUndo.takeBack` and `UndoTaker.takeBackLastRun` are one chain that SPEC-undo 5 and 9 describe and `UndoTakeBackTest`, `AcceptAllTest`, `LastRunUndoTest` test: kept, the owner decides whether the chain goes. **Found, not done:** the list card's button `list_sugg_accept_all` still says "Accept all" / "Alle übernehmen" while `docs/wording.md` (A7, 1) and the dialog say "Accept fills and repairs"; the button is held to one line (`maxLines = 1`), so the longer German text needs a layout decision first.

### Open phone and eyes steps (blocks no task above)

Everything below is something this build could not see. Nothing of it blocks a task; all of it blocks the release. Pictures are in `app/build/pictures/<task>/` (made by the tests of `scripts/check.sh task`; not in git), drawings in `docs/drawings/release8/`.

**On the phones (Pixel 6 and Pixel 9, GrapheneOS; the owner's Pixel 6 for the real library)**

- [ ] The second round of the user's view: the 14 steps of `docs/user-view-release-8.md`; step 5 decides A8 (a change of Explicit, BPM or cover when the app is swiped away: lost or kept).
- [ ] app-shell-115: steps 2, 3 and 8 of that document (the declined item, low quality, the row) with screenshots read.
- [ ] `SPEC-status.md`, success criteria 2 to 9, and its "Not verified in the code on 2026-12-22": the card in each state on the phone, `WorkInfo` of the job, a process that stays alive between runs, the cost of the count on 10 000 songs, the run journal after a kill, the switch for a network with a data limit.
- [ ] `SPEC-says-what-it-does.md`, success criteria, and its "Not verified in the code": the setup on the Pixel 6 (was app-shell-129): a fresh install, both new steps (the mode step with its existing-songs sentence, the bar step), both languages, font scale 2.0, with and without the music permission; the count on the owner's phone; the update from release 7's database and settings (`cover_improve` migration: one switch off before means both off after).
- [ ] `SPEC-setup-bar.md`, success criteria: the update path (a finished setup does not see the bar step; `bar_chosen` stays unset).
- [ ] `SPEC-standings.md`, success criteria: the way back ("Suggest it after all") on a real song, at the next run and at the charger; "Start over" with its question on a song that was not recognised; the row's tails on a long German title at font scale 2.0.
- [ ] `SPEC-changes-shown.md`, success criteria 2 to 6 (app-shell-144): the undo card and the dialog of "Undo the last run" after real writes, a failed model download (airplane mode in the middle, a full disk) with the reason and the next step read in German.
- [ ] The upgrade from release 7's database on a phone: install release 8 over release 7 with songs, undo steps and declined answers in it; versions 20 and 21 are created, the old steps read "what exactly changed was not kept", nothing is lost (`QueueDatabase` versions 20 and 21).
- [ ] The update window: with the number raised to 8, an update from release 7 shows release 8's entry once (draft text), a fresh install none.

**Over real files (CLAUDE.md, "Files from elsewhere"; outside the repository, several sources)**

- [ ] The cover gate (`SPEC-says-what-it-does.md`, Testing Strategy): both switches over real files with a cover, with none, with a back cover alone, with a cover that does not decode; real broken covers for the thumbnails (`SPEC-changes-shown.md`, the thumbnail measured in library-84).
- [ ] The change records over real files of several sources (the owner's own, free-licensed ones): written by the real writers, read back, compared with the card; a change of release 2 to 7 shows no details.

**What the owner reads**

- [ ] The new and changed texts, in both languages, in the files that hold them: `app/src/main/res/values/strings.xml` and `values-de/strings.xml` (the keys of `docs/wording.md`, the new card `list_sugg_title_both`, `list_sugg_differs`, the legend's `marks_bar_sentence`, the status card `status_*`, `song_declined_*`, `song_undo_*`, `model_problem_*`, `setup_bar_*`, `settings_cover_*`, `settings_mode_*`). Claude's choices in them: the German of `list_sugg_title_both` says "davon sofort übernehmbar: n" (one form for every number) where `docs/wording.md` proposed "davon lassen sich n sofort übernehmen".
- [x] The release 8 entry of the update window (a draft): `SPEC-whats-new.md`, "Release 8's entry", and `news_8_*` in the two strings files.
- [x] The README text of `tasks/release-8-readme-draft.md`.
- [ ] The pictures, light and dark, English and German, font scale 1.0 and 2.0: `app/build/pictures/app-shell-75/` (the list with the card, the question, the run), `app-shell-79/` (the update window, `*-eight-*`), `app-shell-111/` (Start over), and the others, each named by its task: `app-shell-80` (the status card), `-82` and `-84b` (the settings' status section and the data-limit switch), `-102` (the strip and the song view's marks), `-105` (the row's tails), `-107` (the declined card), `-123` (the cover switches), `-128` (the setup's mode and bar steps), `-141` (the undo card), `-142` (the dialog of "Undo the last run"), `-143` (the model rows), `-148` (the cover swipe's end tile, COV), `-74` (the song's suggestions), `-76` (the mode in the settings and the setup), `-78` (the song's look-up notes), the last three changed by the word pass; the strip's mark for "declined" in `docs/drawings/release8/` (two accepted deviations: he sees it afterwards and may change it).
- [ ] The card's button: "Accept all" or "Accept fills and repairs" (see app-shell-150, found).

### Known open points of the review of 2026-12-23 (no code; the owner decides whether any of them is worth a task)

Found by the two reviewers of `git log 4f2ee06..HEAD`, read and kept as they are after the fixes F1 to F8:

- **The progress bar can step back.** When songs that were set aside return in the middle of a run, or after a process is killed between a run and its continuation, the number of songs left grows again, and so the bar of "x of y songs done" can go backwards.
- **A cover switch turned off after a song's lookup began does not stop that song's cover write.** The switch is read when the song's step starts; the write of that one song still follows.
- **A waiting manual continuation keeps its mobile-data permission when the switch is turned off afterwards.** The continuation was asked for under the switch as it was.
- **The status card can say "cannot tell" until the next reading** when songs wait for the app and no pass is going.
- **After "Suggest it after all" on mobile data the note does not say that the look waits for a network without a data limit.** The status card's state 6 does say it.
- **The list card's button still says "Accept all"** while its dialog says "Accept fills and repairs" (also under "What the owner reads" above).
- **"Start over" stays offered after the run when the same misses are remembered again.** By design: the miss is remembered with the date of the next look, the row says it, and "Start over" is the way to look at once (second phone round, 2026-12-23, finding seen and kept).
- **"Suggest it after all" promised a look that did not come** for a song the app leaves alone (found by reading on
  2026-12-28): mended the same day (SPEC-standings, fix F22), not seen on a phone.
- **The launcher's second entry "Tiggidy setup (debug)" exists in debug builds only.** Read on 2026-12-23: the activity and its label `setup_debug_label` are in `app/src/debug/` (`AndroidManifest.xml`, `res/values/strings.xml`); `app/src/main/AndroidManifest.xml` has the one launcher activity and `app/src/release/` has no manifest, so a release build has no second entry.
- **The legend dialog's last entry is below the fold on a Pixel 6 until the dialog is scrolled.** The dialog scrolls; no change.

### Seen on the Pixel 6, and reviewed (2026-12-23)

Two reviewers with a fresh context read the build (library and pipeline; the shell): eight faults, all real when
looked up, mended in b021418 to 86b5b86 (the change record's memory bound; the retry chains' bound of 15 minutes, 1
hour, 4 hours; a tap on "Start over" or "Suggest it after all" while the job or the service has the song, with a
counter per song, **database version 22**; a tap for a song without a queue row; pictures deleted after the commit;
counts that follow the cover switches; the status reading only while the screen is started; an end of its own for
unexpected errors). Six smaller points are recorded as known in fbd5070.

Three rounds on the owner's test phone, the Pixel 6 (GrapheneOS, German, 54 test songs; debug builds installed over
the build that was on it, by a subagent with adb; screenshots in the session's scratchpad, not kept):

- Round 1 (28d7205): the update over the old build and the upgrade to database version 21 worked, no exception in
  the log. Found: a declined suggestion for an item the file already has had no way back; the run journal
  contradicted itself; songs not due were taken at every run; contradicting help for a damaged file; a cut row;
  shed notifications; texts. Mended in 0e4a52a to d57ab48, and the unit tests' heap raised to 1 GB (8cac38b: the
  suite died of OutOfMemoryError locally and in CI run 51329233070).
- Round 2 (d57ab48): the upgrade to version 22 worked; eight of nine fixes held; the declined year of the test was
  taken back through the new card, so the phone is as before. Found: the run counted songs it leaves alone ("0 of
  3"); "low quality" beside "damaged"; "not yet" back in the strip; a stale card after the way back; texts. Mended
  in 2911ffc to 86cc82b.
- Round 3 (86cc82b, fifteen minutes): those five fixes hold.

Open after round 3 (not built):

- [x] The quality card's headline still says "Niedrig · AAC 272 kbit/s" in red above "Die Datei ist beschädigt" for
      a damaged file. Mended (SPEC-standings F20): the headline says "Beschädigt" / "Damaged" for the damage rows.
- [x] A manual run's journal row says "Kein weiterer Lauf geplant" while the regular look is due in minutes; the
      row's heading says "Songs bearbeitet" also when no song was done. Mended (SPEC-status F21): "Kein Folgelauf
      geplant: …" and the heading "Nichts zu tun".
- [ ] The status card was seen at work once only, for under ten seconds ("0 von 3", before the count was mended);
      no run on the test phone lasts long enough. A run over a large library, with "x of y" moving, is a step for
      the owner's Pixel 9 Pro XL.
- [ ] Not seen on any phone: the setup's two new steps (they need a fresh install), the status card's waiting
      states (unplugged, mobile data, a service that does not answer), a failed model download, the two-number
      suggestions card, "before → after" for a change written by this build, GrapheneOS's block of background
      writes, and everything on the Pixel 9 Pro XL.

## Towards the release (2026-12-28)

- [x] The checks of `docs/release-checklist.md` that need no phone, no signing key and no Google host: the versions (ADR
      0003), the lessons, the code changed after the reviews of 2026-12-23 (b021418 to 15da14c) read once more, the
      README's passages, the draft of the notes (`tasks/release-8-notes.md`), the number 8.
- [x] The interview on the lyrics: **not needed for release 8 as it is built** (Claude's reading: the owner put it off on
      2026-12-22, "das interview machen wir später", and dropped the new view of the lyrics on 2026-12-23). Its points
      stay below for a later release.
- [x] The catcher, chosen by the owner on 2026-12-28: "It tells you what it did last night".
- [x] The owner approved the first paragraph of the notes, the texts of the update window and the README on 2026-12-28
      ("passt alles").
- [x] The look on the Pixel 9 Pro XL (2026-12-28, three rounds by Claude over wireless debugging, with the owner's phone
      and permission): fixes F23, F24 and F25 came from it and from the emulator, and were seen working there. Not tried:
      work at the charger, the update from release 7, dark mode.
- [x] The release commit: the README's latest release, what the Pixel 9 Pro XL showed in "Release 8 was tried", the AI
      cost. The badges were not drawn again: the cloud session cannot reach shieldcn.dev.
- [ ] The tag `v8` on `main` (ADR 0013), the owner's approval of the signing, his try of the draft's APK, his "Publish
      release".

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

- ~~The synced lyrics in Material 3 Expressive style (owner, 2026-12-02); a drawing first.~~ Dropped by the owner on
  2026-12-23: "Die neue Ansicht mit den Lyrics würde ich verwerfen, aktuell ist sie super". The lyrics card of the
  song view stays as it is.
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
