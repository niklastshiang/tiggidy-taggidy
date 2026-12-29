# Spike affinity: can the app's own process choose the faster cores?

First step of `SPEC-lyrics-speed.md` (rules 7 to 9, which its first draft marked *Not verified*). The measurements of
`spikes/speed` were taken from the adb shell, which has another SELinux domain than an app. This
throwaway app (`ng.tshia.affinityprobe`, debug key, no internet permission) asks the same things
from a normal app process. It is not the product and cannot replace or touch it.

## Questions

1. Can the app's process read each core's `cpuinfo_max_freq`, and what does it get? Possible and
   online cores, and the error of each file that fails.
2. Can a thread restrict itself to the faster cores by the rule of the spec, does
   `sched_getaffinity` confirm it, and do samples of `sched_getcpu` stay within the mask?
3. Do the threads created afterwards inherit the mask, ONNX Runtime's pool threads above all?
4. Does the mask survive the app in front, in the background as a `mediaProcessing` foreground
   service (the type of `AlignmentService`), and the screen off?
5. Is the fallback reached when a frequency is unreadable, all are equal or fewer than two are
   faster?

## How it asks

- `native/`: a Rust library (`ort` 2.0.0-rc.15 as the core uses it, `rustix` 1.1.7 for the affinity
  calls) called through JNA. `choose.rs` is the rule as a pure function (question 5), `model.rs`
  writes a tiny ONNX model (a 384 x 384 `MatMul`), `ffi.rs` makes the reports.
