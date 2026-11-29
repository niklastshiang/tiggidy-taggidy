# Spike fgs-speed: can a job start a foreground service, and is the work faster there?

Context: models-2 found that a WorkManager job with the app in the background runs in the cpuset
`/background` (the four small cores) and is 4-6x slower than the foreground (MMS 10 s piece: 1.9 s
foreground, 10.9 s job; Demucs 7.8 s window: 4.9 s foreground, 20.8 s job). The old spike
(`spikes/background-write/RESULTS.md`, question b) found that a job may not start a foreground
service (`ForegroundServiceStartNotAllowedException`). Android's docs (read 2026-11-29,
developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) list "the user
turns off battery optimizations for your app" as an exemption.

## Questions

1. From a WorkManager job (app in the background), can the app start its own foreground service of
   type `mediaProcessing`: (a) with battery optimisation on (expected: refused), (b) after battery
   optimisation is turned off for the app?
2. When the service runs: in which cpuset does the working thread run, and how fast are one MMS
   10 s piece and one Demucs 7.8 s window there?

## What was built (debug build only)

- `ModelBenchService` (debug manifest only, `foregroundServiceType="mediaProcessing"`,
  `exported=false`, plus the permissions `FOREGROUND_SERVICE` and
  `FOREGROUND_SERVICE_MEDIA_PROCESSING`): calls `startForeground` with a low-importance notification
  ("Model bench running"), runs the case on its own thread with 4 threads, stops itself.
- Bench mode `fgs`: `--es mode fgs` on `ModelBenchActivity` (the `mode` extra is `foreground`, `job`
  or `fgs`; it wins over `--ez job true`, which still means `job`). The activity enqueues a
  one-time job and finishes; the job logs its start, tries `startForegroundService`, logs the outcome
  and returns.

## Log lines (tag `TiggidyModels`)

```
mode=fgs job-start ignoringBatteryOptimizations=<true|false> cpuset=<cpuset of the job thread>
mode=fgs start=ok
mode=fgs start=failed reason=<ExceptionClass>: <message>
mode=fgs cpuset phase=begin tid=<n> thread=<cpuset> process=<cpuset>
case=<mms|demucs> lean=<b> mode=fgs open=<ms> run=<ms> shapes=... peak=<MB> rss=<MB>
mode=fgs cpuset phase=end tid=<n> thread=<cpuset> process=<cpuset>
mode=fgs timeout startId=<n> type=<n>
```

`start=failed` can also come from the service itself (`startForeground` refused after
`startForegroundService` returned). The `cpuset` lines come from the working thread
(`/proc/self/task/<tid>/cpuset`) and the process (`/proc/self/cpuset`).

## Steps

The models must be on the phone as in models-2 (`filesDir/models/mms.onnx`, `htdemucs.onnx`). The
app must be in the background when the job runs: the activity finishes itself; press Home if needed.
Use `--es case mms` or `--es case demucs`. Run each case in a fresh process
(`adb shell am force-stop ng.tshia.tiggidytaggidy` before it).

**Add `--ei delay 90`** to every job start (added during the run): without a delay the job starts
within a second of the activity closing, while the app still counts as recently visible, and the
start is allowed for that reason alone.

Variant A, battery optimisation on (the default):

```
adb shell dumpsys deviceidle whitelist -ng.tshia.tiggidytaggidy
adb shell am force-stop ng.tshia.tiggidytaggidy
adb logcat -c
adb shell am start -n ng.tshia.tiggidytaggidy/.debug.ModelBenchActivity --es case mms --ez lean false --es mode fgs
adb logcat -d -s TiggidyModels
```

Variant B, battery optimisation off for the app:

```
adb shell dumpsys deviceidle whitelist +ng.tshia.tiggidytaggidy
adb shell am force-stop ng.tshia.tiggidytaggidy
adb logcat -c
adb shell am start -n ng.tshia.tiggidytaggidy/.debug.ModelBenchActivity --es case mms --ez lean false --es mode fgs
adb logcat -d -s TiggidyModels
```

