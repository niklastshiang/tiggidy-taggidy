# Implementation Plan: release 14.0

Begun on 2026-12-30. Nothing of it goes to `main` before release 13, and only with the owner's yes.

## A week opens faster (`SPEC-long-list.md` 8a, `SPEC-expressive-look.md` 14)

Asked for by the owner on 2026-12-30 ("Das Aufklappen einer Woche dauert mir ne Spur zu lang").

- [x] **app-shell-250**: a tap on a week's header shows or hides its songs without building the list anew, and the rows move in about half the time.
- [ ] On the phone: opening and folding a week, a day and a month, new and existing songs; the filter and the card of the existing songs, whose rows move the same way.

Built in a cloud container without the Android SDK: CI is the check. The new tests were seen red there: a
build per tap and the rows 4 px beyond their place before the change (run 52790950624), and the group folded again by the build
under way with that one line taken out (run 52795644716); the first form of that test was red for a reason of its own making.
