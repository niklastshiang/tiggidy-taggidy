# Delta spec: what the app says it does — the setup, the honest texts, the two cover switches

Status: Confirmed by the owner on 2026-12-22 at one checkpoint ("Ja" to the recommendations as a whole, with the instruction to fix the contradictions between the drafts and then build all tasks in the proposed order). He did not read the single sentences, and the strip's mark for "declined" is drawn during the build; he sees the texts and the drawing in screenshots afterwards and may change them. Release 8. Every open question below is answered with Claude's recommendation (owner, 2026-12-22, "Ja" at that checkpoint as a whole, not per question). The build order is in `tasks/plan-release-8.md`, "The build of 2026-12-22". The owner said "ja" on 2026-12-22 to items 2, 3 and 8 (the cover switch only) of "Decided for release 8" in `tasks/plan-release-8.md`, which come from findings B2, B3, B6, A9 and C6 of `docs/user-view-release-8.md`. The sentences below use the word list (`docs/wording.md`) from the start (owner, 2026-12-22); he approves them in screenshots after the build. Changes `app-shell` (setup, settings, list, song view), `pipeline` (the cover's gate) and `library` (one count). Read from the code on 2026-12-22.

The setup step for the bar is `SPEC-setup-bar.md` (brought up to date the same day); the two belong together as one piece of work (Part B).

What does not change: what is looked up, heard, aligned or checked; the charger, network and battery rules; the default mode ("Just do it", `WriteMode.DEFAULT = AUTOMATIC`); existing songs are on by default; the Rust core (`BarItem`, `plan`, `check_bar` stay as they are); no trial run (idea 5 of the plan: not now).

## What the code does today (read 2026-12-22)

### The setup's order, and what is known at the way-of-working step

- `SetupStep` (`shell/setup/Requirements.kt:11`) has nine steps; `WRITE_MODE` is the third, after `READ_MEDIA_AUDIO` and `ACCESS_MEDIA_LOCATION`. A step can be skipped (`SetupFlow.advance`), but not `WRITE_MODE` while it is unanswered (`SetupFlow.kt`, `advance`). So the music permission is usually, not always, granted when the mode step opens.
- **The index is empty at that step.** The first scan runs only after the last step (`SetupFlow.moveOn`: `SetupState.Scanning`, `scan.run()`, then `store.finished = true`). The songs get their origin in `SongQueue.enqueue` (`library/SongQueue.kt:56`): "the first fill is all backlog" (`Origin.BACKLOG`) — and that fill is made by the scan's refresh. Before it the app holds no number of songs. `ScanProgress.total` (`SongIndexer.kt:250`) exists only while the scan runs.
- A number would have to come from the media store: `MediaStoreSource.rowsModifiedAbove(volume, null)` (`library/MediaIndex.kt:142`) returns every row, and `inScope` (`library/Scope.kt`: path under Music/ or Download/, seven MIME types, not pending) is the filter the queue uses. Nothing in the code counts them without enqueuing. So a count is **one new small read**, possible only with `READ_MEDIA_AUDIO` granted.
- "Also work on existing songs" is `ExistingSongsStore` (`library/ExistingSongs.kt`, preferences "library", key `work_on_existing_songs`, default true), reached by the settings through `SettingsStore.workOnExisting` (`Settings.kt:129`) and `SettingsController.setWorkOnExisting` (`SettingsController.kt:355`). It is read by the worker (`LibraryWorker.kt:206, 257`), the service (`AlignmentService.kt:168`), the list (`ListStateBuilder.kt:188, 252`). It is written with `apply()`, no commit. No preference listener exists in the app (searched): a write starts no run.
- The mode step stores the choice by "Continue" (`confirmMode`: off the main thread, a second press ignored, the step stays when the store cannot take it). Taps change only the flow's state (`selectMode`).

### What "Just do it" changes in an item that is not empty

Read from the code and the README's "Warnings and limits". The write only touches an item of the bar (`NameCleaning.of`, `TagsAndCover` read `bar()`). In "Ask first" each of these is a suggestion (`SuggestionKind.MENDS`, `library/Suggestions.kt:32`: "junk, a small cover, a top category").

| # | Item | What the app changes although something is there | Where |
| --- | --- | --- | --- |
| C1 | Title | Takes off a last part after a vertical bar or " - " that only says what kind of upload it is ("(Official Video)", "[HD]", "Lyrics", "4K" and the like), a bracketed such part, and the artist's name at the front (after " - ", " – ", " — "). Never leaves it empty. | `core/src/identify/names.rs:12-60` (`clean_names`, STRONG and WEAK words), `pipeline/NameCleaning.kt` |
| C2 | Artist | Takes off a trailing " - Topic" (repeated). Never leaves it empty. | `names.rs:52, 62` |
| C3 | Genre | A genre that has only top categories ("Electronic") counts as missing and is **replaced as a whole** by the subgenre from MusicBrainz or heard. | `core/src/tags/bar.rs:50, 197` (`TOP_CATEGORIES`, `has_subgenre`), `TagsAndCover.kt:333` (`missesGenre`) |
| C4 | Cover, too small or not square | Replaced by the album's agreed cover, or by the archive's front, when the new one is better. "Good" is the shorter side at least the owner's step (500, 600 or 800 px) and the sides at most 2 % apart. | `core/src/cover/plan.rs:154-168` (`plan`), `bar.rs:44, 182` (`cover_ok`) |
| C5 | Cover of another release | A cover whose picture equals another release's front is replaced by the right release's front. | `plan.rs:191` (`wrong_cover`, `ReplaceWrong`), `Coverer.kt` |
| C6 | Cover too large | A cover whose longer side is over 1200 px or whose file is over 1 000 000 bytes is re-encoded smaller (JPEG, quality 90 down to 75). It meets the bar before; this is not about the bar. | `core/src/cover/mod.rs:70-78`, `cover/Pictures.kt:67-91` (`shrink`), `plan.rs:157` |
| C7 | BPM | A range such as "120-130" counts as empty and a whole number replaces it. | `core/src/tags/bpm.rs:88, 144` |
| C8 | Cover that does not decode | The bytes count as "no cover" for the plan (`current = null`) and are replaced. | `Coverer.kt` (`current?.let(Pictures::facts)`), `plan.rs` |

Before a cover is changed the one the song had is kept (`BeforeCovers`), and every write can be taken back. A back cover alone is left alone (`readCoverToReplace`, `TagsAndCover.kt`). Album, year and track number that **differ** from the file are only suggested, also in "Just do it" (`SuggestionKind.DIFFERS`, `SuggestionPlans.kt`); mood and lyrics: see "Not verified". Nothing else was found.

### What bold and grey mean in the settings today (A9)

`BarItem.isFilled` (`shell/settings/SettingsTexts.kt:42`) is true for title, artist, album, year, track number, cover and BPM: their sub-lines are drawn in the primary colour, bold. The other four (subgenre, mood, synced lyrics, quality) are plain grey. The comment names the rule as "the sub-line says the app fills it". It is stale: subgenre, mood and lyrics are also filled by the app, from a lookup or a model; quality is only checked. So in words today: **bold = the app fills it in from the tags' own lookups or measures it when it is empty; grey = looked up or heard with a model, or only checked.** The difference is not explained anywhere.

### How the one cover switch is read today

There is no cover setting of its own: the switch is the bar item `BarItem.COVER`, stored as `bar_COVER` (default true, `Settings.kt:72`). Everything reads the one boolean through `barItems`:

- **Pipeline:** `TagsAndCover.wanted/due/read` (`pipeline/TagsAndCover.kt:83, 98, 115`): `coverWanted = COVER in bar()` gates finding, replacing and shrinking alike; wired at `ExtrasWiring.kt:422`. The core's `plan` does the rest: it knows no switch.
- **Bar view:** `barView` (`shell/BarView.kt:53`) passes `items` and the quality's `minPx` to `checkBar`; the cover is met when a cover is there, the sides at most 2 % apart, the shorter side at least `minPx` (`bar.rs:171, 182`). `BarViews` caches by `items to coverQuality` (`BarViews.kt`).
- **Standing:** `BarStandings` (`shell/BarStanding.kt`) asks only the items of the view's marks; `BarItem.COVER` maps to `SuggestionItem.COVER` (line 188).
- **Suggestions:** a cover plan is stored as `SuggestionItem.COVER` with kind `FILLS` when the file has none and `MENDS` when it has one (`SuggestionPlans.kt`, `kind(row?.cover == null)`). Those rows exist only for an item that passed the same gate.
- **Settings screen:** one row per `BarItem` (`SettingsState.kt:203`), sub-line `settings_sub_cover` with the minimum size; the quality buttons (`settings_cover_title`) below.
- **The index** keeps no bar result ("The bar result is not kept", `SongIndex.kt`), so a change of what `barView` returns does not need `INDEX_READ_VERSION` (CLAUDE.md, "Reader changes").

## What changes

### Part A — the setup says that existing songs are worked on too

1. **The mode step gets one note and the existing-songs switch.** Below the two radios and the existing note (`setup_mode_note_*`) the step shows a switch "Also work on existing songs" (the settings' label, `settings_work_existing`, the same key) and, above it, one sentence that says what the switch does. The switch is **on** when the step opens, from `ExistingSongsStore.workOnExisting` (default true). "Just do it" stays preselected (`WriteMode.DEFAULT`). No new default. Test: `SetupFlowExistingTest.defaultsStayAutomaticAndOn`.
2. **The sentence depends on what is known** (the count is *not* in the index, see above):
   - **Number known** (`READ_MEDIA_AUDIO` granted and the count read): "The %1$d songs already on the phone are worked on too." From 100 songs on, with "This takes many nights." ("many nights" is the README's own word for a large collection, `README.md:145`; the threshold of 100 is Claude's guess, open question 2). For exactly one song a plural form of its own.
   - **Number unknown** (the permission was skipped or is missing, the read threw, the store returned no cursor) **or zero** (a store that says zero may be a scope that hides the files, so it is not trusted): "The songs already on the phone are worked on too. This takes many nights."
   - **Switch off:** "Only new songs are worked on. You can change this later in the settings." (replaces the sentence while the switch is off). Tests: `SetupExistingNoteTest.knownManyUnknownZeroOneOff` (every case, German and English).
3. **The count is read once, off the main thread, when the step opens and when the app returns to the setup** (`SetupFlow.reread`), never stored, never asked from the index. A new read `MediaSource.countInScope(): Int?` (`library`, library-44) reuses `rowsModifiedAbove(volume, null)` and `inScope`; it returns null on a missing permission, on a null cursor ("no cursor must not look like an empty library", `MediaIndex.kt`) and on any exception except cancellation, never a guess. A number that is a little off by the time the scan runs is fine; the sentence says "the %1$d songs", not "exactly". Tests: `MediaCountTest.countsOnlyInScopeRows`, `…nullCursorIsUnknown`, `…permissionMissingIsUnknown`, `…pendingAndOutOfScopeNotCounted`, `…throwIsUnknown`.
4. **Storing:** taps change only the flow's state (`selectExisting`), like `selectMode`. "Continue" writes the existing-songs value first (`SettingsStore.workOnExisting`, same store as the settings: one source of truth), then the mode (`confirmMode` as today: commit, the step stays when it fails, a second press ignored). If the mode cannot be stored the step stays; the value of the switch is already the owner's choice and harmless: no run can start before the setup is finished (the library needs all permissions, `SPEC-suggestions 18` reads manual while unfinished). A killed app before "Continue" stores nothing: on, as default. Test: `SetupFlowExistingTest.continueStoresBothAndFailedModeKeepsStep`, `…tapStoresNothing`.
5. **Triggers** (CLAUDE.md): who can change `work_on_existing_songs`: the owner, in the setup step or in the settings. The app itself never. No preference listener exists, so the write starts no run and no job; the settings' value and the step's value are the same key. Test: `SetupFlowExistingTest.writingTheSwitchStartsNothing` (no job enqueued, no row written); `…settingsAndSetupReadTheSameValue`.
6. **An update from a finished setup** never sees the step; its value stays as the owner left it. Test: `SetupFlowExistingTest.finishedSetupIsDoneAndValueUntouched`.
7. **No trial run** (owner, 2026-12-22): the step does not run, preview or time anything.
8. **The settings' sub-line of the switch** ends with the same fact: "New songs always come first. A large collection takes many nights of charging." (`settings_work_existing_sub`).

### Part B — the setup step for the bar belongs to the same piece of work

9. `SPEC-setup-bar.md` is brought up to date by this change (same day): its open question 2 (where the step sits) is answered (after the mode step, owner, 2026-12-22, item i); its German lines are filled; its rows now follow the two cover switches (Part D); its texts follow Part C. Both specs are confirmed together.
10. **One piece, one order.** The mode step (with the existing-songs switch) comes first, then the bar step (`SetupStep.BAR`), then the permissions: both are questions about what the app may do and both come before the model steps, which depend on the bar. The enum order is `WRITE_MODE, BAR, MANAGE_MEDIA`. The two steps share the machinery: taps change only flow state, "Continue" stores, no "Skip", an update with a finished setup never sees either.
11. **Task order** (below): the texts of Part C and the settings of Part D first, because the bar step's rows are those texts and those switches; then the count; then the mode step; then the bar step. The bar step is not built before the two cover switches exist, so it is written once with twelve rows.
12. **The bar step's cover rows** are the two switches of Part D, written in one edit with the other items (`SettingsStore.setBar` takes the items and the improve flag, see D). The "everything is off" hint counts the twelve switches: "nothing is switched on" means fill off **and** improve off **and** the other ten off.

### Part C — honest texts, no change of behaviour

13. **The settings' sub-lines for title, artist, genre and cover, the setup's note for the mode and the mode's one-line texts say what "Just do it" changes** (table C1 to C8 above). The wording names the cutting, the broad genre and the cover, and keeps the lines short. BPM's range is named too (C7), because it is a replaced value. Test: `HonestTextsTest.everyChangeOfTheTableIsNamed` reads the strings (not literals in the test) for the mode note and the sub-lines and checks that each of "Official Video", "Topic", "genre", "cover", "BPM" appears in the German and the English text of the line that owns it, so a later wording pass cannot lose one silently.
14. **Bold and grey are said in words.** One line under the bar's hint (`settings_bar_hint`) says what the primary colour means. It describes what `isFilled` is today and nothing more; changing the rule is a separate decision (open question 4). Test: `SettingsStateTest.legendMatchesIsFilled` (the set of items drawn bold equals `isFilled`).
15. **"Undo" is the one name** (owner, 2026-12-22, item b). In the song view the control is today the button "Take back change" (`song_undo_action`, German "Änderung zurücknehmen"); "Undo" (German "Rückgängig") is the card's heading (`song_undo_label`) and the settings' section (`settings_undo_title`, where the data is deleted). The word list makes it "Undo change" / "Änderung rückgängig machen" (`docs/wording.md`, concept 5; the change of that existing key is made by the wording pass, app-shell-146 to 149, the last build step). The notes name the control by reading its string resource (`R.string.song_undo_action`, with a format argument), not from a copy, so they say the control's real name before and after that pass, and the sentence of the table below ("Every change can be undone with …") is the one final text of the key. Test: `HonestTextsTest.modeNoteNamesTheRealControl`.
15a. **Claude's choice (app-shell-120, 2026-12-22):** the example range in the BPM sub-line is written with an en dash ("120–130"), because Android Lint (`TypographyDashes`, an error in this project) rejects a hyphen between digits; the code's own range rule is unchanged. The test names the same character.
16. **Nothing else changes:** no behaviour, no default, no order of the work. The tests of the existing sub-lines (`SettingsTextsTest`) are changed with the strings and still run red first.

### Part D — the cover switch becomes two

17. **Two switches, stored apart.** "Fill in missing covers" (`coverFill`) and "Improve existing covers" (`coverImprove`, replace and shrink). Both default on. `coverFill` keeps the key `bar_COVER` (its meaning narrows to "fill"; no stored value moves). `coverImprove` is a new key `cover_improve` in the same "settings" preferences. A song "has a cover" when the file's cover bytes are there (`readCover(fd) != null`, a back cover alone does not count); a cover that does not decode is still an existing cover for this rule, and replacing it is "improve" (open question 6). One function, `CoverSwitches.wants(hasCover)` = `if (hasCover) improve else fill`, is the only place the two are combined; every reader below uses it.
17a. **Claude's choice (app-shell-121, 2026-12-22):** `CoverSwitches(fill, improve)` is a small value class in `shell/settings/Settings.kt` with `wants(hasCover)` and `any`; `SettingsStore.coverSwitches` reads both at once. `isOnBar(COVER)` is `fill || improve`. `setOnBar(COVER, on)` (the item as a whole, kept for the code that still drops or restores an item) sets both switches; the settings screen and the bar step use the two switches (`coverFill`, `coverImprove`, `setBar`).
18. **Migration, so that no one gets covers written after the update.** `SettingsStore`'s init (like `migrateColours`) writes `cover_improve` **once, when the key is absent**, with the value `bar_COVER` has now (absent counts as true). So: a user with the one switch **off** gets fill off and improve off; with it **on**, both on: behaviour is exactly as before the update for everyone. A fresh install writes both in the bar step. The migration writes only the settings preferences, no media row, no stamp; it changes nothing the library reads as work. Tests: `CoverSwitchesMigrationTest.offBecomesBothOff`, `…onBecomesBothOn`, `…absentBecomesOn`, `…runsOnce_ownerChoiceSurvives` (the owner sets improve off, restarts: still off), `…bothStoreInstancesAgree` (settingsStore is built anew for every read, `ExtrasWiring.kt:119-422`).
19. **What each switch gates**, in `TagsAndCover` (pipeline-33):
    - `due()` lists a song for its cover when the memory asks (`coverer.wantsWork`, as today) **and** `CoverSwitches.wants(row.cover != null)`.
    - `read()` reads the file's cover first (`readCover(fd)` when the memory asks and either switch is on), then decides with the file's own answer, not the row's: the row and the file may disagree (a back cover alone, a file changed since). A song whose cover state the switches do not want gets no cover work and **nothing is remembered** for its cover, so switching it on later finds it due (rule of CLAUDE.md "Work left").
    - The album requeue after a write (`requeue`) queues only songs the switches want (a cover-less song with fill off is not queued; a song with a poor cover with improve off is not).
    - `wanted()` is true for the cover when either switch is on.
    - The song view's "Look for suggestions" and the manual mode's plans go through the same gate (same `bar()` lambda). The owner's own swipe on a cover (`SongSwipe`) is the owner's action and is not gated by either switch (not read in full, see "Not verified"; test `SongSwipeTest.ignoresBothSwitches` must be written to find out).
19a. **Claude's choice (pipeline-33, 2026-12-22):** `TagsAndCover` takes the switches as a lambda (`coverSwitches`, wired at `ExtrasWiring.kt` from `SettingsStore.coverSwitches`) beside `bar`; `due` asks the row's cover, `read` the file's, `written` the album row's cover, each through `CoverSwitches.wants`; `wanted()` counts the cover only while `CoverSwitches.any`. `SongSwipeTest.ignoresBothSwitches` found the swipe does not read the switches (it passed at once).
20. **What the bar item "cover" means with each combination.** `barItems` contains `COVER` when fill or improve is on (one reader for every other consumer). The per-song rule is in `barView`:

    | fill | improve | The item "cover" on the bar, for a song with no cover | for a song with a cover |
    | --- | --- | --- | --- |
    | on | on | asked: missing (fillable) | met when square and at least the step's size, as today |
    | on | off | asked: missing (fillable) | met by any cover (size and shape not asked; the app does not touch it) |
    | off | on | **not asked for this song** (no mark, no gap, nothing to fill) | met when square and at least the step's size, else missing (fillable) |
    | off | off | not on the bar | not on the bar |

    Reason: a missing mark that the app is told not to fill would be a gap for ever (finding B4's trap, as with quality); an item that cannot be met is not asked. In the "off, on" case a song without a cover can still count as done, without a cover; the switch says so. Tests: `BarViewCoverTest.fourCombinationsByTwoSongs` (eight cases), `BarViewsCacheTest.switchChangeRebuilds` (the cache key `items to coverQuality` gains both switches), `BarStandingTest.waitingMendIgnoredWhileImproveOff` (rule 22), `ListStateTest.doneCountFollowsTheSwitches`.
21. **The cover quality (500, 600, 800 px)** applies only while improve is on; with improve off the buttons stay visible but disabled with a note (`settings_cover_quality_note`). Test: `SettingsStateTest.coverQualityDisabledWhenImproveOff`.
22. **Waiting suggestions of a kind the switches no longer want.** A waiting cover row of kind `MENDS` is not counted as "waiting" while improve is off, and a `FILLS` row while fill is off. This is done where `standingOf` builds its set of waiting items (`BarStanding.kt:135-136`, the `waits` set), **before** the `when` of lines 141-149, so the order of that `when` (WAITING, MET, DECLINED, MISSING) and its DECLINED branch stay exactly as `SPEC-standings.md` rule 1 has them; a declined cover item stays DECLINED whatever the switches say (a switch deletes no no). The row stays in the store and in the song's card until the owner answers (nothing is deleted on a switch; CLAUDE.md "Memories": no deletion on the word of a state that can change back). Accepting it still writes (the owner's tap).
23. **Triggers** (CLAUDE.md). Who changes `coverFill` and `coverImprove`: the owner (settings, bar step), and the migration (rule 18, at the app's first start after the update). The app's own writes do **not** change them: a cover write, a shrink, a take-back, the album requeue and the job's end touch neither key. A change of either switch does not start a run (no listener); the next run, trigger or Synchronise now finds the songs due. Tests: `CoverSwitchesTriggerTest.coverWriteLeavesSwitchesAlone`, `…takeBackLeavesSwitchesAlone`, `…switchChangeEnqueuesNothing`, `…aFillWriteIsNotImprovedInTheSameRun` (after a fill write the memory says done; improve does not take the new cover again).
24. **Memories and stamps** (CLAUDE.md): the cover memory (`CoverMemory`) is unchanged and is kept per file by its stamp in every write path as today; the gate adds no memory and drops none. A song examined while a switch was off has no memory and is due when it goes on. Test: `CoverGateMemoryTest.noMemoryWhileGatedAndDueWhenOn`.
25. **Reads that decide:** the switches are read from preferences for every call; the answers are absent (migration fills it), true, false. A value of another type would throw `ClassCastException` as every other key does; the app never writes one, not handled. `SettingsSnapshot` gains both fields (defaults true) so the list and the song view never read preferences themselves. Test: `SettingsSnapshotTest.carriesBothSwitches`.
26. **Settings screen** (`SettingsScreen.kt`, `SettingsState.kt:203`): the cover row of "Your bar" is the fill switch (label "Fill in missing covers"); a row of its own under it, "Improve existing covers", is the improve switch (grey sub-line; the fill row's is bold: it is "fills when empty"). The row's strip and the song view keep the item's name "Cover" (`bar_item_cover`). `SettingsController` gets `setCoverFill` and `setCoverImprove`; `setOnBar(BarItem.COVER, …)` is no longer reachable from the screen (test `SettingsControllerTest.coverHasNoSingleSwitch`).
27. **README:** the warning "Covers are replaced without a question … Switch "Cover" off in the settings' bar" (`README.md:134`) is the owner's text; it needs the two switches named. Not edited here; the closing task app-shell-150 drafts the new text into `tasks/` for the owner's approval.

## Strings

All new keys in `values/strings.xml` and `values-de/strings.xml`; texts to the owner in German and English first. "—" = new key, no current text. Each German string has real umlauts and says "die App", not "ich". Where a current text says "ich" (`setup_mode_title`, "Shall I just do it…") it is not touched here (the wording pass).

### Part A

| Key | Current EN | Current DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- |
| `setup_existing_note_unknown` | — | — | The songs already on the phone are worked on too. This takes many nights. | Die Songs, die schon auf dem Handy sind, werden auch bearbeitet. Das dauert viele Nächte. |
| `setup_existing_note_many` (%1$d from 100) | — | — | The %1$d songs already on the phone are worked on too. This takes many nights. | Die %1$d Songs, die schon auf dem Handy sind, werden auch bearbeitet. Das dauert viele Nächte. |
| `setup_existing_note_few` plurals (%1$d, 1 to 99) | — | — | one: The one song already on the phone is worked on too. / other: The %1$d songs already on the phone are worked on too. | one: Der eine Song, der schon auf dem Handy ist, wird auch bearbeitet. / other: Die %1$d Songs, die schon auf dem Handy sind, werden auch bearbeitet. |
| `setup_existing_note_off` | — | — | Only new songs are worked on. You can change this later in the settings. | Nur neue Songs werden bearbeitet. Das kannst du später in den Einstellungen ändern. |
| `settings_work_existing` (reused as the step's switch label) | Also work on existing songs | Auch vorhandene Songs bearbeiten | unchanged | unchanged |
| `settings_work_existing_sub` | New songs always come first. | Neue Songs kommen immer zuerst. | New songs always come first. A large collection takes many nights of charging. | Neue Songs kommen immer zuerst. Eine große Sammlung braucht viele Nächte am Ladegerät. |

### Part C

| Key | Current EN | Current DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- |
| `settings_sub_title` (new; the title no longer uses `settings_sub_fills`) | The app can fill it when it is empty | Die App kann es ergänzen, wenn es fehlt | Filled when empty. Cut from it: “(Official Video)”, “[HD]” and the artist at the front. | Wird ergänzt, wenn es fehlt. Entfernt werden „(Official Video)“, „[HD]“ und der Interpret am Anfang. |
| `settings_sub_artist` (new) | The app can fill it when it is empty | Die App kann es ergänzen, wenn es fehlt | Filled when empty. A trailing “ - Topic” is cut. | Wird ergänzt, wenn es fehlt. Ein „ - Topic“ am Ende wird entfernt. |
| `settings_sub_fills` (album, track number; unchanged, still true) | The app can fill it when it is empty | Die App kann es ergänzen, wenn es fehlt | unchanged | unchanged |
| `settings_sub_subgenre` | From MusicBrainz, else heard while charging | Von MusicBrainz, sonst am Ladekabel gehört | From MusicBrainz, else heard while charging. A broad genre such as “Electronic” is replaced. | Von MusicBrainz, sonst am Ladegerät gehört. Ein grobes Genre wie „Electronic“ wird ersetzt. |
| `settings_sub_bpm` | Measured while charging, when it is empty | Am Ladekabel gemessen, wenn sie fehlt | Measured while charging, when it is empty or a range such as “120–130”. | Am Ladegerät gemessen, wenn sie fehlt oder ein Bereich wie „120–130“ ist. |
| `settings_bar_legend` (new, under `settings_bar_hint`) | — | — | Bold: the app fills it when it is empty. Grey: looked up or heard, or only checked. | Fett: Die App ergänzt es, wenn es fehlt. Grau: wird gesucht oder gehört, oder nur geprüft. |
| `settings_mode_auto_sub` | Fills gaps and repairs mistakes without a question; only suggests what would change something that is there | Lücken füllen und Fehler ausbessern ohne Frage; Abweichendes nur vorschlagen | Fills gaps and improves titles, artists, genres and covers without a question; other changes are only suggested | Füllt Lücken und verbessert Titel, Interpreten, Genres und Cover ohne Frage; andere Änderungen werden nur vorgeschlagen |
| `setup_mode_auto_text` | The app fills gaps and repairs mistakes right away. What it would see differently, it only suggests. | Die App füllt Lücken und bessert Fehler gleich aus. Was sie anders sähe, schlägt sie nur vor. | The app fills gaps right away and also improves what is there: titles, artists, genres and covers. Other changes it only suggests. | Die App füllt Lücken sofort und verbessert auch, was schon da ist: Titel, Interpreten, Genres und Cover. Andere Änderungen schlägt sie nur vor. |
| `setup_mode_note_auto` | The app changes your music files by itself: tags, covers and lyrics. “Undo” brings every change back. You can switch this later in the settings. | Die App ändert deine Musikdateien selbst: Tags, Cover und Songtexte. „Rückgängig“ holt jede Änderung zurück. Du kannst das später in den Einstellungen umstellen. | The app changes your music files by itself. It fills in tags, covers and lyrics, and it also improves what is there. Every change can be undone with “%1$s” at the song. You can switch this later in the settings. | Die App ändert deine Musikdateien selbst. Sie ergänzt Tags, Cover und Songtexte und verbessert auch, was schon da ist. Jede Änderung lässt sich am Song mit „%1$s“ rückgängig machen. Du kannst das später in den Einstellungen umstellen. |
| `setup_mode_note_manual` | The app changes your music files only when you accept something: tags, covers and lyrics. “Undo” brings every change back. You can switch this later in the settings. | Die App ändert deine Musikdateien erst, wenn du etwas übernimmst: Tags, Cover und Songtexte. „Rückgängig“ holt jede Änderung zurück. Du kannst das später in den Einstellungen umstellen. | The app changes your music files only when you accept something: tags, covers and lyrics. Every change can be undone with “%1$s” at the song. You can switch this later in the settings. | Die App ändert deine Musikdateien erst, wenn du etwas übernimmst: Tags, Cover und Songtexte. Jede Änderung lässt sich am Song mit „%1$s“ rückgängig machen. Du kannst das später in den Einstellungen umstellen. |

In both notes `%1$s` is the button's own name, read from `song_undo_action` (EN “Undo change”, DE „Änderung rückgängig machen“; the key's text is changed by the wording pass, rule 15). Not touched, though they repeat the old claim: `settings_mode_q_text` ("it fills gaps and repairs mistakes", German "Lücken füllen und Fehler ausbessern"): it follows in the wording pass with the word list.

### Part D

| Key | Current EN | Current DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- |
| `settings_cover_fill` (the row's label; the item's name `bar_item_cover` "Cover" stays elsewhere) | (row label: Cover) | (Cover) | Fill in missing covers | Fehlende Cover ergänzen |
| `settings_cover_fill_sub` (replaces `settings_sub_cover`) | Square, %1$d px or more · the app can find, replace and shrink it | Quadratisch, %1$d px oder mehr · die App kann es suchen, ersetzen und verkleinern | Finds a cover for a song that has none, maybe one from another release of the album. | Sucht ein Cover für einen Song ohne Cover, notfalls von einer anderen Veröffentlichung des Albums. |
| `settings_cover_improve` | — | — | Improve existing covers | Vorhandene Cover verbessern |
| `settings_cover_improve_sub` | — | — | Replaces a cover that is too small, not square or from another release. Makes one over 1200 px or 1 MB smaller. | Ersetzt ein Cover, das zu klein, nicht quadratisch oder von einer anderen Veröffentlichung ist. Verkleinert eines über 1200 px oder 1 MB. |
| `settings_cover_quality_note` | — | — | Used while “Improve existing covers” is on. | Gilt, solange „Vorhandene Cover verbessern“ an ist. |

The setup's bar step uses the same keys (`settings_cover_fill` with its sub-line, `settings_cover_improve` with its sub-line), and the same `settings_sub_title`, `settings_sub_artist`, `settings_sub_subgenre`: one text, one key (see `SPEC-setup-bar.md`).

## Testing Strategy

- **State, no Compose:** `SetupFlowExistingTest`, `SetupExistingNoteTest`, `MediaCountTest`, `CoverSwitchesMigrationTest`, `CoverSwitchesTriggerTest`, `CoverGateMemoryTest`, `BarViewCoverTest`, `BarViewsCacheTest`, `BarStandingTest`, `HonestTextsTest`, `SettingsStateTest`, `SettingsSnapshotTest`, `SettingsControllerTest` (names as in the rules). Each task writes its tests first and runs them red for the right reason; the list of any that were not red goes in the brief's report (CLAUDE.md "Subagents").
- **Pipeline gate** (pipeline-33): a table of every combination: switch pair (4) x song (no cover, small cover, good cover, too large, cover that does not decode, back cover alone) x memory (new, none found, done) = what `due` lists, what `read` returns, what is remembered, what `requeue` does. The fake of the cover reader gives each answer: bytes, null, throws (the real reader's behaviour measured: `coverOf` catches and returns null).
- **The count:** the fake `MediaSource` gives: rows in and out of scope, pending rows, a null cursor, a permission error, empty, many volumes.
- **Triggers:** the app's own action does not trigger it: after a cover write the switches are as before; a switch change enqueues no job (rule 23, rule 5).
- **Real files:** the cover gate is run over real files from several sources before the release (CLAUDE.md "Files from elsewhere"): files with no cover, a small cover, a large cover, a cover that does not decode; the owner's phone for the count.
- **Pictures and native layout** (CLAUDE.md, lesson of 2026-12-03): the mode step with the three sentences (known 1, known 724, unknown, off) in English and German at font scale 1.0 and 2.0; the settings with both cover rows, the legend and the disabled quality buttons; every text whole, Continue reachable.
- **Phone:** Pixel 6, adb, display off afterwards: fresh install, tap Continue everywhere, read the mode step's sentence with and without the permission; the settings; a song with a small cover with improve on and off. The emulator checks no timings.

## Boundaries

- **Always:** one store, one rule (`CoverSwitches.wants`); the texts say only what the code does, with its reference; a setting is read from its store, never copied; the sentence never claims a number the app has not read.
- **Ask first:** a default other than "on"; a trial run or a preview in the setup; an item off by default; a change of the core's `plan`; the threshold of 100 songs.
- **Never:** a cover written after the update to a user who had the switch off; a stored memory because a switch was off; a count taken from a guess; a deletion of waiting suggestions by a switch; a new behaviour hidden in a text task.

## Success Criteria

1. The setup's mode step shows "Just do it" chosen and the switch on, with a sentence that says the songs already on the phone are worked on and, from 100 songs or when unknown, that it takes many nights; with the permission granted and 724 songs it says 724.
2. Switching the step's switch off changes the sentence to the "only new songs" one and nothing else; "Continue" stores both choices; the settings show the same.
3. The settings' sub-lines for title, artist, subgenre, BPM and the two cover rows name every change of C1 to C8; the mode's notes name the control "Undo change" ("Änderung rückgängig machen"), read from its string.
4. The legend under the bar's hint is true for exactly the items drawn bold.
5. A phone that had the cover switch off before the update writes no cover after it; one that had it on behaves as before. A user can keep his own covers and still fill the missing ones.
6. All four combinations show the item "cover" as in the table of rule 20 in the list, the song view and the counts.
7. Screenshots read on the phone in both languages and at font scale 2.0.
8. `scripts/check.sh task` is green.

## Open questions for the owner

All nine are answered with the recommendation written next to them (owner, 2026-12-22, "Ja" at one checkpoint to the recommendations as a whole; he did not answer them one by one).

1. **Where does the bar step sit?** (SPEC-setup-bar open question 2.) **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** After the mode step (owner, 2026-12-22, item i): both are questions about what the app may do, asked before the system dialogs begin.
2. **At which count does "This takes many nights" apply?** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** From 100 songs, and no time claim below it (owner, 2026-12-22, item i).
3. **With zero songs found, say the generic sentence?** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Yes: the generic sentence; the number is shown only when above zero.
4. **Keep the bold/grey difference and explain it (legend), or make all sub-lines look the same?** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** The legend now (texts only, as decided); the one style comes with the wording pass only if the owner asks for it after he has seen it.
5. **The bar step's title.** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** "What should the app look after?" / "Worum soll sich die App kümmern?"; "die App" in new texts; the mode title's "ich" is changed in the wording pass (`setup_mode_title`, the list's voice section).
6. **A cover that does not decode counts as an existing cover (improve), not as none (fill).** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Existing: replacing it is a change of something that is there, so it needs the switch for that.
7. **With "fill off, improve on", a song with no cover is not asked for the item.** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** Not asked now; revisit with the declined state of `SPEC-standings.md`.
8. **Update entry in "what is new".** **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** One point that says what an updating user can use: "In the settings, covers now have two switches: fill missing ones, and improve existing ones." The setup point is for fresh installs (README only). The entry is written by the closing task app-shell-150.
9. **The mode's other texts that repeat the old claim** (`settings_mode_q_text`). **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** In the wording pass (`docs/wording.md` owns the final text of that key).

## Not verified in the code

- Whether anything indexes songs before the setup ends (a foreground refresh with all permissions granted). The queue's first fill is backlog (`SongQueue.kt:56`); I did not trace every caller of `LibraryRun.refresh`. If it can run earlier, the count would be read from the queue instead.
- Whether `IndexedSong.cover != null` equals `readCover(fd) != null` (a back cover alone). The spec therefore decides in `read` by the file; a test pins it.
- Whether the owner's cover swipe reads the bar (`SongSwipe` not read in full).
- Whether a write replaces **plain** lyrics with synced ones (the suggestion kind says `MENDS` when plain lyrics exist, `SuggestionPlans.kt`; the write path was not read). If so it is a ninth change for the table, and mood's "when empty" is taken from the README, not read.
- The exact title rules of `names.rs` beyond its header, constants and `clean_names` (the part after the artist's name at the front).
- Rates of any kind ("many nights") rest on the README.

## Tasks (dependency order; the shell's ids start at app-shell-120; the last found were app-shell-99 and, in SPEC-status, up to app-shell-84b; for the module `pipeline` the next free is pipeline-33 and for `library` library-44, found in `tasks/todo.md`, the plan and the SPEC files on 2026-12-22 and to be checked again before building, because SPEC-status reserves lower numbers)

| Task | Size | What (tests first, red for the right reason) | After |
| --- | --- | --- | --- |
| app-shell-120 | S | **Honest texts** (Part C): the strings of the Part C table, English and German; `HonestTextsTest`, `SettingsStateTest.legendMatchesIsFilled`; the legend line under the bar's hint; the notes read the control's name from `song_undo_action` | |
| app-shell-121 | S | **The store** (Part D 17, 18, 23 to 25): `SettingsStore.coverFill/coverImprove`, the migration, `barItems` contains `COVER` for either, `SettingsSnapshot` fields, `setBar`; `CoverSwitchesMigrationTest`, `CoverSwitchesTriggerTest`, `SettingsSnapshotTest` | |
| pipeline-33 | S | **The gate** (19, 24): `TagsAndCover` `due/read/wanted/requeue` by `CoverSwitches.wants`, the table test; `CoverGateMemoryTest`; wiring at `ExtrasWiring.kt:422` | 121 |
| app-shell-122 | S | **Bar view, standing, list counts** (20, 22): `barView`, `BarViews` cache key, `standingOf` (its `waits` set only); `BarViewCoverTest`, `BarViewsCacheTest`, `BarStandingTest`, `ListStateTest`. **Built before app-shell-100 and 101 of `SPEC-standings.md`**: all three edit `standingOf`, `shownOn` and the `BarViews` cache, and tasks that touch the same files do not run in parallel (plan, "The build of 2026-12-22"); 100 and 101 then start from the changed `barView` and cache key | 121 |
| app-shell-123 | M | **Settings screen** (21, 26): the two rows, the disabled quality buttons and note, `SettingsController`; the strings of Part D; pictures in both languages | 120, 121, 122 |
| library-44 | S | **The count** (3): `MediaSource.countInScope` on `MediaStoreSource` and the fake; `MediaCountTest` | |
| app-shell-124 | M | **The mode step's switch and sentence** (1, 2, 4 to 6, 8): `SetupFlow` state (`selectExisting`, the note's four cases), the count read off the main thread at open and at `reread`, "Continue" stores both; Part A strings; `SetupFlowExistingTest`, `SetupExistingNoteTest`; pictures | 120, library-44 |
| app-shell-125 | S | **Bar step, state** (`SPEC-setup-bar.md` B1): `SetupStep.BAR`, `SetupFacts.bar/barChosen`, `SetupStore.bar_chosen`, `setBar`, the model steps follow the bar, `missingSteps` | 121, 124 |
| app-shell-126 | S | **Bar step, flow** (B2): `selectBar/confirmBar`, hand-over in `SetupRoute/SetupWiring`, the update path | 125 |
| app-shell-127 | M | **Bar step, screen and texts** (B3): twelve rows, the strings of `SPEC-setup-bar.md`, the icon | 120, 123, 126 |
| app-shell-128 | S | **Pictures and native layout** (B4): both steps in both languages at font scale 1.0 and 2.0 | 124, 127 |
| app-shell-129 | — | **Not a task of its own any more:** its parts (the "what is new" point, the SPEC-app-shell paragraph, README's cover warning, the strings parity check) are in the one closing task **app-shell-150** of the plan (README text is drafted into `tasks/`, the owner approves it); the run on the Pixel 6 is an open phone step of the plan | |
