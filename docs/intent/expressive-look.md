# Intent: a louder look (Material 3 Expressive in the list and the song view)

Confirmed by the owner on 2026-12-03 ("Bestätigt, Auswertung starten"); written from the
interview of the same day. There is no spec yet: the evaluation comes first, then drawings.

The owner on 2026-12-03: the setup is a success, "in der allgemeinen App-Ansicht fehlt mir die
Loudness".

- **Outcome:** the list and the song view are as loud as the setup. Asked what makes the setup
  loud and is missing elsewhere, the owner chose all four: large type, large shapes, colour,
  motion.
- **User:** the owner, on the phone, with a library of some 700 songs.
- **First version:** an evaluation, not a build: today's screens against Google's Material 3
  Expressive guidelines and against the owner's model, PixelMusic
  (<https://github.com/ianshulyadav/PixelMusic>; its screens and its licence are read first, and
  what can be taken is named). The result is a list of concrete changes per screen, then drawings
  for the owner's approval, as the first screens had.
- **Density:** the songs of the current week as large cards; older songs and the existing songs
  stay compact, so the library stays easy to scan.
- **Loudest moments:** a song becoming done (its segments fill visibly, with momentum), and the
  song view (the cover, the title, the lyrics as the main act). The backlog idea "the synced
  lyrics in Material 3 Expressive style" belongs to this work.
- **Experimental parts** (the morphing shapes, the new loading indicator, bottom sheets; not used
  until now because they may change with every library version): evaluated first, one by one,
  for what each brings and how stable it is; the owner then decides on each.
- **Afterwards:** the build, for release 2, after the drawings are approved.
- **Distribution:** as the app.
- **Success:** the owner looks at the list and the song view on the phone and finds them as loud
  as the setup.
- **Out of scope:** a change of what the screens do; the setup (it may follow). The settings
  come along lightly (owner, 2026-12-03, "Mitnehmen, aber leicht"): the same building blocks
  (the loud title, segmented rows on their own surface, larger section titles in colour, 56 dp
  buttons); their structure and what they do stay.
- **Decided on 2026-12-03 (owner):** how loud the progress card and the top of the list become
  is proposed by the evaluation (two levels drawn, the owner chooses on the drawings). Motion
  only at an event the owner sees: a song becoming done, a song being opened, a tap. An update
  in the background moves nothing with animation.
