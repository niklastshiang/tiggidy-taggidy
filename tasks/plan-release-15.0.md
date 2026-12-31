# Implementation Plan: release 15.0

Begun on 2026-12-31. Built in a cloud container without the Android SDK: CI is the check. Nothing goes to `main` without the owner's yes. The version is not raised here.

## A turning record in place of the loading circle (`SPEC-record.md`)

Confirmed by the owner on 2026-12-31 ("A: Schlicht" on a card), with the drawings `docs/drawings/release15/record*.dc.html`.

- [x] **app-shell-290**: the record itself, turning and standing still, large and small (rules 1 to 4 and 8).
- [x] **app-shell-291**: the record at every place that waits, and under the finger that pulls (rules 5 to 7).
- [x] **app-shell-292**: the record goes on from the angle it has when the finger lets go, and while the sign leaves (rule 6; found on the Pixel 6 on 2026-12-31).
- [ ] The phone steps of `SPEC-record.md`.

Red before the record existed: all eight tests of `RecordTest` and `RecordPlacesTest`, each because the picture was no record (CI, 2026-12-31), and nothing else of 5,665.
`theFingerTurnsTheRecordOfThePull` came with rule 6. It was red without the turn, but not only for the missing turn: the test had not let the longer pull reach the screen (found when it stayed red with the turn, 2026-12-31). It now checks first that the pull went on; the repaired test was not seen red without the turn.
`letGoFarBeyondThePointTheRecordGoesOnWithoutAJump` was red for the jump itself: after a pull of 1.6 the record turned back by up to 45 degrees a picture, 185 in all, within ten pictures (CI, 2026-12-31).
