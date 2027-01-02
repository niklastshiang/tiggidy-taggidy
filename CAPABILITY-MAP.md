# Capability Map: Tiggidy Taggidy

Approved by the owner on 2026-11-28. Module ids are fixed for the life of the project. Each module
gets its own spec, `SPEC-<module id>.md` next to this file; this map, not the file list, is the
index of what exists.

| Module id | Responsibility | Depends on | Version |
|---|---|---|---|
| `audio` | Decode a song (Symphonia; Opus is not decoded, owner 2026-11-29, `SPEC-audio.md` decision 1) and resample to 16 kHz mono, or 44.1 kHz stereo for the separation | — | V1 |
| `tags` | Read and write tags (lofty), `SYLT` in MP3 and the `.lrc` text; decide whether a song meets the bar | — | V1 |
| `models` | Load ONNX Runtime; download the model files after the user's consent from a pinned source (the lyrics' models: a conversion on Hugging Face at a fixed commit, SPEC-models decision 1: the original authors publish no ONNX files; since release 5 the genre and mood models: a release of the owner's model repository on GitHub, SPEC-genre-mood decision 1), check them against pinned SHA-256 sums, store them | — | V1 |
| `library` *(Kotlin)* | Notice new songs in the media index (`Music/`, `Download/`); the permissions from ADR 0007; the background job; open songs for reading; write tags and `.lrc` files back | — | V1 |
| `lyrics` | Fetch lyrics from LRCLIB; align plain lyrics with MMS on the mix and on the vocals HTD_16k separates (since release 10, before that htdemucs), on every song (assumption 2 as amended); a confidence per line | `audio`, `models` | V1 |
| `pipeline` | Per song, decide what is missing, run the modules in order, write the result, remember what was done | `tags`, `lyrics`, `library`, `identify`, `cover`, `tempo`, `loudness`, `genre-mood`, `quality`, `models` | V1 |
| `app-shell` *(Kotlin)* | The interface: songs and their state, progress, settings, setup of permissions and the model download | `pipeline`, `quality` | V1 |
| `identify` | A text search on MusicBrainz, and with the user's AcoustID key a Chromaprint fingerprint; the release; the basic tags where empty (`SPEC-identify.md`) | `audio`, `tags` | release 3 |
| `cover` | A good, right cover: from the album's other songs or the Cover Art Archive (1200 px), large ones made smaller if the owner wants it, chosen by hand by a swipe (`SPEC-cover.md`) | `identify` | release 3 |
| `genre-mood` | One to three precise genres, from MusicBrainz or heard by a model, and one to three moods (`SPEC-genre-mood.md`) | `audio`, `tags`, `models`, `identify` | release 5 |
| `tempo` | The song's BPM, measured with `taktus`, beat tracking in Rust (`SPEC-tempo.md`) | `audio`, `tags` | release 4 |
| `loudness` | The song's loudness, measured with `ebur128`, as the ReplayGain that brings it to that of all others (`SPEC-more-tags.md`) | `audio`, `tags` | release 10 |
| `quality` | Warnings: the file's facts (format, bitrate, sample rate, bit depth) against thresholds as one traffic light; since release 6 damage and suspected upscaled transcode | `audio`, `tags` | V1 (thresholds), release 6 (damage, transcode: `SPEC-quality-check.md`) |

Build order: `audio`, `tags`, `models`, `library` (independent of each other) → `lyrics`,
`quality` (thresholds) → `pipeline`, `app-shell` → V1. Then `identify` → `cover`, then
`tempo`, then `genre-mood`, then `quality` (damage, transcode).

Changed by the owner on 2026-12-02 (app-shell interview, `docs/intent/app-shell.md`): `tempo` added,
because BPM is part of the bar, as a module of its own so it can be dropped in the settings on its
own; `quality` split, its thresholds part moves into V1 for the song view's traffic light.

