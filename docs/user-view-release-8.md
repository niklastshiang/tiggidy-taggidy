# The app from its user's view, before release 8

The owner asked for this analysis on 2026-12-21 (his words: "eine Analyse, ob aus Nutzersicht die Oberfläche und die
Features gut funktionieren, konsistent sind und was fehlen könnte oder so. und was logisch ist"). It was made on
2026-12-21 by a subagent, by reading the code, the strings of both languages, the specs and some screenshots, at commit
39c7760. Nothing was seen running. The owner decided on its findings on 2026-12-22; the decisions are in
`tasks/plan-release-8.md`, "Decided for release 8", not here.

## Summary

- The app works as a promise ("finishes songs by itself") and is unusually careful about undo and error texts, but a
  user cannot see what it is doing, what it is waiting for, or exactly what it changed.
- The biggest trust risk is the default path. "Just do it" is preselected and "Also work on existing songs" is on, so
  one tap through the setup lets the app write into the whole library, and nothing in the setup says so.
- A "no" in Ask first, and a low-quality song, both end up shown as "cannot be filled in this version yet". The row text
  for a declined song reads "Meets the bar". A "no" can only be reversed with Retry, which is not always offered.
- Naming drifts the most in German: "synchronisieren" for three different things, and Undo / "Take back" / "Rückgängig"
  / "Zurücknehmen" for one concept.
- The status card and the setup step for the bar are already drafted and match findings C1 and C6. Most of the rest is
  new.

Checked by the orchestrator in the code on the same day: B1 (BarStanding.kt, DECLINED becomes MISSING_NOT_FILLABLE), B3
(WriteMode.DEFAULT = AUTOMATIC, ExistingSongs defaults to true), and the strings of A1; the rest stands on the
subagent's reading.

Evidence: "seen in strings" or "seen in code" unless marked "inferred" or "seen on a screenshot". The screenshots in
docs/screenshots/ date from release 6.

## A. Consistency

- **A1 (medium, new)** One word covers different things. EN: sync_button "Synchronise now" runs everything;
  notification_aligning "Aligning lyrics" is the timing; bar_item_synced_lyrics is the result; settings_work_check
  "Check lyrics from LRCLIB on the phone" is a third thing. DE: all three become "synchronisieren" (sync_button "Jetzt
  synchronisieren", notification_aligning "Songtexte werden synchronisiert", bar_item_synced_lyrics "synchronisierte
  Songtexte"); timed is "getaktet" (song_sugg_source_aligned). "Jetzt synchronisieren" sounds like it only handles
  lyrics.
- **A2 (medium, new)** Undo has several names. settings_undo_title and song_undo_label say "Undo"; song_undo_action and
  the list icon last_run_button say "Take back change" and "Take back the last run"; setup_mode_note_auto says "“Undo”
  brings every change back", but no control carries that name. Retry: song_retry is "Retry" but list_grants_try_again is
  "Try again"; both are "Nochmal versuchen" in German, for two different actions.
- **A3 (medium, new)** "Done" means three things, and the word "bar" is never explained before the first row. row_meets
  says "Meets the bar"; settings_bar_hint says "count as done"; notification_progress_text says "%1$d done, %2$d left",
  which counts songs handled in this run, not songs that meet the bar. The first mention of the bar is "Meets the bar"
  on every row.
- **A4 (low, new)** Missing, gap and item are used loosely. row_missing "Missing"/"Fehlt"; song_gap "Gap"/"Lücke";
  list_filter_short "Only gaps"/"Nur Lücken"; list_filter "Only songs that miss something". A bar entry is "item" in
  English (row_bar_description), "Punkt" in German, and "point" in song_bar_waiting.
- **A5 (low, new)** German wording varies. Handy and Telefon: setup_models_text says "Handy", the next step
  setup_genre_mood_text says "Telefon", song_genre_heard says "Telefon". Interpret and Künstler: bar_item_artist
  "Interpret", search_hint "Künstler". Charging: "Ladekabel" in settings_sub_* against "Ladegerät" in sync_bpm and
  sync_quality. Imperatives: "Versuche" against "Versuch", "Tippe" against "Steck". Voice: setup_mode_title speaks as
  "Soll ich…", the rest of the app says "die App".
- **A6 (low to medium, new)** Minutes per song differ. setup_battery_text and sync_cost say about 12 minutes,
  settings_work_check_sub says about 10, the README says 7 to 14. They may be different tasks, but the user reads them
  as one.
- **A7 (low, new)** Accepting is worded several ways: "Accept/Übernehmen", "Use %d", "Dieses Cover nehmen". "Accept all"
  does not accept all: list_accept_differs explains that songs with differences are skipped. Counts differ:
  list_sugg_title says "12 songs have suggestions" while the dialog writes into 9.
- **A8 (medium, new)** The song view has three ways of saving. Explicit, BPM and cover are written when you leave the
  view (song_used_on_leaving, song_swipe_used; SongController.kt:418, 646, 669). Clean-up, Accept and Take back act at
  once. There is no "Save". Whether leaving by swiping the app away loses the change is not in the code that was read
  (see the phone checks).
- **A9 (low, seen on a screenshot)** In settings, the sub-lines of title, artist, album, year, cover and BPM are bold
  primary colour, the others plain grey (fills = isFilled). Nothing explains the difference.

## B. Logic

- **B1 (high, new, inferred from code)** A declined item looks like a missing feature. BarStanding.kt, shownOn, turns a
  "no" into MISSING_NOT_FILLABLE, so the user reads "Missing, cannot be filled in this version"
  (song_mark_missing_unfillable, marks_unfillable, song_bar_unfillable). The song counts as done, so the row says "Meets
  the bar" (BarView.meets = done) while the strip shows a grey gap. Strip, text and summary contradict each other.
- **B2 (high, new)** The settings promise less than the app does. settings_sub_fills says "The app fills it when it is
  empty" for title and artist. In "Just do it" the app also cuts "(Official Video)" from titles and " - Topic" from
  artists, replaces a broad genre, and replaces small covers; the README's warnings list these. setup_mode_note_auto
  names only "tags, covers and lyrics". The wording "repairs mistakes" does not say that a non-empty title is rewritten.
- **B3 (high, new)** The defaults write into the whole library. "Just do it" is preselected (WriteMode.DEFAULT =
  AUTOMATIC) and ExistingSongsStore defaults to true. The setup never mentions existing songs; setup_music_text says
  only "reads". The README says the first run takes many nights.
- **B4 (medium, new)** A low-quality song can never meet the bar. It stays under "Only gaps" with "cannot be filled in
  this version yet". The app never repairs audio (intent), so "yet" promises something that will not come. The only way
  out is to switch Quality off for all songs.
- **B5 (medium, new)** RowNote shows the lyrics state ("Lyrics: queued", "waiting", "failed") instead of "Missing: …".
  In Ask first it shows "N suggestions" instead. The other gaps are hidden in the text.
- **B6 (medium, new)** One cover switch controls finding, replacing and shrinking (settings_sub_cover, README). A user
  cannot keep their own covers and still fill missing ones.
- **B7 (low to medium, new)** "Check for new songs every" (settings_interval_title) with a "1 week" option suggests
  polling. The README says the media index also wakes the job.
- **B8 (low, new)** list_empty_waiting says "as soon as everything above is allowed". Only permissions block reading
  (ListStateBuilder.kt:225), not the battery or model notices above it.
- **B9 (low, new)** Retry (SongRetry.kt) wipes memories, suggestions, "no" answers and the found covers. It sits in the
  lyrics card, yet "Retry asks again" (song_fact_not_recognised_text) refers to it from another card.
- **B10 (medium, already listed at SPEC-status.md:100, F6)** "Synchronise now" on mobile data starts alignment, but the
  lookups wait. The dialog does not say so.

## C. Missing

- **C1 (high, already listed at SPEC-status.md and todo.md:2784)** The user cannot see what the app is doing or waiting
  for (charger, unmetered network, a service that did not answer, a backlog of 729 songs). No row or card says so; the
  only places are the Synchronise-now dialog and notifications. The hearing step has no list card (SPEC-status rule 13).
- **C2 (medium to high, new)** What the app changed is not visible in "Just do it". song_undo_written says only "The app
  changed this file on <date>"; last_run_text shows a count, not the songs. There is no "since your last visit" summary;
  the 4-second "just became done" highlight only plays while the list is on screen.
- **C3 (medium, new)** Where the lyrics came from is not shown outside Ask first. The song view says "23 lines, 23
  timed", not whether they are LRCLIB's or timed on the phone (the README measures 78 % within 1 s). This is part of
  release 8's lyrics theme.
- **C4 (medium, already listed at SPEC-app-shell.md:387)** Folders and songs cannot be excluded. Audiobooks, voice memos
  and podcasts in Music/ or Download/ stay on the list as gaps for good.
- **C5 (medium, partly listed at todo.md:2788)** A by-hand "look again" exists only for lyrics, and Retry only shows in
  lyric-failure states (canRetry, SongStateBuilder.kt:130). After a remembered miss for cover, genre or names there is
  no button. "Look for suggestions" is the nearest thing, but it writes in "Just do it" (song_look_written) and sits
  alone behind "More".
- **C6 (medium, already listed, SPEC-setup-bar.md)** The setup has no step for the bar. The status card is also still a
  draft.
- **C7 (low, new)** "COV" (song_swipe_cov) is never explained in the app. The README's "a picture over 10 MB is not
  used, and the app does not say why" is already listed.
- **C8 (low, new)** A failed download shows the raw English reason, for example "HTTP 404", "hash mismatch" or
  "incomplete" (ModelStore.kt:33, 186, 218), in the German UI with no advice (settings_model_failed).
- **C9 (low, guarded)** NewsEntries.kt has an entry for release 7 only. Release 8 needs one or it shows no window (a
  test is meant to catch this).

Feature ideas that fit the intent (at most five):

1. A "since your last visit" digest: songs finished, songs that need you.
2. A "needs a better file" list or filter for low-quality and damaged songs, since the app only warns.
3. "Pick another match", or entering a name, when a song is "not recognised for sure".
4. A per-song time shift for the lyrics' timing, plus a mark for low-confidence timing.
5. A trial run: the first five songs ask first, then the app switches to "Just do it".

## D. Dead ends

- **D1 (high to medium, new)** A "no" is final unless the file changes. The only reversal is Retry (SongRetry.kt:50,
  SPEC-suggestions.md:253), and Retry is not offered for a song with good lyrics. song_sugg_declined promises only "not
  suggested again while the file says what it says now".
- **D2 (medium, new)** See B4: the quality gap never closes and offers no action.
- **D3 (medium, new)** An unrecognised song gets only "Retry asks again", which repeats the same lookup. The user can
  only connect an AcoustID key or edit tags in another app.
- **D4 (medium, new, inferred)** On a system that blocks background writes, songs wait for the app to be opened. The
  notification comes at most once per 24 h (GRANT_NOTICE_INTERVAL_MS). The row texts say nothing about it; grantsLeft
  appears only after a failed attempt.
- **D5 (already listed at SPEC-status.md:98, F4)** With notifications off, every run stops, while the notice says only
  "The app cannot tell you what it is doing".

## E. Works well (leave alone)

- Setup: one thing per step, a state line, a skip, the same steps re-appearing as list notices and in Settings, and
  hints about Android's own dialog wording.
- Consent dialogs for models state size, licence and Wi-Fi only.
- Ask first: "before → after", ticks, and the footers.
- Write errors always end with "Nothing was written." or "the file is as it was".
- "Nothing found · asked again on <date>".
- The search message that names the active filter.
- Complete weeks fold themselves.
- Every switch can be reversed: the mode switch (with a confirm), model delete, key remove, news.
- The legend dialog, and complete German and English strings (702 keys each, all paired).

## To be checked on a phone

1. Fresh install, tapping Continue everywhere: when do writes start, how fast, and what does the list show (B3, C1)?
2. In Ask first, decline one item. Read the row, strip, summary, legend dialog and song view. Is there any way back
   without Retry (B1, D1)?
3. Song with a red quality light: row text, "Only gaps" filter, summary line (B4).
4. In "Just do it", a title ending in "(Official Video)": is the change visible anywhere, and what does Take back say
   (B2, C2)?
5. Toggle Explicit, BPM or the cover, then swipe the app away from Recents. Is it written (A8)?
6. On a GrapheneOS build that blocks background writes: a song arrives while the app is closed, the notification is
   dismissed. What do the rows and the list say (D4)?
7. Airplane mode, and mobile data only: new song, "Synchronise now" dialog (B10).
8. One song with queued lyrics and a missing cover: what does the row show (B5)?
9. German system: does setup_location_hint ("Vollen Zugriff erlauben") match Android's real label?
10. An Opus song: mood marked "fillable" in the strip but "can't be heard" in the card.
11. A model download failing, in German: text and next step (C8).
12. "Take back the last run" after a multi-song run: what does the dialog show (C2)?
13. Whether the fold state of the existing-songs groups survives a restart.
14. Hearing the genre: notification only, no list card.

## Not read

- The Rust core and its texts.
- SPEC-suggestions.md (142 KB) and SPEC-write-grants.md (120 KB), which were only searched.
- The pipeline code.
- SongSwipe.kt, CleanUpScreen.kt, the AcoustID section and the licences screen.
- The rest of ListParts.kt.
- The drawings' HTML (only overview.png and one showcase shot were looked at).
- The other showcase and README screenshots.
- The README after "How it works".
- Notification channel behaviour on a device.
