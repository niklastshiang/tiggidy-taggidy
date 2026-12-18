# Spike write-grants: can a write request or a granted write run in the background?

**Short answer: a request from the background is blocked; a batch grant taken while a window is visible lets jobs write unattended (measured up to 19 minutes, screen off and locked).**

Run on 2026-12-18 on the owner's Pixel 9 Pro XL, Android 17, GrapheneOS build 2026121601, with the throwaway app in this folder (`ng.tshia.tiggidytaggidy.spike.grants`).
Permissions of the spike: `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION`, `POST_NOTIFICATIONS` (`pm grant`), `MANAGE_MEDIA`
(`appops set ... MANAGE_MEDIA allow`).

Correction of fact (2026-12-18): the Pixel 9 took an update that morning and restarted at 08:34 phone time (boot reason `reboot,ota`, read on the phone at 10:13). The block was first seen at 08:10 on GrapheneOS 2026121001; the visible write at 08:40 and every measurement of `spikes/write-grants` ran on 2026121601. So the block holds on both builds, and the way out is measured on the newer one.

Test files: 300 silent WAV files `Music/TiggidySpikeGrants/g000.wav` to `g299.wav`
(8 KB each, made by a script), pushed with `adb push`, indexed with one `MEDIA_SCANNER_SCAN_FILE` broadcast per file. That
leaves `IS_PENDING=1` on all but the first; the per-file scan clears it. `content query` showed
`owner_package_name=com.android.shell`, `is_pending=0` for all 300: the files are foreign to the spike. No file of the
owner was touched.

**Two runs.** The first half (questions 1, 2, 6) ran at 08:47 to 09:00 and the phone was then taken back by the owner. The
second half (questions 3, 4, 5, the expedited variant, the design question) ran at 09:29 to 09:54 after he left the phone
to the spike; it used a rebuilt APK (new uid 10217 instead of 10046) and a second set of files `h000.wav` to `h099.wav` (same
way, foreign-owned) beside `g000` to `g299`. Question 5 was not needed because question 4 did not fail.

## Answers

