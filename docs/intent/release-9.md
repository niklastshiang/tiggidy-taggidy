# Intent: release 9, settings you can see

**Draft by Claude, 2026-12-28; not yet confirmed by the owner.** There was no interview: this is Claude's reading of the owner's
request ("Bitte den Style der Einstellungen übernehmen. Vielleicht können wir auch die Leiste unten so ähnlich sinnvoll
einbauen?", with a link to Mornye). Drawings: `docs/drawings/release9/`. The spec follows the confirmation.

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

- **First version, the bar at the bottom (the owner's question; Claude's proposal):** three places, Songs, Suggestions (with
  the number of songs that have some) and Settings, and beside them a button of its own for "Work on songs now". It takes
  over the icons for the settings and for that work from the top of the list, where up to four icons crowd the title. The
  suggestions are today's filtered list and its card as a place of their own, so the chip "With suggestions" goes. The bar
  shows on these three places only, not in a song, an opened tile or the setup; back from the other two leads to the songs.
- **Afterwards:** a search in the settings, as Mornye has it.
- **Distribution:** release 9, after release 8 is out.
- **Success:** on the phone, every setting of release 8 is found and works as before; each tile's picture and line are right
  after a change; the list's last row can be read and tapped above the bar.
- **Out of scope:** new settings, Mornye's profile card, its font, its player.
- **Licence:** Mornye is LGPL-3.0-only (its `NOTICE`, read on 2026-12-28). It is written in Flutter, so the look is built anew in
  Compose; no code and no graphics are taken.
- **Open, for the owner:** whether the bar comes, and with which places.
- **Open, for the spec:**
  - Where "Undo the last run" goes, an icon at the top of the list today: Claude proposes to leave it there.
  - The bar beside the letters of A–Z, over the keyboard, and at font scale 2.
  - The way a tile grows into its page together with the shell's own back gesture.
