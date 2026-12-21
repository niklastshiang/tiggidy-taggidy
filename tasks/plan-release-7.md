# Implementation Plan: release 7, suggestions and the manual mode, what is new

Source specs: `SPEC-suggestions.md`, `SPEC-whats-new.md` (both approved by the owner on 2026-12-15, with the drawings in
`docs/drawings/release7/`). Intent: `docs/intent/release-7.md`. Their state is kept here and in `tasks/todo.md`, section
"Release 7".

Status: written on 2026-12-15.

## Overview

First the five small faults of release 6. Then the store and the one gate in front of every write the app makes by
itself, with the test that no byte changes: the manual mode's promise stands or falls there, so it is proven before any
screen exists. Then accepting, then the screens, then what *differs*, then the news window.

**Decision of 2026-12-18 (owner, "Release 7 fix"):** release 7 is the release of the write-grants fix (phase 7, SPEC-write-grants, ADR 0012) and ships
what of the suggestions is finished; the unfinished rest of the suggestions moves to release 8.

## Found on 2026-12-18: no background writes on GrapheneOS 2026121001 (blocks the release)

Correction of fact (2026-12-18): the Pixel 9 took an update that morning and restarted at 08:34 phone time (boot reason `reboot,ota`, read on the phone at 10:13). The block was first seen at 08:10 on GrapheneOS 2026121001; the visible write at 08:40 and every measurement of `spikes/write-grants` ran on 2026121601. So the block holds on both builds, and the way out is measured on the newer one.

Found on the owner's Pixel 9 Pro XL (GrapheneOS build 2026121001, Android 17; the fingerprint is the stock one, so it was first
taken for stock Android) with release 6 installed; ADR 0007,
"Found on 2026-12-18", has the evidence (*seen*, *code*, *web*, *inference* are marked there). Release 6, which is out, has
this fault on that build: the owner's library does not advance there. Whether stock Android does the same is not measured. (Measured on the emulator on 2026-12-21: a stock 37.2 image does not block; see "Try the emulator" below.)

- **Cause** (*seen*; the last point is *inference*): the media provider's write request needs a start of its activity;
  the system allows it only while the app is visible (9 of 9 starts visible: written; 6 of 6 in the background: blocked).
  The media provider no longer lends its own right to start (`callerStartMode ...ALLOW_IF_SENDER_CAN_START`), the
  app's own opt-in (`ALLOW_ALWAYS`) gives nothing the app does not have, and a foreground service is no exception.
  `MANAGE_MEDIA` and the read permissions are fine (*seen* at 08:10:25: the dialog was skipped; the other eight visible starts are inferred from the writes that followed). The spike proved the background write on
  the same phone with GrapheneOS build 2026111801 only; why it held there and not on 2026121001 is not known. The spike and this finding are on the same phone (the Pixel 9 Pro XL), so a difference between models is ruled out
  (*inference*). On the Pixel 6, "Accept all" over four songs with the app swiped away wrote with no dialog on
  2026-12-16 (*seen*, library-30 to -32), by the same sending code (*code*: `AcceptAllWorker`, expedited work, through a
  `MediaLibrary`); that speaks against the app's sending mode as the cause, as far as it is alike to a job run (the
  process state at the request was not read, nor the Pixel 6's build). The Pixel 6 is in doubt today: its build was not
  read, and its job ran twice on 2026-12-18 without a log line of the app. (Later the same day its build and its log were read, see below under "Wanted whatever the decision" and ADR 0007, "Read on the Pixel 6 on 2026-12-18": the build is 2026113001; only log lines, no background write.)
- **What the owner sees: nothing.** *Code:* a refused write ends as `REFUSED` (`library/Library.kt:394`), `NOT_READY`
  (`pipeline/Pipeline.kt:463`); `library/LibraryRun.kt:179-184` sets the song aside and ends the run, because no song of
  the run was finished first (`systemWorks`, line 136; a song with nothing found or without lyrics is `SKIPPED`), so a
  library advances by about one song per run, each try costing about 10 s. No notice, line or notification says it:
  the texts for a refusal (`song_sugg_refused`, `cover_change_why_refused`) belong to the owner's own taps, the notice
  for `MANAGE_MEDIA` only shows when the permission is missing. The alignment service never asks whether a write
  would be allowed (`pipeline/AlignmentLoop.kt` 436-451, 522-525): it aligns a song, about 12 minutes each (SPEC-pipeline,
  decision 1), then the write is refused and the song waits with its text.
- **Workaround without code:** the app open and visible with the screen on, "Synchronise now". Expected to work
  (*inference* from the 9 of 9 visible starts); tried on purpose, see the next line.
- **Tried on purpose** on 2026-12-18 at 08:40 phone time on the Pixel 9: with the app open and visible and "Synchronise now",
  9 songs were written in two minutes, each grant logged as `BAL_ALLOW_VISIBLE_WINDOW`, the two songs refused at 08:10
  among them; the screen goes off after 5 minutes by the owner's setting and nothing holds it on (the app holds no
  `KEEP_SCREEN_ON`), so this is no way for a whole library; whether writes stop when the screen goes off was not measured.
- **Measured by the spike `spikes/write-grants` (2026-12-18, half done; RESULTS.md has the evidence):**
  - The sending mode does not matter: a request from a job was blocked 9 of 9 over the three modes (`ALLOW_ALWAYS`, the
    deprecated `ALLOWED`, none); from a foreground service of type `mediaProcessing`, 9 of 9 as well.
  - No grace period: blocked 9 of 9, two to three seconds after the activity left.
  - Blocked after the task was swiped away.
  - A request passes only while the app's uid has a visible window (`BAL_ALLOW_VISIBLE_WINDOW`), and is then silent
    (`MANAGE_MEDIA`), about 150 ms to the write.
  - **Open:** whether one grant for many files outlives the activity (questions 3 to 5, not measured: the owner needed the
    phone). It needs the phone left alone for about 20 minutes; the code for it is in the spike. (Answered at 09:29 to 09:54, see the next block.)
  - **Spike, second half, measured on 2026-12-18 (`spikes/write-grants/RESULTS.md`):**
    - A batch grant taken while a window of the app is visible is silent (`RESULT_OK`, no tap), for 5, 50 and 300 files.
    - With it, jobs wrote from the background after Home, after the task was swiped away, after the process was killed, with the screen off and the phone locked, and repeatedly, up to 19 minutes.
    - A job of the same process can send the request while the activity is visible.
    - A request without a visible window stays blocked, expedited work included.
    - Not measured: beyond 19 minutes, a reboot, another program changing the file, real songs.
    - The owner on 2026-12-18, to the proposal (grants taken silently whenever the app is visible; the app says so and notifies when songs wait for it; no alignment without a grant; a refused song does not end the run): "prima, machen wir so". Spec and ADR are being drafted (SPEC-write-grants.md, ADR 0012).
- **Ways that were put to the owner** (decided the same day: the grants taken while the app is visible, ADR 0012, a variant of 1 that needs no tap; the three ways stay as the record of what was weighed):
  1. **One write request for many songs from the foreground, started by a tap on a notification "n songs ready"**
     (the fallback that ADR 0007 itself named and dropped after the spike). Up to 2000 URIs per request (*web*,
     `developer.android.com/reference/android/provider/MediaStore`, 2026-12-18); with `MANAGE_MEDIA` no dialog follows
     (*seen*). To be proven on the phone (the spike did not get to it, see above): that the grant holds for the whole batch after the activity is left (the
     documentation says it is "tied to the lifecycle of the Activity"). It changes the intent's "without being asked" into
     one tap per batch. **Claude recommends this one:** it uses only what is seen to work, adds no permission.
  2. **`SYSTEM_ALERT_WINDOW`** ("Display over other apps"): with `ALLOW_ALWAYS` the source has an exception for it
     (*code*, AOSP main, 2026-12-18). Wide, unproven on this phone, and a restricted setting for a sideloaded app
     (`ACCESS_RESTRICTED_SETTINGS` is in the app-op list).
  3. **`MANAGE_EXTERNAL_STORAGE`**, option A of ADR 0007, which the owner turned down on Day 1: direct file access, no
     request, no start.
