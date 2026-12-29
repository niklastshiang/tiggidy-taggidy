# Delta spec: a number on Songs for the new songs

Status: the owner's idea of 2026-12-28 ("in der neuen Leiste unten ein 1 oder 2 wie als Notification bubble, wenn es neue Songs gibt").
That it counts the songs that came since his last look and goes with the look was told him the same day. Everything marked
*Claude's choice* is for his eyes. Release 10. Changes `app-shell` (`SPEC-settings-tiles.md` 6 and 7) and `library` (database version 25).
Drawing: `docs/drawings/release10/new-songs-badge.png`.

## Rules

1. **What counts:** a new song (origin `NEW`, SPEC-library) that is in the list and that the owner has not seen there yet. It counts from the
   moment the list holds it, not from the download, and no more once it is gone or left out. The filter, the folds and the order change nothing.
2. **When it goes:** the songs are seen once the place Songs is in front of him. The app opens at Songs, so a number that went at once would
   hardly ever be seen (*Claude's choice*): **it stays during this visit, in the pill beside the name, and is gone when he leaves** for
   another place, a song or another app. Songs that arrive during the visit are added. The place Suggestions, a tap that only passes by
   the songs (from Suggestions to the log), and the app's work in the background are no look. That a song was seen is kept at once, so a killed app does not count it
   again. Turning the screen ends the visit.
3. **What is never new:** the songs of a volume's first reading (the setup, a card put in for the first time); every song that was there when the app
   was updated to this version; what the owner brings back in from "Leave out" (*Claude's choice*: he did it himself). A song that came while something
   was left out is new.
4. **The badge** is that of Suggestions: none at 0, "99+" above 99, a screen reader hears "2 new songs". On Suggestions, Log and Settings
   it lies at the icon's corner. A name that does not fit beside its number is left out as before, and the number moves to the corner.
5. The badge at the corner is never cut (the owner saw it on Suggestions in release 9, 2026-12-28: the item's round shape cut its upper right corner).
   Only the touch's ripple is cut to that shape, not the item. Where "99+" is wider than the item in large type, it gets smaller.
   At the corner it is at most 20 dp high, so that in the largest type the icon under it can still be told (seen on the phone, 2026-12-29).

## Who can change it (CLAUDE.md, "Triggers")

| Who | What happens |
|-----|--------------|
| A refresh of the media index (job, scan, app in front) that finds a song unknown to the queue | the song is unseen |
| The app's own write, a run, an undo, "Start over", a file changed or moved within the scope | nothing: the row stays, and with it what was seen |
| A song that leaves the scope or the phone | its row goes; if it comes back it is a new song |
| The owner, with Songs in front of him | the songs the list holds are seen |
| A media store built anew (every URI is another) | every song is new, here as in the list's groups |

When the list cannot be read, there is no number; when "seen" cannot be written, the next look tries again.

## Database

Version 25: `songs.seen`, 0 for a new song until it was seen, 1 for the backlog and for every row there at the update.

## Testing Strategy

- `UnseenSongsTest`, `LeftOutTest`, `QueueDatabaseUpgradeTest`: rule 3 and the table above, across a restart and the upgrade from 24.
- `NewSongsCountTest`: rules 1 and 2, a build that read before the look, a write that fails. `ListRouteTest`: the way from Suggestions to the
  log, the app put away. `ListWiringTest`: the real queue.
- `PlacesBarTest`: the number in the pill and at the corner, both languages, font scale 1 and 2, "99+", what a screen reader hears; no badge
  at a corner is cut, with one to three characters.

## Open phone steps

- [ ] Download a song with the app closed, open it: "1" beside "Songs"; to the log and back: gone.
- [ ] The badge at the corner and in the pill, light and dark, while the pill moves.
- [ ] After the update from release 9: no number.
