# Implementation Plan: release 12.1

Asked for by the owner on 2026-12-30, after his look at release 12.0 on the phone. The font drawn too thin was mended in release 12.0
(app-shell-192).

- [x] **app-shell-193**: "Text thickness" on the page "Look": light, medium, bold (`SPEC-rounder-font.md` 5).
- [x] **app-shell-194**: the German line of the Telegram channel on "About" (owner's text; the other languages keep theirs).
- [x] The release made ready: the number, the window "What is new", the notes (`tasks/release-12.1-notes.md`), the README.
- [x] Phone, 2026-12-30 (Pixel 9 Pro XL, the signed APK over 12.0, German, light): "Look", the settings' overview, the list, the upper part of a
      song and "About" in the three steps; nothing cut off with "Bold". "What is new" and the Telegram line read.
- [ ] "About" says "for releases 1 to 11" of the work with AI (`AiUsage.LAST_RELEASE`); it comes up to date with the next record of the usage.
- [ ] Phone, still open: the search, the dark look and large letters in all three steps, the suggestions and the log:
      "bold" is the widest a text has been.

Built in a cloud container without the Android SDK: CI is the check.
