# Implementation Plan: release 13.0

Begun on 2026-12-30 on `main` with release 12.0. Nothing of it goes to `main` before release 12.1 and the owner's yes. The other parts of release 13
(#21, #27, #28, #32, #33 and the ones after them) have theirs on their own branches; the files become one when the branches do.

## A tap on a notification opens the app (`SPEC-app-shell.md`, "A tap on a notification opens the app")

- [x] **app-shell-197**: the two notifications of running work and the model notice get a tap, with tests seen red in CI first.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone step is in the spec.