Repeat B with `--es case demucs`. Check the whitelist with `adb shell dumpsys deviceidle whitelist | grep tiggidy`;
the `job-start` line also says `ignoringBatteryOptimizations`.

Variant C, background restriction lifted as well (if B is still refused):

```
adb shell cmd appops set ng.tshia.tiggidytaggidy RUN_ANY_IN_BACKGROUND allow
```

then repeat B. Optionally watch the cpuset from outside during a run:
`adb shell cat /proc/$(adb shell pidof ng.tshia.tiggidytaggidy)/cpuset`.

Baselines for comparison: the plain job is `--ez job true` (or `--es mode job`), the foreground
is no extra at all (models-2 figures above).

Clean up afterwards: `adb shell dumpsys deviceidle whitelist -ng.tshia.tiggidytaggidy`. **Do not
run `cmd appops reset`**: it resets every app op of the package, including the owner's
`MANAGE_MEDIA` grant (it happened on 2026-11-29). Only variant C changes an app op; undo that one
with `cmd appops set ng.tshia.tiggidytaggidy RUN_ANY_IN_BACKGROUND default` if it was used.

## Results (2026-11-29, owner's Pixel 6, Android 17, GrapheneOS, USB power, battery 28 °C)

Each run in a fresh process, 4 threads, job held back 90 s (`--ei delay 90`), app in the background.

| Variant | Start of the service | Cpuset of the work | MMS 10 s piece | Demucs 7.8 s window | Peak |
|---|---|---|---|---|---|
| No delay, optimisation on | ok (app still "recently visible") | `/foreground` | 5.95 s | — | 0.81 GB |
| **A: optimisation on**, screen off | **refused**: `ForegroundServiceStartNotAllowedException: startForegroundService() not allowed` | — | — | — | — |
| **B: optimisation off**, screen off | **ok** | `/foreground` | **5.92 s** | **10.17 s** | 2.57 GB |
| B, screen on | ok | `/foreground` | 5.95 s | 10.17 s | 2.57 GB |
| Foreground activity (models-2) | — | `/top-app` | 1.9 s | 4.9 s | 2.58 GB |
| Plain job (models-2) | — | `/background` | 10.9 s | 20.8 s | 2.58 GB |

Cpusets on this phone (`/dev/cpuset/*/cpus`): `top-app` 0–7, `foreground` 0–5, `background` 0–3
(CPUs 0–3: 1.8 GHz, 4–5: 2.25 GHz, 6–7: 2.8 GHz). The job thread itself stays in `/background`;
the service's process and its working thread move to `/foreground`.

## Answers

1. (a) Refused, as in the old spike, once the app is no longer recently visible. (b) **Allowed**
   when battery optimisation is off for the app (`ignoringBatteryOptimizations=true`); variant C was
   not needed.
2. The service runs in `/foreground` (CPUs 0–5, no big cores): about **2× faster than a plain job**
   (MMS 1.8×, Demucs 2.0×) and about **2–3× slower than the screen in front** (MMS 3.1×, Demucs
   2.1×). Screen on or off makes no difference.

## What follows for `pipeline`

- Projected for a 4-minute song (41 Demucs windows, 2 × 24 MMS pieces, without model opening):
  foreground about 4.9 min, **service about 11.7 min**, plain job about 23 min.
- A plain job cannot finish such a song within JobScheduler's 10-minute limit per run, and the
  alignment cannot resume within a song today. The service has no 10-minute limit
  (`mediaProcessing`: 6 hours per 24 hours, shared by all its services; developer.android.com,
  read 2026-11-29).
- The cost: the user must turn battery optimisation off for the app (Settings → Apps → the app →
  Battery → Unrestricted, or the system dialog behind `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), one
  more setup step, and a notification is visible while a song is processed. Both are owner
  decisions for SPEC-pipeline.
- Not measured: more threads in `/foreground` (6 CPUs there), a whole song in the service, heat over
  several songs.
