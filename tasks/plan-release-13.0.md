# Implementation Plan: release 13.0

Seven parts, each built and green on its own (#21, #27, #28, #32, #33, #34, #35), brought together on one branch on top of release 12.1 (#36) on 2026-12-30.
Nothing of it goes to `main` before release 12.1 and the owner's yes. The parts were numbered side by side; four numbers were given twice and are new here
(library-93, app-shell-198, app-shell-199, app-shell-201).

## Work without Wi-Fi (`SPEC-work-offline.md`)

- [x] **pipeline-55**: the requests ask whether they may use the network; a song whose request waited (rules 2, 3, 5).
- [x] **library-92**: the runs wait for no network, the state `WAITING_FOR_NETWORK`, the run for the lookups, the jobs of an older version (rules 1, 3, 4, 8).
- [x] **app-shell-189**: the second switch with the backup, the status card and the details, the texts in eleven languages (rules 6, 7).

## A look into the studio (`SPEC-studio-view.md`)

- [x] **pipeline-56**: the job and its steps tell which song is in hand and what is done for it (rules 3, 5).
- [x] **app-shell-190**: the card opens the view; what it reads; the sheet; the texts in eleven languages (rules 1, 2, 4 to 7).

Builds on the work without Wi-Fi.

## Pulling the songs down starts the work (`SPEC-pull-to-start.md`)

- [x] **app-shell-196**: the pull, when it asks first, the look for new songs, tests (rules 1 to 7).

## A tap on a notification opens the app (`SPEC-app-shell.md`, "A tap on a notification opens the app")

- [x] **app-shell-197**: the two notifications of running work and the model notice get a tap, with tests seen red in CI first.

## The models on mobile data too (`SPEC-models-mobile.md`)

- [x] **models-52**: the network by the owner's switch, a queued download follows it, a running one stops when it may not go on (rules 3 to 5, 7).
- [x] **app-shell-201**: the switch in the settings, their search and the setup, the texts in eleven languages, the backup (rules 1, 2, 6, 8).

## A folder counts with everything in it (`SPEC-folders.md`, drawing `docs/drawings/release13/folders.png`)

Confirmed by the owner on 2026-12-30, with both ways ("Ja, mit beiden Richtungen").

- [x] **library-93**: folders taken in inside a left-out one, the nearest decision wins (rules 1 to 6); the backup (12, 13).
- [x] **app-shell-198**: the page "Folders" with two switches, the exceptions and the sheets, in eleven languages (rules 7 to 11).

## A song's standing at a glance (`SPEC-song-status.md`, drawings `docs/drawings/release13/`)

- [x] **app-shell-199**: the state "not measured yet" in the bar's view, the list, the song view and the songs that are there twice (rules 4 to 8).
- [x] **app-shell-191**: the mark instead of "Meets the bar" in rows, headers and the song view (rules 1 to 3); the texts in eleven languages.

## What the marks mean, from the bottom edge (`SPEC-app-shell.md`, "What the marks mean")

Asked for by the owner on 2026-12-30, for release 13 ("lieber 13").

- [x] **app-shell-221**: the explanation of the marks is a sheet like the news instead of a narrow window; the texts are unchanged.
- [x] Phone, 2026-12-30: opened from a row and from a song, both swipes, Back, a tap above it, the largest font, dark mode.

## The parts together

- [x] **app-shell-200**: the parts merged; with only "Automatic lookups may use mobile data" on, the switch above it said that lookups wait for a network
      without a data limit, which was not true; it says that mobile data are allowed anyway now, in eleven languages (`SPEC-work-offline.md` 6).
- [x] CI is green on the joined branch: the tests, the build and the emulator journeys (8b0e971b, 2026-12-30).
- [x] Phone, first round (Pixel 9 Pro XL, Android 17, 2026-12-30, 05b7c2f4 as an app of its own, no charger): the folders, the pull, the studio, the marks, the models'
      switch, songs without an unmetered network, the taps on notifications, dark mode and the largest font. The 2,847 audio files in `Music` and `Download` had
      the same path, size and time afterwards; the owner's own app stayed as it was.
- [x] **app-shell-203**: the five faults of that round: the setup's button cut "Herunterladen" at the largest font; a stopped model download still said
      "Downloading" (`SPEC-models-mobile.md` 6); "Nothing changed" at a song with waiting suggestions (`SPEC-studio-view.md` 5); the studio's two lines about the
      lookups contradicted each other (`SPEC-work-offline.md` 7); the setup's step for part 1 of writing called part 2 "the next step", which it is not. Built with
      tests and seen on the phone in the second round, except the studio's two lines at the same time (each was seen alone).
- [ ] Seen there and left: the track number's word breaks at the largest font; the page "Lyrics" moves when a download starts; the icons of the status bar were
      white on light once, after font size and theme were changed together (cause unknown, gone after opening the app again).
- [x] Phone, second round (the same phone and day, 8cdd8728 and d00c6f9e at the charger): BPM, mood, loudness, quality, grey to tick, the steps in the studio, the mended
      places, "What the marks mean", "About". Seven songs in `Music` were written meanwhile, very probably by the owner's own app, which was at work: the test
      app had `Music` left out and its log was empty.
- [x] **app-shell-204**: the card said "MusicBrainz genres hat nicht geantwortet"; it and a song's own lookup say the service's name in the app's language
      now (`SPEC-status.md`, F14). Not seen on the phone again.
- [x] **app-shell-205**: the review of the code before the release (2026-12-30), each with tests: one host that cannot be found no longer holds up the other services and songs; an owner's
      run for the lookups does not come back on battery every 15 minutes; the network rule is asked before every request of a lookup (`SPEC-work-offline.md` 2, 4); a song that also
      has work for the charger is counted there (7); a folder named in place of a missing one after a restore is left out with what was taken in inside it. The documents were
      compared with the code the same day.
- [x] Phone, third round (Pixel 6, 2026-12-30, cc3d13f1 over 12.1): the update, flight mode, a Wi-Fi marked as one with a data limit (no SIM in it), the studio's two lines at the same
      time, TalkBack on the status card and a finished song. No fault; the 332 files in `Music` and `Download` unchanged. Left: TalkBack says "Zum Was die Markierungen bedeuten doppeltippen",
      which lacks a verb.
- [x] Released on 2026-12-30 (v13.0 on 135b4bf0), tried by the owner on his phone before.
- [ ] Phone, still open: real mobile data, one service alone out of reach, TalkBack in the studio's steps. The steps are at the end of each spec (`SPEC-song-status.md`, `SPEC-models-mobile.md`, `SPEC-folders.md`, `SPEC-pull-to-start.md`,
      `SPEC-work-offline.md`, `SPEC-studio-view.md`, `SPEC-app-shell.md` for the notifications), with the owner's agreement.
- [x] **app-shell-202**: the release number 13.0, the news in eleven languages, the notes as a draft, the README. The catcher is the owner's choice (2026-12-30).
- [x] The owner's yes to the notes' first paragraph ("Passt", 2026-12-30).
- [x] The versions (ADR 0003) and the lessons, 2026-12-30.
- [x] The version's badge (its "3" put in from the badge "GPL-3.0", because the service that draws them cannot be reached from the cloud; the coverage is that of release 12.0); the figure on "About" is counted up to 2026-12-30.

Built in cloud containers without the Android SDK: CI is the check of every commit.
