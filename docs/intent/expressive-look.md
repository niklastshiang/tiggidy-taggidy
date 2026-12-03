# Intent: a louder look (Material 3 Expressive in the list and the song view)

Not yet confirmed by the owner; written from the interview of 2026-12-03 and put to the owner
for a yes. There is no spec yet: an evaluation comes first, after release 1.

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
- **Out of scope:** a change of what the screens do; the settings and the setup (they may follow).
- **Open:** how loud the progress card and the top of the list should be (not chosen as loudest
  moments); what "motion" means for a list that updates in the background.
