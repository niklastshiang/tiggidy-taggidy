# Spec: app-shell — V1

Status: approved by the owner on 2026-12-02 (decisions 1–9: option a). Built and checked on the Pixel 6 (2026-12-02 and 2026-12-03; `tasks/todo.md`). Criterion 3 (the first scan of 724 songs) is open.
Intent: `docs/intent/app-shell.md` (confirmed by the owner on 2026-12-02).

Module `app-shell` from `CAPABILITY-MAP.md`. Kotlin, Jetpack Compose with Material 3 Expressive,
in `app/`. Depends on `pipeline` and, through it, on `library`, `tags` and `models`; from V1 also
on `quality` (thresholds part, `CAPABILITY-MAP.md`, 2026-12-02). Decisions about a song (does it
meet the bar, what is its quality) are made in Rust by `tags` and `quality`; `app-shell` gathers,
stores and draws them.

## Objective

`app-shell` is what the owner sees. After a guided first setup, it shows every song in `Music/`
and `Download/` against the owner's bar: new songs on top, grouped by calendar week, the songs that
were there at the setup below them, foldable into one line. A song opens to its cover, its tags and
a quality traffic light. The settings say what belongs to the bar, and what the user drops is
neither counted nor worked on. The actions in V1 are "Work on songs now" (owner, 2026-12-02) and "Retry" for a song with nothing found or a
failure; later came undo (SPEC-undo) and the cover chosen by hand (SPEC-cover 12 to 14), and with release 4 the
explicit mark (SPEC-explicit), the BPM's ×2, ÷2 and "Use" (SPEC-tempo 5, 6) and the lyrics' clean-up
(SPEC-lyrics-cleanup).

