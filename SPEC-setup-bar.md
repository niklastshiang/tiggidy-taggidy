# Delta spec: the bar in the first setup — which items the app checks

Status: DRAFT of 2026-12-18, not yet confirmed by the owner. Release 8 (owner, 2026-12-18, "Release 7 fix": release 7 is the fix release; Claude's reading, see open question 1). Changes `app-shell` only
(SPEC-app-shell, "First start (setup)"; the model before it: SPEC-suggestions 18, app-shell-76).

Owner's wish, 2026-12-18: "Ich finde auch, dass bei der Einrichtung fehlt, welche Infos man alle kontrolliert haben möchte. Am besten alle, die wir aktuell haben, als Standard machen, aber die Möglichkeit geben, das zu ändern".

## What is today (read 2026-12-18)

- The bar is stored per item in the settings preferences, key `bar_<ITEM>`, **default true** for every item
  (`shell/settings/Settings.kt:72`, `isOnBar(item) = prefs.getBoolean(barKey(item), true)`; `barItems`, line 78; also
  `SettingsSnapshot.kt:14`, `barItems = BarItem.entries`). The eleven items: title, artist, album, year, track number, cover,
  subgenre, mood, BPM, synced lyrics, quality (`BarItem`). The only writer is `setOnBar` (`Settings.kt:75`), called by
  `SettingsController.setOnBar` (`SettingsController.kt:322`) from the switches of "Your bar" (`settings_bar_title`).
- So **"all on" is today's default and changes nothing**: no item is off by default, none is tied to a consent beyond the two
  model groups below. No spec read (tags-bar, tempo, genre-mood, quality) puts an item off by default.
- The setup has no step for the bar. `SetupStep` (`setup/Requirements.kt:11`) has nine steps; `WRITE_MODE` is the third.
  `MODELS` (lyrics) and `GENRE_MOOD_MODELS` come last and are shown **whatever the bar says** (`stepStatuses`, `Requirements.kt:125`,
  reads no bar). Dropping subgenre and mood from the bar still shows the genre-and-mood download.
- The model of how a choice step works: `WRITE_MODE` (`SetupFlow.kt`): taps change only the flow's state (`selectMode`), "Continue" stores
  (`confirmMode`, off the main thread, a second press ignored, the step stays when the store cannot take it), no "Skip".
  The list's notices leave it out (`missingSteps`, `Requirements.kt:162`). An update with `SetupStore.finished` goes straight to `Done`
  (`SetupFlow.kt:65`), so the new step is never shown to it.

## What changes

1. **A new step `SetupStep.BAR`** ("Your bar"), a question like the mode step. Its title and texts (English; German in
   `values-de`, same keys):
   - Title: **"What shall I look after?"**
   - Text: "Choose what a song needs to count as done. What you switch off is neither checked nor worked on."
   - Eleven switches, all on, label as in the settings (`BarItem.label()`), one line each:
     - Title: "Looks up a missing title."
     - Artist: "Looks up a missing artist."
     - Album: "Looks up a missing album."
     - Year: "Looks up a missing year."
     - Track number: "Looks up a missing track number."
     - Cover: "Finds a good cover when there is none or it is too small."
     - Subgenre: "Hears a precise subgenre. Needs a model download."
     - Mood: "Hears a song's moods. Needs a model download."
     - BPM: "Measures the tempo while the phone charges."
     - Synced lyrics: "Finds lyrics with timing, or times them on the phone. Needs a model download."
     - Quality: "Marks songs of low quality."
   - Note under the switches: "You can change this later in the settings, under “Your bar”."
   - While all eleven switches are off, a hint is shown in the step (owner, 2026-12-18, answer to open question 3: "Muss nichts erlauben, aber dann Hinweis, dass die App dann eben nichts macht"). Proposed English text, to be confirmed with the other texts: "With everything switched off the app does nothing."; German follows with the other strings. Continue stays allowed.
   - Button: "Continue" (`setup_continue`). No "Skip": the step is answered by Continue, the default being all on.
2. **Where:** directly after `WRITE_MODE`, before the permissions: both are questions about what the app may do, asked
   before the system dialogs begin; and it must come before the two model steps (8, 9), which now depend on it. In the
   enum it sits between `WRITE_MODE` and `MANAGE_MEDIA` (the flow moves by ordinal). The setup has 10 steps (9 without the Network step).
3. **Default:** every item on, shown and stored as today (no item changes; nothing new is downloaded or scheduled).
4. **One source of truth:** "Continue" writes each item with the same `Settings.setOnBar` the settings use (one prefs edit
   for all eleven, a new `setBar(Set<BarItem>)` on that store beside it, built on the same `barKey`); nothing else keeps the bar.
   Taps in the step change only the flow's state (like `selectMode`) until Continue. When the write fails the step stays and says
   "The choice could not be saved. Please try again." (`setup_mode_not_saved`, reused). A killed app before Continue stores nothing: all on.
5. **"Answered" is stored** in `SetupStore` (`bar_chosen`), not derived from the bar (all on is also an answer); `SetupFacts.barChosen`
   and `SetupFacts.bar: Set<BarItem>` (read from the settings store) feed `stepStatuses`. `missingSteps` leaves the step out, as it leaves out `WRITE_MODE`.
6. **The model steps follow the bar:** `MODELS` applies only while synced lyrics is on; `GENRE_MOOD_MODELS` only while subgenre or mood is on.
   A step that does not apply is not in `statuses` (as the Network step on a phone without GrapheneOS). With all on, both are shown as today.
   The list's notice follows the bar too (`stepStatuses` is shared): a model step that does not apply is not in it (owner, 2026-12-18, "4. ja", read by Claude as the answer to open question 4).
7. **Switching an item on again** (later, in the settings) brings the offer back the way it does today (the list's notice, the settings' model rows); nothing new.
8. **Update from release 6 with a finished setup:** the step is not shown, `bar_chosen` stays unset and is never read as "missing", the bar
   stays as it is (the owner's own switches survive). A setup that is unfinished at the update continues and does show the step.
   The "what is new" window (SPEC-whats-new) carries a point in the release that ships the step (owner, 2026-12-18, "5. ja", read by Claude as the answer to open question 5): "The setup now asks what I look after; you can change it in the settings."
9. **Not changed:** the sub-switch "Low quality does not meet the bar" and the cover-quality steps stay in the settings only; in the
   step they keep their stored value (default). The bar's rules, the settings' "Your bar" and its hint text.
10. Texts in English and German; the step is drawn for the owner first.

## Claude's choices, for the owner

- The step sits after the mode step (2), not just before the models.
- No sub-switches in the step (9).

## Testing Strategy

- State (no Compose): `SetupFlowBarTest` as `SetupFlowModeTest`: a tap stores nothing; Continue stores all eleven in one edit through `Settings.setOnBar`'s key;
  a store that fails keeps the step; a second press does nothing; no skip; statuses with every combination of lyrics / subgenre / mood on and off
  (model steps there or not); an update (finished, no `bar_chosen`) is `Done` and its bar is untouched, including an item the owner had switched off.
- The hint "With everything switched off the app does nothing." shows exactly when all eleven are off (state test and pictures), and Continue stays allowed then.
- One source: a test that the step's write and the settings' switch read back the same `isOnBar` and `barItems` (the list, the pipeline's `bar` lambdas).
- Triggers (CLAUDE.md): writing the bar in the step does not start a download, a job or a notice by itself; the model steps' consent is still its own.
- Pictures as the mode step has (`ModePictures`, `ModePicturesGerman`, drawn below the build folder): the step in English and German, all on, and one off.
- Layout in native graphics mode (CLAUDE.md, lesson of 2026-12-03): eleven rows with a label, a line and a switch, in German and English, at font scale 1.0 and 2.0: every text whole, the switches reachable, the list scrolls and Continue stays reachable.
- Phone: Pixel 6 (adb, display off afterwards).

## Success Criteria

- A fresh install shows the step after the mode step with eleven switches on; Continue with nothing changed leaves the bar as it was before
  this release, and the lyrics and genre-and-mood steps follow as today.
- With lyrics off the lyrics' model step does not come; with subgenre and mood off the genre-and-mood step does not come.
- The settings' "Your bar" shows what the step stored. An update from release 6 never shows the step and keeps its bar.
- Screenshots read on the phone in both languages, and at font scale 2.0.

## Boundaries

- **Always:** one store, one rule for the bar; Continue is the only place the step writes.
- **Ask first:** an item off by default; sub-switches in the step; a second place the step could be reached from.
- **Never:** a download or write started by this step; a changed bar on an update.

## Open questions for the owner

1. ~~Release 7 or 8? (The branch is at phase 4; the step touches the setup's order and its tests.)~~ **Answered (Claude's reading):** the owner's "Release 7 fix" of 2026-12-18 makes release 7 the fix release, so the step is for release 8.
2. After the mode step, or just before the model steps?
3. ~~Continue with every item off: allowed (as in the settings), or at least one required?~~ **Answered:** the owner, 2026-12-18: "Muss nichts erlauben, aber dann Hinweis, dass die App dann eben nichts macht". Continue is allowed with every switch off; the step then shows a hint that the app will do nothing.
4. ~~Shall a model step that does not apply also vanish from the list's notice (`stepStatuses` is shared), or only from the setup? Recommended: both; today the notice shows even with lyrics off.~~ **Answered:** the owner, 2026-12-18: "4. ja", read by Claude as the answer to this question: both (the list's notice follows the bar too).
5. ~~Does the "what is new" window mention the step on the update from release 6 (recommended: yes, one point)?~~ **Answered:** the owner, 2026-12-18: "5. ja", read by Claude as the answer to this question: yes, one point.
6. ~~The lines per item: right as written? Is "Marks songs of low quality" the right words for quality?~~ **Answered:** the owner, 2026-12-18: "6. ja", read by Claude as the answer to this question (he saw the English lines that day; the German lines are still to be drawn and shown to him).

## Tasks (to be numbered by Claude: app-shell-B1 …)

- [ ] app-shell-B1 (S): `SetupStep.BAR`, `SetupFacts.bar/barChosen`, `SetupStore.bar_chosen`, `Settings.setBar`, the filter of the model steps in `stepStatuses`, `missingSteps`; state tests, red first.
- [ ] app-shell-B2 (S): `SetupFlow` `selectBar`/`confirmBar` as the mode's, `SetupRoute`/`SetupWiring` hand-over, the update path test.
- [ ] app-shell-B3 (M): the screen (`SetupScreen`, `SetupTexts`), strings in English and German, the icon.
- [ ] app-shell-B4 (S): picture tests in both languages and the native layout test (font scale 2.0).
- [ ] app-shell-B5 (S): the entry in SPEC-whats-new's window for this release, the SPEC-app-shell paragraph; the run on the Pixel 6.
