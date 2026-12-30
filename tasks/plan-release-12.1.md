# Implementation Plan: release 12.1

Asked for by the owner on 2026-12-30, after his look at release 12.0 on the phone. The font drawn too thin was mended in release 12.0
(app-shell-192).

- [x] **app-shell-193**: "Text thickness" on the page "Look": light, medium, bold (`SPEC-rounder-font.md` 5).
- [x] **app-shell-194**: the German line of the Telegram channel on "About" (owner's text; the other languages keep theirs).
- [x] The release made ready: the number, the window "What is new", the notes (`tasks/release-12.1-notes.md`), the README.
- [ ] Phone: the list, a song, the settings and the search in all three steps, light and dark, and with large letters:
      "bold" is the widest a text has been.

Built in a cloud container without the Android SDK: CI is the check.
