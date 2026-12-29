# Implementation Plan: release 11, the app in eleven languages

Begun on 2026-12-28, stacked on release 10 (`claude/project-thread-w4zim8`). The owner chose the nine languages from a card. The
release number, the catcher and the news entry come with the release, not here.

## Languages (`SPEC-languages.md`)

- [x] **app-shell-170**: the 1,057 entries in French, Italian, Spanish, Polish, Romanian, Dutch, Portuguese, Turkish and Ukrainian.
- [x] **app-shell-171**: Android's list of the app's languages; letter case by language; Cyrillic letters in A–Z.
- [x] **app-shell-172**: "Report a mistake in the texts" and GitHub's form.
- [x] **app-shell-173**: the tests over every language, texts, plurals and text widths.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone.

## Open

- [ ] The phone steps at the end of `SPEC-languages.md`.
- [x] The news of release 10 (2026-12-28) and the texts of its faster timing and covers (2026-12-29) in the nine languages.
- [ ] Texts that release 10 still changes after that are changed in the nine languages as well.
- [x] Release 12's new texts (built beside this) in all eleven languages: done on release 12's branch (app-shell-174).
