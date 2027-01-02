# Delta spec: a turning record in place of the loading circle

Status: the owner's idea of 2026-12-31 ("eine für die app passender Ladekreis oder vergleichbar, nicht der Standard", "Schallplatte ist nice",
"warum nicht gleich für v15?"). He chose A, the plain record, out of three drawings on the same day (`docs/drawings/release15/record.dc.html`,
the places in `record-places.dc.html`). What is marked *Claude's choice* is for his eyes. Release 15.0. Changes `app-shell`
(`SPEC-expressive-look.md` 6, `SPEC-pull-to-start.md` 5). No new text, no new setting, no new dependency.

## Rules

1. **The look:** a flat disc in one colour, the colour the place gives it. Three grooves on each of two opposite sides, a ring around the label and
   the hole in the middle are cut out, so what lies behind shows through and the record fits every ground, light and dark. The grooves cover only a
   part of the round: without that nobody would see the disc turn.
2. **Small** (20 dp and less) it has one broad groove on each side and one large hole; the fine lines would run together.
3. **The movement:** clockwise, evenly, one round in 1.8 seconds, which is the speed of a long-playing record, 33⅓ rounds a minute
   (*Claude's choice*).
4. **With the system's "remove animations"** it is the same record, standing still. So it is where the list is still being built, for the cores are needed
   there (`SPEC-quick-open.md` 2).
5. **Where:** everywhere the app waits without knowing how long and showed a round sign: the first scan before its count is known, a song's lyrics
   being timed, the covers being looked for (the page and the sign under it), AcoustID, "Clean up lyrics", the search of "Assign song", the running
   step in the studio view, the pull on the songs.
6. **The pull:** the finger turns the record, one round up to the point where letting go counts, and further when it pulls further; let go, the
   record goes on by itself from the angle it has, also while the sign goes back to its place and out of sight (*Claude's choice*). It never jumps
   and never turns back, except under a finger that gives way or a pull that was too short. It lies on a round ground in `primaryContainer`.
   (Found on the Pixel 6 on 2026-12-31: after a long pull the record turned back with the sign, which looked like a jump.)
7. **What stays:** every bar. Where the app knows how far it is, the bar says it; the bar without a value on the cards belongs to the same card and
   stays too.
8. **A screen reader** hears what it heard before: the text of the place where it has one, else that something is in progress.

## Who can start it (CLAUDE.md, "Triggers")

The record reacts to nothing: it is there while its place waits, and only the pull's distance turns it otherwise.

## Boundaries

- The record is drawn in one place, `shell/parts/Record.kt`; a new waiting place uses `TiggidyLoading`. The app no longer uses material3's
  `LoadingIndicator` nor its `CircularProgressIndicator`.
- It moves only while it is on screen: the frame clock stops with the app out of sight, and a place that no longer waits has no record.

## Testing Strategy

Native graphics, read off the pixels, each test seen red first, but for the repaired
`theFingerTurnsTheRecordOfThePull` (`tasks/plan-release-15.0.md`).

- `RecordTest`: rules 1 to 4 and 8.
- `RecordPlacesTest`: rules 5 and 6 for the places that did not use `TiggidyLoading` before, and the sign under the cover.

## Open phone steps

- [x] Pull the songs down, once a little and once far beyond the point that counts, and let go: the record follows the finger and then turns by
      itself, without a jump, and none when the sign goes.
- [x] A song being timed, light and dark: the record is seen to turn at 32 dp.
- [ ] Swipe to the covers while they are looked for: the small sign is a record and not a blot.
- [x] "Remove animations" on: the record stands still.

Ticked on the Pixel 6 on 2026-12-31, together with the Wrap-Up. The pull was seen again after its jump was mended (rule 6);
the sign under the cover was seen to be a record, but not whether it turns.
