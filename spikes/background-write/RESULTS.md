# Spike library-1: background write on the owner's phone

Run on 2026-11-28 on the owner's Pixel 9 Pro XL, Android 17 (SDK 37), GrapheneOS build
2026111801, with the throwaway app in this folder. Permissions granted in the app: `READ_MEDIA_AUDIO`,
`ACCESS_MEDIA_LOCATION`, `POST_NOTIFICATIONS`, and `MANAGE_MEDIA` (Settings → Media management apps).
The app wrote only to files named `tiggidy-spike*` (copies of two of the owner's songs) and wrote
back the byte it had read.

## Answers

| Question | Answer | Evidence |
|---|---|---|
| (a) Does `createWriteRequest` pass without a dialog from a background job? | **Yes**, twice. | 21:07:48: Telegram in the foreground, the spike app not visible. The job sent the request's `PendingIntent`; MediaProvider's `PermissionActivity` started and finished itself within 70 ms (event log: launch, finish `app-request`, destroy), with nothing to see. One second later the song opened `"rw"` and the write went through; before the request it was refused (`SecurityException … has no access`). Repeated at 21:35:39 with the clock app in the foreground: the same, write allowed after 1 s. |
| (b) May the job start a `mediaProcessing` foreground service? | **No**, in all three variants. | `ForegroundServiceStartNotAllowedException` for WorkManager's `setForeground`, for `startForegroundService` of an own service from the job, and for the same from an expedited job. |
| (c) Can a `.lrc` be created through the media index? | **Yes**, in `Download/` and in `Music/`. | 21:07:49 and 21:35:40: `.lrc` next to the song in `Download/` through `MediaStore.Downloads`. 21:35:40: `Music/TiggidySpike/probe.lrc` through `MediaStore.Files` with MIME type `application/lrc`. |
| (d) Does the content-URI trigger fire? | **Yes**, for a browser download into `Download/`. | The job's triggered URIs held the new song's URI. |
| (e) Is audio in `Download/` in `MediaStore.Audio.Media`? | **Yes.** | The browser download appeared there with `GENERATION_ADDED` above the stored generation. |

## Findings beyond the questions

1. **Charging from a PC's USB port does not count as charging for jobs.** At 500 mA, JobScheduler
   reported "Stable power: false", and the constraint "charging" stayed unmet, while the battery
   showed "charging". The job ran only when forced with `adb shell cmd jobscheduler run -f -n
   androidx.work.systemjobscheduler <package> <id>`. On a mains charger it did not
   start on its own either (unattended run below).
2. **A file pushed with `adb push` stays `IS_PENDING = 1`** (still after 9 minutes), so the app
   correctly leaves it alone. Tests must use real downloads, not `adb push`.
3. **Long work cannot move into a foreground service from the background** (b). The design follows
   from it: the work runs inside the job itself, in pieces that end well before JobScheduler's
   10-minute limit per run, and the job is re-queued until the queue is empty; or a foreground
   service is started only while the app is open or from a notification tap.

## Unattended run: the job did not start on its own

The test song was downloaded at 21:11, the trigger was met, and the job waited for "charging". The
phone then hung on a mains charger twice: 21:12:14–21:16:27 (4 minutes) and 21:18:40–21:33:41
(15 minutes), battery status "charging" (battery history), level from about 60 % to 78 %. The job
did not run either time; JobScheduler still listed `CHARGING` as unsatisfied. Back on the PC at
21:34, JobScheduler showed "Stable power: true" and every constraint as satisfied, yet the job
stayed "Ready: false (job=false …)" for over a minute, until it was forced.

The cause is **not known**: a delay before JobScheduler counts the phone as charging, the
flexible-constraint scheduling of recent Android versions, or something in GrapheneOS or the
Pixel's charging control. It does not matter which: a job that waits for the "charging"
constraint does not reliably start within 20 minutes on this phone, which breaks "as soon as the
phone charges" (SPEC-library).

**Later finding (2026-11-29, `spikes/job-start/RESULTS.md`):** this spike app declared no
`INTERNET` permission, and its job also required a network. Without `INTERNET`, no job with a
network constraint starts, whatever `dumpsys` shows. That, not the "charging" constraint, is the
most likely reason the job did not start on its own.

## What follows for SPEC-library

- **Background write stays** (ADR 0007): no notification tap is needed.
- **No foreground service from the background.** Long work runs inside the job, in pieces well
  under JobScheduler's 10 minutes per run, and the job re-queues itself until the queue is empty.
- **Do not rely on the "charging" constraint for timing.** Proposal for the owner: the job runs on
  the content trigger and periodically (every 15 minutes, WorkManager's minimum) with only the
  network constraint, reads the plug state itself (`ACTION_BATTERY_CHANGED`, `EXTRA_PLUGGED`), and
  does the heavy work only while the phone is plugged in; unplugged, it only updates the queue.

## Clean-up on the phone

Left on the phone after the spike: the app `ng.tshia.tiggidytaggidy.spike.backgroundwrite`, the test
copies `Download/tiggidy-spike-{1,3,4}.mp3`, their `.lrc` files, and `Music/TiggidySpike/probe.lrc`.

## How to repeat

```sh
./gradlew -p spikes/background-write :app:assembleDebug
adb install -r spikes/background-write/app/build/outputs/apk/debug/app-debug.apk
# in the app: 1. permissions, 2. Media management apps, 3. arm the job; leave the app
# serve a test copy named tiggidy-spike-N.mp3 on the PC and forward it:
python3 -m http.server 8765 --bind 127.0.0.1   # in the folder with the copy
adb reverse tcp:8765 tcp:8765
# download http://localhost:8765/tiggidy-spike-N.mp3 in the phone's browser, leave the browser
adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler \
  ng.tshia.tiggidytaggidy.spike.backgroundwrite <job id from dumpsys jobscheduler>
adb logcat -s TiggidySpike:I        # or read files/spike.log with run-as
```
