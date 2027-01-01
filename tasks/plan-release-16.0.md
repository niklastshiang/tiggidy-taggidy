# Plan: Release 16.0

Asked for by the owner on 2026-12-31. Each part goes onto `main` by a pull request of its own, after 15.0 and only with the owner's yes. Task numbers: 300 to 303 are
the review of the whole repository, 310 to 316 the buttons (`SPEC-buttons.md`, planned on their own branch), 320 to 327 the updater, 328 the release, 330 to 335 "Did you know?".

## "Did you know?" in the Wrap-Up (`SPEC-did-you-know.md`)

Confirmed by the owner on 2026-12-31. Built in a cloud container without the Android SDK: CI is the check. Order: the spec, the tests seen red, the code.

- [x] **app-shell-330**: the list of facts with its sources (`docs/wrap-up-facts.md`) and the texts in eleven languages. Accept: each genre two sources; numbers, names and places are the same in every language.
- [x] **app-shell-331**: which fact a page says (rules 3 to 7). Accept: every row of the table of rule 5 at both ends, the misleading names, the tie.
- [x] **app-shell-332**: shown on the three pages and their pictures, 12 seconds (rules 1, 8 to 10). Accept: nothing cut in any language, with large letters, on a small screen, in both shapes of picture.
- [x] **app-shell-333**: a review with the skills `code-review-and-quality` and `accessibility-engineering`.
- [x] On the phone (Pixel 6, 2027-01-01, 3b3040a as a test app beside the real one): the three pages say the fact of their numbers, a page without one has no line; nothing cut with normal and the largest letters and lying on its side, nor in the six pictures to share; 12 seconds with a fact, 8 without, a held finger stops them; no crash.
- [ ] TalkBack on one of them: heading and text are one element in the accessibility tree, but nobody has heard it yet.
- [x] **app-shell-334**: seen there, from release 15: with songs of eight decades or more the page shows the last seven and its title counts only those, while the oldest song below can be from an earlier one. The title counts them all now.
- [x] **app-shell-335**: a backup that is not saved because the app may not read the songs says so, and no longer blames the place (found in the phone test of the updater).

| Risk | What is done about it |
|---|---|
| A fact is wrong | two sources, their differences written down, the text says only what both carry |
| A page gets too full | it is drawn in every language and size; the picture of the page gives way, its numbers do not |
| A translation reads oddly | nobody who grew up with the nine younger languages has read them; corrections come as issues, as for release 11 |

## The studio's view stands still (`SPEC-studio-view.md` 8, 9)

Reported by the owner on 2027-01-01. Goes into 16.0 if it is on `main` in time, else into 16.1.

- [x] **app-shell-362**: the sheet opens to its place and stays there, the song in hand keeps its height, a gap between two songs lasts up to five seconds. Accept: the first reading and the next song move nothing; opening shows no old song.
- [x] On the phone: step 7 of the spec (Pixel 6, 2027-01-01).

## The app updates itself (`SPEC-auto-update.md`, ADR 0015)

Order: the spec, the tests seen red, the code. What stands below needs what stands above it.

- [x] **app-shell-320**: GitHub's answer is read and distrusted: `readRelease`, `UpdateLook`, `UpdateStore`. Accept: every row of the spec's first source table and every check of `readRelease` has a test.
- [x] **app-shell-321**: download, check, hand over: `UpdateRun`, `apkFault`, `PlatformInstaller`, `InstallAnswer`. Accept: nothing reaches the installer that fails one check; the gate of rule 3 and 5; rule 6.
- [x] **app-shell-322**: the daily job, "Install now", the start of the process, and the build switch with the overlay manifest. Accept: only the owner's tap starts or ends the job; the store's build has no permission, receiver or job.
- [x] Checkpoint: the core of it green in CI.
- [x] **app-shell-323**: the page "About", the settings' search, the card above the songs, in eleven languages. Accept: as drawn; every state of the spec has its text.
- [x] **app-shell-324**: `scripts/release.py` and `scripts/emulator.sh` check the permissions of the two builds; the README.
- [x] Checkpoint: a review of the code and of the security, the pull request green.
- [x] **app-shell-325**: a daily run that missed Android's permission begins anew once it is given (found on the phone; rule 7). Seen red on d6b5605: five tests.
- [x] On the phone (Pixel 6, 2027-01-01): what the spec lists; 15.0 came by itself and without a question.
- [ ] On the phone with the first release after 16.0: what the spec leaves open.

## One rule for the buttons (`SPEC-buttons.md`)

Asked for by the owner on 2026-12-31 ("So bauen, für v16"), with the drawing `docs/drawings/release16/buttons.png`. Goes onto `main` after the updater.