| Question | Answer | Evidence |
|---|---|---|
| Control: from a visible activity, is a single request silent and does the write work? | **Yes.** | 08:47:54: `REQ host=activity mode=A` -> `MediaProvider: Granted permission to 1 items` -> `grantAfter=true after 164 ms` -> `WRITE ... ok=1 fail=0 dateModifiedMoved=1`. No dialog needed (MANAGE_MEDIA). |
| 1. Baseline: from a WorkManager job (task not visible), is each of (a) ALLOW_ALWAYS, (b) the deprecated ALLOWED, (c) no options blocked? | **Yes, all three, 3 times each (9 of 9).** The mode does not matter. | `ActivityTaskManager: START u0 {act=create_write_request ... PermissionActivity} ... (realCallingUid=10046) (BAL_BLOCK) result code=102`, then `REQ ... grantAfter=false after 5 s`, then `WRITE ... RecoverableSecurityException: ...spike.grants has no access to content://media/external/audio/media/42459`. Fields of the blocked lines: `callerStartMode: MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_SENDER_CAN_START; balAllowedByPiCreator: BSP.NONE; resultIfPiCreatorAllowsBal: BAL_ALLOW_PERSISTENT_SYSTEM_PROCESS; realCallingUidHasVisibleActivity: false; realCallingUidProcState: TRANSIENT_BACKGROUND; resultIfPiSenderAllowsBal: BAL_BLOCK`. Only the sender's mode field differs: (a) `realCallerStartMode: ..._ALWAYS`, `balAllowedByPiSender: BSP.ALLOW_BAL`; (b) `..._ALLOWED`, `ALLOW_BAL`; (c) `..._SYSTEM_DEFINED`, `BSP.ALLOW_FGS`. In all three `resultIfPiSenderAllowsBal` is `BAL_BLOCK`. |
| 1b. The same from a foreground service of type `mediaProcessing` (started with `am start-foreground-service`) | **Blocked, 9 of 9.** | `realCallingUidProcState: FOREGROUND_SERVICE`, `realCallingUidHasVisibleActivity: false`, `resultIfPiSenderAllowsBal: BAL_BLOCK`, `BAL_BLOCK result code=102`, write refused. |
| 2a. Within the grace period (request 2 to 3 s after the activity's `onStop`, job started just before Home) | **Blocked, 9 of 9** (A, B, C three times each). | `onStop` 08:52:19.880, `REQ` 08:52:21.904: `BAL_BLOCK result code=102`; same for the other eight runs. A grace period for the sender, if it exists on this build, does not apply to a request sent through the media provider's PendingIntent. |
| 2b. After the task was swiped away (real swipe in Recents; the process was gone afterwards, `pidof` empty; the delayed job started a new process) | **Blocked** for A (3 runs: g040, g043, g046), B (g041, g044, g047) and C (g048; g050 to g052 also showed two `BAL_BLOCK` lines at 09:00:15 and 09:00:22, the third was not read before the stop). A killed job is re-run by WorkManager. | `BAL_BLOCK result code=102` with `realCallingUid=10046` after each swipe. |
| 3. Batch from a visible activity (N = 5, 50, 300): dialog? result code? time? | **Silent, no tap needed; `RESULT_OK` (-1); 136 ms (5 files), 257 to 751 ms (50), 1466 ms (300).** The media provider's `PermissionActivity` is displayed for a fraction of a second and finishes by itself (09:29:12.031 "Displayed ...PermissionActivity: +53ms", closed 09:29:12.639). The grants are applied a little after the result: a `check` 40 ms after a job's request counted 19 of 50, 400 ms later 50 of 50; after the activity's result 50 of 50 at once. | `BATCH n=50 done=true resultCode=-1 after 751 ms`, `MediaProvider: Granted permission to 50 items on external to ...spike.grants`, `CHECK ... grants=50/50`; `n=5 ... after 136 ms`, `n=300 ... after 1466 ms ... grants=300/300`; the write that follows: `ok=2 fail=0 dateModifiedMoved=2`. |
| 4. After the batch grant, can the files be written from the background without a new request? | **YES, in every case measured, up to 19 minutes, with the screen off and the keyguard showing.** The grant does not end with the activity, the task, the process, or a write. It is a stored URI grant of the app (uid), not tied to the activity in practice. | See the table below. |
| 5. Foreground service holding the grant | **Not needed** (question 4 did not fail). Not measured. | - |
| 7. Expedited work (as "Accept all" uses it) sends a request from the background | **Blocked.** | 09:34:08 (fresh file, not granted): `BAL_BLOCK result code=102` for `realCallingUid=10217`, `grantAfter=false after 5015 ms`, write `RecoverableSecurityException`. |
| 8. A JOB of the same process sends the batch request while the spike's activity is visible: granted? | **Yes.** | 09:34:25.291 `REQ host=job mode=A h010.wav..h059.wav grantBefore=false`, `ATM START (realCallingUid=10217) (BAL_ALLOW_VISIBLE_WINDOW [realCaller]) result code=0`, `MediaProvider: Granted permission to 50 items`; 12 s later, after Home, a job: `CHECK grants=50/50`, `WRITE ok=2 fail=0 dateModifiedMoved=2`. So the app can take the batch grant whenever the owner opens it, from a job, without a tap (the grant request must start while the window is visible). |
| 6. What makes the sender pass? | **A visible window of the same uid, nothing else seen.** | By accident, 08:56:54: a job's request C went through while the spike's own activity had been launched in the same process 1.5 s before (`ATM START ... (realCallingUid=10046) (BAL_ALLOW_VISIBLE_WINDOW [realCaller]) result code=0`, `Granted permission to 1 items`, `grantAfter=true after 126 ms`, write ok, date_modified moved). So a request from a job passes while any activity of the app is visible, and the call is the job's, not the activity's. |

## Question 4 in detail (grant by a visible activity at time 0, then writes from jobs)

| Case | Time after the grant | Result | Log |
|---|---|---|---|
| (a) at once after Home | 9 s (job 0.4 s after `onStop`) | write ok (new files, and a second write of two files written before by the activity) | 09:29:21 `CHECK host=job grants=50/50`; `WRITE g102..g104 ok=3 dateModifiedMoved=3`; `WRITE g100..g101 ok=2 dateModifiedMoved=2` |
| (c) task swiped away, process gone, new process started by the job | 46 s | write ok | 09:30:48 pid 21398 (before: pid 21147, `pidof` empty after the swipe): `CHECK grants=50/50`, `WRITE g151..g153 ok=3`, `WRITE g150 ok=1` (g150 written once in the activity) |
| (d) process killed (`am kill`, `pidof` empty) and started again by its job | 2.5 min | write ok | 09:31:50 pid 21557: `CHECK grants=45/45`, `WRITE g105..g106 ok=2`, `WRITE g100 ok=1` (third write of g100) |
| (e) second write to a file already written | any of the above, and 19 min | ok every time; **a write does not end the grant** | 09:54:15 `WRITE h060 ok=1 dateModifiedMoved=1`, h060 first written 09:35:05 |
| screen off, keyguard showing (`isKeyguardShowing=true`, `mWakefulness=Dozing`), job 20 s after sleep | 25 s | write ok | 09:35:29 `CHECK grants=40/40`, `WRITE h061..h062 ok=2` |
| (b) 1 min (screen off) | 66 s | write ok | 09:36:09 `CHECK 40/40`, `WRITE h065..h066 ok=2 dateModifiedMoved=2` |
| (b) 5 min (screen off; JobScheduler ran it late) | 6 min 57 s | write ok | 09:42:00 `CHECK 40/40`, `WRITE h070..h071 ok=2` |
| (b) 15 min (screen off; ran late) | 19 min 9 s | write ok | 09:54:12 `CHECK 40/40`, `WRITE h080..h081 ok=2`, `h060 ok=1` |

The grant never ended in any of these. What "tied to the lifecycle of the Activity" means in fact on this build: nothing
that ends it within 19 minutes; not the activity's stop, the task's removal, the process's death, the screen going off with
the phone locked, nor a write. How long it does last (hours, a reboot, a media rescan or edit of the file by another app)
was not measured.

## What follows (the conditions of an unattended batch)

A write request goes through only while the app's uid has a visible window (the activity, or a job or service of the same
uid while the window is up): then it is silent (MANAGE_MEDIA), takes a few hundred ms for 50 files and 1.5 s for 300, and
returns `RESULT_OK`. The request can be sent by a job, not only by the activity. The grant it creates stays with the app:
later writes through the content resolver work from a job, an "expedited" job or after the process died, with the screen
off and the phone locked, at least 19 minutes, and repeated writes to the same file work. A request sent without a visible
window (job, expedited job, foreground service, within 3 s after leaving, after a swipe) is blocked with any of the three
sending modes, so a file that is not yet granted cannot be written unattended. So an unattended batch works for files whose
grant was taken in advance during a visible moment, for as long as the grant lasts; new songs that arrive later need a new
visible moment (or a wider permission). Wait for the grants to be applied (a few hundred ms after the request returns) before
the first open.

