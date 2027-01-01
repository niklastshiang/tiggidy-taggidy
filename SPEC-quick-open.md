# Delta spec: the app opens at once, also while a song's lyrics are timed

Status: reported by the owner on 2027-01-01: "Manchmal, wenn die App einen Song Lyrics synct und ich auf die notification drücke, braucht die App Recht
lang zum Laden und dann ist der Bildschirm weiß, bitte beheben". Changes `app-shell` (`SPEC-app-shell.md`, *The list*) and `pipeline`
(`SPEC-pipeline.md`, *The service's loop*). No new text, no new setting, no new dependency. What is marked *Claude's choice* is for his eyes.

## What was wrong (read in the code; the times are not measured on a phone)

- **White:** `ListRoute` drew nothing until the first state of the list was built. Until then only the ground was there, which is nearly white in the
  light colours.
- **Slow:** the two networks of the timing run one thread on each of the faster cores (`SPEC-lyrics-speed.md` 7 and 8), with the same priority as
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
4. **The timing stands back.** While a song is timed, or heard for its genre, the thread that does it has Android's background priority
   (`THREAD_PRIORITY_BACKGROUND`, niceness 10) and has its own again afterwards, however the work ends. Threads started meanwhile inherit it: the song's
   own thread of `SPEC-lyrics-speed.md` 7 and ONNX Runtime's.
5. **What that costs:** nothing while nobody else wants the cores. Niceness only says who goes first when there are more threads than cores; since
   Android 13 it changes no cpuset (<https://android.googlesource.com/platform/art/+/android17-release/runtime/thread_priorities.md>, read 2027-01-01;
   the app needs Android 16). While the app is used, a song takes longer.

## Who can start it (CLAUDE.md, "Triggers")

Nothing new reacts to a change of state: rule 1 is what is drawn while the list has no state yet, rule 4 wraps one call.

## Testing Strategy

- `ListRouteTest`: 1 to 3, with a list whose first build is held back. `RecordPlacesTest`: the record of 2 stands still (not seen red).
- `BehindTheAppTest`: 4, for the aligner and the genre's hearing of the app, with a result and with a failure.
- That started threads inherit the niceness is Linux's rule; it was tried once on a PC (2027-01-01), no test holds it.

## On the phone (open)

- [ ] While a song is timed, with the app swiped away: tap the notification. The title and the bar are there at once; how long until the songs are
      there, before and after the change.
- [ ] The time of one song with the phone left alone, before and after: no longer than before.
