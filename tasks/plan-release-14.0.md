# Implementation Plan: release 14.0

Begun on 2026-12-30. Nothing of it goes to `main` before release 13, and only with the owner's yes.

## The text thickness shows how it looks (`SPEC-rounder-font.md` 6)

Confirmed by the owner on 2026-12-30 ("A" on a card), with the drawing `docs/drawings/release14/thickness-preview.png`.

- [x] **app-shell-240**: "Aa" and the name of each button in its own thickness.
- [x] **app-shell-241**: "Bold" draws plain text at 600, about 20 % thicker than "Medium"; every layout test run once in "Bold".
- [ ] On the phone: the page "Look" with each thickness chosen, light and dark, and with large letters.

Built in a cloud container without the Android SDK: CI is the check. The layout test was seen red there before the buttons were built: the
name "Medium" was drawn in the chosen thickness and not in its own.