- **Wanted whatever the decision** (no task numbers yet):
  - [x] Read on the Pixel 6 which build it runs and which mode its media provider logs (`Background activity launch blocked`,
        `callerStartMode`). **Open (a phone step): whether a background write still works there**: only log lines were read, no background write was run on the Pixel 6 on that day.
        *Seen on the phone*, 2026-12-18 12:33 phone time, adb, read-only: GrapheneOS build
        2026113001 (build date 2026-11-30), running since 2026-12-15; the app (versionName 6, installed 2026-12-17) holds `MANAGE_MEDIA`; the logcat holds five
        `create_write_request ... PermissionActivity ... from uid 10113 (com.android.providers.media.module) (realCallingUid=10324)
        (BAL_ALLOW_ALLOWLISTED_COMPONENT) result code=0` lines of 2026-12-17 11:20 to 11:22 and no blocked start. Five `create_write_request` starts of 2026-12-17 were allowed
        (`BAL_ALLOW_ALLOWLISTED_COMPONENT`); the log does not say whether the app was in the background at those moments, so it does not show that a background write
        works there. On 2026121001 and 2026121601 (Pixel 9 Pro XL) the start is blocked (`balAllowedByPiCreator BSP.NONE`). These are two different phones (Pixel 6 and Pixel 9 Pro XL):
        the change most likely lies in the system between those builds, but a difference of the devices is not ruled out; the update of the Pixel 6 will show it on one phone (ADR 0007, "Found on 2026-12-18").
  - [ ] Say plainly, in the list and in a notification, that the system blocks writing in the background while the
        permission is there (not the text for a missing permission): app-shell-91 and 92 of SPEC-write-grants.
  - [ ] Do not align a song whose write would be refused: a probe before the alignment (pipeline-32, SPEC-write-grants; the job already asks before it looks a song up: pipeline-31).
  - [ ] Do not keep the run's bookkeeping in a way that advances one song per run (set-aside, `NOT_READY_IN_A_ROW`): a song without a grant now waits and ends no run (pipeline-31, built 2026-12-18, not seen on the phone).
  - [x] Try the emulator, to answer "does stock Android do the same": only an Android 37.0 image is installed (the Pixel 9
        reports 37.2); a 37.2 image if `sdkmanager` offers one. A 37.0 result says little about the newer builds. **Done 2026-12-21 (seen on the emulator, by a subagent; ADR 0007, "Measured on the emulator on 2026-12-21"):** `sdkmanager` offered `system-images;android-37.2;google_apis;x86_64` (revision 8), installed beside the 37.0 one as AVD `tiggidy-android37-2`; with the unchanged spike APK of 2026-12-18 stock Android 17 did **not** block: 15 of 15 requests from the background allowed (a job in the three sending modes, a foreground service, expedited work), 24 of 24 with the app visible or just left, no `Background activity launch blocked` line; every start logged `BAL_ALLOW_PERSISTENT_SYSTEM_PROCESS`. **Not measured:** a user build or a real stock phone, the screen off or locked, a task swiped from Recents, the real app.
  - [ ] README: say on which systems and builds background writing was checked (GrapheneOS 2026111801: yes; GrapheneOS 2026121001: no;
        stock Android: not measured).

## Architecture Decisions

- **The branch `release-7`**, from main; the tag is `v7`.
- **One gate.** The app writes by itself in four places (`Pipeline.writeToItsEnd`, three in `AlignmentLoop`), each with a
  `SongResult`. They get a writer of their own type that asks the mode and either writes or stores; `MediaLibrary` itself
  is handed only to the owner's taps (song view, clean-up, "Accept"). A fifth place cannot forget to ask, because
  the type it is given asks.
- **A suggestion is a part of a `SongResult`,** so "Accept" puts one together again and takes the same way as every write:
  the copy, the check, the undo step, the memories.
- **`QueueDatabase` 16 → 17 once:** `suggestions` (song, stamp, item, kind, before, after, source, tick), `declined` (song, item,
  value, what the file said); `names_kept` moves into it. Covers as files in `filesDir/suggestions/`.
- **The suggestions move along in the one place** that moves the memories to a new stamp, with the test over every path.

## Task List

### Phase 1: the small faults of release 6
- [x] app-shell-70 (2026-12-15): new songs arriving at the top of the list are shown. Size: S
- [x] app-shell-71 (2026-12-15; not seen on the phone yet): the legend's last line is not cut off. Size: S
- [x] app-shell-72 (2026-12-15; not seen on the phone yet): the dialog of "Synchronise now" says what runs only at the charger. Size: S
- [x] quality-8 (2026-12-15; not seen on the phone yet): songs that failed or were taken back are checked too. Size: S
- [x] app-shell-73 (2026-12-15): Mornye's line in German. Size: S

### Phase 2: the store and the gate (SPEC-suggestions 1, 2, 4 to 7, 13)
- [x] library-29 (2026-12-15): version 17, the two tables and the covers' files, the migration of `names_kept` with songs in it. Size: M
- [x] pipeline-26 (2026-12-15): the gate; the mode in the settings store; fills and mends stored in the manual mode. Size: M
- [x] pipeline-27 (2026-12-15): an item that waits or was declined counts as there in every "due" list and in the job; later finds join;
      no loop, no second request. Size: M
- [x] pipeline-28 (2026-12-15): the suggestions and noes along every path that moves a stamp (the table of CLAUDE.md, "Memories"). Size: M

### Checkpoint: nothing is written
- [x] (2026-12-16) The main test of the spec over every format is green, and was seen red with the gate left open. On the Pixel 6, manual
      mode, songs copied for the test: checksums before and after a run at the charger are the same. Automatic mode: the
      files of the same songs come out as with release 6.
      Seen on the Pixel 6: debug build of 8f475e9 installed over release 6, list and settings kept; the mode set to
      manual by run-as before the first start.
      - Manual mode: six test songs (MP3 twice, FLAC, M4A, Ogg Vorbis, Opus) and the owner's 73 backed up files: the
        same sha256, size and modification time before and after a run at the charger and a second run started by
        hand; no .lrc, no request for write access. 21 suggestions for FLAC, M4A and Ogg Vorbis; the second run
        doubled none and asked nothing again for them.
      - Limit: for both MP3s and the Opus file the manual run found nothing on the phone, because identify/cover
        answered HTTP 503; that suggestions arise for these formats rests on ManualModeWritesNothingTest.
      - Automatic mode: five songs byte for byte as with release 6, .lrc included; the sixth (Swansong, MP3) was not
        reached because of the 503, so it is not compared. The audio streams of all are unchanged, the owner's files
        too.

### Phase 3: accepting (8 to 12)
- [x] library-30 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): "Accept" for one song: one write, one undo step, partly ticked, refused, changed meanwhile. Size: M
- [x] library-31 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): noes: kept, settled for the bar, ended by a change of that item and by Retry. Size: S
- [x] library-32 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): "Accept all" as a run with progress and Cancel, beside a running job or service. Size: M

### Phase 4: the screens (8, 10, 14 to 18)
- [x] app-shell-74 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): the card in the song view, in place of the names card. Size: L
- [x] app-shell-75 (2026-12-16; seen on the Pixel 6 on 2026-12-16 (evening; manual mode set by hand, since its screen is app-shell-76; "Accept all" over four songs with the app swiped away went on by itself, no dialog)): the list: rows, card, filter, "Accept all" with its question. Size: M
- [x] app-shell-76 (2026-12-16; not yet seen on the phone): the setup step and the choice in the settings, with the question when switching back. Size: M
- [x] app-shell-77 (2026-12-16; not yet seen on the phone): the notification. Size: S

### Phase 5: what differs (3, 14, 17)
- [ ] identify-17 (built 2026-12-17, f9594ef; second review done 2026-12-18 and its fixes committed in 6c73a41, with the
      gaps of that review found by the author of the fixes mended in the same commit: NameDiffers.sync leaves its rows when
      nothing is remembered for the stamp, like TagDiffers.sync; the song view judges the owner's changes against the new
      state after every build, also when the card could not be read): album, year and track number that differ; the
      real answers saved as fixtures, the owner's library counted on the PC: how many songs would get one, and a sample
      read by hand before it goes in. Size: M. Still open:
      **Owner's answers, 2026-12-18 (in one message to Claude's list V1 to V5; Claude's reading where marked):** V1 album suggestions kept: "1. ja". V2 after an undo of an accepted year: "2. nein, nicht vorschlagen" (not offered again; Claude's reading, to be confirmed: it stays gone until the file changes from outside; the owner said only "not again"). V3 a year of 0 counts as no year: "3. ja". V4 the ID3v1 fault (1): "4. in 7" (mend it in release 7). V5 the text "Nothing new to suggest.": "5. ja". What the code does today and the tasks are under "Phase 7, tasks from the owner's answers" below.
      (1) FAULT found 2026-12-18 by running `replace_basic_tags` over 21 real files (copies; the audio unchanged in all):
      on all 8 MP3s that carry an ID3v1 tag the reader still reads the old year after the write, because it prefers
      ID3v1's year over the ID3v2 one just written; whether the write guard then refuses was not run. Needs the owner's
      decision: write ID3v1 too, prefer ID3v2 when reading, or leave such files alone. MENDED (branch
      wt/id3v1-year; owner decided 2026-12-18 that it is mended in release 7): the reader takes the ID3v2 value first (the
      year was read key first, so ID3v1's `Year` beat ID3v2's `RecordingDate`) and the write brings the changed basic
      fields along into an ID3v1 tag (SPEC-tags, "An ID3v1 tag behind the ID3v2 tag"); without the mend the write's
      check refused: the write ended as "did not work", the file put back (seen in `ReplaceTagsWriteTest`). Run over 255
      copies of real MP3s from 4 sources: all fine.
      (2) The owner's library counted on 2026-12-18: a sample of 150 of 1813 files, 76 answered before MusicBrainz slowed
      (text search only, no AcoustID), 65 recognised, 2 album suggestions by the rule (a soundtrack album tagged on
      purpose -> the studio album; an "Instrumentals" edition -> the plain album), no year or track suggestion, 4
      reissue years rightly left alone. The remaining 74 are not fetched; `scripts/fetch_library_answers.py` gives up on a
      dropped connection (`URLError`, `TimeoutError`: "left for a later run") and tries again only on an HTTP 503, so a
      run must be started again by hand.
      (3) Questions to the owner: album suggestions kept or dropped (now with these two examples); after an undo of an
      accepted year, is it offered again or does it stay gone (SPEC-suggestions rule 12); a year of 0: missing or a
      value (built as a value, owner not asked). **All three answered on 2026-12-18 (V1 "1. ja": kept; V2 "2. nein, nicht vorschlagen": not offered again; V3 "3. ja": a year of 0 is no year); see the tasks below.**
      (4) Left by the review, not decided: a row of kind DIFFERS that stays at the current stamp because the identity
      never followed (a process killed between the move of the rows and the follow) goes only when the song is judged
      with something remembered for its stamp (the next answer of the job, Retry, a new stamp); no test of that exit
      beyond the one that the identity's following leaves the rows as they are. The comparison of a suggested name with
      the file's is exact (`suggestionFor`), narrower than SPEC-names 6's "equal as identify compares them" for the
      case of a name that differs only in spelling after the memory still holds it.
