# Implementation Plan: release 10, faster, more tags, better words

Begun on 2026-12-28, stacked on release 9 (`claude/project-thread-ifqxfz`). The owner's words: "v10 für Geschwindigkeit und weitere
Tags und bessere Texte". Each part was built on a branch of its own; on 2026-12-28 the four that were ready (#9, #10, #11, #12)
were brought together on one branch and checked as a whole. Speed is still to come: it waits for measurements on the owner's
machine.
## More tags (`SPEC-more-tags.md`, drawing `docs/drawings/release10/`)

Chosen by the owner on 2026-12-28 from a card: album artist, disc number, loudness, all off at first.

- [x] **tags-26**: read and write the three; the bar's items.
- [x] **identify-23**: the release's artist and the song's disc; the one more search for songs recognised before.
- [x] **loudness-1**: the measurement in Rust.
- [x] **loudness-2**: the memory, the step in the job, the songs left (database version 24, index read version 6).
- [x] **app-shell-158**: the switches, the setup's step, the song view, the suggestions, the undo card and the log.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone.

## A number for new songs (`SPEC-new-songs-badge.md`, drawing `docs/drawings/release10/new-songs-badge.png`)

The owner's idea of 2026-12-28; its own branch and pull request, stacked on the tags' because both raise the database's version.

- [x] **library-88**: which songs the owner has seen (database version 25).
- [x] **app-shell-159**: the number on Songs, in the pill and at the corner.

Its phone steps are in the spec.

## The texts (`SPEC-music-tone.md`)

- [x] 30 texts with a touch of music, chosen by the owner on 2026-12-28; the page "What the app is doing" keeps the plain ones.

## Cover sizes (`SPEC-cover-steps.md`)

- [x] **app-shell-160**, **cover-7**: steps of 500, 800 and 1000 px, and the songs due for a larger one.
- [x] **app-shell-161**, **cover-8**: the upper limit as a setting, off at first.

## Open phone and eyes steps

- [ ] Time and heat of the loudness measurement beside the tempo's; whether the two should share the decoding.
- [ ] One song per format in Symfonium: the album artist, an album of two discs, the loudness with ReplayGain on.
- [ ] Real files from several sources (CLAUDE.md, "Files from elsewhere"): the three written into MP3, FLAC, M4A, Ogg and Opus files
      other programs made.
- [ ] Switching the items on with a full library: how many songs become due, and how the run gets through them.
- [ ] The bar with fourteen segments in the list at font scale 1 and 2.
- [ ] The longer titles of the setup, the status card and the cover swipe at font scale 1 and 2 (`SPEC-music-tone.md`).
- [ ] The number on Songs (`SPEC-new-songs-badge.md`) and the cover sizes (`SPEC-cover-steps.md`): the lists at the end of the specs.
- [ ] The upgrade from release 9's database (version 23 to 25 in one step) with the owner's library.

## Towards the release

- [x] The code of the four parts reviewed by a reviewer without knowledge of the sessions (2026-12-28). Mended: a loudness that was measured
      and not written is work left; a tag the write would refuse is known before the measurement (the BPM too); "Look for suggestions"
      moves the memories of the tempo and the loudness along; an album's songs are found by the album artist the write gives.
- [x] The number, the news window, the notes as a draft, the README, the checklist, the lessons.
- [x] The catcher chosen by the owner (2026-12-28, "Turn it up? No need").
- [ ] The first paragraph confirmed by the owner.
- [ ] The phone steps above, with the owner's yes of 2026-12-28 (a test app beside his, one test song changed); the results in the notes and the README.
- [ ] Speed: in this release or the next, when the owner's measurements are there.

## The round on the phone, in its order

The owner's yes (card, 2026-12-28) covers this round only: a test app beside his app, it may read the songs, it may change one test song.
No title, artist or folder name of his songs goes into a report or a picture.

1. **Build** in WSL on the PC that built release 9's test app: its debug key has to be the same, or the update over that app is refused.
   `./gradlew -Ptiggidy.idSuffix=.r8test :app:assembleDebug` on this branch's green commit. If the test app is gone from the phone, the tag `v9` is
   built and installed first in the same way, opened, and left until its list is there.
2. **Before the update:** the test app stands on "Ask first" (Settings, "Work"); it stays there for the whole round, so that no song of the
   owner is written. Name, size and time of every audio file are listed (`adb shell`, kept on the PC, not in the report).
3. **The update** (database 23 to 25): it opens, the news shows release 10 only, all songs are there, no number on Songs, the three tags are off,
   "Make large covers smaller" is off, the setting of the cover step is as it was.
4. **The look:** news, settings page "Your bar" and "Cover", the list with fifteen items on, a song; German at font scale 1 and 2, dark once. The
   phone's own settings are read first and put back.
5. **The test song** (made for it, with a title, an artist and an album, without the three tags) is pushed and scanned: the number on Songs is 1,
   stays while the list is looked at, is gone after leaving it.
   The badge on Suggestions with another place open, font scale 1 and 2: not cut (it was in release 9); the ripple when a place is touched.
6. **At the charger**, with the three tags on: how many songs became due; the loudness of about 50 songs is measured (time per song from the run
   journal, battery temperature before and after from `dumpsys battery`). The test song's loudness is accepted alone: the values are read back from
   the file, the audio is the same, then undo: SHA-256 as before.
7. **A cover over 1200 px** in the test song, "Make large covers smaller" on: the suggestion makes it smaller; accepted, then undone byte for byte.
8. **After it:** the list of step 2 again, no other file changed; the test song deleted, the phone's settings back, WLAN debugging off.
9. **With the owner:** the test song in Symfonium with ReplayGain on, before step 6 undoes it.
