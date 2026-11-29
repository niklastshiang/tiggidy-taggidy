# Spike job-start: why the library job does not start on its own

Run on 2026-11-29 on the owner's Pixel 9 Pro XL, Android 17, GrapheneOS build 2026111801, on USB
at the PC, Wi-Fi validated and unmetered, with the throwaway app in this folder. Logs:
`files/jobstart.log` of the app, read with `run-as`.

## Question

The main app's WorkManager jobs (a content-trigger job and a periodic job, both with the
"unmetered" network constraint) never started by themselves: for 20+ minutes `dumpsys
jobscheduler` listed every constraint as satisfied and nothing as unsatisfied, yet showed
`Ready: false (job=false …)`. Forced runs worked. The library-1 spike had seen the same and
blamed the "charging" constraint.

## Answer

**A job with any network constraint does not start while the app lacks the `INTERNET`
permission**, although `dumpsys` shows CONNECTIVITY as satisfied. Neither the main app nor this
spike app declared it. On GrapheneOS, `INTERNET` is the user-visible "Network" permission; an app
update that newly asks for it gets it **not granted** (`granted=false`) until the user allows it.

| Variant | Constraints | Run 1, no `INTERNET` | Run 2, `INTERNET` granted |
|---|---|---|---|
| J1 | 30 s latency | ran after 62 s | ran after 51 s |
| J2 | 30 s latency, any network | did not run in 23 min | ran after 51 s |
| J3 | 30 s latency, unmetered | did not run in 23 min | ran after 51 s |
| J4 | audio content trigger | ran 10 s after the media change | ran 9 s after the media change |
| J5 | audio content trigger, unmetered | did not run in 23 min | ran 9 s after the media change |
| J6 | 30 s latency, unmetered, high priority | did not run in 23 min | ran after 51 s |
| W1, W4 | WorkManager, unmetered / connected | ran at once (app in the foreground, in-process scheduler) | the same |
| W2 | WorkManager, unmetered + content trigger (the main app's trigger job) | did not run in 23 min | ran 9 s after the media change |
| W3 | WorkManager, connected + content trigger | did not run in 23 min | ran 9 s after the media change |

Run 1 had armed all variants at 12:22:14. At 12:45:19, the moment `INTERNET` was granted with
`adb shell pm grant`, all six waiting network variants ran within half a second. Run 2 was armed
at 12:48:06 with the permission already granted. "Any network" and "unmetered" behave the same,
so "unmetered" and "charging" are not the cause.

Also seen: the main app's jobs were rescheduled 34 s after a reboot (WorkManager's
`RescheduleReceiver`), then waited the same way, as expected without `INTERNET`.

## What follows for SPEC-library (owner's decision)

- Either the app declares `INTERNET` and keeps the "unmetered" constraint. Then the setup must
  treat GrapheneOS's Network permission as a fifth requirement, since a revoked or never granted
  Network permission silently stops every job.
- Or the `library` job drops its network constraint (the library needs no network) and the
  network rule moves to the `pipeline` steps that use the network.

## How to repeat

```sh
./gradlew -p spikes/job-start :app:assembleDebug
adb install -r spikes/job-start/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant ng.tshia.tiggidytaggidy.spike.jobstart android.permission.READ_MEDIA_AUDIO
# open the app, "Arm all", Home; for the trigger variants:
adb shell content insert --uri content://media/external_primary/audio/media \
  --bind _display_name:s:jobstart-probe.mp3 --bind relative_path:s:Podcasts/JobStartProbe/ \
  --bind mime_type:s:audio/mpeg
adb exec-out run-as ng.tshia.tiggidytaggidy.spike.jobstart cat files/jobstart.log
# with and without: adb shell pm grant|revoke ng.tshia.tiggidytaggidy.spike.jobstart android.permission.INTERNET
```

Clean-up done on 2026-11-29: the probe row and folder removed, the app uninstalled.
