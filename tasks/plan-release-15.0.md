# Implementation Plan: release 15.0

Begun on 2026-12-31. Built in a cloud container without the Android SDK: CI is the check. Nothing goes to `main` without the owner's yes. The version is not raised here.

## Wrap-Up (`SPEC-wrap-up.md`)

Confirmed by the owner on 2026-12-31 ("So bauen, mit Zwischenstand"), with the drawings in `docs/drawings/release15/`.

- [x] **library-100**: the count of improvements and of complete songs, database version 29 (rules 3 to 6).
- [x] **app-shell-280**: the span and what the pages say, without a screen (rules 1, 2, 7 to 9).
- [x] **app-shell-281**: the pages and their movement (rules 7, 10 to 12).
- [x] **app-shell-282**: the cards in the log and above the songs, the notification (rules 13 to 15).
- [x] **app-shell-283**: every page as a picture to share, as a story and as a post (rule 16; asked for by the owner on 2026-12-31).
- [x] **app-shell-284**: the texts in eleven languages.
- [x] **app-shell-285**: every rule against its test. The tests of the tasks above came after their code, so on 2026-12-31 the code was broken in 50 places, one per rule or
  limit: 23 in the calculator (locally, one by one) and 27 in the Android parts (CI, commits "Broken on purpose"). 48 turned a test red at once; two did after the test (the free
  edges of a story) or the break (the card among the suggestions) was mended. From here on a test comes before its fix.
- [x] **app-shell-286**: review with the skills `code-review-and-quality`, `security-and-hardening`, `accessibility-engineering` and `performance-optimization`. Mended, each with a
  test that was red before (but the last): the contrast of the first page (2.6 to 1 at the share sign, now 4.7 or more), share and close on a low screen (22 dp, now 48), the months for a screen reader, a
  picture that is still being read is not deleted, the last page in a file of its own. Security: nothing found (the file provider shows one folder of the cache, the intent only opens
  the pages). Speed: 6,240 songs are worked out in about 40 to 115 ms on a PC, off the main thread; the phone is not measured. Known: in landscape on a phone the rows of the tour are about 22 dp high.
- [x] **app-shell-287**: the pages with very little to say (rule 17; the owner saw the ring with 3 improvements on the phone on 2026-12-31). Tests first: 11 seen red in CI on d62c749, then
  the pages. The studio moved into a file of its own.
- [x] **app-shell-288**: what the phone showed: the word stays clear of the ring, the ground reaches under the camera, the bars are said to bounce only while they do (rules 10, 17).
- [x] The phone steps of `SPEC-wrap-up.md`, on the Pixel 6 on 2026-12-31 together with PR 50, 12 songs of our own, 21 June by a changed clock in a build of its own. The numbers agree with the
  list and the log, about 0.15 % of the frames were late, the notification came once and quietly, 20 pictures had their size and nothing was cut. Not done: sending a picture into another app, more than
  one page with TalkBack. Known: when Android folds the notification into a group with another one of the app, a tap on the group opens the app and not the pages.

## A turning record in place of the loading circle (`SPEC-record.md`)

Confirmed by the owner on 2026-12-31 ("A: Schlicht" on a card), with the drawings `docs/drawings/release15/record*.dc.html`.

- [x] **app-shell-290**: the record itself, turning and standing still, large and small (rules 1 to 4 and 8).
- [x] **app-shell-291**: the record at every place that waits, and under the finger that pulls (rules 5 to 7).
- [x] **app-shell-292**: the record goes on from the angle it has when the finger lets go, and while the sign leaves (rule 6; found on the Pixel 6 on 2026-12-31).
- [ ] The phone steps of `SPEC-record.md`.

Red before the record existed: all eight tests of `RecordTest` and `RecordPlacesTest`, each because the picture was no record (CI, 2026-12-31), and nothing else of 5,665.
`theFingerTurnsTheRecordOfThePull` came with rule 6. It was red without the turn, but not only for the missing turn: the test had not let the longer pull reach the screen (found when it stayed red with the turn, 2026-12-31). It now checks first that the pull went on; the repaired test was not seen red without the turn.
`letGoFarBeyondThePointTheRecordGoesOnWithoutAJump` was red for the jump itself: after a pull of 1.6 the record turned back by up to 45 degrees a picture, 185 in all, within ten pictures (CI, 2026-12-31).

