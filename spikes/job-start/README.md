# Spike job-start: which job variants start by themselves?

Question: on the owner's phone (Android 17, GrapheneOS) the main app's WorkManager jobs never start on
their own, although `dumpsys jobscheduler` lists every constraint as satisfied (`Ready: false (job=false ...)`).
Forced runs work. This throwaway app schedules several variants side by side to show which ones start.
Each variant logs when it runs, then finishes; none reschedules itself.

## Variants

| Id | API | Constraints |
|---|---|---|
| J1 | JobScheduler (id 101) | minimum latency 30 s |
| J2 | JobScheduler (id 102) | minimum latency 30 s, `NETWORK_TYPE_ANY` |
| J3 | JobScheduler (id 103) | minimum latency 30 s, `NETWORK_TYPE_UNMETERED` |
| J4 | JobScheduler (id 104) | content-URI trigger on `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI` (descendants) |
| J5 | JobScheduler (id 105) | the same trigger, `NETWORK_TYPE_UNMETERED` |
| J6 | JobScheduler (id 106) | `NETWORK_TYPE_UNMETERED`, `PRIORITY_HIGH`, minimum latency 30 s |
| W1 | WorkManager one-time work | `NetworkType.UNMETERED` |
| W2 | WorkManager one-time work | `NetworkType.UNMETERED` + content-URI trigger on the audio URI (the main app's trigger job) |
| W3 | WorkManager one-time work | `NetworkType.CONNECTED` + the same content-URI trigger |
| W4 | WorkManager one-time work | `NetworkType.CONNECTED` |

## Steps

1. Build and install: `./gradlew -p spikes/job-start :app:installDebug` (from the repo root, inside the toolbox container, `source scripts/env.sh` first).
2. Open the app.
3. Press "Arm all", then press Home.
4. For the trigger variants (J4, J5, W2, W3) cause an audio change:
   `adb shell content insert --uri content://media/external_primary/audio/media --bind _display_name:s:jobstart-probe.mp3 --bind relative_path:s:Music/JobStartProbe/ --bind mime_type:s:audio/mpeg`
   Delete the probe afterwards:
   `adb shell content delete --uri content://media/external_primary/audio/media --where "_display_name='jobstart-probe.mp3'"`
5. Wait 20 minutes.
6. Read the log: `adb exec-out run-as ng.tshia.tiggidytaggidy.spike.jobstart cat files/jobstart.log`, and the scheduler state: `adb shell dumpsys jobscheduler`.

Record the outcome in `RESULTS.md`.
