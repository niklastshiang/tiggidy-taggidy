# Implementation Plan: release 13.0

Seven parts, each built and green on its own (#21, #27, #28, #32, #33, #34, #35), brought together on one branch on top of release 12.1 (#36) on 2026-12-30.
Nothing of it goes to `main` before release 12.1 and the owner's yes. The parts were numbered side by side; four numbers were given twice and are new here
(library-93, app-shell-198, app-shell-199, app-shell-201).

## Work without Wi-Fi (`SPEC-work-offline.md`)

- [x] **pipeline-55**: the requests ask whether they may use the network; a song whose request waited (rules 2, 3, 5).
- [x] **library-92**: the runs wait for no network, the state `WAITING_FOR_NETWORK`, the run for the lookups, the jobs of an older version (rules 1, 3, 4, 8).
- [x] **app-shell-189**: the second switch with the backup, the status card and the details, the texts in eleven languages (rules 6, 7).

## A look into the studio (`SPEC-studio-view.md`)

- [x] **pipeline-56**: the job and its steps tell which song is in hand and what is done for it (rules 3, 5).
- [x] **app-shell-190**: the card opens the view; what it reads; the sheet; the texts in eleven languages (rules 1, 2, 4 to 7).

Builds on the work without Wi-Fi.

## Pulling the songs down starts the work (`SPEC-pull-to-start.md`)

- [x] **app-shell-196**: the pull, when it asks first, the look for new songs, tests (rules 1 to 7).

## A tap on a notification opens the app (`SPEC-app-shell.md`, "A tap on a notification opens the app")

- [x] **app-shell-197**: the two notifications of running work and the model notice get a tap, with tests seen red in CI first.

## The models on mobile data too (`SPEC-models-mobile.md`)

- [x] **models-52**: the network by the owner's switch, a queued download follows it, a running one stops when it may not go on (rules 3 to 5, 7).
- [x] **app-shell-201**: the switch in the settings, their search and the setup, the texts in eleven languages, the backup (rules 1, 2, 6, 8).

## A folder counts with everything in it (`SPEC-folders.md`, drawing `docs/drawings/release13/folders.png`)

Confirmed by the owner on 2026-12-30, with both ways ("Ja, mit beiden Richtungen").

- [x] **library-93**: folders taken in inside a left-out one, the nearest decision wins (rules 1 to 6); the backup (12, 13).
- [x] **app-shell-198**: the page "Folders" with two switches, the exceptions and the sheets, in eleven languages (rules 7 to 11).

## A song's standing at a glance (`SPEC-song-status.md`, drawings `docs/drawings/release13/`)

- [x] **app-shell-199**: the state "not measured yet" in the bar's view, the list, the song view and the songs that are there twice (rules 4 to 8).
- [x] **app-shell-191**: the mark instead of "Meets the bar" in rows, headers and the song view (rules 1 to 3); the texts in eleven languages.

## The parts together

- [x] **app-shell-200**: the parts merged; with only "Automatic lookups may use mobile data" on, the switch above it said that lookups wait for a network
      without a data limit, which was not true; it says that mobile data are allowed anyway now, in eleven languages (`SPEC-work-offline.md` 6).
- [x] CI is green on the joined branch: the tests, the build and the emulator journeys (8b0e971b, 2026-12-30).
- [ ] Phone: the steps at the end of each spec (`SPEC-song-status.md`, `SPEC-models-mobile.md`, `SPEC-folders.md`, `SPEC-pull-to-start.md`,
      `SPEC-work-offline.md`, `SPEC-studio-view.md`, `SPEC-app-shell.md` for the notifications), with the owner's agreement.
- [x] **app-shell-202**: the release number 13.0, the news in eleven languages, the notes as a draft, the README. The catcher is the owner's choice (2026-12-30).
- [x] The owner's yes to the notes' first paragraph ("Passt", 2026-12-30).
- [ ] Before the tag: release 12.1 taken over from `main`; the versions (ADR 0003), the lessons, the figure on "About" and the version's badge.

Built in cloud containers without the Android SDK: CI is the check, nothing of it has been on a phone.
