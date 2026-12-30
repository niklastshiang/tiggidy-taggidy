# Implementation Plan: release 14.0

Begun on 2026-12-30. Six pull requests (38, 42 to 46) are brought together on one branch. Nothing of it goes to `main` before the
tag `v13.0` is set, and only with the owner's yes. Built in cloud containers without the Android SDK: CI is the check.

## Lyrics for songs without a hit (`SPEC-lyrics-wider-search.md`, `SPEC-own-lyrics.md`)

Confirmed by the owner on 2026-12-30 ("prima :)"), with the drawing `docs/drawings/release14/own-lyrics.png`.

- [x] **lyrics-25**: another version's text from LRCLIB when nothing else is found, the stricter floor, the songs asked for once more (database version 28).
- [ ] **lyrics-26**: the floor of 0.6 measured over shortened test songs on NB-NT; until then it is a guess.
- [x] **tags-27**: the owner's text as the only lyrics of the file, with and without times.
- [x] **lyrics-27**: the pasted texts and what the service does with them.
- [x] **pipeline-60**: own texts count as work left and start the service without the charger.
- [x] **app-shell-220**: "Paste lyrics", "Replace lyrics", the page, the card and the list, in eleven languages.
- [x] The phone steps of `SPEC-own-lyrics.md`. Still open: how many of the owner's songs the wider search finds.

## "Start now", a new name and a short dialog (`SPEC-start-now.md`)

Confirmed by the owner on 2026-12-30 ("Ja, Name überall ändern"), with the drawing `docs/drawings/release14/start-now.png`.

- [x] **app-shell-230**: the name in every text and the dialog's short lines, in eleven languages (rules 1 to 5).
- [x] The phone steps at the end of the spec, except TalkBack by ear.

## The text thickness shows how it looks (`SPEC-rounder-font.md` 6)

Confirmed by the owner on 2026-12-30 ("A" on a card), with the drawing `docs/drawings/release14/thickness-preview.png`.

- [x] **app-shell-240**: "Aa" and the name of each button in its own thickness.
- [x] **app-shell-241**: "Bold" draws plain text at 600, about 20 % thicker than "Medium"; every layout test run once in "Bold".
- [x] On the phone: the page "Look" with each thickness chosen, light and dark, and with large letters.

The layout test was seen red in CI before the buttons were built: the name "Medium" was drawn in the chosen thickness and not in its own.

## A week opens faster (`SPEC-long-list.md` 8a, `SPEC-expressive-look.md` 14)

Asked for by the owner on 2026-12-30 ("Das Aufklappen einer Woche dauert mir ne Spur zu lang").

- [x] **app-shell-250**: a tap on a week's header shows or hides its songs without building the list anew, and the rows move in about half the time.
- [x] On the phone: opening and folding a week, a day and a month: one slow frame per tap (0.06 to 0.15 s, debug build, about 125 songs), then smooth.

The new tests were seen red in CI: a build per tap and the rows 4 px beyond their place before the change (run 52790950624), and the group folded again by the build
under way with that one line taken out (run 52795644716); the first form of that test was red for a reason of its own making.

## A wait is said so that it can be read (`SPEC-status.md` 8)

Asked for by the owner on 2026-12-30: the card said that MusicBrainz is asked again "in about 1154 minutes".

What the number was: not a wait of MusicBrainz (its door is closed for 10 minutes), but the time to the next regular look, with a check
interval of a day or more. At the charger the app asks earlier (after 15 minutes, 1 hour, 4 hours), which the card did not say.

- [x] **app-shell-251**: minutes, hours or days in eleven languages, on the card and in the details; the card names the retry at the
  charger when that comes first. No wait changes.
- [x] On the phone (seen in minutes and hours, not in days): the card while a service does not answer, with a daily interval, at the charger and without it.

## "Short break" instead of "Cannot tell what the app is doing" (`SPEC-status.md`, state 14)

Asked for by the owner on 2026-12-30, who saw state 11 although the app could read everything; the text confirmed the same day ("Ja, so bauen").

- [x] **app-shell-260**: a state of its own for songs left at the charger while nothing runs, with the time of the next run and the button, in eleven languages.
- [x] On the phone: the card at the charger, ten minutes after a service did not answer.

## The six brought together

- [x] One plan and one line in `CAPABILITY-MAP.md`; app-shell-250 was given twice, the readable wait is app-shell-251 now. The specs
  written for release 14 name the button "Start now".
- [x] Every test once in "Bold" with all six changes (2026-12-30, 0699b5a): red were only the five tests that name the default
  thickness or a size measured in it; no text was cut off.
- [x] On the phone, together (Pixel 6, 2026-12-30, 7caead0, the mended faults again on 9f7b4f1): no fault left that holds the release up. A pasted text that waited for the lyrics
  models was promised a next run; mended (state 15) and seen so with and without the charger.
- [ ] Seen there and left for later: the card of state 15 has the same title as the models' notice below it; narrow fields of the song view break words in the largest letters;
  the dialog of "Start now" closes when light and dark change.
- [x] **app-shell-270**: the release number 14.0, the news in eleven languages, the notes as a draft, the README, the version's badge. The catcher is the
  owner's choice (2026-12-30): "Got the words?" / "Hast du den Text?".
- [x] The owner's yes to the notes' first paragraph (2026-12-30, "Passt").
- [x] A review of the code and of the documents since 13.0 (2026-12-30). Six faults were mended with it, **pipeline-61** and **app-shell-271**: a text pasted
  while the services are asked is no longer followed by LRCLIB's lyrics; a suggestion for the lyrics ends with the save; a pasted text without
  the grant is counted among the songs that wait for the app; the status card says that the lyrics models are missing (state 15) instead of
  promising a next run; "Start over" gives a song free whose write without times was undone; the studio lists pasted texts first. The
  studio's order has no test of its own: Robolectric grants no write access to a song. The other tests were seen red in CI, nine of 5657 and each for its reason (f1ca25f, run 52816517064).
- [ ] Found in the same review and left for later, none of them loses a text or a file: the timing of a song is thrown away when the job writes the same song meanwhile
  and is made again; an `.lrc` beside a song whose tag could not be written stays; a manual start is lost while a pasted text is being timed;
  a text that waits cannot be withdrawn, only changed; "does not fit" stands until the owner acts, also when the file was changed elsewhere;
  "Short break" can name too late a time for a moment.
- [x] **app-shell-272**: what TalkBack says for a tap on the strip has a verb, in eleven languages (heard on the phone in the try of 13.0).
- [x] On the phone: the action on the strip is "Markierungen erklären" in the list and the song view (read out, not listened to).
- [ ] Before the tag: the versions (ADR 0003; checked on 2026-12-30 for 13.0, again only when the tag falls on a later day). The figure on "About" and "Tried" are written (2026-12-30); the figure counts the recorded computers, not the work in cloud containers.
