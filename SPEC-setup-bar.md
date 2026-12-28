# Delta spec: the bar in the first setup — which items the app checks

Status: Confirmed by the owner on 2026-12-22 at one checkpoint ("Ja" to the recommendations as a whole, with the instruction to fix the contradictions between the drafts and then build all tasks in the proposed order). He did not read the single sentences, and the strip's mark for "declined" is drawn during the build; he sees the texts and the drawing in screenshots afterwards and may change them. Drafted on 2026-12-18, brought up to date against the code on 2026-12-22. Every open question below is answered with Claude's recommendation (owner, 2026-12-22, "Ja" at that checkpoint as a whole). The build order is in `tasks/plan-release-8.md`, "The build of 2026-12-22". Release 8 (owner, 2026-12-18, "Release 7 fix": release 7 is the fix release; Claude's reading). Since 2026-12-22 (owner: "ja", plan, "Decided for release 8", item 2) it belongs to the same piece of work as the setup's way-of-working step: see `SPEC-says-what-it-does.md` (Part B), which also fixes the order of the tasks. Changes `app-shell` only (SPEC-app-shell, "First start (setup)"; the model before it: SPEC-suggestions 18, app-shell-76). **Built on 2026-12-22 and 23, not yet seen on a phone** (the phone steps are listed at the end of `tasks/plan-release-8.md`, "The build of 2026-12-22").

Since release 10 the step has fifteen switches: the album artist, the disc number and the loudness joined, switched off until chosen (`SPEC-more-tags.md` 2). The numbers below are release 8's.

Owner's wish, 2026-12-18: "Ich finde auch, dass bei der Einrichtung fehlt, welche Infos man alle kontrolliert haben möchte. Am besten alle, die wir aktuell haben, als Standard machen, aber die Möglichkeit geben, das zu ändern".

## What is today (read 2026-12-18, checked again 2026-12-22)

- The bar is stored per item in the settings preferences, key `bar_<ITEM>`, **default true** for every item (`shell/settings/Settings.kt:72`, `isOnBar(item) = prefs.getBoolean(barKey(item), true)`; `barItems`, line 78; also `SettingsSnapshot.kt:14`, `barItems = BarItem.entries`). The eleven items: title, artist, album, year, track number, cover, subgenre, mood, BPM, synced lyrics, quality (`BarItem`). The only writer is `setOnBar` (`Settings.kt:75`), called by `SettingsController.setOnBar` (`SettingsController.kt:322`) from the switches of "Your bar" (`settings_bar_title`).
- **Changed by the two cover switches (SPEC-says-what-it-does, Part D):** the cover item is two settings, "fill" (the old key `bar_COVER`) and "improve" (`cover_improve`); `barItems` contains `COVER` when either is on. So the bar has **twelve switches** and eleven items. This spec is written for the twelve.
- So **"all on" is today's default and changes nothing**: no item is off by default, none is tied to a consent beyond the two model groups below. No spec read (tags-bar, tempo, genre-mood, quality) puts an item off by default.
- The setup has no step for the bar. `SetupStep` (`setup/Requirements.kt:11`) has nine steps; `WRITE_MODE` is the third. `MODELS` (lyrics) and `GENRE_MOOD_MODELS` come last and are shown **whatever the bar says** (`stepStatuses`, `Requirements.kt:117`, reads no bar; checked 2026-12-22). Dropping subgenre and mood from the bar still shows the genre-and-mood download.
- The model of how a choice step works: `WRITE_MODE` (`SetupFlow.kt`): taps change only the flow's state (`selectMode`, line 94), "Continue" stores (`confirmMode`, line 108, off the main thread, a second press ignored, the step stays when the store cannot take it), no "Skip" (`advance` refuses an unmet `WRITE_MODE`). The list's notices leave it out (`missingSteps`, `Requirements.kt:166`). An update with `SetupStore.finished` goes straight to `Done` (`SetupFlow.kt`, the initial state), so the new step is never shown to it.
- **New since the draft:** the mode step also asks "Also work on existing songs" (SPEC-says-what-it-does, Part A), so the setup then has two question steps in a row, the way of working and the bar. The first scan still runs only after the last step; the index is empty at both.

## What changes

1. **A new step `SetupStep.BAR`** ("Your bar"), a question like the mode step. Its title and texts (English; German in `values-de`, same keys; every string is in the table at the end):
   - Title: **"What should the app look after?"** (the draft's "What shall I look after?" is changed to "die App", open question 5 of SPEC-says-what-it-does)
   - Text: "Choose what a song needs to meet the bar. What you switch off is neither checked nor worked on."
   - **Twelve switches**, all on, one line each. Eleven carry the label of the settings (`BarItem.label()`); the cover has two rows: "Fill in missing covers" and "Improve existing covers" (the settings' keys). The lines are the settings' sub-lines for title, artist, subgenre, cover fill and cover improve (one text, one key); the other lines are:
     - Album: "Looks up a missing album."
     - Year: "Looks up a missing year."
     - Track number: "Looks up a missing track number."
     - Mood: "Hears a song's moods. Needs a model download."
     - BPM: the settings' own line `settings_sub_bpm`, “Measured while charging, when it is empty or a range such as “120-130”.” (one text, one key; no `setup_bar_line_bpm` key)
     - Synced lyrics: "Finds lyrics with timing, or times them on the phone. Needs a model download."
     - Quality: "Marks songs of low quality."
     (The draft's lines for title, artist, cover and subgenre are replaced by the honest ones of SPEC-says-what-it-does, Part C, because "Looks up a missing title" hid that a title with "(Official Video)" is rewritten, and "Hears a precise subgenre. Needs a model download" hid the MusicBrainz lookup and the replaced broad genre. The owner said "6. ja" to the draft's lines on 2026-12-18; he sees the changed ones again.)
   - Note under the switches: "You can change this later in the settings, under “Your bar”."
   - While all twelve switches are off, a hint is shown in the step (owner, 2026-12-18, answer to open question 3: "Muss nichts erlauben, aber dann Hinweis, dass die App dann eben nichts macht"): "With everything switched off the app does nothing." Continue stays allowed.
   - Button: "Continue" (`setup_continue`). No "Skip": the step is answered by Continue, the default being all on.
2. **Where:** directly after `WRITE_MODE`, before the permissions: both are questions about what the app may do, asked before the system dialogs begin; and it must come before the two model steps (8, 9), which now depend on it. In the enum it sits between `WRITE_MODE` and `MANAGE_MEDIA` (the flow moves by ordinal). The setup has 10 steps (9 without the Network step). Still open question 2.
3. **Default:** every item on, shown and stored as today (no item changes; nothing new is downloaded or scheduled). For the cover that means fill on and improve on, which is what the one switch did.
4. **One source of truth:** "Continue" writes every item with the same store the settings use: one prefs edit for all, a new `setBar(items: Set<BarItem>, coverImprove: Boolean)` on `SettingsStore` beside `setOnBar`, built on the same `barKey` and the same key `cover_improve` (`bar_COVER` is the cover-fill key). `setOnBar(BarItem.COVER, …)` is not used by the step. Nothing else keeps the bar. Taps in the step change only the flow's state (like `selectMode`) until Continue. When the write fails the step stays and says "The choice could not be saved. Please try again." (`setup_mode_not_saved`, reused). A killed app before Continue stores nothing: all on.
5. **"Answered" is stored** in `SetupStore` (`bar_chosen`), not derived from the bar (all on is also an answer); `SetupFacts.barChosen` and `SetupFacts.bar: Set<BarItem>` with the improve flag (read from the settings store) feed `stepStatuses`. `missingSteps` leaves the step out, as it leaves out `WRITE_MODE`.
6. **The model steps follow the bar:** `MODELS` applies only while synced lyrics is on; `GENRE_MOOD_MODELS` only while subgenre or mood is on. A step that does not apply is not in `statuses` (as the Network step on a phone without GrapheneOS). With all on, both are shown as today. The list's notice follows the bar too (`stepStatuses` is shared): a model step that does not apply is not in it (owner, 2026-12-18, "4. ja", read by Claude as the answer to open question 4).
7. **Switching an item on again** (later, in the settings) brings the offer back the way it does today (the list's notice, the settings' model rows); nothing new.
8. **Update from release 6 or 7 with a finished setup:** the step is not shown, `bar_chosen` stays unset and is never read as "missing", the bar stays as it is (the owner's own switches survive; the cover's migration is in SPEC-says-what-it-does 18: a switch that was off stays off in both). A setup that is unfinished at the update continues and does show the step. The "what is new" window (SPEC-whats-new) carries a point in the release that ships the step (owner, 2026-12-18, "5. ja", read by Claude as the answer to open question 5); its text for an update is open question 8 of SPEC-says-what-it-does (answered); the entry is written by the closing task app-shell-150.
9. **Not changed:** the sub-switch "Low quality does not meet the bar" and the cover-quality steps stay in the settings only; in the step they keep their stored value (default). The bar's rules, the settings' "Your bar" and its hint text.
10. Texts in English and German; the step is drawn for the owner first.

## Claude's choices, for the owner

- The step sits after the mode step (2), not just before the models.
- No sub-switches in the step (9).
- Twelve rows: the cover has the two switches of SPEC-says-what-it-does, Part D; a single "Cover" row that sets both was rejected, because the step would hide the choice the owner decided to offer.
- Where the draft and the settings' sub-lines differ, the step uses the settings' (one text, one key).
- **Claude's choice (app-shell-128, 2026-12-22):** the pictures and the native layout of both steps are one test, `SetupStepsLayoutTest` (English and German, font scale 1.0 and 2.0, Pixel 6 width): the mode step with 724, 42 and an unknown number of songs and with the switch off, the bar step all on, with the mood and "Improve existing covers" off, with everything off (the hint) and with the failure note. Every text of the step is laid out whole, inside the screen and reachable by scrolling, Continue stays on the screen, and the pictures (top and end of the list) go to `app/build/pictures/app-shell-128/`; they were read by Claude on 2026-12-22.
- **Claude's choice (app-shell-127, 2026-12-22):** the screen is `BarStepScreen.kt` (`BarStep`), built from the mode step's pattern: the tilted icon shape (`ic_setup_bar`, three sliders), the title, the text, twelve `SwitchRow`s (the whole row is the switch, at least 56 dp high, one line under the label), the note, the hint as a card of the mode note's colours while `BarChoice.nothing`, the failure note and Continue. The rows read their labels from `BarItem.label()` (the cover's two rows from `settings_cover_fill` and `settings_cover_improve`) and their lines from the settings' keys where the settings have one (title, artist, subgenre, BPM, both covers) and from `setup_bar_line_*` for album, year, track number, mood, lyrics and quality. "Hears a song’s moods" is written with the typographic apostrophe, as the other strings of the app are. The step's own state line and "Not chosen yet / Chosen" strings (`setup_bar_state_*`) are not shown by this screen (the mode step does not show its either); they are carried by `SetupStep.texts` for completeness.
- **Claude's choice (app-shell-126, 2026-12-22):** the flow's state is `BarChoice(items, improve)` (twelve switches: `BarItem.COVER` in `items` is "Fill in missing covers", `improve` the second cover switch; `BarChoice.nothing` is the hint's condition). The flow gets `storedBar` and `storeBar` as lambdas, wired to the settings store (`SettingsStore.storeBar`, a commit that answers whether the preferences took the bar: `setBar` of release 8's store task, kept for the code that does not need the answer, uses the same writer). After the bar is stored the flow sets `SetupStore.barChosen`; a kill between the two shows the step again with the stored bar. `advance` refuses the unmet bar step as it refuses the mode step. Until app-shell-127 draws the twelve rows, the bar step is drawn by the generic step screen without Skip, its button calling `confirmBar`.
- **Claude's choice (app-shell-125, 2026-12-22):** `SetupFacts.bar` is the set of items on the bar as `SettingsStore.barItems` reads it (the cover is in it while either switch is on); the improve flag is not a fact of `stepStatuses`, which asks only for lyrics, subgenre and mood: the flow reads the two cover switches itself when it opens (app-shell-126). The bar step also has the fix `Fix.ChooseBar` (like `ChooseMode`), the settings' list of requirements and the list's notices leave it out (`SettingsState`, `missingSteps`), and the step's title, text and state line (`setup_bar_title`, `setup_bar_text`, `setup_bar_state_off/on`) and its icon (`ic_setup_bar`) come with the step in this task, because `SetupStep.texts` must answer for every step; the twelve rows' lines come with app-shell-127. The exhaustive `when` over `SetupStep` in `shell/list/ListTexts.kt` (`noticeText`) and `shell/settings/SettingsTexts.kt` (`requirementName`) each got a branch for the new step, which is the whole change outside `shell/setup/`.

## Testing Strategy

- State (no Compose): `SetupFlowBarTest` as `SetupFlowModeTest`: a tap stores nothing; Continue stores all twelve in one edit through the settings store's keys; a store that fails keeps the step; a second press does nothing; no skip; statuses with every combination of lyrics / subgenre / mood on and off (model steps there or not); an update (finished, no `bar_chosen`) is `Done` and its bar is untouched, including an item the owner had switched off and a cover pair set to off, off.
- The hint "With everything switched off the app does nothing." shows exactly when all twelve are off (state test and pictures), and Continue stays allowed then. Fill off with improve on is not "everything off".
- One source: a test that the step's write and the settings' switches read back the same `isOnBar`, `barItems`, `coverFill` and `coverImprove` (the list, the pipeline's `bar` lambdas).
- Triggers (CLAUDE.md): who can change the bar: the owner (step, settings) and, for the cover pair, the migration at the first start after the update. Writing the bar in the step does not start a download, a job or a notice by itself; the model steps' consent is still its own; the app's own writes (a cover, a tag) never change a switch.
- Pictures as the mode step has (`ModePictures`, `ModePicturesGerman`, drawn below the build folder): the step in English and German, all on, and one off.
- Layout in native graphics mode (CLAUDE.md, lesson of 2026-12-03): twelve rows with a label, a line and a switch, in German and English, at font scale 1.0 and 2.0: every text whole, the switches reachable, the list scrolls and Continue stays reachable.
- Phone: Pixel 6 (adb, display off afterwards).

## Success Criteria

- A fresh install shows the step after the mode step with twelve switches on; Continue with nothing changed leaves the bar as it was before this release, and the lyrics and genre-and-mood steps follow as today.
- With lyrics off the lyrics' model step does not come; with subgenre and mood off the genre-and-mood step does not come.
- The settings' "Your bar" shows what the step stored. An update never shows the step and keeps its bar.
- Screenshots read on the phone in both languages, and at font scale 2.0.

## Boundaries

- **Always:** one store, one rule for the bar; Continue is the only place the step writes; a line says only what the code does.
- **Ask first:** an item off by default; sub-switches in the step; a second place the step could be reached from.
- **Never:** a download or write started by this step; a changed bar on an update.

## Strings

All new keys in `values/strings.xml` and `values-de/strings.xml`. Keys of lines that exist already in the settings (title, artist, subgenre, cover fill and improve) are those of SPEC-says-what-it-does and are not repeated here.

| Key | Current EN | Current DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- |
| `setup_bar_title` | — | — | What should the app look after? | Worum soll sich die App kümmern? |
| `setup_bar_text` | — | — | Choose what a song needs to meet the bar. What you switch off is neither checked nor worked on. | Wähle, was ein Song haben muss, um die Messlatte zu erfüllen. Was du ausschaltest, wird weder geprüft noch bearbeitet. |
| `setup_bar_state_off` / `setup_bar_state_on` (as `setup_mode_state_*`) | — | — | Not chosen yet / Chosen | Noch nicht gewählt / Gewählt |
| `setup_bar_line_album` | — | — | Looks up a missing album. | Sucht ein fehlendes Album. |
| `setup_bar_line_year` | — | — | Looks up a missing year. | Sucht ein fehlendes Jahr. |
| `setup_bar_line_track` | — | — | Looks up a missing track number. | Sucht eine fehlende Titelnummer. |
| `setup_bar_line_mood` | — | — | Hears a song's moods. Needs a model download. | Hört die Stimmungen eines Songs. Dafür müssen Modelle heruntergeladen werden. |
| `setup_bar_line_bpm` | — | — | **No key of its own: the row reuses `settings_sub_bpm`** (one text, one key; final text in `SPEC-says-what-it-does.md`, Part C: “Measured while charging, when it is empty or a range such as “120-130”.” / „Am Ladegerät gemessen, wenn sie fehlt oder ein Bereich wie „120-130“ ist.“) | |
| `setup_bar_line_lyrics` | — | — | Finds lyrics with timing, or times them on the phone. Needs a model download. | Sucht Songtexte mit Zeiten oder taktet sie auf dem Handy selbst. Dafür müssen Modelle heruntergeladen werden. |
| `setup_bar_line_quality` | — | — | Marks songs of low quality. | Markiert Songs von niedriger Qualität. |
| `setup_bar_note` | — | — | You can change this later in the settings, under “Your bar”. | Das kannst du später in den Einstellungen unter „Deine Messlatte“ ändern. |
| `setup_bar_nothing` | — | — | With everything switched off the app does nothing. | Ist alles ausgeschaltet, tut die App nichts. |
| `setup_continue` (reused) | Continue | Weiter | unchanged | unchanged |
| `setup_mode_not_saved` (reused) | The choice could not be saved. Please try again. | Die Wahl ließ sich nicht speichern. Bitte versuche es noch einmal. | unchanged | unchanged |

The labels of the rows are `BarItem.label()` (`bar_item_*`: "Titel", "Interpret", "Album", "Jahr", "Titelnummer", "Subgenre", "Stimmung", "BPM", "synchronisierte Songtexte", "Qualität") and, for the cover, `settings_cover_fill` and `settings_cover_improve`. "synchronisierte Songtexte" is the result's name (the word list of the wording pass keeps it).

## Open questions for the owner

1. ~~Release 7 or 8? (The branch is at phase 4; the step touches the setup's order and its tests.)~~ **Answered (Claude's reading):** the owner's "Release 7 fix" of 2026-12-18 makes release 7 the fix release, so the step is for release 8.
2. ~~After the mode step, or just before the model steps?~~ **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **After the mode step** (owner, 2026-12-22, item i; the step then sits with the other question about what the app may do, and the models' steps depend on the bar).
3. ~~Continue with every item off: allowed (as in the settings), or at least one required?~~ **Answered:** the owner, 2026-12-18: "Muss nichts erlauben, aber dann Hinweis, dass die App dann eben nichts macht". Continue is allowed with every switch off; the step then shows a hint that the app will do nothing.
4. ~~Shall a model step that does not apply also vanish from the list's notice (`stepStatuses` is shared), or only from the setup? Recommended: both; today the notice shows even with lyrics off.~~ **Answered:** the owner, 2026-12-18: "4. ja", read by Claude as the answer to this question: both (the list's notice follows the bar too).
5. ~~Does the "what is new" window mention the step on the update from release 6 (recommended: yes, one point)?~~ **Answered:** the owner, 2026-12-18: "5. ja", read by Claude as the answer to this question: yes, one point. (Its wording for an update: SPEC-says-what-it-does, open question 8.)
6. ~~The lines per item: right as written? Is "Marks songs of low quality" the right words for quality?~~ **Answered:** the owner, 2026-12-18: "6. ja", read by Claude as the answer to this question (he saw the English lines that day). **Re-asked in part and answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint):** the lines for title, artist, cover and subgenre changed (they now say what the app changes in what is there) and the German lines are written, with the words of the word list; he did not read the single sentences and sees them in screenshots.
7. ~~One cover row or two in the step?~~ **Answered with the recommendation (owner, 2026-12-22, "Ja" at one checkpoint, to the recommendations as a whole).** **Two** (as the settings), see "Claude's choices".

## Tasks (the numbers of SPEC-says-what-it-does; this spec's earlier B1 to B5 are renumbered into them)

- [ ] app-shell-125 (S) (was B1): `SetupStep.BAR`, `SetupFacts.bar/barChosen`, `SetupStore.bar_chosen`, `SettingsStore.setBar`, the filter of the model steps in `stepStatuses`, `missingSteps`; state tests, red first. After the cover store (app-shell-121) and the mode step (app-shell-124).
- [ ] app-shell-126 (S) (was B2): `SetupFlow` `selectBar`/`confirmBar` as the mode's, `SetupRoute`/`SetupWiring` hand-over, the update path test.
- [ ] app-shell-127 (M) (was B3): the screen (`SetupScreen`, `SetupTexts`), strings in English and German, the icon.
- [ ] app-shell-128 (S) (was B4, together with the mode step's pictures): picture tests in both languages and the native layout test (font scale 2.0).
- app-shell-129 (was B5) is not a task of its own any more: the entry in SPEC-whats-new's window for this release and the SPEC-app-shell paragraph are part of the one closing task **app-shell-150** (plan, "The build of 2026-12-22"); the run on the Pixel 6 is an open phone step of that plan and blocks no task. The order of the build is the plan's: app-shell-125, 126, 127, 128 after the mode step (app-shell-124).
