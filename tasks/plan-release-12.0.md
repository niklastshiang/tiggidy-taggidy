# Implementation Plan: release 12.0

Begun on 2026-12-28 on top of release 10's branch (#13), since the evening with release 11's (#19). Nothing of it goes to `main` before releases 10 and 11. This plan holds the parts as they
came together on one branch: #14 (songs that are there twice), #15 (a search in the settings, `SPEC-settings-search.md`), #16 (the new look,
`SPEC-rounder-font.md` and `SPEC-lively-look.md`) and #17 (back up and restore). Their open phone steps are at the end of each spec.

## Back up and restore (`SPEC-backup.md`, drawing `docs/drawings/release12/backup.png`)

- [x] **library-89**: the file: contents, checksum, password, other formats (rules 1 to 8).
- [x] **library-90**: finding songs again, the waiting ones, database version 26 (rules 9 and 10).
- [x] **library-91**: restoring, open folders, undo (rules 11 to 15).
- [x] **app-shell-162**: the tile, the page, the preview (rules 12, 16, 17).
- [x] **app-shell-163**: the first start with a backup (rule 18), the emulator's walk through the setup.

## Songs that are there twice (`SPEC-duplicates.md`, drawing `docs/drawings/release12/duplicates.png`)

Confirmed by the owner on 2026-12-28 ("passt"), the way to the trash included.

- [x] **duplicates-1**: the spike; fingerprint, versions and groups in the core.
- [x] **duplicates-2**: the memory of the fingerprints and the listening in the file check (database version 27).
- [x] **duplicates-3**: the trash, the way back, and what is remembered of both.
- [x] **app-shell-164**: the card, the two pages, the question, the log.

## The news as a sheet (`SPEC-whats-new.md`, 9)

- [x] **app-shell-185**: the news after an update come up from the bottom edge, half way at first; a swipe up shows all, one swipe
      down takes them away (owner, 2026-12-29).

## Release 11 taken over (`SPEC-languages.md`)

- [x] **app-shell-186**: release 11's branch (#19) merged; the 200 new texts and search words in the nine languages, the words for
      backup and duplicates in `docs/wording.md`; "Report a mistake in the texts" on the new page "About" and in the search; the new
      pages and the search measured in every language.
- [x] **app-shell-175**: release 11's branch merged again, with release 10's version number, news and fixes; the fingerprint goes along with
      the write of "Look for suggestions", as release 10 now does it for tempo and loudness.
      Merged again on 2026-12-29, with the faster timing of release 10, its final texts, and release 11 made ready.

## Made ready for the release

- [x] **app-shell-187**: the release number 12, the news in eleven languages (`SPEC-whats-new.md`), the notes as a draft, the README, the versions read
      again, the lessons. The catcher is the owner's choice (2026-12-30). The first paragraph is approved by the owner (2026-12-30). Open: the phone steps.

## The round on the phone (2026-12-30, Pixel 9 Pro XL, a debug build of 72e3d5bb beside the owner's app, with his yes)

Done: the update from release 10 (database 25 to 27; 722 songs in the list before and after, one song and one folder left out, the settings the same); the news come up
and go with one swipe; bar, tiles, "About", dark, font scale 1 and 2, animations off; the search; the backup saved, restored, undone, and
opened at a first start after the test app's data were cleared. All 1,587 audio and video files have their size and time of before.

- [x] **pipeline-54**: "Work on songs now" with mobile data allowed stood behind a follow-up that waited for Wi-Fi, and never started. It takes that one's place now.
- [x] **app-shell-188**: a notice at the top of the songs broke a long word with large letters ("Benachrichtigung-en"): its button is under the words then.
- [x] **duplicates-5**: with nothing else to decide, the card of the duplicates stuck to the title of Suggestions; the front cover sat too low, and the text began
      12 dp right of the songs' (the owner saw it, 2026-12-30).
- [x] **duplicates-4**: second round, a debug build of 8ecb00e3 with three test files, by a tap with mobile data allowed: the pair FLAC/MP3 found and the third
      file not in it; the FLAC recommended; the MP3 trashed (Android's trash, 30 days), brought back from the log with the same SHA-256; without the permission to
      manage media Android asks, and "no" changes nothing; "Keep both" and "Ask again". All 2,344 audio, video and lyrics files kept size and time.
      Not tried: Android's "yes", keeping the MP3, three files in a group, pairs on two albums, sound that cannot be decoded, the run at the charger, the owner's own songs.
- [x] **duplicates-6**: the button in the log said "Aufnehmen", the word for left-out songs; it says "Zurückholen" now, as in the drawing.
- Seen and left as it is: a file brought back is a pair again only after the next run, since its fingerprint is dropped; the first song of a run took 2 min 25 s
  until its suggestions were kept, the two after it 8 s each (cause not looked into).
- [ ] A backup with a password on the phone (no key was connected in the test app).
- [x] The update from release 11 itself: the first build of 12.0 over the owner's own app, all songs and settings still there (owner, 2026-12-30: "ja, noch da").
- Seen and left as it is: a tap on Settings within 0.2 s of a tap on Log can miss, because the icon moves by 72 dp; the first opening of the settings after a start
  shows an empty screen for about 0.35 s (debug build; to be measured with the release build); the order A–Z is not in a backup; Android's box "250 audio files are being
  changed" comes up while the app takes write access, as since release 7, and nothing is written.

## After the tag's first build (2026-12-30)

- [x] **app-shell-192**: every text was drawn in Nunito's thinnest weight; each weight names its place on the font's axis now
      (`SPEC-rounder-font.md` 1). Open on a phone: the list, a song, the settings, the search and the bar, light and dark, and with large
      letters: texts are wider than in every test before (plain ones about 3 %, bold ones 6 to 11 %).
      The tile "Covers on COV (browser)" at the end of the cover's swipe broke onto two lines in the real weight; it has 8 dp less room at each side.

Built in a cloud container without the Android SDK: CI is the check. What is still open on a phone is in the specs.
