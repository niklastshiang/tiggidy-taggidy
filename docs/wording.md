# Word list for release 8

Status: Confirmed by the owner on 2026-12-22 at one checkpoint ("Ja" to the recommendations as a whole, with the instruction to fix the contradictions between the drafts and then build all tasks in the proposed order). He did not read the single sentences, and the strip's mark for "declined" is drawn during the build; he sees the texts and the drawing in screenshots afterwards and may change them. It belongs to item 5 of "Decided for release 8" in `tasks/plan-release-8.md` (findings A1 to A7, B7, C7 of `docs/user-view-release-8.md`). **Changed at the checkpoint (owner, 2026-12-22, item a):** every new string of the specs uses this list from the start; the pass over the existing strings is the last build step of this work (app-shell-145 to 149; the test of the last section is written first, app-shell-145). **The owner decided explicitly (item b):** the whole run is "Jetzt bearbeiten" (EN "Work on songs now"); the timing is "takten / getaktet" (EN "time / timed"); "Rückgängig" / "Undo" is the one name; "Handy", not "Telefon"; "Ladegerät", not "Ladekabel"; "about 10 minutes" / "etwa 10 Minuten" per song everywhere in the app; the song-level Retry is "Start over" / "Neu beginnen"; every other row as its author picked it. **Exception (item c):** the status card and the progress notification say "x of y songs done" / "x von y Songs fertig" (the owner's own words of 2026-12-21), see concept 10. Where a spec changes the content of an existing key, the spec gives the one final text, which has both the new content and this list's words, and the section "Keys that change under the list" shows the same text (or says that the spec owns it).

Read from: `app/src/main/res/values/strings.xml` and `values-de/strings.xml` (702 keys each, all paired), the user view, the plan, `SPEC-pipeline.md`, `SPEC-app-shell.md`, `SPEC-cover.md` and the README. Marks: **[owner-heard]** is a proposal Claude already told the owner (confirmed at the checkpoint of 2026-12-22, see Status); **[mine]** is new here; **[unsure: A / B, pick A]** names both candidates and the choice.

## Concepts

31 concepts. "Today" lists the words with the keys that show them; the proposed words are one English and one German word per concept.

| # | Concept | English today | German today | English proposed | German proposed | Reason |
|---|---|---|---|---|---|---|
| 1 | Whole run started by the button | Synchronise now (sync_button, sync_title, settings_work_check_sub) | Jetzt synchronisieren (same keys) | Start now (up to release 13: Work on songs now) | Jetzt loslegen (up to release 13: Jetzt bearbeiten) | **Changed for release 14 (owner, 2026-12-30).** Before: Owner-heard proposal. Matches notification_progress_title "Working on songs" / "Songs werden bearbeitet" and the existing "work on" keys. [unsure: "Work on songs now" / "Work now", pick the first; the shorter one if the button is too narrow] |
| 2 | Timing lyrics on the phone (the model step) | "Aligning/aligned/alignment" in 23 keys; "Timed on your phone", "to time lyrics", "2 timed" in 3 | "synchronisieren/synchronisiert/Synchronisierung" in 32 keys; "getaktet" in song_sugg_source_aligned | time / timing / timed | takten / Taktung / getaktet | Owner-heard proposal for German. EN [mine, unsure: "align" / "time", pick "time": it already appears in 3 keys, has a German twin, and "align" is jargon]. German noun "Taktung" is mine [unsure: "Taktung" / "das Takten", pick "Taktung"]. [unsure whole word: "takten" / "mit Zeiten versehen"; pick "takten", the owner wrote "getaktet" himself] |
| 3 | Lyrics with times, as a result | synced lyrics (bar_item_synced_lyrics, sync_no_lyrics); "synchronised" (song_sugg_lyrics_synced) | synchronisierte Songtexte; synchronisiert | synced lyrics | synchronisierte Songtexte | Owner-heard: "synchronisieren" only for the result. EN spelling "synced" everywhere (British "synchronised" goes). "Plain lyrics" / "Songtext ohne Zeiten" stay as the opposite. |
| 4 | Checking LRCLIB's lyrics on the phone | settings_work_check "Check lyrics from LRCLIB" | "Songtexte von LRCLIB … prüfen" | Check LRCLIB's times on the phone | Zeiten von LRCLIB am Handy prüfen | [mine] The setting checks only the times (SPEC-pipeline: median difference above 1.5 s replaces them); the text is not touched. "check" then means only "verify" (also quality check); it leaves "check for new songs". |
| 5 | Undo / take back | "Undo" (song_undo_label, settings_undo_title); "Take back change/the last run/Take back" in 24 keys | "Rückgängig" (2 keys + setup notes); "zurücknehmen/zurückgenommen" in 27 keys | Undo (verb "undo", past "undone") | Rückgängig (Verb "rückgängig machen", Partizip "rückgängig gemacht") | Owner-heard proposal. The setup notes quote "Undo" but no control carried that name; now button, quote and sentence agree. "Zurück" (song_back, navigation) stays. |
| 6 | Look again at one song from scratch (SongRetry) | song_retry "Retry" (and "Retry" in last_run_text, song_fact_not_recognised_text, song_look_left_alone) | "Nochmal versuchen" | Start over | Neu beginnen | [mine] Retry forgets memories, suggestions, found covers (B9) and is moving to the whole song (plan item 7), so it should not share a name with a plain "try again". [unsure: "Start over"/"Neu beginnen" vs "Look again"/"Neu suchen"; pick "Start over", because it is not only a look] |
| 7 | Try the same thing again (transient failure) | list_grants_try_again "Try again"; "Try again later" in ~8 keys | "Nochmal versuchen" (list_grants_try_again); "Versuch(e) es später noch einmal" | Try again | Nochmal versuchen (button); "Versuche es später noch einmal" (sentence) | [mine] With "Start over" taking song_retry, "Nochmal versuchen" belongs to one action only (A2). |
| 8 | Ask an online source | "look up", "asked again on", "search" | "suchen", "Suche", "fragt erneut" | look up (and "looked up again on") | suchen / Suche | [mine, low priority] Only the "asked again" keys change; the owner listed "Nothing found · asked again on" as working well, so strike it if he likes the old words. |
| 9 | The bar | bar, "your bar" (settings_bar_title, row_meets, many) | Messlatte | bar | Messlatte | Keep; the word is never explained before the first row (A3). Proposal [mine]: one new sentence in the legend dialog and at the top of the list ("The bar is what a song needs: …"); it is a new text, not in the count below. |
| 10 | Song meets the bar / progress of the app's work | "Meets the bar", "count as done" (settings_bar_hint), "%1$d done, %2$d left" (notification_progress_text) | "erfüllt die Messlatte", "als fertig gelten", "%1$d fertig, %2$d übrig" | meets the bar (state of a song or an item). "done" only for what the app has finished handling: a run's progress, "x of y songs done" (the status card of `SPEC-status.md` and the progress notification), and the card's "Everything is done" | erfüllt die Messlatte. „fertig“ nur für das, was die App abgehandelt hat: den Fortschritt eines Laufs, „x von y Songs fertig“ (Statuskarte und Benachrichtigung), und „Alles erledigt“ | Owner's decision of 2026-12-22 (c), replacing Claude's "worked on / bearbeitet" (his own words of 2026-12-21 win). "Done/Erledigt/Fertig" also stays for "an action you started has finished" (settings_requirement_done, song_sugg_done). It is never the word for the bar: that is "meets the bar" / "erfüllt die Messlatte" (settings_bar_hint, setup_bar_text). After release 12 a sign says it in rows, headers and the song view, and the words are for screen readers (`SPEC-song-status.md`). A quality nobody checked yet is "not measured yet" / „noch nicht gemessen“, never "missing". |
| 11 | Item is empty / song has a gap | row_missing "Missing", song_gap "Gap", list_filter "Only songs that miss something", list_filter_short "Only gaps" | "Fehlt", "Lücke", "Nur Songs mit Lücken", "häufigste Lücke" | missing = the item is empty; gap = the same fact as a noun; a song "with gaps" | fehlt; Lücke; Songs mit Lücken | [mine] Only list_filter in English changes ("Only songs with gaps", as the German already says). notification_paused_text "Missing: …" names settings, not gaps; it stays and is listed as an exception for the test. |
| 12 | One entry of the bar | "item" (row_bar_description), "point" (song_bar_waiting), "items" (song_sugg_lrc_only) | "Punkt" (2 keys) | item | Punkt | [mine] Only song_bar_waiting changes (EN). [unsure: "Punkt" / "Eintrag"; pick "Punkt" for now, because both German keys use it] |
| 13 | Phone | phone (consistent) | Handy 16 keys, Telefon 10 keys | phone | Handy | [mine] The majority wins. [unsure: Handy / Telefon; pick Handy; Telefon is the plainer written word, but 6 more keys use Handy] |
| 14 | Artist | artist (consistent) | Interpret 5 keys, Künstler 2 (search_hint, song_fact_not_recognised_text) | artist | Interpret | [mine] The German tag field is called Interpret (also "Album-Interpret"). [unsure: Interpret / Künstler; pick Interpret] |
| 15 | Charger | charger / charging (consistent) | Ladekabel 5 keys, Ladegerät 4 keys | charger / "while charging" | Ladegerät; "während das Handy lädt" for the state | [mine, close call] Ladegerät is right for wireless charging too. [unsure: Ladegerät / Ladekabel; pick Ladegerät, 5 keys change] |
| 16 | Accept a suggestion (writes now) | Accept, Accept all, Accepting suggestions | Übernehmen, Alle übernehmen | Accept | Übernehmen | Keep. Becomes the only use of "Übernehmen" in German, but for "Assign song" (release 9): "Use" / "Übernehmen" and "Use only the name" / "Nur den Namen übernehmen" write at once. |
| 17 | Pick one of several offered values (written when you leave) | Use %d, Use this cover, "Tap the cover to use it", "Used when you leave" | "%d übernehmen", "Dieses Cover nehmen", "wird übernommen" | Use | Verwenden | [mine] A7: three words for it today. The difference is real (accept writes now, use is written on leaving, A8). [unsure: two words, or "Übernehmen" for both; pick two words, 6 German keys change] |
| 18 | The owner says no | Decline, Declined, "noes", unticked | Ablehnen, Abgelehnt, "Neins", abwählen | decline / declined | ablehnen / abgelehnt | [mine] Only settings_mode_q_text changes ("noes" / "Neins"). "Untick/abwählen" stays: it is the action before the app records a decline. |
| 19 | Suggestions | Suggestions, "look through" | Vorschläge, Durchsehen | suggestion | Vorschlag | Consistent; no change. In the list for the test. |
| 20 | The two modes | Just do it / Ask first | Einfach machen / Vorher fragen | Just do it / Ask first | Einfach machen / Vorher fragen | Already one name each. Only the voice of setup_mode_title changes (see the voice section). |
| 21 | Cover vs picture | cover (thing in the file), "picture" (own picture, Picture from file, "the picture could not be fetched") | Cover, Bild | cover for what is in or meant for the file; picture only for something the owner brings or an image file | Cover; Bild | Keep as is; rule written down so the pass does not merge them. |
| 22 | Song, file, track, recording | song (list/rows), file (writes, undo), "music files" (modes), track number, recording (MusicBrainz) | Song, Datei, Musikdateien, Titelnummer, Aufnahme | song for the item the owner sees; file only when the bytes are meant (written, undone, changed); "track number" is the tag; "recording" only for MusicBrainz | Song; Datei; Titelnummer; Aufnahme | [mine] A rule, no key changes now. A test cannot hold it; a human reads new texts against it. |
| 23 | Download | Download (consistent) | "Laden/Geladen/Lädt" for the download in 11 keys, and "lädt" for charging | download | herunterladen / heruntergeladen | [mine] "Laden" means charging and downloading in the same screen (setup_battery_title, setup_models_action). 12 German keys change. [unsure: "Herunterladen" / keep "Laden"; pick Herunterladen] |
| 24 | Lyrics models | lyrics models (consistent) | "Modelle für die Songtexte" (3 keys), "Songtext-Modelle" (4 keys) | lyrics models | Songtext-Modelle | [mine] One compound, as the settings use. "Modelle für Genre und Stimmung" stays. |
| 25 | Look for new songs (interval) | "Check for new songs every" (settings_interval_title) | "Nach neuen Songs suchen alle" | Also look for new songs every | Außerdem nach neuen Songs suchen alle | [mine, B7] README line 308: the job also wakes when the media index changes; the interval is the fallback, so "Also" tells that. Not read in the job code. |
| 26 | COV | "Search on COV", "Saved a picture on COV?" | "Auf COV suchen" | Covers on COV (browser) | Cover auf COV (Browser) | [mine, C7] COV is covers.musichoarders.xyz (README line 198, SPEC-cover). **Changed in the build (2026-12-23):** the long text ("Search for covers on COV (opens the browser)") was cut at font scale 2.0, so the shorter alternative of this row is used; the German text is Claude's choice for the owner to see. At font scale 1.0 both fit on one line; at 2.0 both wrap over two lines, none is cut. |
| 27 | Minutes per song | 12 / 10 minutes | 12 / 10 minutes | about 10 minutes | etwa 10 Minuten | see the numbers section |
| 28 | The log (release 9) | new | new | Log | Log | What the app changed, by day. |
| 29 | Leave out (release 9) | new | new | leave out / left out; bring back | auslassen / ausgelassen; aufnehmen | Folders and songs the app does not touch; "ignore", "exclude" and "hide" are not used. |
| 29a | Take in (release 13) | new | new | take in / taken in | aufnehmen / aufgenommen | A folder the app works on inside one that is left out; also the way back of a left-out folder. |
| 30 | Assign (release 9) | new | new | Assign song; match | Song zuordnen; Treffer | The owner says which song it is. |
| 31 | Tile (release 9) | new | new | tile | Kachel | One subject of the settings. |