## What the phone showed (`SPEC-identify.md`, `SPEC-pull-to-start.md` 3)

Found on the Pixel 6 on 2026-12-31 while PR 50 was tried. Tests first.

- [x] **app-shell-293**: a password manager is not offered the AcoustID key, and saving puts the keyboard away.
- [x] **app-shell-294**: the dialog after a pull waits until the sign is at its place.
- [x] On the Pixel 6 on 2026-12-31, together with release 15.0 (PR 55), as an update from 14.0: Bitwarden neither offered itself nor asked, after "Save", the keyboard's own key, "Cancel" and
      leaving the page; the keyboard went and the message and both buttons were seen. After a far pull the sign glided to its place in about 145 ms, at most 47 px a picture (195 before), and the
      dialog opened after that. Known: the record stands still for 50 to 100 ms while the dialog opens. Not checked: what TalkBack says, "does not accept this key" and "Connected" (the test
      build has no real key of the app; the message seen was "could not be reached"), the dialog because the phone is not charging (it came because songs were being worked on).

Red before the change: five of 5,815 tests, all of them new, and nothing else (CI, 2026-12-31). The dialog opened with the sign 160 px from its place; the field was
one for autofill; the keyboard stayed after "Save"; the keyboard had no key that saves. `theKeyboardsOwnKeySendsNoEmptyKey` was red for that missing key and not because an
empty key was sent. That the sign jumps for the pictures a new window costs is the likely cause and not measured: the test holds only the order.

## The release

- [x] **app-shell-295**: the release number 15.0, the news in eleven languages, the notes as a draft, the README, the version's badge (its "5" put in from the badge of release 5, scaled, because the
  service that draws them cannot be reached from the cloud; the coverage is that of release 12.0). The tests of the news and of app-shell-296 were pushed alone first (59b7a18): eight of 5,816 red, those
  and no others, each for the entry, the texts or the empty month that was missing (CI, 2026-12-31).
- [x] The title, the owner's choice (2026-12-31): "Your year on record" / "Dein Jahr auf Platte".
- [x] His yes to the notes' first paragraph (2026-12-31, "passt").
- [x] Versions (ADR 0003, 2026-12-31): nothing updated.
- [x] **app-shell-296**: songs of a single month stay one month when the next begins (rule 17; found in the review, would have shown on 1 January). Test first.
- [x] A review of the code since 14.0 by a fresh context (2026-12-31, read and not run on a phone): no crash, no loss of data, nothing that holds the release up. Mended: app-shell-296.
- [ ] Found there and left for later: the screen can switch off while the pages go on by themselves; an undo that was finished by the repair after a killed process stays in the count, and
  one made after travelling to another time zone can be taken off the wrong day; a failed read on 21 June costs that year's notification (the cards still come); sharing the same picture
  twice within a moment writes over the file the first app may still read.
- [x] A review of the documents by a fresh context (2026-12-31): 13 findings, mended here; the dates in `CLAUDE.md` are the owner's to change.
- [x] The usage of 2026-12-31 is recorded and the figure on "About" is counted up to that day; the work in cloud containers is not in it. `claude-sonnet-5-6` has no price in
  `scripts/ai_usage.py`: that lowers only the cost in its summary, which is shown nowhere; the tokens count.
- [x] On the phone (Pixel 6, 2026-12-31, PR 54 at 20ce6ef with this branch at 1014ef3, as an update of the test app from 14.0): no crash, nothing that holds the release up. "What is new" came by itself with its
  four points, also with the largest letters, nothing cut; one month has no strongest month in the Wrap-Up, two have one; the key and the sign of the pull as PR 54 says. The small record under the cover is
  there (278091d); whether it turns could not be seen. "Tried" in the notes and the README says the same, DRAFT is out of the notes.
- [x] PR 54 on `main` (b54e2b2), and `main` taken into this branch.
- [ ] The day in `NEWS_ENTRIES` is the day it is published (now 2026-12-31).
- [ ] After the owner published it: the merged branches.
