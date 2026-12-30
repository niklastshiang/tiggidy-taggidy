# Implementation Plan: release 14.0

Begun on 2026-12-30. Nothing of it goes to `main` before release 13, and only with the owner's yes.

## Lyrics for songs without a hit (`SPEC-lyrics-wider-search.md`, `SPEC-own-lyrics.md`)

Confirmed by the owner on 2026-12-30 ("prima :)"), with the drawing `docs/drawings/release14/own-lyrics.png`.

- [x] **lyrics-25**: another version's text from LRCLIB when nothing else is found, the stricter floor, the songs asked for once more (database version 28).
- [ ] **lyrics-26**: the floor of 0.6 measured over shortened test songs on NB-NT; until then it is a guess.
- [x] **tags-27**: the owner's text as the only lyrics of the file, with and without times.
- [x] **lyrics-27**: the pasted texts and what the service does with them.
- [x] **pipeline-60**: own texts count as work left and start the service without the charger.
- [x] **app-shell-220**: "Paste lyrics", "Replace lyrics", the page, the card and the list, in eleven languages.
- [ ] The phone steps at the end of both specs.