Release 2 (owner, 2026-12-03): undo is no module of its own; it changes `library`, `pipeline`
and `app-shell` and has a delta spec, `SPEC-undo.md`.

Release 4 (owner, 2026-12-07, `docs/intent/release-4.md`): `tempo` moves ahead of `genre-mood`.
Four delta specs change shipped modules: `SPEC-download-progress.md` (`app-shell`),
`SPEC-lyrics-cleanup.md` (`lyrics`, `tags`, `pipeline`, `app-shell`), `SPEC-long-list.md`
(`app-shell`) and `SPEC-explicit.md` (`tags`, `library`, `app-shell`).

Release 5 (owner, 2026-12-08, `docs/intent/release-5.md`): `genre-mood`; it also depends on `tags` and
`identify`, because MusicBrainz is asked before a model listens. Two delta specs, approved with the rest
by the owner on 2026-12-09: `SPEC-names.md` (`identify`, `tags`, `library`, `pipeline`, `app-shell`) and `SPEC-untimed-lines.md`
(`tags`, `library`); the dots under the cover are in SPEC-cover 12.

Release 6 (owner, 2026-12-11): `quality`'s later part, damage and suspected upscaled transcodes, in the delta
spec `SPEC-quality-check.md` (`quality`, `audio`, `pipeline`, `app-shell`); the covers the swipe found stay with
the song, in SPEC-cover 13 (`cover`, `library`, `app-shell`).

Release 7 (owner, 2026-12-15, `docs/intent/release-7.md`; on 2026-12-18 the owner made it the release of the write-grants fix: "Release 7 fix"): no new module; four delta specs change shipped ones. `SPEC-suggestions.md` (`pipeline`, `library`, `identify`, `genre-mood`, `app-shell`): a mode that asks first and what the app would change, shown as "before → after". `SPEC-write-grants.md` (`library`, `pipeline`, `app-shell`; ADR 0012): write access is taken while the app is visible, because GrapheneOS from build 2026121001 blocks the request from the background. `SPEC-whats-new.md` (`app-shell`): a window with the news after an update. `SPEC-lyrics-artist-fallback.md` (`lyrics`, `pipeline`): LRCLIB is also asked with one artist name.

Release 8 (owner, 2026-12-22): no new module; five delta specs change shipped ones, built on 2026-12-22 and 23. `SPEC-status.md` (`app-shell`, `library`, `pipeline`): a card that says what the app is doing and what it waits for, and the run journal behind it. `SPEC-says-what-it-does.md` and `SPEC-setup-bar.md` (`app-shell`, `pipeline`, `library`): the setup says that existing songs are worked on too and asks for the bar; the cover has two switches; the texts say what "Just do it" changes. `SPEC-standings.md` (`app-shell`, `library`, `pipeline`): a declined item and a low-quality song have their own marks, a way back for each declined item, "Start over" for the whole song. `SPEC-changes-shown.md` (`app-shell`, `library`, `models`): the undo card shows before and after, the dialog of "Undo the last run" lists the songs, a failed model download says why. The word list is `docs/wording.md`. No module's scope line changes.

Release 9 (owner, 2026-12-28, `docs/intent/release-9.md`): no new module; three delta specs. `SPEC-settings-tiles.md` (`app-shell`): the settings as tiles, a bar at the bottom, the suggestions as a place, a log of what the app changed. `SPEC-assign.md` (`identify`, `app-shell`, `pipeline`): the owner says which song it is. `SPEC-leave-out.md` (`library`, `app-shell`): folders and songs the app does not touch.

