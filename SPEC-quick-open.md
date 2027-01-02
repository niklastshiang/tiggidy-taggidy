# Delta spec: the app opens at once, also while a song's lyrics are timed

Status: reported by the owner on 2027-01-01: "Manchmal, wenn die App einen Song Lyrics synct und ich auf die notification drücke, braucht die App Recht
lang zum Laden und dann ist der Bildschirm weiß, bitte beheben". Changes `app-shell` (`SPEC-app-shell.md`, *The list*) and `pipeline`
(`SPEC-pipeline.md`, *The service's loop*). No new text, no new setting, no new dependency. What is marked *Claude's choice* is for his eyes.

## What was wrong (read in the code; the times on a phone are at the end)

- **White:** `ListRoute` drew nothing until the first state of the list was built. Until then only the ground was there, which is nearly white in the
  light colours.
- **Slow (the likely cause, not solved):** the two networks of the timing run one thread on each of the faster cores (`SPEC-lyrics-speed.md` 7 and 8), with the same priority as
  everything else in the app. Building the list reads every song and its memories, on threads of that same priority and, with the app open, on the
  same cores.

## Rules

1. **The list's place is never empty.** Until the first state is there it shows its title and the bar at the bottom, each where the finished list has
   it, so that nothing jumps. The places in the bar can be tapped. Opened from the notification about suggestions, title and bar are those of
   "Suggestions".
2. **After 0.3 seconds the record is there** in the middle (`SPEC-record.md`), standing still; a start that is quicker shows none (*Claude's choice*).
   It turned at first. In the emulator, which draws with the CPU, the cold start then took 12, 17 and more than 30 s, against 8 to 10 s on the other
   branches the same day: most likely the frames took the cores from the list (CI, 2027-01-01; the phone is not measured).
3. **"Start now" is a picture until then:** its question needs the list. It is seen in its place, is not enabled and is hidden from a screen reader.
4. **Taken out again before 16.0: the timing does not stand back.** While a song was timed or heard, its threads had Android's background priority
   (niceness 10). On the Pixel 6, left alone, one song then took more than twice as long (below): the cores stayed at a low clock. The thread's
   groups were the same with and without it (`cpuset:/foreground`, `cpu:/`), so the clock most likely follows the niceness. Without the rule the
   notification opens the app no more slowly. Whoever tries it again measures the time of one song with the phone left alone first.

## Who can start it (CLAUDE.md, "Triggers")

Nothing new reacts to a change of state: rule 1 is what is drawn while the list has no state yet.

## Testing Strategy

- `ListRouteTest`: 1 to 3, with a list whose first build is held back. `RecordPlacesTest`: the record of 2 stands still (not seen red).

## On the phone (Pixel 6, debug builds, 2027-01-01)

One song of 203 s, screen off, on the cable, battery full, one run each but for the last:

| Build | Time | Niceness | CPU 4, mostly |
|---|---|---|---|
| 15.0 | 5:03 min | not noted | not noted |
| 16.0 with rule 4 | 11:13 min | 10 | 910 to 1024 MHz |
| 16.0 without rule 4 | 5:12 min, a second run 5:04 min | 0 | 2253 MHz |

The first run of each build of 16.0 began at 33 to 34 °C and was not throttled (thermal status 0).

The notification tapped while a song is timed, three tries each, seconds until the title / the songs:

| Build | 1 | 2 | 3 |
|---|---|---|---|
| 15.0 (nearly white before) | 0.99 / 0.99 | 0.87 / 0.87 | 0.86 / 0.86 |
| 16.0 with rule 4 | 0.31 / 0.66 | 0.71 / 0.98 | 0.33 / 0.57 |
| 16.0 without rule 4 | 0.58 / 0.58 | 0.39 / 0.60 | 0.33 / 0.58 |

The lists were short (at most 11 songs) and not equally long.

A cold start of 16.0 without rule 4, nothing being timed, three tries: the title after 1.47 to 1.49 s, the songs after 1.50 to 1.56 s. 15.0 lay anywhere between 0.73 and 3.32 s, so this says
neither quicker nor slower.

- [ ] The same with a large list: not measured.