## Not measured, and why

- How long a grant lasts beyond 19 minutes (hours, overnight, after a reboot), and whether a change to the file by another app
  or a rescan removes it: the owner's 20 minutes were used up by the waits.
- Whether the grant survives deleting and re-adding the file; whether the 2000-URI limit applies as documented.
- Another phone, another GrapheneOS build or stock Android: only the one Pixel 9 and its build were measured.
- Question 5 (foreground service): not needed.
- Foreground service at the 15 minute point and `w` mode: only `rw` was used.
- Writes of real songs (the test files are 8 KB WAVs): the grant is per URI and does not depend on the format.
- Another agent's or the owner's requests were seen blocked in the same log (`realCallingUid=10223`, not the spike): the main
  app's own background requests at 09:35 to 09:36, consistent with question 1.

## Clean-up on the phone (first run 09:12, second run 09:54)

Both times: `pm uninstall` -> Success; `content delete` of the rows with `relative_path='Music/TiggidySpikeGrants/'` and
`rm -rf /sdcard/Music/TiggidySpikeGrants`; `content query` on `audio/media` (by `relative_path`) and on `external/file`
(`_data LIKE '%TiggidySpikeGrants%'`) both "No result found."; `ls` of the folder: no such file; `pm list packages | grep -c
spike.grants` -> 0; `/data/local/tmp` empty; `KEYCODE_SLEEP` sent (`mWakefulness=Dozing`). The first run also deleted its screenshot.


## How to repeat

```sh
./gradlew -p spikes/write-grants :app:assembleDebug
adb install -r spikes/write-grants/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant ng.tshia.tiggidytaggidy.spike.grants android.permission.READ_MEDIA_AUDIO   # and ACCESS_MEDIA_LOCATION, POST_NOTIFICATIONS
adb shell appops set ng.tshia.tiggidytaggidy.spike.grants MANAGE_MEDIA allow
# test files: 300 WAVs named g000.wav.. pushed to /sdcard/Music/TiggidySpikeGrants/, then one
# am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/TiggidySpikeGrants/gNNN.wav per file
# visible activity, one request for 50 files, then the commands run on the phone side:
adb shell am start -n ng.tshia.tiggidytaggidy.spike.grants/.SpikeActivity --es seq "batch 100 149; check 100 149; write 100 104"
# (files h000..h099 were a second set, named h so that they sort after g)
# the background probes (job, 60 s delay; add --ei exp 1 for expedited work; or the service: am start-foreground-service ... --es seq "...")
adb shell am broadcast -n ng.tshia.tiggidytaggidy.spike.grants/.CmdReceiver --es seq "check 100 149; write 105 109" --ei delay 60
adb logcat -d -v threadtime | grep -E "GrantSpike|PermissionActivity|Background activity launch|BAL_"
```
The commands (`;`-separated, in `Spike.kt`): `mark`, `sleep`, `req A|B|C FROM TO`, `check FROM TO` (grants held, no write),
`write FROM TO [rw|w]`, `batch FROM TO`, `finish`, `awake MS`, `exit`.
