# ADR 0016: Every release carries its news as a file the app can read

- Status: accepted
- Date: 2027-01-01
- Decided by: owner ("So bauen", to the drawing and to points in eleven languages with the full list in English and German); the form of the file is *Claude's choice*
- Amends: ADR 0013 (the release by tag), ADR 0015 (what installed apps read)

## Context

The sheet of a new version (`SPEC-update-sheet.md`) says what it brings before it is installed. The installed app has no texts of a later version, and the notes on GitHub are English
and written for that page.

## Options

- **A file `news-<number>.json` beside the APK, made by the release workflow** (chosen).
- Reading GitHub's notes: no extra file, but English only, and every wording of the notes becomes something an app has to parse.
- A page on the owner's website: one more host that learns of every phone.

## Decision

- `scripts/release.py news <tag> <file>` makes it from the string resources and the two notes files. A tag is refused when a part is missing.
- It is an asset of the release, read from GitHub like the APK, compared with the SHA-256 GitHub gives. It is not signed: whoever can change a release can change these words, not the APK.

## Consequences

- From release 16.1 on a release needs `tasks/release-<number>-notes.de.md`, with the same sections and as many points as the English notes.
- In New, Changed and Fixed every point begins with a title in bold.
- The name of the file and its format are read by installed apps and cannot change any more; a new format gets a new number in `format` and an old app then shows no points.
