# Implementation Plan: release 13.0

Begun on 2026-12-29 on top of release 12.0's branch (#18). Nothing of it goes to `main` before release 12.0. A song's standing at a glance (#21) has its part in `tasks/plan-release-13.md` on its own
branch; the two files become one when the branches do.

## The models on mobile data too (`SPEC-models-mobile.md`)

- [x] **models-52**: the network by the owner's switch, a queued download follows it, a running one stops when it may not go on (rules 3 to 5, 7).
- [x] **app-shell-188**: the switch in the settings, their search and the setup, the texts in eleven languages, the backup (rules 1, 2, 6, 8).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
