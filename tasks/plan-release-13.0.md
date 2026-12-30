# Implementation Plan: release 13.0

Begun on 2026-12-30 on top of release 12.0's branch (#18). Nothing of it goes to `main` before release 12.0. The models on mobile data (#27) and a
song's standing at a glance (#21) have their parts on their own branches; the files become one when the branches do.

## A folder counts with everything in it (`SPEC-folders.md`, drawing `docs/drawings/release13/folders.png`)

Confirmed by the owner on 2026-12-30, with both ways ("Ja, mit beiden Richtungen").

- [x] **library-92**: folders taken in inside a left-out one, the nearest decision wins (rules 1 to 6); the backup (12, 13).
- [x] **app-shell-189**: the page "Folders" with two switches, the exceptions and the sheets, in eleven languages (rules 7 to 11).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
