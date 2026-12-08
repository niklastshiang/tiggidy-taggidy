# Manual check: library (SPEC-library success criteria)

Written 2026-11-29 for library-10. Run it on the owner's Pixel 9 Pro XL (GrapheneOS) with the debug
build, when the owner hands over the phone (owner, 2026-11-29). Record the date, the GrapheneOS
build and the result of each step in the commit that closes the module's checkpoint.

Before you start:

- `scripts/run.sh` installs and starts the debug build. adb runs inside the toolbox container
  `tiggidy`.
- Test songs come from real downloads in the phone's browser, not from `adb push`: a pushed file
  stays `IS_PENDING` (spike library-1).
- Test songs go into a folder under `Music/` (e.g. `Music/TiggidyTest/`), not `Download/`, so the
  owner's player finds them without copying by hand (owner, 2026-11-29). For a player check use a
  real, decodable MP3 that is long enough for the player's library (Booming hides short tracks); a
  file of zeroed MPEG frames is read by `lofty` but not played. Files can also be created through
  the media index with `adb shell content insert` and `content write` (not pending, unlike
  `adb push`). Serve copies from the PC with
  `python3 -m http.server 8765 --bind 127.0.0.1` and `adb reverse tcp:8765 tcp:8765`.
- Logs: `adb logcat -s TiggidyLibrary:* TiggidySink:I`.
- Jobs: `adb shell dumpsys jobscheduler | grep -A5 ng.tshia.tiggidytaggidy`. To run a job now:
  `adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler ng.tshia.tiggidytaggidy <id>`.
- The launcher shows two extra entries in the debug build: "Tiggidy setup (debug)" and
  "Tiggidy queue (debug)".

| # | Criterion (SPEC-library) | Steps | Pass when |
|---|---|---|---|
| 1 | **Passed after the fix (a383fa9):** with GrapheneOS's Network permission on, the periodic job ran by itself, and the trigger job started by itself seconds after new files appeared, also with the screen locked; before, without `INTERNET`, no job started (`spikes/job-start`). |
| 2 | Tags written and a `.lrc` next to each song, no dialog beyond the setup | Queue screen, "Test write (first song)", with the app in the foreground and again from a background job run. `.lrc`: see "Open" below. | "Test write: WRITTEN" both times, no dialog visible. |
| 3 | A song another app is still writing (`IS_PENDING`) is not touched until it is finished | Start a large download in the browser and refresh the queue screen while it is still running; refresh again when it is finished. | Not listed while downloading; listed (NEW) after it finished. |
| 4 | Songs outside `Music/` and `Download/`, and other file types, are never opened | Put an MP3 into `Podcasts/` and a `.wav` and a `.txt` into `Download/`. Refresh. | None of them is listed. |
| 5 | A song changed between reading and writing is skipped and picked up later | Needs a writer with a pause between reading and writing (pipeline, or a debug sink). JVM test covers it: `MediaLibraryTest` (CHANGED), `LibraryRunTest` (skipped songs back at the next run). | When a writer exists: the changed song shows as skipped and is handed over again in the next run. |
| 6 | The existing library is queued once as backlog, new songs first, progress survives a restart | Fresh install, grant everything, open the queue screen. Download one song. Restart the phone, open the queue screen. | Existing songs listed as BACKLOG, the new one as NEW at the top; after the restart the same states. |
| 7 | With a permission revoked, the job pauses and a notification names it | Revoke "Media management apps" in Settings. Force a job run. Grant it again, run again. | Notification "Tiggidy Taggidy is paused / Missing: MANAGE_MEDIA"; it goes away after the next run with everything granted. |
| 8 | Changing the check interval re-schedules the periodic run; the value survives a restart | Setup screen: choose 1 h. Check `dumpsys jobscheduler`. Restart the phone, open the setup screen. | The periodic job's interval follows (1 h); after the restart "1 h (selected)". |
| 9 | `scripts/check.sh task` green, Kotlin line coverage ≥ 95 % (85 % since ADR 0010 and 0011) | `scripts/check.sh task`; `./gradlew :app:koverLogDebug` in the container. | Green, coverage ≥ 95 %. |

Also on the phone, from the library tasks (details in `tasks/todo.md`, "Phone steps for library"):
the GrapheneOS hint on the setup screen; the first run of
`MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS`; the texts of the setup screen and the two
notifications for the owner to approve (first versions).

## Run on 2026-11-29

GrapheneOS build 2026111801, Android 17, debug build at 5edd57d/65ba342, phone on USB at the PC
(counts as plugged in for the app), Wi-Fi validated and unmetered.

| # | Result |
|---|---|
| 1 | **Passed after the fix (a383fa9):** with GrapheneOS's Network permission on, the periodic job ran by itself; before, without `INTERNET`, no job started (`spikes/job-start`). The trigger path ran by itself in the spike (W2); in the app it is still to be seen after a real download. |
| 2 | **Passed** (7eb9690, debug sink): tags written and a `.lrc` created next to test files in `Download/` and `Music/…`, from a job that started by itself in the background, with no dialog; a foreign `.lrc` was left alone. |
| 3 | Passed: the `adb push`ed pending file was left out; the download was queued after it finished. |
| 4 | Passed for folders (`Podcasts/`, `Android/` …); other file types only by the JVM tests. |
| 5 | JVM tests only (`MediaLibraryTest` CHANGED, `LibraryRunTest` skipped songs back at the next run); a change between reading and writing could not be produced on the phone. |
| 6 | Passed, including a restart (queue and generation unchanged, jobs rescheduled 34 s after boot). |
| 7 | Passed. |
| 8 | Interval change passed; the stored value survived a reinstall and a restart (a changed value across a restart was not shown: the tap meant to set 30 min missed). |
| 9 | Passed (192 tests, 99.36 %). |

## Open (as of 2026-11-29; `pipeline` exists since 2026-12-02)

- **Criteria 1, 2 and 5 end to end before `pipeline` exists.** The placeholder sink only logs
  and leaves every song queued, and nothing passes `.lrc` text yet. Checking the whole path now
  (written tags, a `.lrc` next to the song, skips, work pieces) needs a debug-only sink that
  rewrites the first byte and writes a short `.lrc`, switched on from the debug setup screen. That
  is a switch for tests, so it is the owner's decision; without it these parts are checked once
  `pipeline` exists.
