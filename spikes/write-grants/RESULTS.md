# Spike write-grants: can a write request or a granted write run in the background?

**Status, 2026-12-18: half done.** Questions 1, 2 and 6 were measured on the owner's Pixel 9 Pro XL (GrapheneOS
2026121001). Questions 3, 4 and 5 (the batch from the foreground, and whether its grant outlives the activity) were NOT
measured, because the owner needed the phone. The APK in `app/build` was built before the two `@Suppress` lines were
removed from `Spike.kt`, and the spike app is no longer on the phone: the next run must build first and may show a
deprecation warning.

Run on 2026-12-18 on the owner's Pixel 9 Pro XL, Android 17, GrapheneOS build 2026121601 (as the phone reported it that
morning; ADR 0007 names 2026121001, not re-read), with the throwaway app in this folder (`ng.tshia.tiggidytaggidy.spike.grants`).
Permissions of the spike: `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION`, `POST_NOTIFICATIONS` (`pm grant`), `MANAGE_MEDIA`
(`appops set ... MANAGE_MEDIA allow`). Test files: 300 silent WAV files `Music/TiggidySpikeGrants/g000.wav` to `g299.wav`
(8 KB each, made by a script), pushed with `adb push`, indexed with one `MEDIA_SCANNER_SCAN_FILE` broadcast per file. That
leaves `IS_PENDING=1` on all but the first; the per-file scan clears it. `content query` showed
`owner_package_name=com.android.shell`, `is_pending=0` for all 300: the files are foreign to the spike. No file of the
owner was touched.

**This spike is incomplete: questions 3 to 5 (the batch, and whether its grant outlives the activity) were NOT measured.**
The owner started using the phone (WhatsApp, a call, then the Tiggidy Taggidy app in the foreground) while the spike ran, and
every one of those tests needs the spike's own activity on the screen. It was stopped and cleaned up instead of taking the
screen from him. The code for them is in place (`batch`, `check`, `write`, delayed jobs, the service); see "How to repeat".

## Answers

