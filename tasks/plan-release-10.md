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
- [ ] The catcher and the first paragraph settled with the owner.
- [ ] The phone steps above, with the owner's yes of 2026-12-28 (a test app beside his, one test song changed); the results in the notes and the README.
- [ ] Speed: in this release or the next, when the owner's measurements are there.