Release 10 (owner, 2026-12-28: "v10 für Geschwindigkeit und weitere Tags und bessere Texte"): a new module, `loudness`, with the album artist and the disc number in one delta spec, `SPEC-more-tags.md` (`tags`, `identify`, `pipeline`, `library`, `app-shell`). `SPEC-new-songs-badge.md` (`app-shell`, `library`): a number on Songs for the new songs. `SPEC-cover-steps.md` (`app-shell`, `cover`, `pipeline`): larger minimum sizes for covers and the upper limit as a setting, off at first. `SPEC-music-tone.md` (`app-shell`, `library`, `pipeline`): the words of the app, playful in rare moments, a light touch in daily ones, plain where it matters. `SPEC-lyrics-speed.md` (`lyrics`, `models`, `app-shell`; approved by the owner on 2026-12-28, built, not yet timed on a phone): a smaller separator, HTD_16k, in place of htdemucs, both lyrics networks on the service's faster cores, and pass A without the pieces nobody sings in.

Release 12 (owner, 2026-12-28; in work): one new module, `duplicates`. `SPEC-rounder-font.md` (`app-shell`): the app is set in Nunito. `SPEC-lively-look.md` (`app-shell`): tiles that grow into their pages, one gliding pill in the bar, the page "About", an Easter egg. `SPEC-settings-search.md` (`app-shell`): a search in the settings, with the switches in what it finds. `SPEC-backup.md` (`library`, `app-shell`, `identify`, `cover`, `tempo`, `pipeline`): a backup file with the settings, what is left out and what the owner said about the songs, restored on another phone, with the AcoustID key only behind a password. `SPEC-duplicates.md` (`identify`, `quality`, `library`, `pipeline`, `app-shell`; `docs/intent/release-12-duplicates.md`): songs that are there twice, found by their sound; the owner says which file stays, and the other goes to Android's trash and comes back from the log. The app deletes nothing without the owner's tap.

Release 13.0 (owner, 2026-12-29 and 2026-12-30; in work): `SPEC-work-offline.md` (`library`, `pipeline`, `app-shell`): what needs no internet does not wait for Wi-Fi; only the lookups do. `SPEC-studio-view.md` (`app-shell`, `pipeline`): a tap on the status card shows what is happening: the song in hand with its steps, what comes next, what is missing. `SPEC-pull-to-start.md` (`app-shell`): pulling the songs down starts "Work on songs now". `SPEC-models-mobile.md` (`models`, `app-shell`, `library`): the models may be downloaded on mobile data, when the owner turns that on. `SPEC-folders.md` (`library`, `app-shell`): a folder counts with everything in it, two switches and a list of exceptions, and a folder can be taken in inside a left-out one. `SPEC-song-status.md` (`app-shell`): a sign instead of "Meets the bar", and grey until the quality is measured.

Release 14.0 (owner, 2026-12-30; in work): no new module. `SPEC-lyrics-wider-search.md` (`lyrics`, `pipeline`): the text of another version of the same song, timed on the phone against a stricter floor. `SPEC-own-lyrics.md` (`lyrics`, `tags`, `pipeline`, `library`, `app-shell`): the owner pastes the lyrics, the phone sets the times. `SPEC-start-now.md` (`app-shell`): "Work on songs now" is called "Start now", and its dialog says only what holds at this moment. `SPEC-rounder-font.md` 5 and 6 (`app-shell`): each button of the text thickness shows "Aa" in its own thickness, and "Bold" is bolder. `SPEC-long-list.md` 8a and `SPEC-expressive-look.md` 14 (`app-shell`): a week opens at once. `SPEC-status.md` 8 and state 14 (`app-shell`): a wait is said in minutes, hours or days, and "Short break" stands where the card could not tell.

Release 15.0 (owner, 2026-12-31; in work): no new module. `SPEC-wrap-up.md` (`library`, `app-shell`): a look back at the collection and the app's work on 21 June, with an interim result before it.

Release 15.0, the record (owner, 2026-12-31; in work): `SPEC-record.md` (`app-shell`): a turning record in place of every round loading sign.

Release 16.0, a part of it (owner, 2026-12-31; in work): no new module. `SPEC-did-you-know.md` (`app-shell`): three pages of the Wrap-Up say one thing worth knowing about a genre, a tempo or a decade.