| Question | Answer | Evidence |
|---|---|---|
| Control: from a visible activity, is a single request silent and does the write work? | **Yes.** | 08:47:54: `REQ host=activity mode=A` -> `MediaProvider: Granted permission to 1 items` -> `grantAfter=true after 164 ms` -> `WRITE ... ok=1 fail=0 dateModifiedMoved=1`. No dialog needed (MANAGE_MEDIA). |
| 1. Baseline: from a WorkManager job (task not visible), is each of (a) ALLOW_ALWAYS, (b) the deprecated ALLOWED, (c) no options blocked? | **Yes, all three, 3 times each (9 of 9).** The mode does not matter. | `ActivityTaskManager: START u0 {act=create_write_request ... PermissionActivity} ... (realCallingUid=10046) (BAL_BLOCK) result code=102`, then `REQ ... grantAfter=false after 5 s`, then `WRITE ... RecoverableSecurityException: ...spike.grants has no access to content://media/external/audio/media/42459`. Fields of the blocked lines: `callerStartMode: MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_SENDER_CAN_START; balAllowedByPiCreator: BSP.NONE; resultIfPiCreatorAllowsBal: BAL_ALLOW_PERSISTENT_SYSTEM_PROCESS; realCallingUidHasVisibleActivity: false; realCallingUidProcState: TRANSIENT_BACKGROUND; resultIfPiSenderAllowsBal: BAL_BLOCK`. Only the sender's mode field differs: (a) `realCallerStartMode: ..._ALWAYS`, `balAllowedByPiSender: BSP.ALLOW_BAL`; (b) `..._ALLOWED`, `ALLOW_BAL`; (c) `..._SYSTEM_DEFINED`, `BSP.ALLOW_FGS`. In all three `resultIfPiSenderAllowsBal` is `BAL_BLOCK`. |
| 1b. The same from a foreground service of type `mediaProcessing` (started with `am start-foreground-service`) | **Blocked, 9 of 9.** | `realCallingUidProcState: FOREGROUND_SERVICE`, `realCallingUidHasVisibleActivity: false`, `resultIfPiSenderAllowsBal: BAL_BLOCK`, `BAL_BLOCK result code=102`, write refused. |
| 2a. Within the grace period (request 2 to 3 s after the activity's `onStop`, job started just before Home) | **Blocked, 9 of 9** (A, B, C three times each). | `onStop` 08:52:19.880, `REQ` 08:52:21.904: `BAL_BLOCK result code=102`; same for the other eight runs. A grace period for the sender, if it exists on this build, does not apply to a request sent through the media provider's PendingIntent. |
| 2b. After the task was swiped away (real swipe in Recents; the process was gone afterwards, `pidof` empty; the delayed job started a new process) | **Blocked** for A (3 runs: g040, g043, g046), B (g041, g044, g047) and C (g048; g050 to g052 also showed two `BAL_BLOCK` lines at 09:00:15 and 09:00:22, the third was not read before the stop). A killed job is re-run by WorkManager. | `BAL_BLOCK result code=102` with `realCallingUid=10046` after each swipe. |
| 3. Batch from a visible activity (N = 5, 50, 300): dialog? result code? time? | **Not measured** (see above). Single file: no dialog, 164 ms. | - |
| 4. Does a granted batch allow writes from the background (at once, 1/5/15 min, swiped, process killed, second write)? | **Not measured.** | - |
| 5. Does a grant hold for a foreground service started while the activity was visible? Does the service's own new request pass? | **Not measured.** The second part is answered for the job and for a service started from the background: no (1b). | - |
| 6. What makes the sender pass? | **A visible window of the same uid, nothing else seen.** | By accident, 08:56:54: a job's request C went through while the spike's own activity had been launched in the same process 1.5 s before (`ATM START ... (realCallingUid=10046) (BAL_ALLOW_VISIBLE_WINDOW [realCaller]) result code=0`, `Granted permission to 1 items`, `grantAfter=true after 126 ms`, write ok, date_modified moved). So a request from a job passes while any activity of the app is visible, and the call is the job's, not the activity's. |

## What follows (for the conditions of an unattended batch)

From these measurements alone: a request sent from the background (job, foreground service, within 3 s after the activity
left, after a swipe), with any of the three modes, never starts the media provider's `PermissionActivity` on this build, so
no grant arrives and the write fails with `RecoverableSecurityException`. A request goes through only while the app's uid
has a visible window; it is then silent (MANAGE_MEDIA), and the write follows within about 150 ms. Whether a grant taken
that way (one request, many files) survives the activity going away, which would make an unattended batch possible, was the
key question and is **open**: run the commands under "How to repeat".

## Not measured, and why

Questions 3 to 5, and the 1, 5 and 15 minute waits: the owner used the phone during the run. Also not measured: the
expedited-work variant of the baseline ("Accept all" uses it), `am kill` of the process with a grant held, the second
write to a granted file. The first swipe runs overlapped (my script started the next activity while the previous job was
still running); only the lines named above are used.

## Clean-up on the phone (2026-12-18, 09:12)

`pm uninstall` -> Success; `content delete` of the rows with `relative_path='Music/TiggidySpikeGrants/'` and `rm -rf
/sdcard/Music/TiggidySpikeGrants`; `content query` on `audio/media` (by `relative_path`) and on `external/file` (`_data LIKE
'%TiggidySpikeGrants%'`) both say "No result found."; `ls` of the folder: no such file; `pm list packages | grep -c spike.grants`
-> 0; the screenshot `/data/local/tmp/rc.png` deleted; `KEYCODE_SLEEP` sent (`mWakefulness=Dozing`).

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
# the background probes (job, 60 s delay; or the service: am start-foreground-service ... --es seq "...")
adb shell am broadcast -n ng.tshia.tiggidytaggidy.spike.grants/.CmdReceiver --es seq "check 100 149; write 105 109" --ei delay 60
adb logcat -d -v threadtime | grep -E "GrantSpike|PermissionActivity|Background activity launch|BAL_"
```
The commands (`;`-separated, in `Spike.kt`): `mark`, `sleep`, `req A|B|C FROM TO`, `check FROM TO` (grants held, no write),
`write FROM TO [rw|w]`, `batch FROM TO`, `finish`, `awake MS`, `exit`.
