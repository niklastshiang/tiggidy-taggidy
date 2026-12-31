# Delta spec: pulling the songs down starts the work

Status: the owner's idea of 2026-12-30 ("herunterziehen für Sync starten"). That it starts at once and asks only where it costs battery is
his choice of the same day, out of three. What is marked *Claude's choice* is for his eyes. Release 13. Changes `app-shell`
(`SPEC-app-shell.md`, "Work on songs now"; `SPEC-lively-look.md` 12). No new text, no new setting.

## Rules

1. **Where:** on the place Songs, in both orders, when the songs stand at their top. Not on Suggestions, not in the hits of the search. From
   further down a swipe only scrolls, also when its fling reaches the top.
2. **What it does:** every pull reads the phone's songs again, so a song that came while the list was in front is seen at once, also without a
   network (*Claude's choice*). Then it starts what "Start" in the dialog of "Work on songs now" starts, with the same network rules.
3. **When it asks first:** the dialog of the button opens, and only its "Start" starts, when
   - songs wait for timing and the phone is not charging,
   - the charge is at the floor or under it and the phone is not charging (nothing but the look would run), or
   - something works already: a run of the job, a timing, a hearing.

   The dialog opens once the sign has reached its place, about a quarter of a second after the finger let go: a window that opens costs the
   phone pictures, and the sign jumped when it was still on its way (found on the Pixel 6 on 2026-12-31, app-shell-294). What is asked is
   decided when the finger lets go; without the dialog the work starts at once as before.
4. **What it does not ask about:** a song whose lyrics are found only by the run it started is timed in that run, without the charger too, as after
   "Start". Cancel and the stop at 20 % hold as ever.
5. **The sign** is the app's record (`SPEC-record.md` 6; the loading shape until release 14) at the top of the songs; it stays for one second after the pull. What the app does then is said by the
   status card alone.
6. **The button stays** as it is, dialog and Easter egg included. It is also the way for those who cannot pull (a screen reader).

7. **With nothing above the songs** (no card, no notice) the pull works as well: the head of the list is at least 1 dp high, because a lazy list
   whose first item has no height takes itself for scrolled and swallows the pull (found by the tests, 2026-12-30).

## Who can start it (CLAUDE.md, "Triggers")

Only a finger that pulls past the threshold and lets go. A list that scrolls by itself (a notice comes, the order changes), a fling and the app's own
work do not. While the sign shows, a second pull is not taken.

## Testing Strategy

- `SyncDialogLinesTest`: the table of rule 3. `PullToStartTest`: rules 1, 3 and 5 with a real swipe. `ListRouteTest`: the pull through the
  controller, at the charger. `ListControllerTest`: the look finds a song and starts no run.

## Open phone steps

- [ ] Pull at the charger: the shape comes and goes, the status card says that songs are in the studio.
- [ ] Pull without the charger while songs wait for timing: the dialog; Cancel starts nothing.
- [ ] Download a song with the list in front, pull: it is in the list.
- [ ] Scroll up fast from far down: nothing starts.