- [x] **app-shell-310 to 314**: the shared button, every place, the words, and the test that no screen builds a button of its own.
- [x] On the phone: the two steps of the spec (2027-01-01).
- [x] **app-shell-315**: what the phone showed: the distance and order of two long names, the colour of the tempo's offer, a row's button in large letters.
- [x] On the phone: the mended places (2027-01-01).
- [x] **app-shell-316**: a held text button shows its ground (the phone showed no change at all). Checked by a test, not on the phone.

Left for later, not caused by the buttons: in the largest letters the titles "Songtext-Modelle" and "Rückgängig-Daten" of two dialogs, and "Titelnummer" and
"Fehlt" beside the mark "Lücke", are broken in the middle of the word.

| Risk | What is done about it |
|---|---|
| Android asks although it need not | rule 8, and rule 6 so that it asks once |
| A new release breaks the updater itself | the next one must be installed by hand; phone step 1 before every release that changes `update/` |
| Conflicts with 15.0 (strings, `MainActivity`, `TiggidyApp`) | `main` is merged in after 15.0, before the review by the owner |

## The app opens at once (`SPEC-quick-open.md`)

Reported by the owner on 2027-01-01. For 16.0 if it is ready in time, else for 16.1. Built in a cloud container without the Android SDK: CI is the check. Order: the
spec, the tests seen red, the code.

- [x] **app-shell-360**: the list's place until the songs are there (rules 1 to 3). Accept: title and bar stand where the list has them; no record on a quick start, and one that stands still on a slow one.
- [x] **pipeline-62**: the timing and the hearing stood back (rule 4); taken out again before the release, because a song then took about twice as long on the phone.
- [x] On the phone: measured on the Pixel 6 with short lists; a large list is open (the spec's last section).

## The release

- [x] **app-shell-326**: a full phone is a full phone whatever Android's installer calls it, so the next day tries again (found in the review). Test first.
- [x] **app-shell-327**: an answer of Android's names its version, and one about an older version than the one found changes nothing (found in the review). Test first.
- [x] **app-shell-328**: the release number 16.0, the news in eleven languages, the notes as a draft, the README, the version's badge (its "6" put in from the badge of release 6, scaled; the coverage is
  that of release 12.0).
- [x] The tests of 326 to 328 were pushed alone first (6667f43): ten of 5,961 red, those and no others. Seven for the entry or the texts that were missing, one each for the full phone, the older version
  and the version an answer names (CI, 2027-01-01).
- [x] The title, the owner's choice (2027-01-01): "The last update by hand" / "Das letzte Update von Hand".
- [x] His yes to the notes' first paragraph (2027-01-01, "absatz passt").
- [x] Versions (ADR 0003, 2027-01-01): nothing updated.
- [x] A review of the code since 15.0 with the buttons (17c6276) by a fresh context (2027-01-01, read and not run): no crash, no loss of data, no wrong installation, nothing that holds the release up.
  Mended: app-shell-326 and 327.
- [ ] Found there and left for later: "Install now" can be followed by the next write of a run (the song is put back at the next start); "Install now" says it waits for internet while it waits for
  the daily job's download; a later release with a higher `minSdk` would be said not to belong to the app (suspected).
- [x] A review of the documents by a fresh context (2027-01-01): 14 findings, mended here.
- [x] The buttons (pull request 56) on `main` (5abea32f), and `main` taken into this branch.
- [x] The studio view that stands still (pull request 62, e3795082) and the app that opens at once (pull request 59, f317fb29) on `main`, and `main` taken into this branch. Both were read before.
- [x] What the phone showed before the release: timing a song took 11:13 instead of 5:03 minutes with the background priority of pull request 59. Pull request 63 (5f63a243) takes it out; on `main`, and
  `main` taken into this branch.
- [x] The usage of 2027-01-01 recorded, up to the afternoon, and the figure on "About" counted up to that day.
- [x] On the phone (Pixel 6, 2027-01-01, debug builds as a second app; the later part with 8521c3e0 without the background priority, the code of pull request 63): the update from 15.0 kept settings and songs and
  showed "What is new" once; app-shell-334 and 335; the first run right after the permission (app-shell-325), up to the installation; the buttons; the studio view; the quick start. No crash.
- [ ] Found there and left for later: at twice the font size the question "Songtext-Modelle löschen?" breaks inside the word; with the card "Updates by themselves?" on top, the card of a song being timed
  comes up below it and the two change places (about 0.07 s); much empty room in the studio view's card when a song has one step or none.
- [ ] The day in `NEWS_ENTRIES` is the day it is published (now 2027-01-01).
- [ ] After the owner published it: the merged branches.
