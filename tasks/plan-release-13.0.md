# Implementation Plan: release 13.0

Begun on 2026-12-29 on top of release 12's branch (#18), on `main` since 2026-12-30. Nothing of it goes to `main` before the tag `v12.0` and the owner's yes.

## A song's standing at a glance (`SPEC-song-status.md`, drawings `docs/drawings/release13/`)

- [x] **app-shell-190**: the state "not measured yet" in the bar's view, the list, the song view and the songs that are there twice (rules 4 to 8).
- [x] **app-shell-191**: the mark instead of "Meets the bar" in rows, headers and the song view (rules 1 to 3); the texts in eleven languages.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
