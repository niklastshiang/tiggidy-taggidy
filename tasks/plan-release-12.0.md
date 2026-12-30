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
      again, the lessons. The catcher is the owner's choice (2026-12-30). Open: the first paragraph; the phone steps.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