## Voice and form in German

All [mine] unless marked. Counts are from the German string file as read on 2026-12-22.

- **Voice.** The app speaks of itself as "die App", never "ich". One key breaks it: `setup_mode_title` ("Soll ich einfach machen …") becomes "Soll die App einfach machen oder vorher fragen?", as `settings_mode_text` already says. English likewise: "Should the app just do it, or ask first?".
- **Address.** "du" everywhere (already so).
- **Imperative.** One form: regular verbs with the ending -e ("Tippe", "Versuche", "Stecke", "Zeige", "Prüfe", "Öffne", "Wähle", "Schalte"); verbs that change e to i, and "lass", keep their short form ("Sieh", "Nimm", "Gib", "Lass"). Changes: `notification_low_battery_text` (Steck), `setup_notifications_title` (Zeig), `song_undo_busy` and `settings_acoustid_unreachable` (Versuch), `settings_acoustid_paste_refused` (Prüf). [unsure: the short colloquial forms are common in app texts and shorter; pick the -e forms because most of the file already uses them]
- **Phone.** "Handy" (16 keys) against "Telefon" (10). Pick Handy. [unsure: Telefon]
- **Artist.** "Interpret" (5) against "Künstler" (2). Pick Interpret. [unsure: Künstler]
- **Charger.** "Ladegerät" (4) against "Ladekabel" (5). Pick Ladegerät, a close call, for the reason of wireless charging. [unsure: Ladekabel]
- **Download.** "herunterladen" for the network, "laden" only for the battery.
- **noch einmal / nochmal.** Button "Nochmal versuchen", sentences "noch einmal"; no change.
- **Quotes.** German quotes „…“ as now.

## Numbers that must agree

What each number measures, from the files:

| Text | Says | What it is |
|---|---|---|
| `setup_battery_text`, `sync_cost` | about 12 minutes | `SPEC-pipeline.md` lines 22 to 26 and 321: spike `fgs-speed`, one 4-minute song aligned in the foreground service on CPUs 0 to 5, a projection of the spike. |
| `settings_work_check_sub` | about 10 minutes | `SPEC-app-shell.md` line 146: "about 10 minutes per song"; the check of LRCLIB's times is the same alignment of the same songs, so it costs the same. |
| README line 248 and 281 | 7 to 14 minutes | Measured on a Pixel 6 with real songs of three to five minutes (spike `alignment-quality`). |

All three are the same thing (aligning one song on the phone), measured or projected on different songs; the app text should not make them look different. `SPEC-app-shell.md` line 85 says "about 12 minutes" for the dialog, `SPEC-lyrics-artist-fallback.md` line 16 also 12.