The user opens the app to check, not to work: the work happens in the background (`library`'s job,
`pipeline`'s service). Success is that the owner, after a fresh setup on the Pixel 6, sees their
724 songs with their bar, and that a new download appears in the current week and gets its lyrics
without a tap.

## Screens

**One activity, once** (fix F24, 2026-12-28): `MainActivity` is `singleTop`. Without it a start whose intent differs from the first one of the task (the installer's "Open", then the launcher; a start by command) put a second activity on the first, each with its own list, and all of them rebuilt the list at every signal: measured on an emulator with 735 songs, the list came after 0.4 s with one activity and after 3 to 12 s with two to five (release 7 the same way, 2 to 8 s). A start now reaches `onNewIntent` of the activity that is there. Test: `MainActivityTest.aStartWithAnotherIntentReachesTheActivityThatIsThere`.

### First start (setup)

A guided setup, one step per screen, each with one sentence on what it is for and a button that
opens the dialog or the system page (`library`'s `PermissionState` and intents, SPEC-library
"Setup"):

1. `READ_MEDIA_AUDIO`; 2. `ACCESS_MEDIA_LOCATION` (the text says that Android asks for "Photos and
videos" here, library-5 on the phone, and to choose "Allow all" there: the dialog also offers
limited access, which is not tested with this app; owner, 2026-12-03); 3. `MANAGE_MEDIA` (on GrapheneOS its own dialog comes
first); 4. `POST_NOTIFICATIONS`; 5. on GrapheneOS only: the Network permission, and the hint that
Storage Scopes does not work with this app; 6. the battery setting "Unrestricted" (SPEC-pipeline
decision 1); 7. the consent to the model download, with its size (382 MB; only what is missing after an update, `SPEC-lyrics-speed.md` 16) and "only on a network without a data
limit (usually Wi-Fi)" (SPEC-models; owner, 2026-12-03: the job asks for an unmetered network,
which leaves out a metered Wi-Fi and would take unmetered mobile data, so the texts say that and
no longer "Wi-Fi only"; the button reads "Download", the waiting state "Waiting for a network
without a data limit"); 8. since release 5, the consent to the genre and mood models, with their size and
their own licences (SPEC-genre-mood 10, `SetupStep.GENRE_MOOD_MODELS`).

- **Since release 12 (app-shell-163):** before the steps the setup asks "Been here before?": open a backup or begin without (`SPEC-backup.md` 18). After a restore the bar step, and the mode step when the backup holds a mode, are left out.
- **Since release 7 (app-shell-76):** a step "Shall I just do it, or ask first?" (`SetupStep.WRITE_MODE`) sits between 2 (`ACCESS_MEDIA_LOCATION`) and 3 (`MANAGE_MEDIA`), so the setup has 9 steps (8 on a phone without GrapheneOS's Network step, as before). "Just do it" is preselected; nothing is stored until "Continue"; the step has no "Skip". Titles of the two permission steps read "Allow writing, part 1/2". An installation that updates from release 6 sees none of this and stays automatic (see SPEC-suggestions, app-shell-76).
- A step can be skipped (except the mode step). A skipped or later revoked requirement shows as a notice at the top of
  the list, with the button that fixes it; nothing blocks the list. Since release 8 (library-37b) the notifications step is
  the one requirement that does not pause the app: with notifications off the app works and its notice says only that it
  cannot tell what it is doing (`Requirement.blocksRuns`; `SPEC-status.md` F4).
- After two refusals Android no longer shows a runtime dialog (library-5): the button then opens
  the app's settings page.
- Every step re-reads its state when the app returns to it (as the debug setup screen does).
- The model download is followed while it runs (found on the phone, 2026-12-02: the step said
  "Waiting for Wi-Fi" during and after a download of 33 s, until the app was left and opened
  again): from the consent until the models are ready, the step reads the state again every
  second and says "Waiting for a network without a data limit" only while no byte has arrived, "Downloading: 120 MB of 382 MB"
  while they arrive, a failure with its reason, and "Downloaded" with "Continue" at the end. The
  list's notice and the settings' model rows follow the download the same way.
- After the last step the app reads every in-scope song once (see "The index") with visible
  progress ("Reading songs: 312 of 724") and then shows the list.

### The list

The search, "By time / A–Z", the bar of letters and the weeks that fold are in SPEC-long-list.

- **Top:** notices (missing requirements, "models not downloaded"), then, while `pipeline`'s
  service runs, a progress card with the song's title, "<n> of <m>" and Cancel (decision 6;
  its look and texts since release 2: SPEC-expressive-look 9 and 23).
  The title is the song's as the index knows it; the file's name without its ending only when
  the index knows none (owner, 2026-12-04: the card named the file while the row below it named
  the song). The service's notification says "Aligning lyrics: <title> (<n> of <m>)".
  A notice or the progress card that comes while the list is open at its top is seen without
  scrolling (found on the phone before release 1, 2026-12-03: the card came in above the first
  row; the list now goes to its start when the part above the songs grows while it stands at
  its top).
- **New songs:** songs added after the first scan, newest first, in groups by calendar week (ISO
  weeks, Monday first; "This week", "Last week", then "Week 47 · 2026"). The setting can switch
  the grouping to days ("Today", "Yesterday", then the date) or months ("December 2026"). The
  date is the song's `DATE_ADDED` in the media index.
- **Existing songs:** the songs found by the first scan, one group below the new ones. Folded, it
  is one line: "<n> songs · <k> meet the bar · most common gap: <item>"; a tap unfolds it. Unfolded,
  it is sorted like the new songs. The folded state is kept across starts.
- **Start now** ("Work on songs now" up to release 13; the name and the dialog's short lines are in `SPEC-start-now.md`; owner, 2026-12-02): a button in the list's top bar (since release 9 beside the bar at the bottom; since release 13 pulling the
  songs down does the same and asks only where it costs battery, `SPEC-pull-to-start.md`). The button asks first, in a
  dialog that says what happens and what it costs (how many songs wait, and only when some do, about 5 minutes of
  work per song (about 10 before release 10; the 12 minutes for a 4-minute song of SPEC-pipeline are what was measured), and without the charger that it uses battery); after "Start" it runs the job's
  work at once (new songs found, lyrics looked up, unplugged too: owner, 2026-12-02) and then aligns the waiting songs in
  `pipeline`'s service whether the phone is plugged in or not (SPEC-pipeline, "The service's
  loop"). It ends when no song waits, on Cancel (the progress card, the notification), or when
  the battery falls to 20 % while unplugged (confirmed by the owner, 2026-12-02: with hundreds
  of existing songs waiting an unattended run would otherwise drain the phone). When it
  stops for the battery, a notice says so and how many songs still wait. The dialog also names
  what is missing for alignment (the battery setting "Unrestricted", the models, lyrics dropped
  from the bar), so the user knows what "Start" will and will not do (owner, 2026-12-02). Since release 7
  (owner, 2026-12-15) it also says that the quality check, and the BPM when they are on the bar, run only while
  the phone charges (one line for both, a line for the quality alone when the BPM is off the bar), and, when the
  charge is at 20 % or under and the phone is not charging (read when the dialog opens), that the app then only
  looks for new songs and fetches and aligns nothing, instead of the line about where the run stops. (Since release 14 the dialog
  says only what matters at that moment: `SPEC-start-now.md` 2 to 4.)
- **A row:** title (else the file name), artist, a small cover (decision 9), and one mark per item
  of the bar: met, missing, or missing and greyed when no module of this version can fill it yet
  (since release 4: subgenre, mood and quality; since release 5 only quality, `fillable_items`). The row's lyrics state also shows "waiting for alignment", "nothing
  found (asked again on <date>)" and "failed".
- **What the marks mean** (owner, 2026-12-02: the strip is not self-explaining): a tap on a
  row's strip and its line opens a sheet with every chosen item of the bar and its state for
  this song, and the legend of the marks (met; missing, the app fills it; missing, the app tried and cannot add it for
  this file; declined; low quality; damaged: SPEC-standings F16 and F17). The rest of the row opens the song as before; the song view's
  strip opens the same sheet. Since release 13 it is a sheet from the bottom edge like the news after an
  update (owner, 2026-12-30: the narrow window looked odd): half of it at first, all of it after a swipe up,
  gone after a swipe down, the button "Close", Back or a tap above it (`TiggidySheet`, SPEC-whats-new, *The
  sheet*). The button stays below what scrolls.
- **Filter:** "Only songs that miss something" (off by default).

### A song

As built for V1; since release 4 the lyrics card stands above the tags and has the clean-up
(SPEC-lyrics-cleanup), and the tags have the switch "Explicit" (SPEC-explicit) and the BPM's buttons
(SPEC-tempo).

Top to bottom: the cover, as large as the width allows; the tags (title, artist, album, album
artist, year, track number, genre, mood, BPM, and the lyrics state with the synced lines in a part
that unfolds); the song's quality: one card tinted softly in the light's colour (green, yellow,
red; owner, 2026-12-02: the whole box instead of a traffic-light symbol, not aggressive), with the
word in that colour and one line ("Top · FLAC 16 bit / 44.1 kHz", "Low · MP3 128 kbps";
the green word is "Top" in both languages since 2026-12-05, owner: "Gut" sounded as if there
were room above it, and green is the highest light),
unfolding to the details (format, codec, bitrate, sample rate, bit depth,
channels, duration, file size, path) and, below the card's lines, what the deep check found, one line per finding (SPEC-quality-check
rules 2, 3 and 7; "Damage and fake quality: not checked yet (happens at the charger)." until it ran; app-shell-65; after release 12 the card is grey until then, `SPEC-song-status.md` 7). A
missing item of the bar is marked as in the list. ("Retry" is called "Start over" since release 8 and sits in the song view's menu, no longer in the lyrics card; it is offered by `RememberedMisses`, SPEC-standings 22 and 23; the rule that follows is the older one, which the new read widens.) "Retry" shows for a song whose lyrics state is
"nothing found" or "failed", and, its lyrics in place or not, for one that was not recognised or
that was taken back (2026-12-08: SPEC-identify and SPEC-undo promise it, and a song with lyrics
had no button).

### Settings

The section AcoustID is in SPEC-identify ("app-shell"), "Clean up lyrics" in SPEC-lyrics-cleanup.

- **The bar:** a switch per item (title, artist, album, year, track number, cover, subgenre, mood,
  BPM, synced lyrics, quality if decision 2 makes it an item); all on by default. Since release 10 also the album artist, the disc number and the
  loudness, off by default (SPEC-more-tags 1, 2).
- **Cover quality** (owner, 2026-12-02; three steps since 2026-12-03): how large a cover must be
  to meet the bar: 500 × 500 ("schon okay"), 800 × 800 ("ganz nett", the default) or 1000 × 1000
  ("riesig") since release 10 (owner, 2026-12-28, `SPEC-cover-steps.md`; before 500, 600 and 800).
  Below it, since release 10, the switch "Make large covers smaller" (off at first) with the longer side: 1200, 1500 or 2000 px (`SPEC-cover-steps.md` 6).
  A chosen step keeps its name and gets the new size; a stored "sharp" or "epic" reads as "riesig". The names
  are the owner's German ones, the English ones a first wording ("okay", "quite nice", "huge").
  Three connected buttons in one row; name and size are not cut on the Pixel 6 (412 dp wide). The
  shorter side counts, the sides still differ by at most 2 % (SPEC-tags-bar). Until now the
  rule was a fixed 1000 px (as of 2026-12-02).
- **Check lyrics from LRCLIB on the phone** (owner, 2026-12-02; off by default): a switch with
  the line "about 5 minutes per song, while charging or with Work on songs now" (SPEC-pipeline, "Checking LRCLIB's
  synced lyrics on the phone").
- **Work: the choice "Just do it" / "Ask first"** (release 7, app-shell-76): a real radio group at the top of the section "Work" showing the present mode; switching back to "Just do it" with suggestions waiting asks first (SPEC-suggestions, app-shell-76).
- **Grouping of new songs:** week (default), day, month.
- **Text thickness** (owner, 2026-12-30): light, medium (default), bold (`SPEC-rounder-font.md` 5).
- **Also work on existing songs:** on by default (the `library` delta below).
- **Check interval:** 15 min, 1 h, 4 h, 12 h, 1 day or 1 week (SPEC-library; moves here from
  the debug screen; owner, 2026-12-02: up to once a week, fewer steps).
- **Colours** (owner, 2026-12-02, changed the same day: "Ich mochte die Einstellung von der
  Farbe vorher mehr"): three choices in one control: the original style (the app's violet
  scheme, the default), the system's Material You colours, or an own colour. The own colour is
  picked on a hue slider that moves in fixed blocks, not freely (owner: "feste Blöcke von
  Farben"): twelve hues around the colour circle (OKLCH hue 15.5 + 30 × i, so the app's violet,
  285.5, is one of them), each block shown in its colour. The scheme for
  a block, light and dark, is derived in the app from the violet scheme by rotating the hue in
  OKLCH and then holding every text role to a contrast of 4.5:1, the method the six given
  colours of the first version were prepared with; no library. The six given colours (blue,
  teal, green, orange, graphite) are gone; a stored one becomes the own colour's nearest block.
  The quality tints and the notice's amber stay as they are in all of them.
- **Models:** a row per model (the aligner, the vocal separation) with its state and size and
  "Download" (with the consent, which names the models' licences: "MMS: CC BY-NC 4.0,
  non-commercial. HTD_16k by KTibow: declared MIT, but published without a licence text. The licences of the models it learned from are
  unclear, possibly non-commercial."; owner, 2026-12-03, as ADR 0004 asks, and 2026-12-28; the setup's last step says the same); one button below them, "Delete models", asks first ("Delete the lyrics models? 382 MB are
  freed. Lyrics cannot be synchronised on the phone until they are downloaded again.", Delete or
  Cancel; "Delete" in the error colour, as the button that opens the dialog: owner, 2026-12-03) and then deletes all of them and takes the consent back, so the rows read "Not
  downloaded" with "Download" and nothing is followed or fetched until the user asks again
  (owner, 2026-12-03)
  (owner, 2026-12-02: one button, since the alignment needs both). Since release 5 a second section, "Genre and
  mood models", with the same rows, its own consent (size, source, licences) and its own "Delete"; deleting one
  group leaves the other's files and consent (SPEC-genre-mood 10, models-6).
- **Setup:** the list of requirements with their state, to fix one later.
- **About: Licences** (owner, 2026-12-07, drawn in `docs/drawings/release3/licences/`): the last
  section has one row, "Licences" ("The app, its libraries and the models"), which opens a
  screen of its own:
  - **This app:** "GPL-3.0-or-later" with the copyright; a tap shows the text of `LICENSE`.
  - **Lyrics models:** the two models and their licences, as the consent names them (ADR 0004); since
    release 5 a section for the genre and mood models (SPEC-genre-mood).
  - **Ported code** (release 6): code taken from another project and ported is listed among the libraries
    with what was taken in place of a version ("Mornye: the spectral cutoff estimator, ported to Rust ·
    LGPL-3.0"), with its licence texts (SPEC-quality-check decision 1; `scripts/licences.py`, `PORTED`).
  - **Libraries:** everything built into the app, from A to Z, with version and licence; a tap
    shows the project's page as a link and the full licence text. A library under several
    licences to choose from is listed under the one the app takes (MIT first). The Rust crates
    are the ones `cargo tree` links for the phone; the Android libraries are the release build's,
    one row per group (`androidx.compose.ui`), since their parts share licence and version; and
    the Rust standard library. ONNX Runtime shows its third-party notices below its licence.
  - A library that publishes no licence text (`rusty-chromaprint`) says so and what it declares.
  - The texts are in the APK (`assets/licences/`), so the screen needs no network.
    `scripts/licences.py` writes them from the crates themselves and from `scripts/licences/`
    (the texts a package does not carry, each with its source); the checks run it with `--check`,
    so a library that is added, updated or removed without its text turns them red.

### Since release 8 (built on 2026-12-22 and 23; the settings and the list's top changed again, see release 9 below)

The rules are in the five delta specs; what follows says only where each piece sits in the screens and is checked against the code. Names changed with `docs/wording.md` (owner, 2026-12-22): "Synchronise now" is "Work on songs now", "Take back" is "Undo", "Retry" is "Start over"; the older paragraphs above carry the new names where they name a button.

- **The list's top.** One status card says what the app is doing and what it waits for, in thirteen states, with the counts "x of y songs done" for a run (`SPEC-status.md`; `shell/status/StatusCard.kt`, `StatusSlot`). It is hidden when nothing is left (state 10) and before it has been read; the timing and listening states keep the old progress card with its Cancel inside the slot; the amber notice for songs without write access (`GrantsLeftNotice`) shows only where no card is wired (`ListScreen`). The suggestions card of the manual mode says both numbers where they differ: "12 songs have suggestions: 9 can be accepted at once", and how many only differ (`list_sugg_title_both`, `list_sugg_differs`; the counts are `ListState.suggestionSongs` and `writableSongs`, the same that the question of "Accept all" writes by); the notification keeps its one number (`list_sugg_title`).
- **The row and the strip.** The strip has seven marks (the seventh, a quality that is **not measured yet**, is a thin grey line: `SPEC-song-status.md` 5): met, missing and fillable, missing and not fillable, **declined** (two short halves; the song still meets the bar) and **low quality** (a gap that stays; the app cannot change it) and **damaged** (the same drawing and the same gap, with the words of a damaged file: "· file damaged"; `MarkState.DAMAGED`, `SPEC-standings.md` F16) (`MarkState`, `SPEC-standings.md` 1 to 5, 16 to 18). "Missing and not fillable" is also an item whose listening ended for this file without an answer (no tempo, nothing heard, cannot be heard): the mark follows what the app remembers (`SPEC-standings.md` 27a). The line under it takes a tail that is never cut: "· 1 declined", "· 2 more missing", "· low quality" (`RowNote`, `SPEC-standings.md` 26, 27).
- **What a screen reader says for the tap on the strip** is "Explain the marks" / "Markierungen erklären" (release 14): the sheet's title has no verb, and "double-tap to what the marks mean" is no sentence.
- **The legend** ("What the marks mean", `MarksSheet`) begins with one sentence that says what the bar is, and lists the seven marks.
- **The song view.** A card "Declined by you" lists each declined item with "Suggest it after all", which works at the next run (`SongDeclinedCard`, `TakeBack`, `SPEC-standings.md` 8 to 15). The undo card shows "before → after" for each item the app changed, where the change record exists; a change written by releases 2 to 7 says that what exactly changed was not kept (`SPEC-changes-shown.md` A). The menu ("More") has "Look for suggestions" and "Start over", which asks first, takes the song's claim and keeps the owner's noes (`SongRetry.startOver`, `SPEC-standings.md` D). The dialog of "Undo the last run" lists the run's songs (`SPEC-changes-shown.md` B); a failed model download says why and what to do (C).
- **The settings.** The cover has two switches, "Fill in missing covers" and "Improve existing covers"; the size buttons are off while the second one is off (`SPEC-says-what-it-does.md` D). The section "Work" has the switch "“Work on songs now” may use mobile data" (off by default, `SPEC-status.md` F6) and, as before, "Also work on existing songs". A section "What the app is doing" shows the details behind the card (`StatusDetailsSection`, `SPEC-status.md` 14). The sub-lines say what "Just do it" really changes (`SPEC-says-what-it-does.md` C).
- **The setup** has two changes (`SPEC-says-what-it-does.md` A, `SPEC-setup-bar.md`): the mode step carries the switch "Also work on existing songs" and a sentence that says how many songs are on the phone ("This takes many nights" from 100 songs), and a new step, `SetupStep.BAR`, with one row for each item of the bar, sits right after it, before `MANAGE_MEDIA`. The setup so has ten steps (nine without GrapheneOS's Network step). A phone that updates from release 6 or 7 with a finished setup sees neither change.
- **News after an update:** release 8's entry has five points (`SPEC-whats-new.md`); the window shows it only once the release number is raised to 8.

### Since release 9 (built on 2026-12-28 and tried on a Pixel 9 Pro XL the same day)

`SPEC-settings-tiles.md` has the rules. The settings are a page of twelve tiles (thirteen since release 12), each with a page of its own
(`SettingsPlace`, `SettingsTiles`, `SettingsPage`); a bar at the bottom leads to Songs, Suggestions, Log and Settings
(`PlacesBar`), so the list's top has no buttons for the settings and for "Work on songs now" any more: that one is
beside the bar. The filter "With suggestions" is the place Suggestions. The log (`LogScreen`) lists what the app changed, from
the undo steps. A song that is not recognised, or not for sure, has "Assign song" on that card (`SPEC-assign.md`), and the
song's menu has a third entry, "Leave out this song" (`SPEC-leave-out.md`). Since release 10 the bar's Songs has the number of
new songs the owner has not seen yet (`SPEC-new-songs-badge.md`).

## Rules (tested)

- **The bar for a song** is decided by `tags` in Rust from the song's facts and the chosen items
  (`tags` delta below); per item: met, missing, or missing and not addable for this file (SPEC-standings F17). A song meets the
  bar when every chosen item is met. Dropped items are left out of the count, the "most common
  gap" and the marks.
- **A dropped item is not worked on** (owner, 2026-12-02): with "synced lyrics" dropped, `pipeline`
  neither asks LRCLIB nor aligns, and its service does not start; songs already waiting keep their
  memory and continue when the item is switched on again. A service that already runs when the
  item is dropped finishes its loop (owner, 2026-12-02: whoever wants the running alignment
  stopped cancels it themselves, with Cancel on the progress card or the notification). In later versions the same holds for
  their items (no mood model with mood dropped).
- **Undo** (owner, 2026-12-03; SPEC-undo, 10 to 12): a song the app wrote shows a card "Undo"
  with the day of the write and "Undo change", which asks once; what became of it is said
  on the card. A song taken back reads "Taken back. The app leaves this song alone." on its
  lyrics card, not in the error colour, with Retry; with its lyrics in the file it reads their
  number of lines, in the normal colour too (only "Nothing found" and "Failed" are errors). The list's bar has "Undo the last run"
  (an icon, only while the last run has steps); its dialog names the number of songs, the result
  is one line above the songs, and a song taken back reads "Lyrics: taken back" in its row. The
  settings have a section "Undo": the room the undo data takes, or that there is none, and
  "Delete undo data" behind a dialog.
- **Retry** (since release 8 "Start over", in the song view's menu, behind a question that says what is lost; it takes the song's claim, keeps the owner's noes and writes nothing at the tap: SPEC-standings D) clears the song's memory in `pipeline` (nothing found, failed), `identify`, `cover`, `tempo`, `genre_mood` (release 5) and
  `quality`'s deep check, and drops the covers the swipe found (release 6, SPEC-quality-check 5, SPEC-cover 13), and queues it again in
  `library`'s queue (`requeue`, its place by origin as before: new songs before existing ones); it
  takes effect at the next run, which the button starts at once
  as a one-time job (the job's own rules still apply: plugged in for work, unmetered network for
  lookups). The row shows "queued" until then. "Queued" also shows on every song that waits in
  `library`'s queue and was never handled, not only after Retry (owner, 2026-12-02: for now).
- **New or existing:** a song is "existing" when the first scan found it, "new" otherwise; this is
  the origin `library`'s queue already keeps (`BACKLOG`, `NEW`). A song that changes (new stamp)
  keeps its group.
- **The index is refreshed** when a run of `library`'s job finds new or changed rows, after
  `pipeline` writes a song, and when the app comes to the front (rows whose stamp changed since
  they were read). Gone songs leave the index. When the app comes to the front while such a scan still
  runs, exactly one more follows it, however often that happened (fix F25, 2026-12-28, found by the
  emulator tests with 750 songs: a song that came meanwhile was missing until the next return). Only
  coming to the front asks for a scan; the rebuild after a scan does not. Test:
  `ListControllerTest.aSongThatCameWhileAScanRanIsInTheListAfterIt`.
- **The open screens follow a run** (owner, 2026-12-03; found on the phone: a new song that
  needed no alignment showed only after the app was left and opened again, and the song view
  kept "Queued for the next run" after the run was over). When a run of `library`'s job ends
  (the periodic one, the one a new file starts, "Work on songs now", Retry's) and when the
  alignment service finishes a song, the list and an open song view read their state again,
  without the app being left. One signal inside the app's process is enough; a run in a process
  without a screen has nobody to tell.
- **An empty list says why** (owner, 2026-12-03): while a requirement the reading needs is
  missing, nothing is read (SPEC-library), so a list without songs shows under the notices
  "Songs are read as soon as everything above is allowed." With every requirement met and still
  no song: "No songs in Music or Download yet." Since release 8 (library-37b) the notifications
  are not a requirement the reading needs (`Requirement.blocksRuns`): a list without songs and with only
  them off shows "No songs in Music or Download yet." (The sentence naming the blocking permissions is app-shell-131.)
  Since fix F23 (2026-12-28, seen on a Pixel 9 Pro XL: "No songs" for a minute with 734 songs on the phone) a list
  without songs whose index scan is going on shows "Reading your songs. The first time this can take a few minutes."
  (`EmptyReason.READING`); only a scan that has ended says that there are none.
- **Notifications and channels** (since release 7 the list is): `progress` ("Progress", the job's ongoing line, id 1), `notices` ("Notices", the pause notice id 2, the battery-setting notice id 3 (`Battery.kt`: "Settings → Apps → Tiggidy Taggidy → Battery: Unrestricted"), the model notice id 5, the low-battery notice id 6), `alignment` ("Alignment", the foreground service, id 4) and, new, `suggestions` ("Suggestions" / "Vorschläge", low importance, id 7): "n songs have suggestions" in the manual mode, at most one in 24 hours, never while the app is open, without a song name; a tap opens the list with the filter "With suggestions" on from wherever the app is (app-shell-77; the rules, who triggers it and how its number is kept true are in SPEC-suggestions, "As built") and `grants` ("Waiting for you" / "Wartet auf dich", low importance, id 8; `GrantNotice.kt`, `PlatformGrantNotifier`): "%1$d songs wait for you to open the app", posted only at the end of a run of the job or the service or when the app is left, never while the app is open, at most once in 24 hours and not again until the number has grown, without a song name; a tap opens the app, which takes the write grants (SPEC-write-grants, "As built in the third slice", point 4). `POST_NOTIFICATIONS` stays the one permission for all of them; without it, or with a channel switched off, the app shows nothing and breaks nothing.
- **A tap on a notification opens the app** (release 13, app-shell-197; owner, 2026-12-30): every notification of the app has a tap, also the two
  that show running work (ids 1 and 4) and the model notice (id 5), which had none. The tap brings the app to the front where it was left
  (`openApp`, the launcher's own intent); it starts, stops and cancels nothing by itself, and the two of running work stay until the work ends. Two
  taps go further on purpose: `suggestions` (id 7) opens the songs with suggestions, and the battery-setting notice (id 3) opens the system's page
  where the setting is made. Phone step: tap both notifications of running work, once with the app open on a song, once with it closed.
- **Texts:** in string resources, English and German (decision 7); the notification texts of
  `library` and `pipeline` move into the same resources.

## The index

A table in `QueueDatabase` (version 3, with an upgrade step from 2), one row per in-scope song,
keyed by URI and stamp: title, artist, album, album artist, year, track number, genre, mood, BPM,
the explicit mark (version 12), cover size (width, height) and whether a cover exists, the lyrics state from `tags` with the
lyric lines themselves (owner, 2026-12-02: the song view shows them without reading the file
again), the quality
facts and light from `quality`, `DATE_ADDED`, new or existing, and a small cover thumbnail file in
the app's cache (decision 9). Filled by reading each song once through `library.openForReading`
and one Rust call that returns tags, cover size and quality facts together (`tags` delta). The
lyrics state shown combines this row with `pipeline`'s memory.

- A row also keeps the version of the reading it came from (`INDEX_READ_VERSION`; owner,
  2026-12-02): when an update changes what reading the same file gives, the version is raised
  and every song is read once more, although no file changed. `QueueDatabase` version 4. Read version 4
  (2026-12-18, as built; owner not asked): the reader takes the year of an MP3's `ID3v2` tag before the
  `ID3v1` one (SPEC-tags), so an MP3 with both tags gives another year than before; its row, and the
  judging of a year difference over it (`TagDiffers`), would stay on the old year until the file changed. Read version 5
  (2026-12-18, owner, "3. ja"): a year of 0 is no year (SPEC-suggestions, review of identify-17 (8)), so a stored year of 0 is read again.
- The first scan runs while the app is open, with progress, and continues in `library`'s job if the
  app is left; it reads no audio data beyond what `lofty` needs for its properties. How long it
  takes for 724 songs is measured on the phone (success criterion 3); the emulator checks only the
  behaviour.

## Look

Material 3 Expressive from compose-material3 1.5.0 (stable since 2026-11-18, ADR 0002; read
again on 2026-12-02: 1.5.0 is the newest stable, 1.6.0-alpha01 the newest alpha). Only stable
APIs: `MaterialExpressiveTheme`, `MotionScheme`, `ButtonGroup`, the wavy progress indicators, the
flexible top app bars, `FloatingToolbar` (named as stable in the 1.5.0 notes; each is checked
against the API reference when it is first used). `LoadingIndicator` and `MaterialShapes` are still
experimental and are not used without the owner (Boundaries). Edge to edge with insets handled on
every screen (library-5 found the debug screens drawing under the status bar). Light and dark
follow the system. Back is the system's predictive back gesture, with the
previous screen showing behind the one that leaves (owner, 2026-12-02). The screens are drawn first and built only after the owner approved the
drawings (owner, 2026-11-29; how: decision 8).

## Changes in other modules

Written after the decisions below, each as its own document:

- **`tags`** (shipped; delta spec `SPEC-tags-bar.md`): `read_song_details(fd)` returns, besides
  today's `SongTags`, album artist, year (`ItemKey::Year`, else `RecordingDate`), track number,
  genre, mood (`ItemKey::Mood`), BPM (`IntegerBpm`, else `Bpm`), whether a front cover exists and
  its size (`PictureInformation`, PNG and JPEG; lofty 0.25.5, read on 2026-12-02), and the file's
  properties (`FileProperties`: duration, audio bitrate, sample rate, bit depth, channels);
  `read_cover(fd)` returns the cover's bytes for the song view and the thumbnail; `check_bar(facts,
  quality_met, items) -> BarResult` decides the bar (decision 3 for the subgenre rule, decision 4
  for the cover). Reading only; the write path is unchanged.
- **`quality`** (new, V1 part; `SPEC-quality.md`): `quality_verdict(facts) -> Verdict` (green,
  yellow, red, with the reasons) from the thresholds of decision 1; pure, in Rust.
- **`library`** (shipped; delta spec `SPEC-library-existing-songs.md`): the setting "Also work on
  existing songs": off → songs of origin `BACKLOG` are not handed to `pipeline` (they stay queued
  and shown); on again → handed over behind the new songs, as today. The check interval's setting
  moves to `app-shell`'s settings.
- **`pipeline`** (living spec; built since): the rule "a dropped item is not worked on" for lyrics;
  a source of the progress card (the service's current song, `n` of `m`, as a flow the app reads;
  since 2026-12-05 with the song's URI, for the song view's loading indicator);
  "Retry" clears the memory; the service aligns waiting new songs before waiting existing ones, and
  existing ones not at all while the setting is off.

## Tech Stack

Kotlin, Jetpack Compose (BOM 2026.12.00, material3 1.5.0), `activity-compose` (`BackHandler`,
predictive back), SQLite as `library` uses it, `SharedPreferences` for settings. **No new
dependency:** navigation between the screens is a small state holder with the back stack in a
`rememberSaveable` list (no navigation library); the cover is decoded with `BitmapFactory` from
the bytes Rust returns (no image library).

## Commands

```sh
scripts/check.sh fast        # after every change
scripts/check.sh task        # before every commit (also the hook)
scripts/run.sh               # build, install on the phone, start
./gradlew -Ptiggidy.emulator=true :app:assembleDebug   # the emulator build
```

## Project Structure

```
app/src/main/kotlin/ng/tshia/tiggidytaggidy/shell/      screens, navigation, theme
app/src/main/kotlin/ng/tshia/tiggidytaggidy/shell/index/ the index table, scan, refresh
app/src/main/kotlin/ng/tshia/tiggidytaggidy/shell/settings/ settings and their effects
app/src/main/kotlin/ng/tshia/tiggidytaggidy/shell/licences/ the licences and their texts
app/src/main/assets/licences/                            written by scripts/licences.py
app/src/main/res/values/, values-de/                     strings (decision 7)
core/src/tags/bar.rs, core/src/quality/                   the Rust side (delta specs)
```

## Code Style

ktfmt as enforced by Spotless. Screens are stateless composables that take a UI state and
callbacks; the state comes from plain classes that take the index, `pipeline`'s memory and the
settings and return values, tested without Compose. Android calls stay in thin adapters.

## Testing Strategy

- **Rust:** `check_bar` over every item and its edge cases (empty strings, a top-level genre, a
  999 px cover, a 1000 × 1010 cover), `quality_light` over the threshold table; the new reading on
  generated files of all seven MIME types (as `tags` does).
- **Kotlin, JVM (Robolectric):** the index (scan, refresh by stamp, gone songs, the upgrade 2 → 3
  with songs in it), grouping by week, day and month (ISO weeks across a year end), the folded
  line's numbers, the filter, the settings' effects (a dropped item not counted, lyrics dropped →
  `pipeline` asked for nothing), Retry, the setup's step state.
- **Compose UI tests** (`ui-test-junit4` under Robolectric, already in the build): each screen with
  fake states: the setup steps and skipping, the list folded and unfolded, a song's view, the
  settings switches; texts in English and German.
- **Coverage:** ≥ 85 % (95 % when this was built; ADR 0010, 0011) for Kotlin and Rust
  (CONSTRAINTS.md).
- **Emulator:** the setup run through on stock Android 17, the list with test songs, Retry, the
  settings' effects. **Phone:** criteria 2 to 4.

## Boundaries

- **Always:** draw from the index, never read files on the main thread; handle insets; keep every
  text in resources; check each screen against its approved drawing.
- **Ask first:** a new dependency (navigation, image loading); an experimental Material API
  (`@OptIn(ExperimentalMaterial3ExpressiveApi::class)`); an action beyond Retry; a new setting.
- **Never:** edit tags or lyrics by hand beyond SPEC-cover 12 to 14, SPEC-explicit, SPEC-tempo 6 and
  SPEC-lyrics-cleanup (since release 14 the owner can paste a whole text, `SPEC-own-lyrics.md`); start
  alignment from the app outside "Start now", "Save and time" (`SPEC-own-lyrics.md` 5) and
  `pipeline`'s rules; touch a song outside `library`'s scope.

## Success Criteria

1. The rules above pass their tests; `scripts/check.sh task` green, coverage ≥ 85 % (95 % when this
   was built; ADR 0010, 0011).
2. On the Pixel 6, a fresh install runs through the setup (every step, GrapheneOS's own dialogs
   included) and ends in the list; a skipped step shows as a notice and can be fixed from there.
3. The first scan reads the owner's 724 songs, with its time recorded, and the list shows them as
   existing songs with their bar; the folded line's numbers match.
4. A song downloaded afterwards appears in the current week within the check interval and gets its
   lyrics without a tap; the progress card shows while it is aligned.
5. Dropping an item in the settings changes which songs meet the bar at once; dropping lyrics stops
   lyrics work (no lookup in the next run).
6. Retry on a song with nothing found asks LRCLIB again in the next run.
7. The screens match the drawings the owner approved, in light and dark, in English and German.

## Out of Scope (Deferred)

- Editing tags or lyrics freely; rejecting an LRCLIB match (intent: later).
- Choosing the scanned folders and excluding folders inside them (owner, 2026-12-02: later).
- The real quality check (damage, upscaled transcodes): built in release 6 (`SPEC-quality-check.md`; the song view's lines under the card, rule 3 there).
- Running lyrics as progress (an idea, `docs/intent/tiggidy-taggidy.md`).
- Sorting by other fields, a player. Search and A–Z came with release 4 (`SPEC-long-list.md`).

## Decisions (owner, 2026-12-02)

1a to 9a. The options as they were put:

1. **Quality thresholds** (`quality`). Proposal, per codec, by the audio bitrate (average for VBR):

   | Codec | Green | Yellow | Red |
   |---|---|---|---|
   | MP3 | ≥ 220 kbps (V0 and 320 CBR) | 160–219 | < 160 |
   | AAC, Vorbis | ≥ 192 kbps | 128–191 | < 128 |
   | Opus | ≥ 128 kbps | 96–127 | < 96 |
   | FLAC | always, if ≥ 16 bit | — | < 16 bit |

   Plus for every codec: sample rate < 44.1 kHz → at most yellow, < 32 kHz → red; mono is shown,
   not judged. (a, recommended) these numbers, fixed in V1; (b) the same numbers, adjustable in the
   settings; (c) other numbers.
2. **Quality as an item of the bar.** The intent's bar ("the file passes the quality check") and
   the interview's list differ. (a, recommended) quality is an item that can be dropped like the
   others; red does not meet the bar, yellow and green do; (b) shown only in the song view, never
   counted.
3. **What counts as a subgenre.** (a, recommended) a genre value that is not only one of a fixed
   list of top categories: Discogs' genres (the taxonomy the `genre-mood` models use; the list is
   read from Discogs on the day it is written down) plus a few broad names ("Dance", "Electronica",
   "Rap", "R&B", "Metal", "Alternative", "Indie"); several values separated by `;` or `/` meet it
   when one of them is a subgenre; (b) any non-empty genre counts in V1, the real rule comes with
   `genre-mood`.
4. **Cover rule.** (a, recommended) a front cover whose shorter side is ≥ 1000 px and whose sides
   differ by at most 2 %; (b) ≥ 900 px ("roughly 1000"); (c) other.
5. **Year and track number.** (a, recommended) year met by a 4-digit year in `Year` or the date
   field; track number met by a number ≥ 1 (a total is not required); (b) the track total required
   as well.
6. **Progress in the app.** (a, recommended) the card at the top of the list while the service
   runs, with Cancel, plus "waiting for alignment" on each waiting song; (b) only the notification
   and the row states.
7. **Language.** (a, recommended) English and German in V1 (Android picks by the system language);
   the notification texts move with them; (b) English only in V1. Since release 11 there are eleven
   languages (`SPEC-languages.md`).
8. **How the drawings are made.** (a, recommended) I draw each screen as a static page (light and
   dark, real proportions, the Material 3 Expressive components named) and publish it privately
   for the owner's comments; once approved they are the reference for the Compose screens;
   (b) Compose previews rendered on the emulator as screenshots (closer to the result, slower to
   change); (c) the owner sketches, I build.
9. **Covers in the list.** (a, recommended) a small thumbnail per row (64 dp, cut from the cover at
   scan time into the app's cache, about 5 KB per song, about 4 MB for 724 songs); (b) no cover in
   the list, only in the song view.
