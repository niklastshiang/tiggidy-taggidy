# Plan: Release 16.1

Asked for by the owner on 2027-01-01 ("vielleicht ein Update für 16.1"). Built on the branch of the buttons (pull request 56, which holds the updater, pull request 52);
onto `main` after 16.0; `main` with 16.0 (75c8e73) is merged in. Task numbers from 340 on: 330 to 333 belong to "Did you know?" (pull request 53).

## A new version says what it brings (`SPEC-update-sheet.md`, ADR 0016)

Order: the spec, the tests seen red, the code.

- [x] **app-shell-340**: the news file: `scripts/release.py news`, the release workflow, `ReleaseNews`. Accept: every row of the source table has a test; Kotlin reads the file Python writes.
- [x] **app-shell-341**: download and install as two steps, cancel, skip, shown once. Accept: every row of the state table has a test.
- [x] **app-shell-342**: the sheet with its picture and the page of all changes. Accept: as drawn; every state has its words; still without animations.
- [x] **app-shell-343**: the news window with a tab per version, the overview in the settings.
- [x] **app-shell-344**: the texts in eleven languages.
- [x] **app-shell-345**: the sheet shows the daily run's download while the owner's job waits for it (known in release 16.0).
- [x] **app-shell-346**: what the phone showed of the sheet: the record fills from its own rim on, the sheet keeps its height, nothing wrong is said in the first moment.
- [x] **app-shell-347**: a tab cut off at the edge comes into view whole when it is tapped (seen on the phone with the largest letters).
- [x] Checkpoint: a review of the code and its security, the pull request green.
- [x] On the phone (Pixel 6, 2027-01-02): see the spec.

| Risk | What is done about it |
|---|---|
| The release workflow changes | its trial on the pull request signs and checks the APK as before; writing the news and attaching them first runs with the tag of 16.1, so the draft is checked for both files |
| The sheet closes itself when its height changes | a test walks through every state of the open sheet |
| 16.0 changes after its phone test | its branch is merged in before the review |

## The Wrap-Up is announced a week before (`SPEC-wrap-up.md`, rule 13)

Asked for by the owner on 2027-01-02: "Die Info zum Wrap-Up sollte maximal eine Woche vorher kommen".

- [x] **app-shell-370**: no card in the log before 14 June; the news of release 15.0 no longer sends anybody to it. Accept: 13 June nothing, 14 June the card, 5 July still, 6 July nothing; eleven languages.
- [x] With the release: the README ("The log has an interim result until then") and, if it is worth a point, "What is new".
- [ ] Step 1 of the spec was **not tried on a phone**: it needs the clock on 13 and 14 June, and the clock of the shared test phone must not be moved (2027-01-02). `WrapSpanTest` and `WrapUpControllerTest` hold both days.

## Why songs are queued again (`SPEC-why-again.md`)

Confirmed by the owner on 2027-01-01 ("Beides bauen"). Built in a cloud container without the Android SDK: CI is the check. Order: the spec, the tests seen red, the code.

- [x] **library-101**: songs the job can do nothing for stay out of the queue (rules 1, 2). Accept: a second run over them counts nothing; each way back of the table brings them back.
- [x] **library-102**: the run says why its songs are in it (rules 3, 5). Accept: one reason per song, read once per stretch; a failed read stops nothing.
- [x] **app-shell-350**: the reasons on the card, in its view and in the notification, in eleven languages (rule 4). Accept: nothing is cut in any language, with large letters too.
- [x] On the phone: the two steps of the spec; the steps in full are in PR 60. Done on 2027-01-02 on the Pixel 6.
- [x] **library-103**: the notification makes up for a value it held back (`SPEC-status.md`, review fix F13; found in the phone test of 2027-01-02). Accept: the last value inside a second is posted when the second is over; nothing is posted after the run.

| Risk | What is done about it |
|---|---|
| A song that is kept out never comes back | the table of the ways back, with tests; other work queues it as before |
| A translation reads oddly | nobody who grew up with the nine younger languages has read them; corrections come as issues |

## The release

- [x] **app-shell-380**: the release number 16.1, the news in eleven languages, the notes in English and German, the README, the version's badge (its second "1" is the first one, moved).
- [x] The tests of 380 were pushed alone first (40b1413) and seven of 6,055 were red for want of the entry and its texts, those and no others (CI, 2027-01-02).
- [x] The title, the owner's choice (2027-01-02): "Now with liner notes" / "Jetzt mit Booklet".
- [x] His yes to the notes' first paragraph (2027-01-02, "Prima").
- [x] Versions (ADR 0003, 2027-01-02): nothing updated.
- [x] A review of the code since 16.0 with pull request 65, by a fresh context (read, not run): nothing that holds the release up.
- [ ] Found there and left for later: `ready` can be set by the download of an older version after a newer one was found (`UpdateRun.bring`; "Install" then downloads the newer one, every check
  runs); the sheet does not come back when a download ends while it closes (`UpdateController`); suspected, a sheet that closes and opens within one frame could stay invisible and take the taps (`Sheet.kt`).
- [x] A review of the documents by a fresh context: 16 findings, mended here.
- [x] Pull request 65 (library-103, 9333c2c9) on `main`, and `main` taken into this branch.
- [ ] On the phone with the signed draft: a run in which a few songs end at once and a long one follows; the unfolded notification shows the card's number after about a second.
- [x] The usage of 2027-01-02 recorded, up to the afternoon, and the figure on "About" brought up to it.
- [ ] The draft holds the APK and `news-16.1.json`.
- [ ] After the owner published it: the merged branches.