**Proposal [mine]:** the three app texts all say "about 10 minutes per song" (the middle of the measured range), the README keeps the measured "7 to 14 minutes on a Pixel 6 (about 10 on average)", and `SPEC-app-shell.md` line 85 and `SPEC-pipeline.md` line 321 follow. The word is "per song" with "a song" being a song of three to five minutes; the dialog (`sync_cost`) says "Timing a song takes about 10 minutes". [unsure: "about 10 minutes" in the app / "7 to 14 minutes" in the app; pick "about 10", because the range would need the Pixel 6 qualifier in a text that is read on other phones; the owner's own Pixel 9 Pro XL was not measured for this.] **Decided (owner, 2026-12-22, item b):** "about 10 minutes" / "etwa 10 Minuten" per song everywhere in the app. The texts are in the key list (setup_battery_text, sync_cost; settings_work_check_sub already says 10).

**Changed (owner, 2026-12-29, by card):** "about 5 minutes" / "etwa 5 Minuten" since release 10, in the same three texts. Measured: 3 min 58 s for a song of 3:37 on a Pixel 9 Pro XL (release 9: 10 min 9 s); projected for the Pixel 6, networks only: 295 s for a song of 4 minutes.

## Counts and words that do not match the effect (A7)

1. **"Accept all" does not accept all** (`list_sugg_accept_all`, `list_accept_confirm`, title `list_accept_title`). The run writes the suggestions that fill a gap or repair a mistake and skips those that change something already there (`list_accept_differs`). Proposal: EN "Accept fills and repairs", DE "Füllungen und Korrekturen übernehmen"; the title "Accept the fills and repairs?" / "Füllungen und Korrekturen übernehmen?". These reuse the words of the marks "fills / repairs / changes what is there" (song_sugg_fills, mends, differs), so the three marks and the button agree. [unsure: "Accept fills and repairs" / "Accept all that are safe", pick the first; "safe" would overpromise, since a "repair" can rewrite a title (B2). German is clumsy; alternative: "Alle ohne Änderung übernehmen" / "Accept all that change nothing".]
2. **"12 songs have suggestions" against 9 written.** `list_sugg_title` counts all songs with suggestions; the dialog writes into those without a difference. Proposal: the card says both numbers, the same as the dialog will, from one count in the code (new text, needs a second argument): EN "[one] %1$d song has suggestions: %2$d can be accepted at once. [other] %1$d songs have suggestions: %2$d can be accepted at once." and a second line "%3$d change something that is there; you look at those yourself." (only if %3$d > 0). DE "[one] %1$d Song hat Vorschläge, davon lassen sich %2$d sofort übernehmen. [other] %1$d Songs haben Vorschläge, davon lassen sich %2$d sofort übernehmen." and "Bei %3$d würde die App etwas ändern, das schon da ist; die schaust du dir selbst an." The dialog (`list_accept_songs`, `list_accept_differs`) then says the same %2 and %3. These are new texts, not counted in the key list; they need the code to give both numbers from one query.
3. **"Done" for a run: an exception the owner decided (2026-12-22, item c).** `notification_progress_text` said "%1$d done, %2$d left" while "done" elsewhere meant the bar is met. Claude proposed "worked on / bearbeitet"; the owner kept his own words of 2026-12-21: the status card (state 2) and the progress notification say "x of y songs done" / "x von y Songs fertig". So "done" / "fertig" is allowed for a run's progress (songs the run has finished handling), the bar uses "meets the bar" / "erfüllt die Messlatte" only, and `notification_progress_text` takes x and y instead of done and left (in the key list; `SPEC-status.md` 2a).
4. **"Take back" / "Retry".** Words that did not match what a button does: "Take back" is "Undo"; "Retry" (a reset) is "Start over" (see the concept table).
5. **`last_run_done_not` (EN).** The English text "%1$s, %2$d could not be" ends in the air; it reads as if the code appends the verb. Not read in the code; the German text ends on its own. Check before the pass.

## Keys that change under the list

118 string keys change (73 in English, 113 in German) of 702. Plural keys are shown with both forms in one line, as "[one] … [other] …". Only the changed language is shown.

### `channel_alignment`
- EN now: Alignment
- EN new: Timing
- DE now: Synchronisierung
- DE new: Taktung

### `notification_progress_text`
- EN now: [one] %1$d done, %2$d left [other] %1$d done, %2$d left
- EN new: [one] %1$d of %2$d song done [other] %1$d of %2$d songs done
- DE now: [one] %1$d fertig, %2$d übrig [other] %1$d fertig, %2$d übrig
- DE new: [one] %1$d von %2$d Song fertig [other] %1$d von %2$d Songs fertig
- Note: the arguments change from (done, left) to (x, y); the card's sentence of state 2 is the same text with a full stop (`SPEC-status.md`, "The texts").

### `notification_battery_title`
- EN now: [one] Battery setting needed to align %1$d song [other] Battery setting needed to align %1$d songs
- EN new: [one] Battery setting needed to time %1$d song [other] Battery setting needed to time %1$d songs
- DE now: [one] Akkueinstellung nötig, um %1$d Song zu synchronisieren [other] Akkueinstellung nötig, um %1$d Songs zu synchronisieren
- DE new: [one] Akkueinstellung nötig, um %1$d Song zu takten [other] Akkueinstellung nötig, um %1$d Songs zu takten

### `notification_low_battery_title`
- EN now: Alignment paused at %1$d %% battery
- EN new: Timing paused at %1$d %% battery
- DE now: Synchronisierung bei %1$d %% Akku pausiert
- DE new: Taktung bei %1$d %% Akku pausiert

### `notification_low_battery_text`
- DE now: [one] %1$d Song wartet noch. Steck das Handy an oder starte neu. [other] %1$d Songs warten noch. Steck das Handy an oder starte neu.
- DE new: [one] %1$d Song wartet noch. Stecke das Handy an oder starte neu. [other] %1$d Songs warten noch. Stecke das Handy an oder starte neu.

### `notification_aligning`
- EN now: Aligning lyrics
- EN new: Timing lyrics
- DE now: Songtexte werden synchronisiert
- DE new: Songtexte werden getaktet

### `notification_aligning_song`
- EN now: Aligning lyrics: %1$s (%2$d of %3$d)
- EN new: Timing lyrics: %1$s (%2$d of %3$d)
- DE now: Songtexte synchronisieren: %1$s (%2$d von %3$d)
- DE new: Songtexte takten: %1$s (%2$d von %3$d)

### `notification_models_title`
- EN now: Alignment stopped
- EN new: Timing stopped
- DE now: Synchronisierung gestoppt
- DE new: Taktung gestoppt

### `notification_models_text`
- DE now: Die Modelle für die Songtexte fehlen oder sind defekt: %1$s
- DE new: Die Songtext-Modelle fehlen oder sind defekt: %1$s

### `setup_notifications_title`
- DE now: Zeig, was gerade läuft
- DE new: Zeige, was gerade läuft

### `setup_notifications_text`
- EN now: A notification shows while lyrics are aligned, and tells you when a setting is missing.
- EN new: A notification shows while lyrics are timed, and tells you when a setting is missing.
- DE now: Eine Benachrichtigung erscheint, während Songtexte synchronisiert werden, und sagt dir, wenn eine Einstellung fehlt.
- DE new: Eine Benachrichtigung erscheint, während Songtexte getaktet werden, und sagt dir, wenn eine Einstellung fehlt.

### `setup_network_text`
- DE now: Songtexte kommen von LRCLIB, Tags von MusicBrainz und Cover vom Cover Art Archive; die Modelle für die Songtexte werden einmal heruntergeladen. Lass die Netzwerkberechtigung eingeschaltet.
- DE new: Songtexte kommen von LRCLIB, Tags von MusicBrainz und Cover vom Cover Art Archive; die Songtext-Modelle werden einmal heruntergeladen. Lass die Netzwerkberechtigung eingeschaltet.

### `setup_battery_text`
- EN now: Aligning lyrics takes about 12 minutes per song. Android allows that in the background only with the battery setting “Unrestricted”.
- EN new: Timing lyrics takes about 10 minutes per song. Android allows that in the background only with the battery setting “Unrestricted”.
- DE now: Das Synchronisieren der Songtexte dauert etwa 12 Minuten pro Song. Android erlaubt das im Hintergrund nur mit der Akkueinstellung „Uneingeschränkt“.
- DE new: Das Takten der Songtexte dauert etwa 10 Minuten pro Song. Android erlaubt das im Hintergrund nur mit der Akkueinstellung „Uneingeschränkt“.

### `setup_models_title`
- DE now: Modelle für die Songtexte laden
- DE new: Songtext-Modelle herunterladen

### `setup_models_text`
- DE now: Um Songtexte auf dem Handy selbst zu synchronisieren, lädt die App einmal zwei Modelle herunter: %1$s, nur in einem Netz ohne Datenlimit (meist WLAN).
- DE new: Um Songtexte auf dem Handy selbst zu takten, lädt die App einmal zwei Modelle herunter: %1$s, nur in einem Netz ohne Datenlimit (meist WLAN).

### `setup_models_action`
- DE now: Laden
- DE new: Herunterladen

### `setup_models_state_off`
- DE now: Nicht geladen
- DE new: Nicht heruntergeladen

### `setup_models_state_downloading`
- DE now: Lädt: %1$s von %2$s
- DE new: Wird heruntergeladen: %1$s von %2$s

### `setup_models_state_on`
- DE now: Geladen
- DE new: Heruntergeladen

### `setup_genre_mood_text`
- DE now: Um Genre und Stimmung auf dem Telefon selbst zu hören, lädt die App einmal drei Modelle: %1$s, nur in einem Netz ohne Datenlimit (meist WLAN).
- DE new: Um Genre und Stimmung auf dem Handy selbst zu hören, lädt die App einmal drei Modelle herunter: %1$s, nur in einem Netz ohne Datenlimit (meist WLAN).

### `list_filter`
- EN now: Only songs that miss something
- EN new: Only songs with gaps

### `list_download`
- DE now: Laden
- DE new: Herunterladen

### `list_progress_title`
- EN now: Aligning lyrics · %1$d of %2$d
- EN new: Timing lyrics · %1$d of %2$d
- DE now: Songtexte synchronisieren · %1$d von %2$d
- DE new: Songtexte takten · %1$d von %2$d

### `list_progress_label`
- EN now: Aligning lyrics
- EN new: Timing lyrics
- DE now: Songtexte synchronisieren
- DE new: Songtexte takten

### `search_hint`
- DE now: Titel, Künstler oder Album
- DE new: Titel, Interpret oder Album

### `notice_battery_text`
- EN now: Lyrics are aligned only with the battery setting “Unrestricted”.
- EN new: Lyrics are timed only with the battery setting “Unrestricted”.
- DE now: Songtexte werden nur mit der Akkueinstellung „Uneingeschränkt“ synchronisiert.
- DE new: Songtexte werden nur mit der Akkueinstellung „Uneingeschränkt“ getaktet.

### `notice_battery_waiting`
- EN now: [one] %1$d song waits for its lyrics to be aligned. [other] %1$d songs wait for their lyrics to be aligned.
- EN new: [one] %1$d song waits for its lyrics to be timed. [other] %1$d songs wait for their lyrics to be timed.
- DE now: [one] %1$d Song wartet auf die Synchronisierung seines Songtexts. [other] %1$d Songs warten auf die Synchronisierung ihrer Songtexte.
- DE new: [one] %1$d Song wartet auf die Taktung seines Songtexts. [other] %1$d Songs warten auf die Taktung ihrer Songtexte.

### `notice_models_title`
- DE now: Songtext-Modelle nicht geladen
- DE new: Songtext-Modelle nicht heruntergeladen

### `list_genre_mood_text`
- DE now: Um Genre und Stimmung auf dem Telefon zu hören, lädt die App einmal drei Modelle: %1$s, nur ohne Datenlimit.
- DE new: Um Genre und Stimmung auf dem Handy zu hören, lädt die App einmal drei Modelle herunter: %1$s, nur ohne Datenlimit.

### `row_lyrics_waiting`
- EN now: Lyrics: waiting for alignment
- EN new: Lyrics: waiting for timing
- DE now: Songtext: wartet auf Synchronisierung
- DE new: Songtext: wartet auf Taktung

### `row_lyrics_nothing_again`
- EN now: Lyrics: nothing found · asked again on %1$s
- EN new: Lyrics: nothing found · looked up again on %1$s

### `row_lyrics_taken_back`
- EN now: Lyrics: taken back
- EN new: Lyrics: left alone after undo
- DE now: Songtext: zurückgenommen
- DE new: Songtext: nach „Rückgängig“ in Ruhe gelassen

### `last_run_button`
- EN now: Take back the last run
- EN new: Undo the last run
- DE now: Letzten Lauf zurücknehmen
- DE new: Letzten Lauf rückgängig machen

### `last_run_title`
- EN now: Take back the last run?
- EN new: Undo the last run?
- DE now: Letzten Lauf zurücknehmen?
- DE new: Letzten Lauf rückgängig machen?

### `last_run_text`
- EN now: [one] %1$d song becomes what it was before the last run. The app then leaves it alone until you tap Retry on it. [other] %1$d songs become what they were before the last run. The app then leaves them alone until you tap Retry on them.
- EN new: [one] %1$d song becomes what it was before the last run. The app then leaves it alone until you tap Start over on it. [other] %1$d songs become what they were before the last run. The app then leaves them alone until you tap Start over on them.
- DE now: [one] %1$d Song wird wieder so, wie er vor dem letzten Lauf war. Die App lässt ihn danach in Ruhe, bis du bei ihm „Nochmal versuchen“ tippst. [other] %1$d Songs werden wieder so, wie sie vor dem letzten Lauf waren. Die App lässt sie danach in Ruhe, bis du bei ihnen „Nochmal versuchen“ tippst.
- DE new: [one] %1$d Song wird wieder so, wie er vor dem letzten Lauf war. Die App lässt ihn danach in Ruhe, bis du bei ihm „Neu beginnen“ tippst. [other] %1$d Songs werden wieder so, wie sie vor dem letzten Lauf waren. Die App lässt sie danach in Ruhe, bis du bei ihnen „Neu beginnen“ tippst.

### `last_run_confirm`
- EN now: Take back
- EN new: Undo
- DE now: Zurücknehmen
- DE new: Rückgängig

### `last_run_done`
- EN now: [one] %1$d song taken back [other] %1$d songs taken back
- EN new: [one] %1$d song undone [other] %1$d songs undone
- DE now: [one] %1$d Song zurückgenommen [other] %1$d Songs zurückgenommen
- DE new: [one] %1$d Song rückgängig gemacht [other] %1$d Songs rückgängig gemacht

### `last_run_done_not`
- DE now: [one] %1$s, %2$d ließ sich nicht zurücknehmen [other] %1$s, %2$d ließen sich nicht zurücknehmen
- DE new: [one] %1$s, %2$d ließ sich nicht rückgängig machen [other] %1$s, %2$d ließen sich nicht rückgängig machen

### `sync_button`
- EN now: Synchronise now
- EN new: Work on songs now
- DE now: Jetzt synchronisieren
- DE new: Jetzt bearbeiten

### `sync_title`
- EN now: Synchronise now
- EN new: Work on songs now
- DE now: Jetzt synchronisieren
- DE new: Jetzt bearbeiten

### `sync_what`
- EN now: The app looks for new songs, looks up their lyrics, missing tags and covers, and aligns the lyrics of the songs that wait for it.
- EN new: The app looks for new songs, looks up their lyrics, missing tags and covers, and times the lyrics of the songs that wait for it.
- DE now: Die App sucht nach neuen Songs, sucht ihre Songtexte, fehlenden Tags und Cover und synchronisiert die Songtexte der wartenden Songs.
- DE new: Die App sucht nach neuen Songs, sucht ihre Songtexte, fehlenden Tags und Cover und taktet die Songtexte der wartenden Songs.

### `sync_waiting`
- EN now: [one] %1$d song is waiting for alignment. [other] %1$d songs are waiting for alignment.
- EN new: [one] %1$d song is waiting for timing. [other] %1$d songs are waiting for timing.
- DE now: [one] %1$d Song wartet auf die Synchronisierung. [other] %1$d Songs warten auf die Synchronisierung.
- DE new: [one] %1$d Song wartet auf die Taktung. [other] %1$d Songs warten auf die Taktung.

### `sync_none`
- EN now: No song is waiting for alignment yet.
- EN new: No song is waiting for timing yet.
- DE now: Noch wartet kein Song auf die Synchronisierung.
- DE new: Noch wartet kein Song auf die Taktung.

### `sync_cost`
- EN now: Each song takes about 12 minutes, also without the charger. That uses battery and warms the phone.
- EN new: Timing a song takes about 10 minutes, also without the charger. That uses battery and warms the phone.
- DE now: Jeder Song dauert etwa 12 Minuten, auch ohne Ladegerät. Das kostet Akku und macht das Handy warm.
- DE new: Das Takten eines Songs dauert etwa 10 Minuten, auch ohne Ladegerät. Das kostet Akku und macht das Handy warm.

### `sync_no_models`
- EN now: The lyrics models are not downloaded. Alignment needs them, so only the search for new songs and the lookups run.
- EN new: The lyrics models are not downloaded. Timing needs them, so only the search for new songs and the lookups run.
- DE now: Die Songtext-Modelle sind nicht heruntergeladen. Ohne sie geht keine Synchronisierung, nur die Suche nach neuen Songs und nach Songtexten, Tags und Covern läuft.
- DE new: Die Songtext-Modelle sind nicht heruntergeladen. Ohne sie geht keine Taktung, nur die Suche nach neuen Songs und nach Songtexten, Tags und Covern läuft.

### `sync_no_battery`
- EN now: Nothing will be aligned: the battery setting “Unrestricted” is missing.
- EN new: Nothing will be timed: the battery setting “Unrestricted” is missing.
- DE now: Nichts wird synchronisiert: Die Akkueinstellung „Uneingeschränkt“ fehlt.
- DE new: Nichts wird getaktet: Die Akkueinstellung „Uneingeschränkt“ fehlt.

### `sync_low_battery`
- EN now: At %1$d %% battery or less the app without the charger only looks for new songs. It fetches no lyrics, tags or covers and aligns nothing.
- EN new: At %1$d %% battery or less the app without the charger only looks for new songs. It fetches no lyrics, tags or covers and times nothing.
- DE now: Bei %1$d %% Akku oder weniger sucht die App ohne Ladegerät nur nach neuen Songs. Songtexte, Tags und Cover holt sie nicht, und synchronisiert wird auch nichts.
- DE new: Bei %1$d %% Akku oder weniger sucht die App ohne Ladegerät nur nach neuen Songs. Songtexte, Tags und Cover holt sie nicht, und getaktet wird auch nichts.

### `sync_running`
- EN now: Songs are being aligned right now. Stop it with Cancel on the progress card or in the notification.
- EN new: Lyrics are being timed right now. Stop it with Cancel on the progress card or in the notification.
- DE now: Gerade werden Songs synchronisiert. Mit Abbrechen auf der Fortschrittskarte oder in der Benachrichtigung hörst du auf.
- DE new: Gerade werden Songtexte getaktet. Mit Abbrechen auf der Fortschrittskarte oder in der Benachrichtigung hörst du auf.

### `song_lyrics_waiting`
- EN now: Waiting for alignment
- EN new: Waiting for timing
- DE now: Wartet auf Synchronisierung
- DE new: Wartet auf Taktung

### `song_lyrics_aligning`
- EN now: Being aligned now
- EN new: Being timed now
- DE now: Wird gerade synchronisiert
- DE new: Wird gerade getaktet

### `song_lyrics_nothing_again`
- EN now: Nothing found · asked again on %1$s
- EN new: Nothing found · looked up again on %1$s

### `song_lyrics_taken_back`
- EN now: Taken back. The app leaves this song alone.
- EN new: Undone. The app leaves this song alone.
- DE now: Zurückgenommen. Die App lässt diesen Song in Ruhe.
- DE new: Rückgängig gemacht. Die App lässt diesen Song in Ruhe.

### `song_retry`
- EN now: Retry
- EN new: Start over
- DE now: Nochmal versuchen
- DE new: Neu beginnen
- Same text in `SPEC-standings.md` (the control moves into the song view's menu with a confirm dialog; `song_retry_title` and `song_retry_confirm` there use the same two words).

### `clean_up_undo_hint`
- EN now: You can take it back in the song view.
- EN new: You can undo it in the song view.
- DE now: Du kannst es in der Songansicht zurücknehmen.
- DE new: Du kannst es in der Songansicht rückgängig machen.

### `clean_up_take_back`
- EN now: “Take back the last run” in the list takes the whole clean-up back.
- EN new: “Undo the last run” in the list undoes the whole clean-up.
- DE now: „Letzten Lauf zurücknehmen“ in der Liste nimmt das ganze Aufräumen zurück.
- DE new: „Letzten Lauf rückgängig machen“ in der Liste macht das ganze Aufräumen rückgängig.

### `song_undo_action`
- EN now: Take back change
- EN new: Undo change
- DE now: Änderung zurücknehmen
- DE new: Änderung rückgängig machen

### `song_undo_title`
- EN now: Take back the change?
- EN new: Undo the change?
- DE now: Änderung zurücknehmen?
- DE new: Änderung rückgängig machen?

### `song_undo_confirm`
- EN now: Take back
- EN new: Undo
- DE now: Zurücknehmen
- DE new: Rückgängig

### `song_undo_done`
- EN now: Taken back: the change of %1$s.
- EN new: Undone: the change of %1$s.
- DE now: Zurückgenommen: die Änderung vom %1$s.
- DE new: Rückgängig gemacht: die Änderung vom %1$s.

### `song_undo_changed`
- EN now: The file was changed outside the app, it cannot be taken back.
- EN new: The file was changed outside the app, it cannot be undone.
- DE now: Die Datei wurde außerhalb der App geändert und lässt sich nicht zurücknehmen.
- DE new: Die Datei wurde außerhalb der App geändert und lässt sich nicht rückgängig machen.

### `song_undo_no_room`
- EN now: Not enough storage to take the change back.
- EN new: Not enough storage to undo the change.
- DE now: Nicht genug Speicher, um die Änderung zurückzunehmen.
- DE new: Nicht genug Speicher, um die Änderung rückgängig zu machen.

### `song_undo_failed`
- EN now: Could not be taken back.
- EN new: Could not be undone.
- DE now: Ließ sich nicht zurücknehmen.
- DE new: Ließ sich nicht rückgängig machen.

### `song_undo_busy`
- DE now: Die App arbeitet gerade an Songs. Versuch es danach noch einmal.
- DE new: Die App arbeitet gerade an Songs. Versuche es danach noch einmal.

### `song_swipe_tap`
- DE now: Tippe auf das Cover, um es zu nehmen
- DE new: Tippe auf das Cover, um es zu verwenden

### `song_swipe_choose`
- DE now: Dieses Cover nehmen
- DE new: Dieses Cover verwenden

### `song_swipe_used`
- DE now: Dieses Cover wird übernommen, wenn du die Ansicht verlässt
- DE new: Dieses Cover wird verwendet, wenn du die Ansicht verlässt

### `song_tempo_use`
- DE now: %1$d übernehmen
- DE new: %1$d verwenden

### `song_genre_heard`
- DE now: Auf diesem Telefon gehört
- DE new: Auf diesem Handy gehört

### `song_genre_cannot_be_heard`
- DE now: Opus-Dateien kann das Telefon nicht anhören, und MusicBrainz kennt kein Genre.
- DE new: Opus-Dateien kann das Handy nicht anhören, und MusicBrainz kennt kein Genre.

### `song_mood_cannot_be_heard`
- DE now: Opus-Dateien kann das Telefon nicht anhören.
- DE new: Opus-Dateien kann das Handy nicht anhören.

### `song_used_on_leaving`
- DE now: Wird übernommen, wenn du die Ansicht verlässt
- DE new: Wird verwendet, wenn du die Ansicht verlässt

### `cover_change_why_picture`
- DE now: das Bild ließ sich nicht laden oder lesen
- DE new: das Bild ließ sich nicht abrufen oder lesen

### `song_swipe_cov`
- EN now: Search on COV
- EN new: Covers on COV (browser)
- DE now: Auf COV suchen
- DE new: Cover auf COV (Browser) (Claude's choice, 2026-12-23; the long text was cut at font scale 2.0)

### `song_swipe_cov_back`
- EN now: Saved a picture on COV? Take it with “Picture from file”.
- EN new: Saved a picture on COV? Use it with “Picture from file”.
- DE now: Auf COV ein Bild gespeichert? Nimm es mit „Bild aus Datei“.
- DE new: Auf COV ein Bild gespeichert? Verwende es mit „Bild aus Datei“.

### `song_fact_not_recognised_text`
- EN now: No recording at MusicBrainz matches the title, artist and length. Retry asks again.
- EN new: No recording at MusicBrainz matches the title, artist and length. “Start over” in the menu asks again.
- DE now: Keine Aufnahme bei MusicBrainz passt zu Titel, Künstler und Länge. „Nochmal versuchen“ fragt erneut.
- DE new: Keine Aufnahme bei MusicBrainz passt zu Titel, Interpret und Länge. „Neu beginnen“ im Menü fragt erneut.
- Same text in `SPEC-standings.md` (its button moves into the song view's menu).

### `song_check_not_yet`
- DE now: Beschädigung und Fake-Qualität: noch nicht geprüft (passiert am Ladekabel).
- DE new: Beschädigung und Fake-Qualität: noch nicht geprüft (passiert am Ladegerät).

### `settings_bar_hint`
- EN now: What a song needs to count as done. What you switch off is neither counted nor worked on.
- EN new: What a song needs to meet the bar. What you switch off is neither counted nor worked on.
- DE now: Was ein Song haben muss, um als fertig zu gelten. Was du ausschaltest, wird weder gezählt noch bearbeitet.
- DE new: Was ein Song haben muss, um die Messlatte zu erfüllen. Was du ausschaltest, wird weder gezählt noch bearbeitet.

### `settings_sub_subgenre`
- EN now: From MusicBrainz, else heard while charging
- EN new: From MusicBrainz, else heard while charging. A broad genre such as “Electronic” is replaced.
- DE now: Von MusicBrainz, sonst am Ladekabel gehört
- DE new: Von MusicBrainz, sonst am Ladegerät gehört. Ein grobes Genre wie „Electronic“ wird ersetzt.
- The one final text, owned by `SPEC-says-what-it-does.md`, Part C (it adds the content; "Ladegerät" is this list's).

### `settings_sub_bpm`
- EN now: Measured while charging, when it is empty
- EN new: Measured while charging, when it is empty or a range such as “120–130”.
- DE now: Am Ladekabel gemessen, wenn sie fehlt
- DE new: Am Ladegerät gemessen, wenn sie fehlt oder ein Bereich wie „120–130“ ist.
- The one final text, owned by `SPEC-says-what-it-does.md`, Part C; the bar step of `SPEC-setup-bar.md` reuses this key.

### `settings_sub_mood`
- DE now: Am Ladekabel gehört, wenn sie fehlt
- DE new: Am Ladegerät gehört, wenn sie fehlt

### `settings_sub_lyrics`
- DE now: Wird gesucht oder auf dem Handy synchronisiert
- DE new: Wird gesucht oder auf dem Handy getaktet

### `settings_work_check`
- EN now: Check lyrics from LRCLIB on the phone
- EN new: Check LRCLIB’s times on the phone
- DE now: Songtexte von LRCLIB am Handy prüfen
- DE new: Zeiten von LRCLIB am Handy prüfen

### `settings_work_check_sub`
- EN now: About 10 minutes per song, only while charging or with “Synchronise now”
- EN new: About 10 minutes per song, only while charging or with “Work on songs now”
- DE now: Etwa 10 Minuten pro Song, nur am Ladekabel oder mit „Jetzt synchronisieren“
- DE new: Etwa 10 Minuten pro Song, nur am Ladegerät oder mit „Jetzt bearbeiten“

### `settings_interval_title`
- EN now: Check for new songs every
- EN new: Also look for new songs every
- DE now: Nach neuen Songs suchen alle
- DE new: Außerdem nach neuen Songs suchen alle

### `settings_model_aligner`
- EN now: Aligner (MMS)
- EN new: Timing (MMS)
- DE now: Synchronisierung (MMS)
- DE new: Taktung (MMS)

### `settings_model_missing`
- DE now: Nicht geladen
- DE new: Nicht heruntergeladen

### `settings_model_partial`
- DE now: %1$s von %2$s geladen
- DE new: %1$s von %2$s heruntergeladen

### `settings_consent_title`
- DE now: Songtext-Modelle laden?
- DE new: Songtext-Modelle herunterladen?

### `settings_consent_text`
- DE now: %1$s, nur in einem Netz ohne Datenlimit (meist WLAN). Das Laden beginnt, sobald ein solches Netz da ist.
- DE new: %1$s, nur in einem Netz ohne Datenlimit (meist WLAN). Der Download beginnt, sobald ein solches Netz da ist.

### `settings_delete_text`
- EN now: %1$s are freed. Lyrics cannot be synchronised on the phone until they are downloaded again.
- EN new: %1$s are freed. Lyrics cannot be timed on the phone until they are downloaded again.
- DE now: %1$s werden frei. Songtexte lassen sich erst wieder auf dem Handy synchronisieren, wenn die Modelle neu geladen sind.
- DE new: %1$s werden frei. Songtexte lassen sich erst wieder auf dem Handy takten, wenn die Modelle neu heruntergeladen sind.

### `settings_gm_consent_title`
- DE now: Modelle für Genre und Stimmung laden?
- DE new: Modelle für Genre und Stimmung herunterladen?

### `settings_gm_consent_text`
- DE now: Damit hört die App Genre und Stimmung auf dem Telefon selbst. Nichts von deiner Musik verlässt das Telefon.
- DE new: Damit hört die App Genre und Stimmung auf dem Handy selbst. Nichts von deiner Musik verlässt das Handy.

### `settings_gm_delete_text`
- DE now: %1$s werden frei. Genre und Stimmung werden erst wieder auf dem Telefon gehört, wenn die Modelle neu geladen sind.
- DE new: %1$s werden frei. Genre und Stimmung werden erst wieder auf dem Handy gehört, wenn die Modelle neu heruntergeladen sind.

### `settings_undo_room`
- EN now: The data for taking changes back takes %1$s.
- EN new: The data for undoing changes takes %1$s.
- DE now: Die Daten zum Zurücknehmen belegen %1$s.
- DE new: Die Daten zum Rückgängigmachen belegen %1$s.

### `settings_undo_none`
- EN now: No undo data. Nothing can be taken back.
- EN new: No undo data. Nothing can be undone.
- DE now: Keine Rückgängig-Daten. Es lässt sich nichts zurücknehmen.
- DE new: Keine Rückgängig-Daten. Es lässt sich nichts rückgängig machen.

### `settings_undo_delete_text`
- EN now: %1$s are freed. What the app changed so far can no longer be taken back, and the covers found for songs are forgotten.
- EN new: %1$s are freed. What the app changed so far can no longer be undone, and the covers found for songs are forgotten.
- DE now: %1$s werden frei. Was die App bisher geändert hat, lässt sich dann nicht mehr zurücknehmen, und die für Songs gefundenen Cover werden vergessen.
- DE new: %1$s werden frei. Was die App bisher geändert hat, lässt sich dann nicht mehr rückgängig machen, und die für Songs gefundenen Cover werden vergessen.

### `settings_acoustid_unreachable`
- DE now: AcoustID war nicht erreichbar. Versuch es später noch einmal.
- DE new: AcoustID war nicht erreichbar. Versuche es später noch einmal.

### `settings_acoustid_paste_refused`
- DE now: AcoustID nimmt diesen Schlüssel nicht an. Prüf ihn auf acoustid.org.
- DE new: AcoustID nimmt diesen Schlüssel nicht an. Prüfe ihn auf acoustid.org.

### `licences_models_hint`
- DE now: Nicht Teil der App; sie werden geladen, wenn du zustimmst.
- DE new: Nicht Teil der App; sie werden heruntergeladen, wenn du zustimmst.

### `licences_gm_hint`
- DE now: Nicht Teil der App; sie werden geladen, wenn du zustimmst, unverändert von github.com/niklastshiang/models, und gegen ihre SHA-256 geprüft.
- DE new: Nicht Teil der App; sie werden heruntergeladen, wenn du zustimmst, unverändert von github.com/niklastshiang/models, und gegen ihre SHA-256 geprüft.

### `song_sugg_lyrics_synced`
- EN now: synchronised
- EN new: synced

### `song_sugg_foot` (superseded by F14 below)
- EN now: What you untick, the app will not suggest again; a difference you leave unticked stays. “Take back change” below brings the change back in one step.
- EN new: What you untick, the app will not suggest again; a difference you leave unticked stays. “Undo change” below undoes the change in one step.
- DE now: Was du abwählst, schlägt die App nicht noch einmal vor; ein Unterschied, den du nicht anhakst, bleibt stehen. „Änderung zurücknehmen“ weiter unten holt die Änderung in einem Schritt zurück.
- DE new: Was du abwählst, schlägt die App nicht noch einmal vor; ein Unterschied, den du nicht anhakst, bleibt stehen. „Änderung rückgängig machen“ weiter unten macht die Änderung in einem Schritt rückgängig.

### `song_sugg_undo_offered`
- EN now: “Take back change” below undoes it in one step.
- EN new: “Undo change” below undoes it in one step.
- DE now: „Änderung zurücknehmen“ weiter unten macht es in einem Schritt rückgängig.
- DE new: „Änderung rückgängig machen“ weiter unten macht es in einem Schritt rückgängig.

### `song_bar_waiting`
- EN now: [one] %1$d point waits for your answer [other] %1$d points wait for your answer
- EN new: [one] %1$d item waits for your answer [other] %1$d items wait for your answer

### `song_look_left_alone`
- EN now: The app leaves this song alone for now. Retry brings it back.
- EN new: The app leaves this song alone for now. “Start over” in the menu brings it back.
- DE now: Die App lässt diesen Song vorerst in Ruhe. Mit „Nochmal versuchen“ kommt er zurück.
- DE new: Die App lässt diesen Song vorerst in Ruhe. Mit „Neu beginnen“ im Menü kommt er zurück.
- Same text in `SPEC-standings.md`.

### `list_sugg_accept_all` (as built: only the confirm button of the dialog; the button on the card stays "Accept all" / "Alle übernehmen")
- EN now: Accept all
- EN new: Accept fills and repairs
- DE now: Alle übernehmen
- DE new: Füllungen und Korrekturen übernehmen

### `list_accept_title`
- EN now: Accept all suggestions?
- EN new: Accept the fills and repairs?
- DE now: Alle Vorschläge übernehmen?
- DE new: Füllungen und Korrekturen übernehmen?

### `list_accept_undo`
- EN now: “%1$s” brings everything back at once.
- EN new: “%1$s” undoes everything at once.
- DE now: Mit „%1$s“ holst du alles auf einmal zurück.
- DE new: Mit „%1$s“ machst du alles auf einmal rückgängig.

### `list_accept_confirm`
- EN now: Accept all
- EN new: Accept fills and repairs
- DE now: Alle übernehmen
- DE new: Füllungen und Korrekturen übernehmen

### `list_accept_why_no_room`
- DE now: Auf dem Telefon ist kein Platz mehr für die Sicherheitskopien, deshalb hat die App aufgehört. Was geschrieben wurde, bleibt; die übrigen Songs warten weiter.
- DE new: Auf dem Handy ist kein Platz mehr für die Sicherheitskopien, deshalb hat die App aufgehört. Was geschrieben wurde, bleibt; die übrigen Songs warten weiter.

### `list_accept_why_battery_low`
- DE now: Das Telefon lädt nicht und der Akku ist schwach, deshalb hat die App aufgehört. Was geschrieben wurde, bleibt; die übrigen Songs warten weiter.
- DE new: Das Handy lädt nicht und der Akku ist schwach, deshalb hat die App aufgehört. Was geschrieben wurde, bleibt; die übrigen Songs warten weiter.

### `list_accept_why_unreadable`
- EN now: The app could not read its own plan for this run, so it stopped. What was written stays and can be taken back; the other songs still wait.
- EN new: The app could not read its own plan for this run, so it stopped. What was written stays and can be undone; the other songs still wait.
- DE now: Die App konnte ihren eigenen Plan für diesen Lauf nicht lesen und hat deshalb aufgehört. Was geschrieben wurde, bleibt und lässt sich zurücknehmen; die übrigen Songs warten weiter.
- DE new: Die App konnte ihren eigenen Plan für diesen Lauf nicht lesen und hat deshalb aufgehört. Was geschrieben wurde, bleibt und lässt sich rückgängig machen; die übrigen Songs warten weiter.

### `list_accept_song_behind`
- DE now: [one] %1$d Song: Das Telefon hatte die letzte Änderung der Datei noch nicht bemerkt, deshalb hat die App ihn nicht angefasst; seine Vorschläge warten. [other] %1$d Songs: Das Telefon hatte die letzte Änderung der Dateien noch nicht bemerkt, deshalb hat die App sie nicht angefasst; ihre Vorschläge warten.
- DE new: [one] %1$d Song: Das Handy hatte die letzte Änderung der Datei noch nicht bemerkt, deshalb hat die App ihn nicht angefasst; seine Vorschläge warten. [other] %1$d Songs: Das Handy hatte die letzte Änderung der Dateien noch nicht bemerkt, deshalb hat die App sie nicht angefasst; ihre Vorschläge warten.

### `list_accept_note_run_not_last`
- EN now: This run is not the newest one any more, so nothing was taken back.
- EN new: This run is not the newest one any more, so nothing was undone.
- DE now: Dieser Lauf ist nicht mehr der neueste, deshalb wurde nichts zurückgenommen.
- DE new: Dieser Lauf ist nicht mehr der neueste, deshalb wurde nichts rückgängig gemacht.

### `setup_mode_title`
- EN now: Shall I just do it, or ask first?
- EN new: Should the app just do it, or ask first?
- DE now: Soll ich einfach machen oder vorher fragen?
- DE new: Soll die App einfach machen oder vorher fragen?

### `setup_mode_note_auto`
- EN now: The app changes your music files by itself: tags, covers and lyrics. “Undo” brings every change back. You can switch this later in the settings.
- EN new: The app changes your music files by itself. It fills in tags, covers and lyrics, and it also improves what is there. Every change can be undone with “%1$s” at the song. You can switch this later in the settings.
- DE now: Die App ändert deine Musikdateien selbst: Tags, Cover und Songtexte. „Rückgängig“ holt jede Änderung zurück. Du kannst das später in den Einstellungen umstellen.
- DE new: Die App ändert deine Musikdateien selbst. Sie ergänzt Tags, Cover und Songtexte und verbessert auch, was schon da ist. Für jede Änderung gibt es am Song „%1$s“. Du kannst das später in den Einstellungen umstellen.
- The one final text, owned by `SPEC-says-what-it-does.md` (it adds the content; the words are this list's); %1$s is the name of `song_undo_action` ("Undo change" / „Änderung rückgängig machen“).

### `setup_mode_note_manual`
- EN now: The app changes your music files only when you accept something: tags, covers and lyrics. “Undo” brings every change back. You can switch this later in the settings.
- EN new: The app changes your music files only when you accept something: tags, covers and lyrics. Every change can be undone with “%1$s” at the song. You can switch this later in the settings.
- DE now: Die App ändert deine Musikdateien erst, wenn du etwas übernimmst: Tags, Cover und Songtexte. „Rückgängig“ holt jede Änderung zurück. Du kannst das später in den Einstellungen umstellen.
- DE new: Die App ändert deine Musikdateien erst, wenn du etwas übernimmst: Tags, Cover und Songtexte. Für jede Änderung gibt es am Song „%1$s“. Du kannst das später in den Einstellungen umstellen.
- The one final text, owned by `SPEC-says-what-it-does.md`; %1$s is the name of `song_undo_action`.

### `settings_mode_q_text`
- EN now: The app then writes into %1$s what it has prepared: it fills gaps and repairs mistakes. What would change something that is already there stays a suggestion, and your noes still hold.
- EN new: The app then writes into %1$s what it has prepared: it fills gaps and repairs mistakes. What would change something that is already there stays a suggestion, and what you declined stays declined.
- DE now: Die App schreibt dann in %1$s, was sie vorbereitet hat: Lücken füllen und Fehler ausbessern. Was etwas Vorhandenes ändern würde, bleibt ein Vorschlag, und deine Neins gelten weiter.
- DE new: Die App schreibt dann in %1$s, was sie vorbereitet hat: Lücken füllen und Fehler ausbessern. Was etwas Vorhandenes ändern würde, bleibt ein Vorschlag, und was du abgelehnt hast, bleibt abgelehnt.

Spec-owned keys that this list shows with their final text: `setup_mode_note_auto`, `setup_mode_note_manual`, `settings_sub_subgenre`, `settings_sub_bpm` (`SPEC-says-what-it-does.md`), `song_retry`, `song_fact_not_recognised_text`, `song_look_left_alone` (`SPEC-standings.md`), and the `last_run_*` keys (`SPEC-changes-shown.md`, table B, which shows the same final text). The new keys of the four specs are written with these words from the start and are not renamed by the pass.

Not in this count: the new sentence that explains the bar, the card text with two numbers (A7), the settings sub-lines of B2 and A9 (owner's decision 3, written in `SPEC-says-what-it-does.md` with this list's words), and any text of the new screens (status card, setup step for the bar).

## Review fix F14 (2026-12-23), Claude's choice, for the owner to see

Texts changed after the phone test of 2026-12-22; none of them is a new concept, all are Claude's choice until the owner reads them.

- Row tail for a low sound quality: "· sound quality low" / "· Klangqualität niedrig" (it was "· low quality" / "· Qualität niedrig"; the tail said "quality" where the lead says "sound quality"). The card keeps its short label under its heading.
- `sync_stop`: "The app stops when the battery reaches %1$d %% and the phone is not charging." / "Bei %1$d %% Akku hört die App auf, wenn das Handy nicht lädt." (the subject "it" was unclear).
- "MusicBrainz genres" in the services list is "MusicBrainz-Genres" in German; the other service names are proper names and stay.
- Settings, Setup, network and battery: the state under the name says only "On" / "Off" and "Unrestricted" / "Optimised" ("An", "Aus", "Uneingeschränkt", "Optimiert"); the setup step's own screen keeps the long form under its long title.
- `song_sugg_foot`: EN "What you leave unticked stays as it is in the file, and the app will not suggest it again. “Undo change” below undoes the change in one step." DE "Was du nicht anhakst, bleibt in der Datei, wie es ist, und die App schlägt es nicht noch einmal vor. „Änderung rückgängig machen“ weiter unten macht die Änderung in einem Schritt rückgängig." (it was a sentence about "a difference you leave unticked" next to one about what you untick, which said one thing twice).

## Review fix F19 (2026-12-23), Claude's choice, for the owner to see

Texts changed after the second phone round; none is a new concept.

- Journal rows, why no run was planned: one whole sentence each ("No run for charging planned: the phone is already charging, and the regular run comes anyway." / "Kein Lauf fürs Ladegerät geplant: Das Handy lädt schon, und der reguläre Lauf kommt trotzdem."; the others in `SPEC-status.md`, "Review fix F19"). "Ladegerät", not "Laden" (concept 23).
- Services: "Reachable" / "Erreichbar" for an open door, "Not answering: <reason>" / "Antwortet nicht: <Grund>" and "Not answering right now" / "Antwortet gerade nicht" for a closed one.
- Row tails lose their dot in the strings (the dot is drawn only when tail and lead share a line): "1 weiterer fehlt", "Klangqualität niedrig", "Datei beschädigt".

## Review fix F21 (2026-12-23), Claude's choice, for the owner to see

Texts changed after the third phone round (Pixel 6); one new term.

- **Follow-up run / Folgelauf** (new concept): the run the app queues when one ends (a continuation, the run for the charger, a retry), as against the "Regular look" / "Regelmäßiger Blick", which comes on its own. A sentence that says no run is planned says which: "No follow-up run planned: you started this run yourself." / "Kein Folgelauf geplant: Du hast diesen Lauf selbst gestartet." (the same prefix for a missing permission, a failed run, a service that did not answer three times), "No follow-up run needed: nothing is left to do." / "Kein Folgelauf nötig: Es ist nichts mehr zu tun."; the fact "Follow-up run planned" / "Folgelauf geplant" (was "Next run planned" / "Nächster Lauf geplant", which the regular look contradicted). "No further run" / "Kein weiterer Lauf" is no longer used. "Run for the charger" stays its own name.
- **Journal heading for a run that did nothing:** "Nothing to do" / "Nichts zu tun" (a job's run that handed over, did no song and ended with nothing left); "Worked on songs" / "Songs bearbeitet" stays for a run that did songs or stopped for another reason.

## Release 10: the tone (owner, 2026-12-28)

The concepts above stay. On top of them, `SPEC-music-tone.md` says where a text may be playful (rare moments), where it has only a light touch from the world of music (what is seen daily) and where it stays plain (errors, permissions, writing and undoing, buttons). 30 texts changed. The status card's titles are now "Songs in the studio" / "Songs sind im Studio" for a run (concept 1 named "Working on songs") and "All in tune" / "Alles im Takt" when nothing is left (concept 10 named "Everything is done"); its sentence "x of y songs done" stays.

## Release 11: the words in nine more languages

Claude's choice, one word per concept and language (`SPEC-languages.md` 3). Undoing a change and cancelling something that runs are
two words in each. The person is addressed informally.

| Language | song | cover | lyrics | mood | the bar | run | undo / cancel | Start over | Start now (release 14) | Just do it / Ask first |
|---|---|---|---|---|---|---|---|---|---|---|
| French | morceau | pochette | paroles | ambiance | critères | passage | défaire / annuler | Recommencer | Commencer maintenant | Agir directement / Demander d’abord |
| Italian | brano | copertina | testo | atmosfera | criteri | passata | ripristinare / annullare | Ricomincia | Inizia ora | Agisci subito / Chiedi prima |
| Spanish | canción | portada | letra | ambiente | criterios | pasada | deshacer / cancelar | Empezar de nuevo | Empezar ahora | Actuar sin más / Preguntar antes |
| Polish | utwór | okładka | tekst | nastrój | wymagania | przebieg | cofnąć / anulować | Zacznij od nowa | Zacznij teraz | Po prostu działaj / Najpierw pytaj |
| Romanian | piesă | copertă | versuri | atmosferă | criterii | rulare | a desface / a anula | Ia-o de la capăt | Începe acum | Fă-o direct / Întreabă întâi |
| Dutch | nummer | hoes | songtekst | sfeer | eisen | ronde | ongedaan maken / annuleren | Opnieuw beginnen | Nu beginnen | Gewoon doen / Eerst vragen |
| Portuguese | música | capa | letra | ambiente | critérios | execução | anular / cancelar | Recomeçar | Começar agora | Fazer logo / Perguntar primeiro |
| Turkish | şarkı | kapak | şarkı sözleri | ruh hâli | ölçütler | çalışma | geri almak / iptal | Baştan başla | Şimdi başla | Hemen yap / Önce sor |
| Ukrainian | пісня | обкладинка | текст | настрій | вимоги | запуск | відкотити / скасувати | Почати спочатку | Почати зараз | Просто роби / Спершу питай |

## Release 12: backup (2026-12-28), Claude's choice, for the owner to see

- **Backup / Sicherung** (new concept): the file. "Save" / "Sichern, speichern" makes one, "Open" / "Öffnen" reads one, **"Restore" / "Wiederherstellen"** takes it over. Not "export" / "import".
- "Undo" / "Rückgängig" (concept 5) also takes a restore back.
- An **open folder / offener Ordner** is one that is left out and has no songs on this phone yet. It is "chosen" / "gewählt" or "there is no such folder any more" / "den gibt es nicht mehr".
- A song of the backup is "found" / "gefunden" or "not here yet" / "noch nicht da", never "missing" or "lost".

The same words in the other languages. "Restore" is never the word for undoing.

| Language | backup | restore | duplicate songs | trash | password |
|---|---|---|---|---|---|
| French | sauvegarde | restaurer | morceaux en double | corbeille | mot de passe |
| Italian | backup | recuperare | brani doppi | cestino | password |
| Spanish | copia (de seguridad) | restaurar | canciones repetidas | papelera | contraseña |
| Polish | kopia (zapasowa) | przywrócić | podwójne utwory | kosz | hasło |
| Romanian | copie (de rezervă) | a restaura | piese duble | coș de gunoi | parolă |
| Dutch | back-up | herstellen | dubbele nummers | prullenbak | wachtwoord |
| Portuguese | cópia (de segurança) | restaurar | músicas repetidas | lixo | palavra-passe |
| Turkish | yedek | geri yüklemek | yinelenen şarkılar | çöp kutusu | parola |
| Ukrainian | (резервна) копія | відновити | дублікати пісень | кошик | пароль |

## The test that will hold the list

[mine] One unit test (JVM, no device) reads both string files and holds a table of banned words per language, each with a list of keys where it is allowed. For German the table has at least: synchronisier* (allowed only in the keys for the result: `bar_item_synced_lyrics`, `sync_no_lyrics`, `song_sugg_lyrics_synced`), zurücknehm*/zurückgenommen (none), Telefon, Künstler, Ladekabel, "Nochmal versuchen" outside `list_grants_try_again`, Laden/Geladen as a download word (the check is on "geladen" without "herunter" outside the keys that mean charging), " ich " and "Soll ich". For English: align* (none, the word is "time"), "Take back"/"taken back" (none), "Retry" (none), "Synchronise" (none), "check for new songs", and "done" outside the keys of finished actions and of the app's own work: `settings_requirement_done`, `song_sugg_done`, `notification_progress_text`, and the status card's strings of states 2 and 10 (the owner's exception, concept 10); "done" never stands for the bar. For German the same allow-list holds for "fertig" and "erledigt". Each rule names the concept of this file, so a failing run says which row of the list is violated; a second test asserts that a key named in an allow-list still exists, so the list cannot rot. A third, smaller check keeps the quoted names in the setup notes and the dialogs equal to the button texts they quote (the `“…”` in `setup_mode_note_*`, `song_sugg_foot`, `list_accept_undo`, `clean_up_take_back` against `last_run_confirm`, `song_undo_action` and the others). The test is the first task of the pass (app-shell-145), written red first against the current files, so it fails on 118 keys or fewer; the new strings of the four specs are written with the list from the start and pass it at once (a new key that breaks it is a fault of that task); the pass over the existing keys (app-shell-146 to 149, the last build step) makes it green. It does not hold the rules a machine cannot read (song against file, voice beyond "ich", tone).
