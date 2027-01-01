# Plan: Release 16.0

Asked for by the owner on 2026-12-31 while release 15.0 was built; it goes onto `main` after 15.0. The tasks of the updater are app-shell-320 to 324: 300 to 303 belong to the review of the whole repository, 310 to 314 to the buttons (`SPEC-buttons.md`).

## The app updates itself (`SPEC-auto-update.md`, ADR 0015)

Order: the spec, the tests seen red, the code. What stands below needs what stands above it.

- [x] **app-shell-320**: GitHub's answer is read and distrusted: `readRelease`, `UpdateLook`, `UpdateStore`. Accept: every row of the spec's first source table and every check of `readRelease` has a test.
- [x] **app-shell-321**: download, check, hand over: `UpdateRun`, `apkFault`, `PlatformInstaller`, `InstallAnswer`. Accept: nothing reaches the installer that fails one check; the gate of rule 3 and 5; rule 6.
- [x] **app-shell-322**: the daily job, "Install now", the start of the process, and the build switch with the overlay manifest. Accept: only the owner's tap starts or ends the job; the store's build has no permission, receiver or job.
- [x] Checkpoint: the core of it green in CI.
- [x] **app-shell-323**: the page "About", the settings' search, the card above the songs, in eleven languages. Accept: as drawn; every state of the spec has its text.
- [x] **app-shell-324**: `scripts/release.py` and `scripts/emulator.sh` check the permissions of the two builds; the README.
- [x] Checkpoint: a review of the code and of the security, the pull request green.
- [ ] On the phone: the five steps of the spec.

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
