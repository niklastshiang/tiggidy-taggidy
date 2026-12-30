# Implementation Plan: release 13.0

Nothing of it goes to `main` before release 12.1 and the owner's yes. The other parts of release 13 have this file on their own branches (#21, #27, #28); the files become one when the branches do.

## Work without Wi-Fi (`SPEC-work-offline.md`)

- [x] **pipeline-55**: the requests ask whether they may use the network; a song whose request waited (rules 2, 3, 5).
- [x] **library-92**: the runs wait for no network, the state `WAITING_FOR_NETWORK`, the run for the lookups, the jobs of an older version (rules 1, 3, 4, 8).
- [x] **app-shell-189**: the second switch with the backup, the status card and the details, the texts in eleven languages (rules 6, 7).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.

## A look into the studio (`SPEC-studio-view.md`)

- [x] **pipeline-56**: the job and its steps tell which song is in hand and what is done for it (rules 3, 5).
- [x] **app-shell-190**: the card opens the view; what it reads; the sheet; the texts in eleven languages (rules 1, 2, 4 to 7).

Builds on the work without Wi-Fi. Built in the same way: CI is the check, nothing of it has been on a phone.

## Pulling the songs down starts the work (`SPEC-pull-to-start.md`)

- [x] **app-shell-196**: the pull, when it asks first, the look for new songs, tests (rules 1 to 7).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.

## A tap on a notification opens the app (`SPEC-app-shell.md`, "A tap on a notification opens the app")

- [x] **app-shell-197**: the two notifications of running work and the model notice get a tap, with tests seen red in CI first.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone step is in the spec.

## The models on mobile data too (`SPEC-models-mobile.md`)

- [x] **models-52**: the network by the owner's switch, a queued download follows it, a running one stops when it may not go on (rules 3 to 5, 7).
- [x] **app-shell-188**: the switch in the settings, their search and the setup, the texts in eleven languages, the backup (rules 1, 2, 6, 8).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.

## A folder counts with everything in it (`SPEC-folders.md`, drawing `docs/drawings/release13/folders.png`)

Confirmed by the owner on 2026-12-30, with both ways ("Ja, mit beiden Richtungen").

- [x] **library-92**: folders taken in inside a left-out one, the nearest decision wins (rules 1 to 6); the backup (12, 13).
- [x] **app-shell-189**: the page "Folders" with two switches, the exceptions and the sheets, in eleven languages (rules 7 to 11).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.

## A song's standing at a glance (`SPEC-song-status.md`, drawings `docs/drawings/release13/`)

- [x] **app-shell-190**: the state "not measured yet" in the bar's view, the list, the song view and the songs that are there twice (rules 4 to 8).
- [x] **app-shell-191**: the mark instead of "Meets the bar" in rows, headers and the song view (rules 1 to 3); the texts in eleven languages.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