Release 16.0 (owner, 2026-12-31; in work, after 15.0): no new module. `SPEC-auto-update.md` (`app-shell`, ADR 0015): the app installs new releases from GitHub by itself when the owner turns that on; a build for a store leaves it out.

Release 16.0, the buttons (owner, 2026-12-31; in work): no new module. `SPEC-buttons.md` (`app-shell`): the weight of a button decides its look.

The app opens at once (owner, 2027-01-01; in work, for 16.0): no new module. `SPEC-quick-open.md` (`app-shell`): the list's place shows its title and its bar until the songs are there.

Release 16.1 (owner, 2027-01-01; in work): no new module. `SPEC-update-sheet.md` (`app-shell`, ADR 0016): a sheet says what a new version brings, downloads and installs it; the news have a tab per version.

Release 16.1, a part of it (owner, 2027-01-01; in work): no new module. `SPEC-why-again.md` (`library`, `pipeline`, `app-shell`): songs the job can do nothing for are not counted, and the card says why the others are in the run.

## V1

V1 is synchronised lyrics for new songs, without being asked, on the phone. Assumptions the owner
confirmed on 2026-11-28:

1. The tags a downloaded song already has (title, artist, duration) are enough to look it up on
   LRCLIB; `identify` is not needed for V1.
2. Alignment runs MMS on the plain mix by default; Demucs is added only when the first pass looks
   unsure. Lines that stay unsure get no timestamp.
   *Amended 2026-11-29 (owner, SPEC-lyrics decision 1): MMS confidence gives no rule for "unsure",
   so both passes (mix and separated vocals) run on every song; a line whose two starts differ by
   more than 1 s gets no timestamp.*
   *Amended 2026-12-02 (owner, lyrics-9): such a line gets the first pass's start; a song whose
   passes agree on fewer than 0.4 of its lines gets no timestamps at all.*
   *Amended 2026-12-28 (owner, SPEC-lyrics-speed): HTD_16k separates the vocals instead of Demucs, and pass A leaves out the
   pieces nobody sings in.*
3. The result is a `.lrc` file next to the song and, for MP3, a `SYLT` frame as well. *Amended
   2026-11-29 (owner, SPEC-tags): the LRC text also goes into the file's lyrics field in every
   format, because common players read synced lyrics only from there.*
4. The background job runs only while the phone charges and is on an unmetered network. *Refined 2026-11-29 (SPEC-library): the job wakes on new songs and at a check interval
   on an unmetered network, and does the work only while the phone is plugged in.*
   *Amended 2026-12-30 (owner, SPEC-work-offline): the job waits for no network; only its lookups wait for an unmetered one.*
   *Amended 2026-11-29 (owner, after SPEC-models): the processing of a song (decoding, alignment)
   runs as a foreground service with a notification while a song is worked on, because a
   background job gets only the four small cores on the Pixel 6 (4–6× slower, `tasks/todo.md`,
   models-2). A short spike on the phone measures it before `pipeline` builds on it.*
   *Noted 2026-12-21 (ADR 0012, `SPEC-write-grants.md`): the job still looks up, aligns, checks and writes in the background for songs whose write access it holds, but on GrapheneOS from build 2026121001 it cannot ask for that access there; a song that arrives while the app is closed is left as it is (no look-up, no alignment, no write) until the app has been opened once.*
5. The models are not in the APK: the app downloads them once, after the user's consent.
6. Storage access follows ADR 0007: `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION`, `MANAGE_MEDIA`.
   *Amended 2026-12-18 (owner, ADR 0012, "prima, machen wir so"): the permissions stay; only the way write access is taken changes. The app requests it for the songs in scope while it is visible (silently, with `MANAGE_MEDIA`) and keeps writing after it is left; ADR 0007's claim that the request can be sent from a background job does not hold on GrapheneOS from build 2026121001.*