- [x] genre-mood-11 (2026-12-18; not seen on the phone yet): MusicBrainz's genre beside another one in the file. Size: S
      Open questions to the owner and points left by the review:
      (1) Today no path keeps a MusicBrainz genre beside a precise genre in the file, because the genre lookup runs only
      for a file without a precise genre, so the rule first shows with "Look for suggestions" (app-shell-78), which must
      remember its genre as found from MusicBrainz. Shall the job also ask for songs that already have a precise genre
      (one or two requests per song; not built)?
      (2) Does a genre that is only narrower or wider (Techno / Hard Techno) count as differing? As built: yes, the app
      has no genre tree.
      (3) Does a ticked difference replace all the file's genres or add to them? As built: replace.
      (4) After an undo of an accepted difference it is offered again once (same as year and track); SPEC-suggestions
      rule 12 says "stays gone". **The owner decided on 2026-12-18 ("2. nein, nicht vorschlagen", for an accepted year): not offered again; the code does it differently today, see identify-19 below.**
      (5) Left by the review, not decided: the genre is judged only while the genre memory says something for the
      stamp, so a row of this kind whose memory was forgotten (Retry) stays at its stamp until the owner answers it or
      the file changes; the row is only what MusicBrainz said, so it is not wrong, but it is not taken back either.
      (6) Cost, reported not optimised: the start-up sync makes one more query for all songs (the genre memory's found
      MusicBrainz genres) and one more single-row read of the genre memory per song it judges (a song with a remembered
      identity, a row of this kind or a found MusicBrainz genre); for 2000 songs at most about 2000 more reads by
      uri, none for a song that has none of the three.
