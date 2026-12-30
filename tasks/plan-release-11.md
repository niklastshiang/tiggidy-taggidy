# Implementation Plan: release 11, the app in eleven languages

Begun on 2026-12-28, stacked on release 10 (`claude/project-thread-w4zim8`). The owner chose the nine languages from a card. The
release number, the catcher and the news came on 2026-12-29, after release 10 had gone to `main`.

## Languages (`SPEC-languages.md`)

- [x] **app-shell-170**: the 1,057 entries in French, Italian, Spanish, Polish, Romanian, Dutch, Portuguese, Turkish and Ukrainian.
- [x] **app-shell-171**: Android's list of the app's languages; letter case by language; Cyrillic letters in A–Z.
- [x] **app-shell-172**: "Report a mistake in the texts" and GitHub's form.
- [x] **app-shell-173**: the tests over every language, texts, plurals and text widths.
- [x] **app-shell-174**: the release number 11, the news in eleven languages (`SPEC-whats-new.md`), the notes as a draft. The catcher is the
      owner's choice.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone.

## Open

- [x] The first paragraph of `tasks/release-11-notes.md` settled with the owner (2026-12-29, approved as proposed); its comment no longer says DRAFT.

- [x] The phone steps at the end of `SPEC-languages.md` (2026-12-29: a Pixel 6 and an emulator; what was not seen is its one open line).
- [x] The news of release 10 (2026-12-28) and the texts of its faster timing and covers (2026-12-29) in the nine languages.
- [ ] Texts that release 10 still changes after that are changed in the nine languages as well.
- [x] Release 12's new texts (built beside this) in all eleven languages: done on release 12's branch (app-shell-186).
