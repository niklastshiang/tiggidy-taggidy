# Implementation Plan: release 13.0

Begun on 2026-12-30 on `main` with release 12.0. Nothing of it goes to `main` before release 12.1 and the owner's yes. The other parts of release 13
(#21, #27, #28 and the ones after them) have theirs on their own branches; the files become one when the branches do.

## Pulling the songs down starts the work (`SPEC-pull-to-start.md`)

- [x] **app-shell-196**: the pull, when it asks first, the look for new songs, tests (rules 1 to 7).

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