- [x] app-shell-78: the quiet sign, and "Look for suggestions". Size: M. Done 2026-12-18 (not seen on the phone yet).
      Reviewed and committed 2026-12-18 (f583774): a test over the real Pipeline and a built MP3 for both modes
      (`SongLookupRealPipelineTest`; the manual one is red with the gate open), the claim as `lookupClaim` with its own
      test, a song whose undo began without a known stamp is left alone, the breaker's notes bounded at 100.
      **Open questions to the owner (app-shell-78):**
      (1) The menu: three dots on the cover with one entry; or a button somewhere on the page?
      (2) In the automatic mode the song view keeps its card (it is the only way to accept or decline a *differs*) and
          gains the row's small sign; right, or should the card go and the sign stand alone?
      (3) May the lookup ask MusicBrainz for the genre of a song that already has a precise one (one or two requests)?
      (4) Plain lyrics from LRCLIB wait for the alignment at the charger, as in the job: right?
      (5) A song the job left alone (failed, attempts used up, taken back) is not looked up; Retry is the way: right?
      (6) Tempo and the file check are left out of the lookup: wanted?
      (7) A lookup that finds only what already waits says "Nothing to suggest." although rows wait; better "Nothing new
          to suggest."? **Answered (owner, 2026-12-18, "5. ja"): "Nothing new to suggest." is the text. The code and the string `song_look_*` say "Nothing to suggest." today: the text changes (task app-shell-78b below).**
      (8) In the automatic mode the lookup may write into an existing song although "Existing songs" is off for the job
          (the owner asked for this song): allowed?
      Left open by the review, small: the lookup's "did not answer" also covers a refusal of one query (a 4xx) and the
      German sentence names "MusicBrainz genres" in English; a lookup that finds no lyrics again starts the "asked again
      from day N" count of that song at 1 (the job asks again sooner than after a long wait); the claim is held until a
      blocking request of a lookup that was left ends (seconds, bounded by the request's timeouts); the wiring in
      `LookupWiring.kt` (`songLookup`: the stores, the clients) is run by no test, only read by `LibraryCallersTest` (gate
      and no `.write(`); the services were never asked in a test.

- [ ] Found on the Pixel 6 on 2026-12-17 (build bea4969; app-shell-76 and 77 seen there, but not the notification
      itself: "Do not disturb" hid it): (1) "Take back the last run" while the alignment service worked said only "4
      could not be taken back", without the reason; a second try after the service had ended worked. (2) The end card
      of a cancelled "Accept all" still said that 4 songs wait after the automatic sweep had written them.
- [ ] Open question to the owner (identify-17): an album tag set on purpose (bootleg, mixtape, own compilation) gets
      an ALBUM suggestion too, for the rule cannot tell it from a mistake; keep album suggestions or drop them?

- [ ] Seen on the Pixel 6 over adb on 2026-12-18 (the build of 2026-12-17): the periodic job ran twice about an hour
      apart, about 10 s each, result SUCCESS, and the app wrote no log line of its own in either run, so from outside
      one cannot tell whether there was nothing to do. This is what the status display and its run journal answer
      (see "Proposed on 2026-12-18" below).

### Phase 6: what is new (SPEC-whats-new)
- [x] app-shell-79: the window, the tick, the settings, the check for a missing entry. Size: M. Done 2026-12-18 (not seen on the phone yet; release 7's entry is a draft for the owner). Reviewed and committed 2026-12-18.
      The check for a missing entry fails only once `gradle.properties` says 7 (seen red with `-Ptiggidy.version=7`); CI and the hook build version 6, so it shows on the release commit.
      **Open questions to the owner (app-shell-79):**
      (1) The window is an AlertDialog and not the drawing's bottom sheet (`ModalBottomSheet` is experimental): right?
      (2) A downgrade shows nothing and keeps the highest version: right?
      (3) "What is new" in the settings shows only the newest entry, not the skipped ones: right?
      (4) The tick is saved when the window is closed, the switch in the settings at each tap: right?
      (5) The section is called "News" ("Neuigkeiten") and is the last one, below "About": right?
      (6) The wording of the third point of release 7's entry ("Songs you took back are now checked for damage and false quality, too."): the catcher and all three points are a draft for you.
      (7) A restore from a backup or a device transfer brings nothing back (no backup of the preferences), so it counts as a fresh install and shows no window: right?
      (8) The debug build has the release's application id unless `-Ptiggidy.idSuffix` is given, so it cannot be installed over the release build: should `scripts/run.sh` set a suffix, so the owner's phone can hold both?

### Phase 7: write grants (SPEC-write-grants, ADR 0012)

**Tasks from the owner's answers of 2026-12-18 (V1 to V5; none built by this entry):**
- [x] identify-18 (S; done 2026-12-18 in commits 4215eb3, 202297b, c4030fe on branch release-7; reviewed; not seen on a phone), "4. in 7": **Decided and built: the reader takes the ID3v2 value first and the write brings the changed fields into an ID3v1 tag (SPEC-tags, "An ID3v1 tag behind the ID3v2 tag"); run over 255 copies of real MP3s from 4 sources.** **Open: nothing of the way; a known limit, recorded: the write's "audio unchanged" check compares facts (codec, rate, channels, duration), not bytes, so it cannot catch a patch into a false ID3v1 tag (audio whose last 128 bytes begin with "TAG"); about 1 in 16 million per file, and the library reads such bytes as a tag as well.** The owner's question on what an ID3v1 field does when the new value cannot be spelled was answered the same day ("B, leer"): task identify-21 below. Original text: the ID3v1 fault (identify-17 (1)): on MP3s with an ID3v1 tag the reader still reads the old year after the write, because it prefers ID3v1's year. The owner said "mend it in release 7"; which way (write ID3v1 too, prefer ID3v2 when reading, or leave such files alone) is still to be decided and is not his answer. Test first on a real MP3 with both tags (the write guard's read-back must see the new year).
- [x] identify-19 (S; done 2026-12-18, not seen on a phone; SPEC-suggestions 12 has the table of paths), "2. nein, nicht vorschlagen": a year (and, as the plan says, the other differences) that the owner accepted and then took back by the undo is not offered again; Claude's reading: it stays gone until the file changes from outside, to be confirmed. Today (plan, genre-mood-11 (4)): offered again once after the undo. SPEC-suggestions rule 12 already says "stays gone", so the code, not the rule, changes; a test over the undo's follow functions.
- [x] identify-20 (S; done 2026-12-18, not seen on a phone), "3. ja": a year of 0 ("0000") counts as no year. Today (SPEC-suggestions, review of identify-17 (8)): built as a value: the bar counts it, the write does not fill it, a difference is offered. Changes: the bar does not count it, the write fills it, no difference is offered for it (it is a fill). Test over real tags.
- [x] identify-21 (S; done 2026-12-18, not seen on a phone), owner, "B, leer": an ID3v1 field that cannot hold the new value is written empty, not left as it was (SPEC-tags, "An ID3v1 tag behind the ID3v2 tag"; `core/src/tags/id3v1.rs`); asked in German: (A) keep the old value there, or (B) empty the field, values that are too long cut to 30 characters as every tagger does. Cut to 30 was told with the question, not decided. Claude's reading of B, owner not asked: the same for a year above 9999 and a track above 255; a v1.0 tag has no track field.
- [x] write-grants tests the last review asked for (2026-12-18): `WriteGrantPathsTableTest` (the table of "repair first" and the write at the tap, nine rows over the real guard, taker and queue) and `AcceptSuggestionsTest.aRepairThatWaitsRunsFirstAtTheTapAndTheSuggestionsAreFoundAtTheRepairedStamp` (end to end over real files, both mono formats); each seen red with `repairFirst` switched off.
- [x] app-shell-78b (S; done 2026-12-18, strings only; German "Nichts Neues vorzuschlagen." still to be confirmed by the owner with the other strings), "5. ja": the text after "Look for suggestions" that found only what already waits is "Nothing new to suggest." (English; German "Nichts Neues vorzuschlagen." proposed, to be confirmed with the other strings), instead of "Nothing to suggest.".
- Kept as built (V1, "1. ja"): album suggestions stay as they are.
The owner on 2026-12-18, after installing on the Pixel 9: "mir kommt es so vor, als kommt die App nicht weiter"; to the proposal "prima, machen wir so":
grants are taken while the app is visible, background work only writes to songs that have one (ADR 0012). Tasks in dependency order; the first
slice (library-37, pipeline-31, app-shell-90) is releasable by itself, but says nothing to the owner when songs wait (no card, no notification yet).
- [x] library-37 (M): `MediaFiles.hasWriteGrant`, `GrantTaker` (batches of 250, the visible guard, the wait), the queue state `WAITING_FOR_GRANT`. Done 2026-12-18 (not seen on the phone yet).
- [x] pipeline-31 (M): the sink asks before it looks up, `SinkResult.WAITS`, one open try, waiting songs are no work for the job, the service or "Synchronise now". Done 2026-12-18 (not seen on the phone yet).
- [x] app-shell-90 (S): the pass at start, at return, after the first scan; waiting songs go back and one charging run is asked for. Done 2026-12-18 (not seen on the phone yet).
- [x] pipeline-32 (S): the alignment loop and the service ask before aligning and before the write; the repair at start asks first (no ten-second stall). Done 2026-12-18 (SPEC-write-grants, "As built in the second slice"; the loop leaves a song without a grant out, a grant gone before the write keeps the aligned lines in `pipeline`'s memory, `toAlign` counts only songs that may be written; not seen on the phone yet). After pipeline-31
- [x] library-38 (S): undo and "Accept all" through `take` (the last two senders of `requestWriteAccess` besides the taker; `WriteRequestersTest` names them). After library-37. **Done 2026-12-18 (not seen on the phone): the undo goes through `take`, the repair at start only asks `hasWriteGrant` and the visible pass runs it after the grants; `WriteRequestersTest` now allows no direct caller. "Accept all" takes the grants of its songs at the tap, before the work is enqueued (third slice, 2026-12-18; the undo takes its song's grant before it settles; every write settles the song's open rows first, `WriteGuard.repairFirst`): see SPEC-write-grants, "As built in the third slice".**
- [x] library-39 (S): one gone song no longer stops every grant (found on the Pixel 6, 2026-12-18): the taker leaves out songs the media store no longer holds and cuts a request that throws in halves (16 extra requests at most); a queue row of a gone song leaves the queue (the bin and "none of five or more" count as "cannot tell"/there). **Done 2026-12-18 (SPEC-write-grants, "Found on the phone on 2026-12-18"; not seen on the phone yet).** After library-38.
- [x] app-shell-94 (S): the list card "N songs could not be unlocked for writing" with "Try again", and the notice at the app's leaving (not at a turn of the screen). **Done 2026-12-18 (same section; not seen on the phone yet).** After app-shell-91.
- [x] app-shell-91 (S): the notification, its memory and rules, the tests. After pipeline-31. **Done 2026-12-18 (SPEC-write-grants, "As built in the third slice"; not seen on the phone yet).**
- [ ] app-shell-92 (S): the status card's two write-access states (W1, W2). **Depends on the status display of "Proposed on 2026-12-18" below, which still waits for the owner (SPEC-status is a draft, so is SPEC-setup-bar); no card exists to put them on.** After app-shell-90, SPEC-status tasks
- [ ] app-shell-93 (S): German strings, native-graphics tests. After app-shell-91, 92 and the owner's texts
- [x] library-40 (S): one log line after every pass with counts only (songs that had a grant, songs taken for, songs returned to the queue, songs left waiting); found on the Pixel 6 on 2026-12-18, second run: the run had to be read from the system's dump. After library-37 (not seen on a phone)
- [x] library-41 (S; R1, owner, 2026-12-19: "Ja"; SPEC-write-grants, "R1 and R2 of the review of 2026-12-19"): at the start of a run the job returns to the queue the waiting songs that have a grant by now (a look, no request). Tests first. After library-37. **Built 2026-12-19 (`LibraryRun.returnWaitingWithGrant`, `WaitingSongsReturnAtRunStartTest`); not seen on a phone.**
- [x] app-shell-95 (S; R2, owner, 2026-12-19: "Ja"; same section): a run that ends with songs waiting that the last pass did not look at, while the app is visible and `MANAGE_MEDIA` is held, starts a pass; the state `LookedAt` keeps it from a loop. Tests first. After app-shell-90, app-shell-91. **Built 2026-12-19 (`GrantWork.runEnded`, `LookedAt`, `grantPassAtRunEnd` called by `noticeRunEnded`, `SongsWaitingForTheApp.uris()`; `GrantPassAtRunEndTest`, `GrantPassAtRunEndWiringTest`); not seen on a phone.**
- [x] app-shell-96 (S; R3, owner, 2026-12-19: "Rest wie du gesagt hast"; SPEC-write-grants, "The owner's answers to the review of phase 7"): the notice's day begins anew when everything announced was settled (the remembered count is 0). Tests first. After app-shell-91. **Built 2026-12-19 (`GrantNotice.announceIfDue`; `GrantNoticeTest`); not seen on a phone.**
- [x] app-shell-97 (S; R5, R6, same): a pass asks for a run when it took a grant for a song whose alignment result, check, text or stored suggestion waited for it (automatic mode only); a refused sweep song counts among the songs waiting for the app; no loop with app-shell-95. Tests first. After app-shell-95. **Built 2026-12-19 (`GrantPass.runKinds`, `SongsWaitingForTheApp.runKinds`); not seen on a phone.**
- [x] library-42 (S; R7, same): the repair deletes row and copy only when the file is known to be gone (`MediaFiles.isGone`: the query with trashed and pending rows, a mounted volume); kept when it cannot be told. Tests first. After library-15. **Built 2026-12-19 (`WriteGuard.restoreOne`, `MediaStoreFiles.isGone`); not seen on a phone.**
- [ ] spike-write-grants-2 (S): the phone steps below, plus `hasWriteGrant` on the real phone and the charging run starting within a minute after a pass
- **Plan for the phones (2026-12-18):** the Pixel 6 stays on GrapheneOS 2026113001 (the owner was asked not to update it yet). (a) Install the fix there first, on the build where
  the start is still allowed, and see it work (grants taken while visible, a run with the app closed). (b) Then update the Pixel 6: the update shows whether the fix holds where
  the block now applies (before and after on one phone). (c) Then overnight and restart steps there (steps 1 and 2 below), as on the Pixel 9.
- **Seen on the phone, 2026-12-18, second run on the Pixel 6, 18:14 to 18:37 phone time, build of commit 16c8c1c (counts only; SPEC-write-grants, "Second run on the Pixel 6"):** the pass with the 97 stale queue rows (gone from the media store) took them out of the queue and left 22 of 58 gone songs out of the request; one request, no dialog (`MANAGE_MEDIA` held), 36 grants in `dumpsys activity permissions` (mode read and write, not persisted); the 7 waiting songs went back and ended SKIPPED again without a write; two runs of the job, both SUCCESS; 20 minutes idle with the screen off: no run, no write, no blocked launch, the process alive, the 36 grants kept. **Not seen:** a write in the background with a grant the real app took; the card; the notification; the halving of a request; the system's dialog without `MANAGE_MEDIA`; grants across a process death, a night or a reboot; the newer GrapheneOS builds (2026121001, 2026121601), where the block applies.
- Phone steps (SPEC-write-grants, in this order; none done as listed):
  - [ ] 0. (Next, from the second run) tomorrow: count the grants again (expected 36) and the queue; then the whole path once (app closed, two or three new songs in Music/: they wait, the notification comes, the tap opens the app, the pass takes their grants, the run writes in the background); then the owner reboots (grants counted, expected 0 by Claude's reading, not measured); then the Pixel 6 is updated and the whole path repeated (that run meets the block); then the Pixel 9 Pro XL with the release build **Done in part, 2026-12-20, 10:28 to 10:38 phone time (seen on the phone, Pixel 6, GrapheneOS build 2026113001, debug build of commit e04ccfd installed over the build of 2026-12-18, driven over adb by Claude, the owner not at the phone):** before and after the install `dumpsys activity permissions` showed 39 media URI grants (36 were counted on 2026-12-18; where the three more come from was not read); uptime 4 days 18 h, so no reboot since they were taken. library-40's log line was seen on a phone for the first time: at the app's start 'grant pass: 39 songs looked at, 39 with a grant, 0 without, 0 returned to the queue, 0 still waiting for the app'. The whole path once: the app's task removed (`am stack remove`, the process gone), display off, device not locked; three free-licensed songs (Josh Woodward, CC BY; one MP3, one Ogg Vorbis, one Opus, from the test set of 2026-12-16) put into Music/tt-step0/ through the media index (`content insert` with is_pending 1, `content write`, then is_pending 0; the rows have no owner package); the trigger job started by itself within about 10 s, logged 'no write grant, waits for the app to be opened' for each of the three and ended SUCCESS; the notification of channel 'grants' was posted ('3 Songs warten darauf, dass du die App öffnest'). The app opened with `am start` (not by the tap): the pass logged '42 songs looked at, 42 with a grant, 0 without, 3 returned to the queue, 0 still waiting for the app', no dialog (MANAGE_MEDIA held), 42 grants in the dump afterwards; the notification was gone afterwards. The app left by Home about 8 s after the start: a run (library-charging and library-trigger) wrote all three songs in the background, each 'WRITTEN, lrc CREATED' (10:34:33, 10:37:24, 10:37:28), both jobs SUCCESS, no 'Background activity launch blocked' line; MusicBrainz answered HTTP 503 for two of them ('due in a later run'). **Not seen:** the tap on the notification (the phone's Do Not Disturb modes were on and suppress every visual effect, `mSuppressedVisualEffects` 511, so the shade did not show the notification although its record existed; the owner's setting, not changed); the notification as the owner sees it; the reboot; the updated Pixel 6; the Pixel 9 Pro XL. **Noticed, cause not read:** the pass runs twice within about 0.2 to 1.5 s at every start of the app (10:28:47 and 10:28:49; 10:33:17.560 and 10:33:17.779), the second time with nothing to return; whether that is intended (start and resume) is open. **Also noticed:** the pipeline's older log lines print file names (already listed as Qe). **The two passes, cause read in the code on 2026-12-21 (a subagent, by reading; no fault):** one starts in `MainActivity.onStart` (`GrantWork.visible`), the other when the list's scan at coming to the front ends `DONE` (`firstScan(...).thenTakeGrants`, `SetupWiring.kt`, reached from `ListController.cameToFront` at every coming to the front, not only the first scan); SPEC-write-grants rule 5 names both hooks, the second queues behind the first on the mutex and cancels nothing; it exists for songs the scan indexes after the first pass read the queue. Its cost is one look per song and no request while nothing is missing; with songs the system refuses it sends their request a second time (as Q1). Seen again on 2026-12-21 at every start (two lines 0.3 s apart); a second pass also followed the pass at a run's end (15:00:40.376 and .736), which the two hooks above do not explain: its cause is not read. **The tap, 2026-12-21, about 16:20 phone time (the owner at the phone: "angetippt"; the log was lost with the reboot that followed):** the notice of 15:27 for the fifth song of Music/tt-r7/ was tapped by the owner; afterwards the song's row in the media index showed a write (`date_modified` 16:20, the size grown from 5771061 to 6027680 bytes) and its `.lrc` beside it. Not read: the pass's log line, how the notification looked. **The reboot:** see step 2. **Still not seen:** the updated Pixel 6, the Pixel 9 Pro XL.
  - [ ] 1. Overnight: take the grants, leave the phone idle on the charger, write the next morning (fixes how long a grant lasts). **Done in part, 2026-12-19 08:27 UTC (seen on the phone, Pixel 6, GrapheneOS build 2026113001):** about 14 hours after the grants were taken (second run, 2026-12-18 18:14 to 18:37), `dumpsys activity permissions` still showed 36 media URI grants; uptime 3 days 17 h, so no reboot, and the app had not been opened since that run. **Not checked:** whether the app's process lived through the night. **Not seen:** a reboot, a newer GrapheneOS build, a write (the write step is still open).
  - [x] 2. Restart: take the grants, restart the phone, write without opening the app (the design copes either way: songs wait, the next opening takes the grants again) **Seen on the phone, 2026-12-21, 16:21 to 16:23 phone time (Pixel 6, build 2026113001, the debug build of e04ccfd; restarted by the owner):** before the restart 46 grants (15:23); one minute after it `dumpsys activity permissions` showed **0** media URI grants (Claude's reading, now measured: a grant does not outlive a restart). With the app not opened, a sixth song put into Music/tt-r7/ at 16:22:33: the trigger job logged 'no write grant, waits for the app to be opened' for 13 songs at 16:22:54 (the new one and twelve with work due), wrote nothing, and the notice came ('13 Songs warten darauf, dass du die App öffnest'). `MainActivity` started at 16:23:08: one `create_write_request` start (`BAL_ALLOW_ALLOWLISTED_COMPONENT`), no dialog, the pass logged '48 songs looked at, 48 with a grant, 0 without, 13 returned to the queue, 0 still waiting for the app', 48 grants in the dump, the notice gone, the new song 'WRITTEN, lrc CREATED' at 16:23:26. **Not seen:** the same on a build that blocks.
  - [ ] 3. Another app changes a granted file, then a write
  - [ ] 4. A media rescan of a granted file, then a write
  - [x] 5. The stamp of three songs before and after a pass (no change), and no extra job enqueued by a pass **Seen on the phone, 2026-12-21, 15:22 to 15:23 phone time (Pixel 6, build 2026113001, the debug build of e04ccfd):** `date_modified`, `generation_modified` and `_size` of the four songs in Music/tt-r7/ read from the media index before the app was started, 8 s after (two passes logged at 15:22:49.786 and 15:22:50.048, each '46 songs looked at, 46 with a grant, 0 without, 0 returned to the queue') and 23 s after: the same every time; the job history of `dumpsys jobscheduler` shows no start of a job of the app in the 35 s after the passes (the last start, 15:22:27, was before them).
  - [ ] 6. 1000 songs of real music from several sources in 4 batches of 250: time, the flash, the list stays usable
  - [ ] 7. A download while the app is closed: the job leaves it, the notification (after app-shell-91), the tap, the run
  - [ ] 8. The app's lifecycle log while a batch is requested: `onPause` only, or `onStop` too (a pass that starts at every return would show as many passes), and `hasWriteGrant` for files the app owns **Seen in part on the phone, 2026-12-21, 17:34 phone time (Pixel 6, build 2026113001, the debug build of 31f32bc):** one song without a grant, `MainActivity` started; the system's event log shows for `MainActivity` create, start, resume (17:34:18.929), then `wm_on_paused_called` at 17:34:19.075 when the media provider's `PermissionActivity` came (created .086, 'Granted permission to 1 items' .086, finished .096) and `wm_on_resume_called` again at 17:34:19.111: **paused for 36 ms, never stopped**, so a request does not cancel the pass through `onStop`, and the pass ended at .261 ('1 returned to the queue'). One request for one song only; a batch of 250 was not timed. **Not done:** `hasWriteGrant` for files the app owns; a turn of the screen during a request (R8).
  - [ ] 9. (R1, library-41; Pixel 6) take the grants, leave the app by Home at once, wait for a run (or charge the phone): the waiting song is returned by the job and handled without opening the app; the log says how many came back **Tried on 2026-12-21, 15:20 phone time, not met:** `am start` and Home sent in one adb command; the pass had ended 140 ms after the start ('46 songs looked at, 46 with a grant, 0 without, 1 returned to the queue' at 15:20:26.624), before Home arrived, so no song was left waiting with a grant; the song was written in the background at 15:22:18 ('WRITTEN, lrc CREATED') with the app left by Home. The window of R1 is too short to hit over adb with 46 songs; library-41 stays seen by its tests only.
  - [ ] 10. (R2, app-shell-95; Pixel 6) (a) with the app open and the charger on, put a new song into Music/: it is set aside, a pass runs at the run's end, the song is written without leaving the app and the card never shows "could not be unlocked"; (b) a song the system does not grant (if one can be found; else only the unit test shows it): one pass at the run's end and no second **(a) seen on the phone, 2026-12-21, 14:59 to 15:01 phone time (Pixel 6, GrapheneOS build 2026113001, the debug build of e04ccfd, driven over adb by Claude; USB power; 42 grants before):** the app open on the list, a free-licensed MP3 (Josh Woodward, CC BY; a copy of a test song with its tags stripped to title and artist) put into Music/tt-r7/ (`adb push`, then the pending row published with `content update`); the job logged 'no write grant, waits for the app to be opened' at 15:00:40.176, the pass at the run's end logged '43 songs looked at, 43 with a grant, 0 without, 1 returned to the queue, 0 still waiting for the app' at 15:00:40.376 (and a second pass at .736 with nothing to return), the song was 'WRITTEN' at 15:00:57 with the app never left; a screenshot at 15:01 shows the list with the song and the alignment card, and no card "could not be unlocked" (the 17 seconds between were not filmed). Its lyrics were then aligned on the phone and written at 15:08:45. **(b) not done:** no song the system refuses was at hand.
  - [x] 11. (R3, app-shell-96; Pixel 6) a notice for new songs, the app opened and everything granted, then another download with the app closed within the day: a second notice comes **Seen on the phone, 2026-12-21, 15:01 to 15:10 phone time (same phone and build as step 10):** the app's task removed (the process stayed, the alignment service ran); a second song put into Music/tt-r7/: 'waits for the app to be opened' at 15:03:54 and a notification of channel `grants` (id 8, '1 Song wartet darauf, dass du die App öffnest') in `dumpsys notification`; a third song arrived at 15:06:45 while the first notice stood: no new notice and the title stayed at 1 (the limit of once in 24 hours; a mistake of the step, the app had not been opened: `monkey` had started a debug activity); `MainActivity` started at 15:07:18: the pass returned 2 songs, both 'WRITTEN, lrc CREATED' (15:07:59, 15:08:54), the notice gone; the task removed again at 15:09:05, a fourth song: 'waits' at 15:09:43 and a **new** notification record of channel `grants`, about six minutes after the first. Also seen: at 15:09:13, with the task removed, the first song's heard genre was written in the background ('genre heard, WRITTEN'). **Not seen:** the notification as the owner sees it (Do Not Disturb was on, as on 2026-12-20).
  - [ ] 12. (R5, R6, app-shell-97; Pixel 6) in the automatic mode, a stored suggestion and a kept alignment result of songs without a grant; open the app: the pass takes the grants and a run starts (charger on) that writes them, the service starts for the kept result; nothing starts in the manual mode
  - [ ] 13. (R7, library-42; Pixel 6) a write that did not end while the grant is missing, the song moved to the trash, the app opened: row and copy stay (run-as, files/safety); restored from the trash, the repair writes the copy back. Also read what the real provider answers for the item URI of a trashed row, a pending row and an unmounted volume
- [x] **The whole path on a build that blocks, seen on the phone, 2026-12-21, 17:44 to 18:00 phone time (the owner's Pixel 9 Pro XL, GrapheneOS build 2026121601, security patch 2026-12-05, release 6 installed since 2026-12-17; driven over adb by Claude, the owner unlocked the phone once):** a release build of commit 31f32bc with the version raised to 7 in a separate worktree (versionCode 8, signed with the owner's key, the certificate's SHA-256 digest as in ADR 0006; not the final APK: the version updates and the review's fixes come after it) was installed over release 6 while the app was in front. The system killed the process for the update and started it again for the activity (17:44:11); 'catch-up run asked for at the start of the process' (the first start, case (b)); the pass sent four `create_write_request` starts, each `BAL_ALLOW_VISIBLE_WINDOW`, no dialog; its first line at 17:44:23 read '731 songs looked at, 500 with a grant, 231 without', a second pass at 17:45:05 '731 with a grant, 0 without' (why the third batch of the first pass did not count within its wait was not read; whether the card "could not be unlocked" showed in those 41 s was not seen); `dumpsys activity permissions` then showed 731 media grants (77 before the install). A run began on the owner's backlog (the list said 729 existing songs): 6 songs 'WRITTEN' with the app in front. **After Home at 17:46:47 and the display off at about 17:48:20:** 12 more songs 'WRITTEN' until 17:54:19, and 23 more until 17:58 with the phone locked (keyguard showing) and dozing; **no `Background activity launch blocked` line since the install** (on release 6 this build blocked every background request, 2026-12-18). Two new free-licensed songs put into Music/tt-r7/ at 17:44:26 and :33 were set aside at 17:49:17 ('no write grant, waits for the app to be opened'), and at the run's end (17:54) the notice came: '2 Songs warten darauf, dass du die App öffnest'. `am start` with the phone locked: 'grant pass: cancelled before its end', nothing taken (no visible window). After the owner unlocked the phone the app was in front: the pass at 17:59:33 '733 songs looked at, 733 with a grant, 0 without, 2 returned to the queue', the first song 'WRITTEN' at 17:59:46, Home at about 17:59:47, the second 'WRITTEN, lrc CREATED' at 17:59:56 in the background. **Not seen:** the tap on the notice on this phone (the app was already in front after the unlock; the tap was seen on the Pixel 6); the window "what is new" after the update (asked of the owner); a restart of this phone; the final APK.
- [x] **Found on the Pixel 6 on 2026-12-21: a download right after the task was removed was not noticed** (mended by library-43 below) (*seen on the phone*, build 2026113001, the debug build of e04ccfd, WorkManager 2.12.0; cause being read, nothing decided or built). 15:23:37 the task removed with `am stack remove`: `Killing ... (adj 900): remove task` (no service ran, so the process went; at the earlier removals of the day the alignment service kept it). 15:23:45 a new MP3 published in Music/tt-r7/. 15:23:53 the system started a new process for the content-trigger job (job 709); at 15:23:54.690 WorkManager logged `Application was force-stopped, rescheduling.`, 4 ms later `onStopJob` for the job it had started 0.1 s before; the job history says `canceled` after 1.5 s, the work was enqueued again as job 710 and waited for the next change; no line of the app, no notice. Nothing happened for three minutes; at 15:26:46 a `content update` of the song's row (pending 0 to 0, by Claude) started job 710, which logged 'no write grant, waits for the app to be opened' at 15:27:19 and the notice came. On 2026-12-20 the same sequence (step 0: task removed, the process gone, three songs) worked within about 10 s, so it is not every time. **Cause, read on 2026-12-21 by a subagent** (*web*: `ForceStopRunnable.java`, `WorkManagerImpl.java`, `SystemJobScheduler.java` of branch `androidx-main` at android.googlesource.com/platform/frameworks/support, read 2026-12-21; the 2.12.0 tag itself was not read, the log lines match): at its start in a new process WorkManager asks the system for the process's past exits; an exit of reason `REASON_USER_REQUESTED` newer than its stored time counts as a force stop, and Android documents that reason as "force stop ... or removed the application away from Recents". It then cancels all its jobs and schedules them anew; a job the system has just started is stopped, and the new content-trigger job sees only changes made after it was scheduled. *Code:* nothing else looks at the media index until the next run: the next change, the periodic run (`CheckInterval`, 15 minutes by default, up to a week by the owner's setting, unmetered network only), or the list's scan when the app is opened; the song is not lost, a later run reads every row above the stored generation. So it is older than release 7 (the trigger job is release 1's) and not GrapheneOS's (*inference*; not seen on stock). **Not known:** why 2026-12-20 went well (the exit's reason and the stored time were not read on the phone). **Proposed on 2026-12-21 before the owner's answer (built differently, see library-43):** at the start of the process one run without a trigger is asked for (`enqueueFollowUp`, KEEP), at most once in 15 minutes by a stored time, with the tests of CLAUDE.md's "Triggers" (the app's own write and a run's end ask for none; a second start within the time asks for none) and the phone step repeated twice.
- [x] **library-43: A catch-up run at the start of the process** (owner, 2026-12-21: "ja, noch für 7"; `SPEC-library.md`, "Catch-up run at the start of the process"). Cause: the finding above. At the start of the process (`TiggidyApp.onCreate`, in a coroutine on `Dispatchers.IO`, after `LibraryScheduler.start`) one run without a content trigger is asked for (`enqueueFollowUp(KEEP)`, unmetered network): (a) always when the newest exit record of the app's process is `REASON_USER_REQUESTED` (a force stop or the removal of the task) and newer than the last exit answered; (b) otherwise at most once in 24 hours, the net for causes not known. Claude's changes to what the owner was told ("at most once in 15 minutes"), both found before the commit: the limit alone misses the case (the app opened, swiped away within the limit, a song arrives), so (a) was added and the exit records are read after all (only the newest record's reason and timestamp, `newestExit`); and (b) became 24 hours because a run that is not a continuation requeues skipped songs and asks LRCLIB for them again, while the periodic job already starts the process every 15 minutes by default (a reviewer's count: up to about 96 more runs a day). The time and the answered exit's timestamp are stored in one `commit` whose result is the answer (a write that fails asks for nothing), in the preferences file `catch_up`, before the enqueue; an enqueue that throws leaves them stored; a clock set back is repaired for both values. Code: `library/CatchUpRun.kt`. Tests: `CatchUpRunTest`, `CatchUpRunRealPartsTest` (the real preferences with a failing commit, the real exit read with `ShadowActivityManager`), the wiring test in `TiggidyAppTest` (waits for the coroutine), and the test in `LibraryWorkerTest` that a run's end and the trigger's re-enqueue ask for none; the builder's report lists each as seen red, by a temporary mutation, or not red (five that hold behaviour the code already had). Reviewed by a second subagent (one must-fix: the result of `commit` was dropped; fixed with its test). **Known:** `store` gets its editor through a private function `newEditor()` because lint's `UseKtx` wants the KTX `edit`, which drops the result of `commit`; no suppression was added. The shadow returns records in the order they were added, so "newest first" rests on the platform's documentation and on the phone. **Seen on the phone (Pixel 6, build 2026113001):** with the first build of the rule, 16:43 phone time: task removed at 16:43:19 (`Killing ... remove task`), a song published at 16:43:29, a new process at 16:43:37, 'catch-up run asked for at the start of the process' at 16:43:38.420 (32 s after an earlier ask, so by (a)), WorkManager's `Application was force-stopped, rescheduling.` at .511, the song 'waits for the app to be opened' at 16:44:29 and the notice. With the final build, 17:19: killed at 17:19:33, a song at 17:19:43, a new process at 17:19:51, the catch-up line at 17:19:53.176 (36 minutes after the last ask, inside the 24 hours, so by (a)), the force-stop line at .269, the song 'waits' at 17:20:13 and the notice. Three other tries did not meet the case: the alignment service or a job kept the process alive after the task was removed, and the trigger job noticed the song as before. A start by `MainActivity` after the install (17:04:35) asked for none, as (b) says. **Not seen:** (b) asking after 24 hours; a real swipe in Recents by hand; stock Android.
- **Questions to the owner from the first slice** (SPEC-write-grants, "Questions for the owner from the first slice"):
  - A. May the database stay at version 17 (no step; the state is a text value)? An older build that reads the new value fails in `SongQueue.state`; Android refuses such a downgrade without an explicit adb flag.
  - B. One charging run per pass: with the app open and the phone **not** charging nothing starts until the charger comes (the job's own rule, and "Synchronise now" works for the songs that have a grant). Should a pass that freed songs say so, or ask for a faster start?
  - C. "No grant, no look-up" also in the manual mode? As built it does not apply there (nothing is written, so nothing is needed).
  - D. May "Accept all" depend on grants taken earlier until library-38?
  - E. A pass asks for every song of the queue, DONE ones too (the old build left some waiting for the alignment): one look per song at each start, a request only for songs without a grant.
  - F. One gone song in the queue can keep the other 249 of its batch without a grant until the next opening: filter by the index first?
  - G. Do pipeline-32 and library-38 belong to the release of the first slice?
  - H. The repair at start still sends its own request from the job and waits up to 4 seconds per damaged file until pipeline-32: acceptable?
  - I. (review of the earlier range, 2026-12-19; not decided, not built) After the count change, a song whose grant was taken but whose pass was cancelled before `returnWaiting` stays `WAITING_FOR_GRANT` until the next opening of the app and is no longer announced (`returnWaiting` is called only from `GrantPass.pass`). Should the job return such songs itself at the start of a run? **Answered, owner, 2026-12-19: "Ja"; built as R1 (library-41).**
- The section "Proposed on 2026-12-18" below (the status display, the setup step for the bar) still waits for the owner; the status card's two write-access states (app-shell-92) depend on it.

### Phase 8: LRCLIB asked with one artist name (SPEC-lyrics-artist-fallback, owner, 2026-12-19)
- [x] lyrics-15 (done 2026-12-19, reviewed and mended the same day; not seen on a phone) (M; owner, 2026-12-19; Claude's design, its open questions are in the spec): when the artist tag holds several names and the requests with the whole tag brought no synced lyrics, LRCLIB is also asked (`/api/search`) with the album artist and with the first name of the artist tag, at most two more requests; seen on 2026-12-19 with "Go Nuts!" by "Matstubs, Chain$aw Huey" (plain for the whole tag, synced for "Matstubs"). A remembered miss is not asked earlier (release 8). Tests first: the names, the table of outcomes, the client's requests, the case end to end.
- [ ] Open after the second review of lyrics-15 (2026-12-19, by reading; not decided, not built): (1) question to the owner: a further request that fails for the same name at every run (5xx, timeout) keeps the song `TryLater` for good; nothing is remembered, it never reaches the alignment, costs up to three requests per run, and the list shows nothing for it; three such songs in a row close LRCLIB's door for ten minutes. Should a bound end it (after n runs the whole tag's result is kept)? That needs a count per file (CLAUDE.md, "Memories"). (2) README, the table of what is sent: `lrclib.net` gets "title, artist, album, length"; the further requests send the album artist as the artist; the row's wording is the owner's to approve. (3) `SPEC-pipeline.md`, "LRCLIB statuses": "the run stops handing over, as before" is older text and not what `LibraryRun` does (the song is `SKIPPED` and the run goes on); to be corrected with the next change of that spec. (4) The whole-tag search compares no title and no artist of a record (SPEC-lyrics-artist-fallback, rule 3, left unchanged on purpose).

### Checkpoint: release 7
- Decision of 2026-12-18 (owner, "Release 7 fix", to the question whether release 7 becomes the release of this fix, with the suggestions' unfinished rest in release 8): release 7 ships the write grants and what of the suggestions is finished; the unfinished rest of the suggestions moves to release 8.
- Review of the whole range of phase 7, done again on 2026-12-19 by a fresh subagent at 45dbefe (the first run was lost in a crash; by reading and by 11 test classes, no phone; nothing built from it yet, the owner not asked). No fault that must be fixed before the release; open:
  - [x] R1 (built as library-41, 2026-12-19; not seen on a phone) (should fix; question I above): a song whose grant was taken but whose pass ended before `returnWaiting` (`GrantPass.kt:135`, its only caller) stays `WAITING_FOR_GRANT`; since the count change it is announced nowhere and no run takes it (`SongQueue.next` reads only queued rows). Proposed: at the start of a run the job returns waiting songs that have a grant (a look, no request).
  - [x] R2 (built as app-shell-95, 2026-12-19; not seen on a phone) (should fix; breaks success criterion 4): a song that arrives while the app is open is set aside by the job, and nothing starts a pass (passes start at `onStart`, the first scan, the setup, "Try again"); `GrantNotice.runEnded` only cancels while the app is open; the song waits until the owner leaves and comes back, and the notice comes right after he left. Rule 1's list of "when" has no entry for it.
  - [x] R3 (built as app-shell-96, 2026-12-19; not seen on a phone; owner, 2026-12-19: "Rest wie du gesagt hast", day begins anew when everything announced was settled) (question): the notice's 24 hours count from the last post even when everything announced was settled since (09:00 notice, 09:05 all granted, 14:00 a new download: no notice until the next day).
  - [ ] R4 (owner, 2026-12-19: "Rest wie du gesagt hast": at the owner's own tap the system's dialog is acceptable; the sweep and the alignment service should send nothing without the permission; **release 8, not built**) (question): only `GrantPass.mayAsk` checks `MANAGE_MEDIA`; `GrantTaker.take` is also reached from the owner's write, the undo, "Accept all", and while visible the sweep and the alignment loop, so without the permission the system's dialog could appear there (spec 6, row 2: "the taker sends nothing").
  - [x] R5 (built as app-shell-97, 2026-12-19; not seen on a phone; owner, 2026-12-19: "Rest wie du gesagt hast") (question): `AutomaticSweep` has no grant gate: a stored suggestion without a grant ends refused and counted as kept, is in no count, and is written only at the next periodic run. R6 [x] (built as app-shell-97; not seen on a phone): songs whose alignment waits get no run after a pass (only `back > 0` asks for one), against rule 5 "the work that waited starts by itself".
  - [x] R7 (built as library-42, 2026-12-19; not seen on a phone; owner, 2026-12-19: "Rest wie du gesagt hast") (older than phase 7, widened by it): `WriteGuard.restoreOne` takes a missing stamp for a gone file and deletes row and copy; the stamp's query leaves trashed rows out (CLAUDE.md, "nothing is deleted on the word of a stamp that may be behind"). By reading only.
  - [ ] R8 (owner, 2026-12-19: "Rest wie du gesagt hast": decided after phone step 8; not built) (phone step 8 decides): a turn of the screen cancels the pass and starts a new one, with a new request and wait for a song the system refuses. Smaller: a race of milliseconds between the job's `markWaiting` and the pass's `returnWaiting` (as R1); older log lines name a song or print an exception that may carry a path (`Pipeline.kt:99`, `AlignmentLoop.keep`, `WriteGuard.kt:639`, `Library.kt:437`, `GrantPass.kt:132`); the new pass and taker lines hold counts only.
  - Open questions for the owner from the second review of library-41 and app-shell-95 (2026-12-19; not decided, not built):
    - Answered, owner, 2026-12-19: "Rest wie du gesagt hast" (Claude's recommendations): Q1 accepted for release 7, to be looked at on the Pixel 6 after its update; the card "could not be unlocked" that appears after a pass at a run's end while the app is used stays as built; Q2 stays as a known limit; Q3 is R6 (built, app-shell-97); Q4 and the cost of the counts are measured at phone step 6 (1000 songs) before anything is rebuilt; Q5 was not in the answer and is still open.
    - (Q1) With a system that refuses songs, every newly arrived song starts a pass that requests all songs still without a grant again and shows the card "could not be unlocked" again.
    - (Q2) A grant lost after the last pass, or a file replaced under the same URI, is not asked again at a run's end, only at the next coming to the front (a limit of success criterion 4).
    - (Q3) A song whose alignment result is kept gets its grant from the pass at the service's end, but no run is asked for (`back` is 0), so it is written at the next run (R6, now easier to reach).
    - (Q4) R1 makes one look per waiting song at every run, continuation runs included: about 10 s for 10 000 songs by extrapolation, not measured, and the loop does not check for cancellation meanwhile.
    - (Q5) `SetupWiring` builds a `LibraryRun` without `hasGrant`, so R1 does nothing in that run (a refresh only).
    - Open questions for the owner from the review of R3 to R7 (2026-12-19; not decided, not built):
      - (Qa) A row and copy kept for a volume that never returns have no bound and no way out for the owner: the song cannot be taken back or written again (`repairFirst` refuses it), and the "settled" test of `SuggestionNoticeWiring` needs `rows.writing()` to be empty, so the suggestions notification is never cancelled on an empty read. Should a kept row have a maximum age, or an owner-visible way to drop it? Since the third review a row is also kept for ever when its song was really deleted on a volume with fewer than 5 other known songs (SPEC-write-grants, "The guard of `isGone`"); proposal for release 8, not built: believe "gone" only after the file has been absent for some days, which needs a first-missing time on the row.
      - (Qb) Phone step 13 must answer whether `MATCH_TRASHED` shows this app the trashed rows of songs that other apps downloaded. If not, `isGone` is true for a trashed song of another app, and R7 and its undo fix protect nothing there; the queue's check (`MediaIndex.dropGone`) rests on the same assumption.
      - (Qc) A stored suggestion without `MANAGE_MEDIA` counts as waiting for the app although the pass cannot ask.
      - (Qd, third review, open, not built) `UndoStore.sweep`'s reason `broken` (a step whose part file is missing in the app's own folder, Undo.kt about lines 547-549) forgets ALL steps of the song, newer ones whose parts exist included, while its comment says that only older steps are cut off. Unchanged; no test covers it.
      - (Qe, third review, open, not built) Older log lines in `WriteGuard.restoreOne` (about line 629 and after) still print the row's content URI (an id, no name).
      - Noted: `SongIndexer.removeLocked` on a null stamp forgets the stored suggestions and the owner's "no" answers (reached only through `dropGone`, which counts trashed songs as present); left unchanged, and the "no" answers cannot be restored.
    - Noted: `ModelDownloadWorkerTest.theEnqueuedJobCarriesItsGroupInItsInput` failed once on 2026-12-19 ("job 'models-download' did not end within 20 s, last state ENQUEUED") and passed on every rerun; the reviewer found no link to the new code and no cause.
  - Success criteria by code and tests: 1 not judged (only 11 classes run), 2 the W1 card does not exist (app-shell-92), 3 tested but R3, 4 not met for R2, 5 tested by source reads; 2 to 5 are seen only on a phone.
- [ ] The success criteria of both specs on the Pixel 6; a review of the whole range by a fresh subagent; the checklist.
- [ ] To be tried on the Pixel 6 (library-30): does closing a write descriptor that wrote nothing change the media index's stamp? The library opens the file before it compares the stamps (also at 0ccce83, for the job's writes). Partly answered on 2026-12-16 (evening): closing an unwritten descriptor left the stamp unchanged for the shell user; the app's own access was not tested.
- [ ] To be tried on the Pixel 6 (library-32): "Accept all" over several songs with the app closed (expedited quota used up and not, no write dialog per song, the run ends and "Take back the last run" takes it back as one run). Partly answered on 2026-12-16 (evening): with the app closed it is answered for four songs (no dialog); the expedited quota was not read.

## Proposed on 2026-12-18, not confirmed by the owner

Nothing of either entry is built before the owner confirms its spec and answers its open questions. The owner having made release 7 the fix release ("Release 7 fix", 2026-12-18), the status display (`SPEC-status.md`) and the setup step for the bar (`SPEC-setup-bar.md`) are not built in release 7 and stay unconfirmed drafts for release 8 (Claude's reading of the decision; the owner saw both drafts on 2026-12-18 and has not yet answered their questions). Both specs are
drafts (`SPEC-status.md`, `SPEC-setup-bar.md`), as Claude wrote them on 2026-12-18; the owner's own words are quoted.

### The status display (SPEC-status.md, DRAFT)
The owner on 2026-12-18: "Woher sehe ich, wie weit die App mit der Analyse ist? ... Es sollte irgendwo eine sinnvolle
Info geben, wie der Zustand ist". Numbers continue release 7's (app-shell-79, library-32, pipeline-28 were the last).
- [ ] library-33 (S): `run_journal` table, its store (write, last n, bound 100, no titles), version step, tests (9, 10, 11)
- [ ] library-34 (S): journal row in the job's `finally`, progress notification at run start, and the run's progress (done, left) as a flow for state 2 (12, 9 for the job). After library-33
- [ ] app-shell-80 (M): first slice: facts (plug, network, WorkManager state, run lock, journal, work-left summary `WorkLeft` shared with the dialog and the notice) and the resolver with states 1, 2, 3, 5, 6, 10, 11, the card, the refresh (5), texts EN; answers the owner's question on the phone (charger, network, working, last run). After library-34
- [ ] pipeline-29 (S): hearing kind in `AligningNow`, the service's journal row (`finally` at `AlignmentService.kt:96-107`), no second truth with the notification. After library-33
- [ ] library-35 (S): process-wide holder of `ServiceBreaker` and `LyricsLater` with a "closed until" accessor (the factory is built in `TiggidyApp.kt:23` and the fields are private)
- [ ] app-shell-81 (M): states 4, 7, 8, 9, the button, the dialog's "running" line for hearing, texts EN. After app-shell-80, pipeline-29, library-35
- [ ] app-shell-82 (M): settings: "What the app is doing" (14). After app-shell-80, 81
- [ ] app-shell-83 (S): German strings for all of it (15), native-graphics tests. After app-shell-80 to 82, the owner's texts
- [ ] app-shell-84 (S): F4's text and F6's dialog line (only if the owner says so)
- [ ] library-36 (S): F1, F5 (follow-ups with a delay), each with its table of ways to end. After library-33
- [ ] pipeline-30 (S): F2, F3 (follow-up after the service, journal and card line). After library-33, app-shell-81

The first slice (app-shell-80 after library-33 and library-34) is releasable by itself; the rest can follow in release 7
or 8 as the owner decides. Open questions: see the end of SPEC-status.md (six, among them which of F1 to F6 go in).

### The setup step for the bar (SPEC-setup-bar.md, DRAFT)
The owner on 2026-12-18: "bei der Einrichtung fehlt, welche Infos man alle kontrolliert haben möchte. Am besten alle,
die wir aktuell haben, als Standard machen, aber die Möglichkeit geben, das zu ändern". The spec still names its tasks
app-shell-B1 to B5; here they are numbered after the status display's last app-shell number (84), so B1 is
app-shell-85 and so on. Whether it is release 7 or 8 is the spec's open question 1.
- [ ] app-shell-85 (S) (spec: B1): `SetupStep.BAR`, `SetupFacts.bar/barChosen`, `SetupStore.bar_chosen`, `Settings.setBar`, the filter of the model steps in `stepStatuses`, `missingSteps`; state tests, red first
- [ ] app-shell-86 (S) (spec: B2): `SetupFlow` `selectBar`/`confirmBar` as the mode's, `SetupRoute`/`SetupWiring` hand-over, the update path test
- [ ] app-shell-87 (M) (spec: B3): the screen (`SetupScreen`, `SetupTexts`), strings in English and German, the icon
- [ ] app-shell-88 (S) (spec: B4): picture tests in both languages and the native layout test (font scale 2.0)
- [ ] app-shell-89 (S) (spec: B5): the entry in SPEC-whats-new's window for this release, the SPEC-app-shell paragraph; the run on the Pixel 6

## Open in phase 2 (2026-12-15, review gaps, day ended)

- A (a cover's bookkeeping kept with its suggestion): done, commit 813ffa4.
- D (races): done 2026-12-16. The follow of a song's rows runs inside the song's claim (`moved`, before the song is let go); the safety
  copy goes after the check passed, and when the follow cannot be done at once a small `following` row stays until it has happened, never
  writing to the file; `store()` is one transaction that never replaces a newer stamp's row. `WriteFollowTest`, `SuggestionStoreRaceTest`,
  spec text in SPEC-suggestions ("Review of phase 2, races") and SPEC-library.
- C (repair at start after a switch to manual, a really interrupted write in each state, spec text): done 2026-12-16. The repair reads the file first and asks for write access only for a copy that goes back; a late media index keeps a small `following` row; owner's decision of 2026-12-16: an edit whose undo step was not kept whole is put back at the next start, in both modes. `RepairAtStartInManualModeTest`, spec text in SPEC-suggestions ("Release 7, the repair at start"), SPEC-library and SPEC-undo.
- B (`ManualModeWritesNothingTest` over M4A, Ogg Vorbis and Opus as well, seen red with the gate open): done 2026-12-16. Seven formats of songs through the job, the alignment, the check and the hearing; checksum, length and time of change, no request for write access, no file opened for writing; suggestions asserted per song; the automatic counterpart changes every song's file (the check's song: the file or its `.lrc`). Seen red in a scratch worktree with the manual mode routed to the automatic write.
- Three proofs that tests can fail (quality check beginnings, noes kept in `onGone`, `Declined.nameSaid`): done 2026-12-16. Run in a scratch worktree against the state before bb2807d (`QualityStep`, `QualityMemory`, `Declined.nameSaid` as they were, `goneFollow` forgetting the noes whatever the flag): `QualityLeftAloneTest` (2 tests), `DeclinedTest` and `SuggestionsAlongTheStampTest` all seen red at run time, not at compile time; `SongIndexerTest` gained a test that the indexer says whether the file is really gone.

## Risks

| Risk | Impact | Mitigation |
|---|---|---|
| A write that goes past the gate | High | The type of the gate; the test over every caller; checksums on the phone |
| A song worked on again and again, because its file never gets better | High | pipeline-27 before the screens; a test that counts requests over ten runs |
| So many differences that nobody reads them | Medium | Counted on the real library in Phase 5 before it goes in |
| A night's suggestions lost by a stamp that is behind | Medium | pipeline-28; nothing deleted on the word of such a stamp (CLAUDE.md) |