- `app/`: one activity and one foreground service. The service's thread `probe-pin` reads the
  cores, restricts itself, opens the session with one thread per faster core (4 without a
  restriction, rule 8), computes without pause and reports every 10 s: the CPUs it was seen on, its
  own allowed list, those of the pool threads and of the main thread (never restricted, so it shows
  what the app's cpuset allows), and its cgroup. Every line starts with the run, the seconds, the
  time, screen, lock, activity and process importance. At the end it restores the thread's CPUs.
- Two runs. `front`: restricted while the app is on screen, then Home, then screen off, then to the
  front again. `dark`: the screen is off before the thread restricts itself (30 s after the start),
  then the app comes to the front.

## Run

```sh
spikes/affinity/test.sh               # on the computer; no phone
spikes/affinity/build.sh              # the APK; no phone
spikes/affinity/phone.sh <serial>     # about 11 minutes; the serial from `adb devices`
```

Unlock the phone first and leave it on the cable. The script installs the probe, goes through both
runs, writes `work/<time>/` (`affinity-front.txt`, `affinity-dark.txt`, the logcat of tag
`AffinityProbe`, `phases.txt`), uninstalls the probe, sends the phone to sleep and checks that
`mWakefulness` is `Dozing` or `Asleep`.

## What to read in the result

| Question | Lines |
|---|---|
| 1 | `cpus`: `cpu<n> max_freq` (a number or `ERROR ...`), `possible`, `online`, `allowed` |
| 2 | `open`: `rule`, `sched_setaffinity`, `sched_getaffinity ... (matches: true)`; `sample`: `sampled_cpus`, `outside_<mask>` |
| 3 | `open`: `new` lines, `child thread`; `sample`: `pool` lines |
| 4 | `sample` over time: `self: allowed=... cgroup=...`, `pool`, `main`, against the state at the line's start |
| 5 | the tests; on the phone `rule` shows which case it was |

## Limits

- It shows one phone, one Android build and one run of each phase.
- On the cable the processor does not suspend; neither the probe nor the service holds a wake lock.
  Unplugged behaviour is not tested.
- A debug build with its own thread, not the product's release build and coroutine thread. Same
  `targetSdk`, so the same app domain.
- The pool is that of a tiny model without lean memory, not of Demucs, HTD_16k or MMS. Who creates
  the threads is the same: the thread that opens the session.
- `sched_getcpu` is sampled between runs of the model, and a pool thread's `last_cpu` once per
  report: a short stay outside the mask could be missed.
- Thermal limits and the time the networks take are not measured.

## Results

Run once on 2026-12-28 on the owner's Pixel 6, on the cable (`phone.sh` exit 0). Raw data:
`work/20261228-214108/` (`affinity-front.txt`, `affinity-dark.txt`, `phases.txt`, logcat). `work/` is
git-ignored (`.gitignore`, `spikes/**/work/`), so the figures below are what stays in git.
"Runs" are model runs per 10 s sample.

**The restriction does not survive a move of the app between cpusets** (`top-app`, CPUs 0-7, and
`foreground`, CPUs 0-5). The first draft of rules 7 to 9 in `SPEC-lyrics-speed.md` assumed that it
would; they were rewritten after this run.

| Question | Answer |
|---|---|
| 1. Frequencies | Readable for all eight cores, no errors: CPUs 0-3 1,803,000 kHz, 4-5 2,253,000, 6-7 2,802,000. Possible, online and present: 0-7. |
| 2. Restricting | Works: `sched_setaffinity` succeeds, `sched_getaffinity` confirms it, and no sample left the mask while the app stayed in one cpuset. |
| 3. Inheritance | The pool threads (3 with 4 threads, 1 with 2), a child and a grandchild thread all got the mask. |
| 4. Survival | Lost on both kinds of cpuset move, see below. Kept when the screen came on while the app stayed in the background. |
| 5. Fallback | Not reached on this phone; the rule chose faster cores every time. Covered by the tests only. |

**What the rule chooses** follows what the thread may use at that moment: 4-7 with the app on screen,
4-5 (two threads) with the app in the background.

**Cpuset moves.** Both took place between two samples, and every thread of the process got the whole
new set, not the old mask cut down to it:

| Move | Run | Restricted thread and pool before | After |
|---|---|---|---|
| Home: `top-app` to `foreground` | `front`, 21:42:01-12 | 4-7 | 0-5 (all 34 threads), although 4-5 were in both |
| App to the front: `foreground` to `top-app` | `dark`, 21:50:23-33 | 4-5 | 0-7 (all 31 threads) |

One observation of each. (`front` also came back to the front, but had no restriction left to lose by
then.)

**Screen.** In `dark` the thread restricted itself with the screen off; 4-5 held while the screen was
off and after it came on, app still in the background. The other direction, the screen going off
over an existing restriction, was **not tested**: in `front` the restriction was already gone when
the screen went off.

**Speed, as a hint only.**

| State | Threads | Allowed | Mostly ran on | Runs |
|---|---|---|---|---|
| `front`, app on screen, restricted | 4 | 4-7 | 5 or 7 | 6,900-7,700 |
| `front`, background, restriction lost | 4 | 0-5 | a slow core (0-3) | about 2,010 |
| `dark`, background, restricted | 2 | 4-5 | 4 or 5 | about 4,340 |

After Home the thread, no longer restricted, ran on slow cores for almost the whole time in the
background (an exception: about 20 s on mostly faster cores around the screen coming on). The two
background rows are **not a clean comparison**: different runs, 4 threads with three pool threads
against 2 threads with one.

**Restoring.** `dark` ended with the app on screen (`top-app`, 0-7). Restoring the CPUs saved at the
start set the thread back to 0-5, narrower than what it was allowed by then. This is why the spec no
longer restores the saved set: its rule 9 clears the restriction instead. The probe still restores, as
the first draft did; clearing was not tried on the phone with the app in the background.

**Anomaly: the screen came on by itself** in both screen-off phases, roughly 80 to 95 s after
`KEYCODE_SLEEP`, long before the script's `KEYCODE_WAKEUP`. **The cause is unknown.** The saved
logcat holds only the probe's own tag, so it shows nothing about why the system woke the screen. The
activity has `turnScreenOn`, `showWhenLocked` and `FLAG_KEEP_SCREEN_ON`, but it was not on screen
(`activity=back`, importance 125) in the samples before and after the screen came on, and the probe
takes no wake lock; nothing shows that any of this did it.

| Run | Screen reported off | Reported on again from | The script woke it at |
|---|---|---|---|
| `front` | 21:43:42 to 21:45:02 | 21:45:12 | 21:46:10 |
| `dark` | 21:48:13 to 21:49:33 | 21:49:43 | 21:50:32 |

So screen-off was covered for about a minute and a half per run, not for the planned two and a half
(`front`), and **with a restriction in place for only about 60 to 70 s** (`dark`, from 21:48:33). The
keyguard never locked (`locked=false` throughout), so a locked phone was not covered either.

**Limits of this result:** one phone (Pixel 6), one run, on the cable, a debug build, a tiny model
with its own thread instead of the product's, states read every 10 s.
