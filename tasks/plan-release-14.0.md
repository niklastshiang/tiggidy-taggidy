# Implementation Plan: release 14.0

Begun on 2026-12-30. Nothing of it goes to `main` before release 13, and only with the owner's yes.

## A wait is said so that it can be read (`SPEC-status.md` 8)

Asked for by the owner on 2026-12-30: the card said that MusicBrainz is asked again "in about 1154 minutes".

What the number was: not a wait of MusicBrainz (its door is closed for 10 minutes), but the time to the next regular look, with a check
interval of a day or more. At the charger the app asks earlier (after 15 minutes, 1 hour, 4 hours), which the card did not say.

- [x] **app-shell-250**: minutes, hours or days in eleven languages, on the card and in the details; the card names the retry at the
  charger when that comes first. No wait changes.
- [ ] On the phone: the card while a service does not answer, with a daily interval, at the charger and without it.

## "Short break" instead of "Cannot tell what the app is doing" (`SPEC-status.md`, state 14)

Asked for by the owner on 2026-12-30, who saw state 11 although the app could read everything; the text confirmed the same day ("Ja, so bauen").

- [x] **app-shell-260**: a state of its own for songs left at the charger while nothing runs, with the time of the next run and the button, in eleven languages.
- [ ] On the phone: the card at the charger, ten minutes after a service did not answer.

Built in a cloud container without the Android SDK: CI is the check.
