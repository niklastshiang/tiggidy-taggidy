# Intent: release 9, settings you can see

**Confirmed by the owner on 2026-12-28** with the choice "Kacheln und Leiste bauen" on the drawings. There was no interview: this
is Claude's reading of the owner's request ("Bitte den Style der Einstellungen übernehmen. Vielleicht können wir auch die Leiste unten so ähnlich sinnvoll
einbauen?", with a link to Mornye). Drawings: `docs/drawings/release9/`. Spec: `SPEC-settings-tiles.md`.

- **Outcome:** the settings are a page of tiles instead of one long scroll. Each tile has a small picture and one line that
  show how it is set now; a tap opens a short page with that subject only, the picture at its head following each change.
  A floating bar at the bottom leads to the songs, the suggestions and the settings.
- **User:** as before; whoever looks for one setting finds it without scrolling past all the others.
- **First version, the settings:** eleven tiles, every setting of release 8 in exactly one of them, none added or dropped:

  | Tile | Holds |
  |---|---|
  | Bar (wide) | the switches of the bar's items, "Fill in missing covers" as the cover's |
  | Cover | "Improve existing covers", the cover quality |
  | Lyrics | check LRCLIB's times, clean up lyrics, the lyrics models |
  | Work (wide) | "Just do it" or "Ask first", existing songs, the check interval, mobile data |
  | Genre, mood | the genre and mood models |
  | AcoustID | the section AcoustID (in a build without the app's key the tile is left out and its neighbour is wide) |
  | Look (wide) | colours, grouping of new songs |
  | Undo | the undo data |
  | What is running | "What the app is doing" |
  | Setup | the requirements |
  | About | licences, news |

- **First version, the bar at the bottom (the owner's question; Claude's proposal, chosen by him):** four places, Songs, Suggestions (with
  the number of songs that have some), Log and Settings, and beside them a button of its own for "Work on songs now". It takes
  over the icons for the settings and for that work from the top of the list, where up to four icons crowd the title. The
  suggestions are today's filtered list and its card as a place of their own, so the chip "With suggestions" goes. The bar
  shows on these places only, not in a song, an opened tile or the setup; back from the others leads to the songs.
- **First version, the log (the owner's idea after the confirmation: "Als Idee für v9 vielleicht noch ein Tab mit dem "Log", also
  wann was gemacht wurde?"):** a fourth place in the bar, what the app changed in which song and when, from the undo data
  that is kept already. Told to the owner with the drawing: a change that was undone is not in it.
- **Assigning a song oneself, and leaving out folders and songs** (chosen by the owner on 2026-12-28, "ja, das nehmen wir beides
  auf"; **the drawing `assign-and-leave-out` waits for his confirmation**, nothing of it is built before):
  - *Assign:* the card "Not recognised" or "Not surely recognised" in a song gets a button. It opens a page with title and
    artist to correct and a search at MusicBrainz; every match shows its album, year and how its length differs from the
    file's. Picking one shows each item before and after with a tick: what fills a gap is ticked, what would replace
    something is not, except title and artist, which are what the owner came to correct. Where no match is right, only the
    typed title and artist are written. The change can be undone and is in the log; afterwards the app looks for lyrics,
    subgenre and mood with the new name.
  - *Leave out:* a twelfth, wide tile, "Leave out". Its page lists the folders with songs, each with a switch, and the songs
    left out one by one, each with a way back. A single song is left out through its menu. A folder's switch covers the
    folders in it. What is left out is not listed, not counted and not touched; the files and their undo data stay, and
    what comes back in is worked on again like a new song.
- **Afterwards:** a search in the settings, as Mornye has it.
- **Distribution:** release 9, after release 8 is out.
- **Success:** on the phone, every setting of release 8 is found and works as before; each tile's picture and line are right
  after a change; the list's last row can be read and tapped above the bar.
- **Out of scope:** new settings, Mornye's profile card, its font, its player.
- **Licence:** Mornye is LGPL-3.0-only (its `NOTICE`, read on 2026-12-28). It is written in Flutter, so the look is built anew in
  Compose; no code and no graphics are taken.
- **Open:** the owner's word on the drawing `assign-and-leave-out`; the rest is settled in the spec.
