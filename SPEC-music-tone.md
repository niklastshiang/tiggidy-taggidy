# Spec: music tone — the app's texts for people with a soft spot for music

Status: confirmed by the owner on 2026-12-28. The wish is his of 2026-12-03 ("Wording bisschen lustiger, auf Leute mit Musik-Faible oder so
anpassen"), taken into release 10 on 2026-12-28. He chose the tone "Gemischt" from examples, then saw the 30 texts, old beside new in both languages, and
answered "Ja, so einbauen". Delta to `SPEC-app-shell.md`, `SPEC-library.md`, `SPEC-status.md`, `SPEC-setup-bar.md`, `SPEC-says-what-it-does.md`,
`SPEC-long-list.md`, `SPEC-cover.md`, `SPEC-suggestions.md` and `SPEC-assign.md`: where one of them quotes an old text of the table, the table wins. Only words
change: when a text shows, and what the app does, stay as they are.

## Rules

1. **Rare moments are playful:** the setup, the first scan, empty pages, a search without a hit. The joke comes with the fact, or the line under it
   gives the fact.
2. **What is seen every day has only a light touch:** the status card, the notifications, the tiles. A joke read daily wears off.
3. **Plain as before:** errors, permissions, downloads, licences, everything about writing and undoing, the buttons, and the terms of `docs/wording.md`.
4. **The page "What the app is doing" stays plain.** It is where somebody looks when something is wrong. Its lines for a job that waits shared the status
   card's titles; they have keys of their own now, with the old words (`status_details_job_charger`, `status_details_job_network`,
   `status_details_job_both`).
5. A new text follows these rules from the start.

## The texts

