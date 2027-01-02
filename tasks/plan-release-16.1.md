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
- [x] Checkpoint: a review of the code and its security, the pull request green.
- [ ] On the phone: the three steps of the spec.

| Risk | What is done about it |
|---|---|
| The release workflow changes | its trial on the pull request runs the new step as well |
| The sheet closes itself when its height changes | a test walks through every state of the open sheet |
| 16.0 changes after its phone test | its branch is merged in before the review |