| Key | English before | English | German before | German |
|---|---|---|---|---|
| `setup_music_title` | Find your songs | Your songs, centre stage | Finde deine Songs | Bühne frei für deine Songs |
| `setup_bar_title` | What should the app look after? | What does a song need to get on your stage? | Worum soll sich die App kümmern? | Was braucht ein Song, um bei dir aufzutreten? |
| `setup_bar_nothing` | With everything switched off the app does nothing. | With everything switched off the app has the night off and does nothing. | Ist alles ausgeschaltet, tut die App nichts. | Ist alles ausgeschaltet, hat die App frei und tut nichts. |
| `scan_title` | Reading songs | Soundcheck: who’s in the band? | Songs werden gelesen | Soundcheck: Wer ist alles da? |
| `scan_text` | The app looks into every song in Music and Download once, to see what it has and what it lacks. | Every song in Music and Download steps on stage once, so the app can see what it has and what it lacks. | Die App sieht sich einmal jeden Song in Music und Download an, um zu sehen, was er hat und was ihm fehlt. | Jeder Song in Music und Download kommt einmal kurz auf die Bühne, damit die App sieht, was er hat und was ihm fehlt. |
| `scan_hint` | You can leave the app. The reading goes on in the background, and the list is here when you come back. | You can leave the app. The soundcheck goes on in the background, and the list is here when you come back. | Du kannst die App verlassen. Das Lesen läuft im Hintergrund weiter, und die Liste ist da, wenn du zurückkommst. | Du kannst die App verlassen. Der Soundcheck läuft im Hintergrund weiter, und die Liste ist da, wenn du zurückkommst. |
| `list_empty_reading` | Reading your songs. The first time this can take a few minutes. | Still at the soundcheck: the app is reading your songs. The first time this can take a few minutes. | Deine Songs werden gerade gelesen. Beim ersten Mal kann das ein paar Minuten dauern. | Der Soundcheck läuft noch: Die App liest gerade deine Songs. Beim ersten Mal kann das ein paar Minuten dauern. |
| `list_empty_none` | No songs in Music or Download yet. | Silence in the hall: no songs in Music or Download yet. Download one and the show begins. | Noch keine Songs in Music oder Download. | Stille im Saal: noch keine Songs in Music oder Download. Lade einen herunter, dann geht die Show los. |
| `search_none` | No song matches “%1$s” | “%1$s” isn’t playing tonight | Kein Song passt zu „%1$s“ | „%1$s“ hat heute keinen Auftritt |
| `suggestions_none` | No song is waiting for your answer. When the app finds something that you should decide, the song is here. | No requests from the audience. When the app finds something that you should decide, the song is here. | Kein Song wartet auf deine Antwort. Findet die App etwas, das du entscheiden sollst, steht der Song hier. | Gerade keine Wünsche aus dem Publikum. Findet die App etwas, das du entscheiden sollst, steht der Song hier. |
| `log_none` | Nothing here yet. As soon as the app changes a song, it says here when and what. What you undo is no longer listed. | Still a blank record. As soon as the app changes a song, it says here when and what. What you undo is no longer listed. | Noch steht hier nichts. Sobald die App einen Song ändert, steht hier, wann und was. Was du rückgängig machst, wird nicht mehr aufgeführt. | Noch eine leere Platte. Sobald die App einen Song ändert, steht hier, wann und was. Was du rückgängig machst, wird nicht mehr aufgeführt. |
| `clean_up_empty_title` | Nothing to clean up | A clean take | Nichts aufzuräumen | Alles sauber eingesungen |
| `assign_none` | No match at MusicBrainz | No hit at MusicBrainz | Kein Treffer bei MusicBrainz | Kein Hit bei MusicBrainz |
| `song_look_nothing` | Nothing new to suggest. | No encore: nothing new to suggest. | Nichts Neues vorzuschlagen. | Keine Zugabe: nichts Neues vorzuschlagen. |
| `status_done_title` | Everything is done | All in tune | Alles erledigt | Alles im Takt |
| `status_working_title` | Working on songs | Songs in the studio | Songs werden bearbeitet | Songs sind im Studio |
| `notification_progress_title` | Working on songs | Songs in the studio | Songs werden bearbeitet | Songs sind im Studio |
| `progress_looking` | Looking at which songs need work. | Checking which songs need studio time. | Die App sieht nach, welche Songs Arbeit brauchen. | Die App schaut, welche Songs ins Studio müssen. |
| `status_charger_title` | Waiting for the charger | Back on at the charger | Wartet auf das Ladegerät | Weiter geht’s am Ladegerät |
| `status_network_title` | Waiting for a network without a data limit | Back on with a network without a data limit | Wartet auf ein Netz ohne Datenlimit | Weiter geht’s im Netz ohne Datenlimit |
| `status_both_title` | Waiting for the charger and a network without a data limit | Back on at the charger, with a network without a data limit | Wartet auf das Ladegerät und ein Netz ohne Datenlimit | Weiter geht’s am Ladegerät und im Netz ohne Datenlimit |
| `status_owner_title` | Waiting for your answer | That’s your cue | Wartet auf deine Antwort | Dein Einsatz, bitte |
| `list_hearing_title` | Listening for the genre · %1$d of %2$d | Listening for the genre · %1$d of %2$d | Das Genre wird herausgehört · %1$d von %2$d | Hört ins Genre rein · %1$d von %2$d |
| `list_hearing_label` | Listening for the genre | Listening for the genre | Das Genre wird herausgehört | Hört ins Genre rein |
| `notification_hearing_song` | Listening for the genre: %1$s (%2$d of %3$d) | Listening for the genre: %1$s (%2$d of %3$d) | Genre wird gehört: %1$s (%2$d von %3$d) | Hört ins Genre rein: %1$s (%2$d von %3$d) |
| `list_accept_idle` | Getting ready… | Getting ready: one, two, three… | Gleich geht es los… | Gleich geht’s los: eins, zwei, drei … |
| `song_swipe_loading` | Looking for covers | Digging through the crates for covers | Suche nach Covern | Stöbert im Plattenregal nach Covern |
| `tile_running_none` | Nothing at the moment | The studio is quiet | Gerade nichts | Gerade Ruhe im Studio |
| `tile_running_job` | A run is at work | Busy in the studio | Ein Lauf ist am Werk | Im Studio wird gearbeitet |
| `settings_work_existing_sub` | New songs always come first. A large collection takes many nights of charging. | New songs always come first. A large record collection takes many nights of charging. | Neue Songs kommen immer zuerst. Eine große Sammlung braucht viele Nächte am Ladegerät. | Neue Songs kommen immer zuerst. Eine große Plattensammlung braucht viele Nächte am Ladegerät. |

## Checks

The screens' tests look for the new texts in both languages; `WordingTest` holds the terms. For the eyes, on a phone: the longer titles of the setup, the
status card and the cover swipe, also at font scale 2.
