# Delta spec: a livelier look

Status: agreed with the owner on 2026-12-28 on a clickable draft ("ansonsten so bauen" for the tiles, the bar and the page
"About"; "Ja, so einbauen" for the Easter egg). Release 12. Changes `app-shell` only. Extends `SPEC-settings-tiles.md` (1 to 11),
`SPEC-expressive-look.md` (21) and `SPEC-whats-new.md` (4, 5).

Three rules hold for all of it: only what can be seen moves (battery); with "Remove animations" on, everything is simply where
it belongs; a movement is read in draw and layer lambdas, not in composition.

## Tiles and pages

1. **A tile grows into the head of its page.** The tile's surface goes to the head's place, corners and size with the slow
   spatial spring, its picture goes along and grows, the tile's name fades on the way. Meanwhile the page fades in and its rows
   rise, one after the other. Back, the head shrinks into the tile with the back's own exit. Built like the cover's way into a song:
   both are a `Flight`.
2. **Who can start it:** the owner's tap on a tile, and the owner's back from that page. A page that is opened any other way
   (the saved back stack, the search in the settings) has no tile and is simply there. A back from a page
   whose tile is no longer known (the page came back from "Licences") is the usual back.
3. **The picture follows a setting:** what is changed on a page moves in the picture at its head: a segment fills, the cover
   grows, the pill goes to the other way of working, the chosen colour grows.
4. **The pictures move by themselves** on the tiles and at the head of a page (owner, 2026-12-28: "Jetzt animier die Kacheln noch wie
   in Mornye", then "Ja, so einbauen" for the draft; the idea is Mornye's, its code and drawings are not used). They still say how it is set:
   only the segments that count run in the wave, a line is sung only when the models are there, nothing hops into the dashed folder when
   nothing is left out, the arrow is drawn anew only when there is something to undo. All read one clock, so a tile and its page's head are
   at the same point. **The clock stops** when the screen is not on top, when the app is not seen, and when animations are removed; a picture
   that is scrolled off the screen does not read it. At most about 60 pictures are drawn in a second.
4a. **The head shrinks when the page is scrolled** (owner, 2026-12-28: "Bei Mornye wird die Kachel, wenn man in dem passenden
   Abschnitt ist und nach oben scrollt, kleiner. Bitte auch übernehmen"; read as: when the content goes up). The way back and the
   page's name stay at the top. The content's first way folds the head from 200 dp to 84 dp, its picture shrinks with it and keeps
   moving, the app's name on "About" fades; then the content leaves below the small head. Back at the top it is large again. It follows
   the finger and has no movement of its own, so it is the same with animations removed. The room the page scrolls in begins below the
   *small* head, so nothing that is scrolled to (a field, a screen reader's next item) lies under it. In a window lower than 480 dp the
   head folds away entirely. A back from a scrolled page flies from the small head.

## The bar

5. **One pill** glides from place to place, in one piece, and calmly (owner, 2026-12-29: the bar "wirkt hektisch, wenn man zwischen den
   einzelnen Tabs springt"; Mornye's bar was the example, as an idea only). It goes straight to the place chosen:
   - the places it passes stay closed: no name, no colour, no width changes there;
   - its edge that shows the way is ahead and the other one follows, in about a quarter of a second, and neither passes its target;
     names, colours, the bar's width and the button beside it (7a) go between the two;
   - a tap in the middle of a movement turns it round from where everything is, without a jump;
   - a name fades in once its place is more than half open, and is gone before the place left is closed.
   With animations removed the pill is there at once.
6. **The icon moves once**, a little, when its place is chosen: the note swings, the stars grow, the clock's hand goes round, the
   sliders slide. Every movement begins and ends at rest, so nothing jumps, also when the next place is tapped meanwhile: the icon left
   ends its movement. Who can start it: a change of the place shown; a rebuild of the same place does not.
7. **The number pops** when it changes while the bar is on screen. The first number a bar shows just stands there.
7a. **The button beside the bar comes and goes softly** (owner, 2026-12-28: "Sobald man auf Log springt oder Settings, dann geht das
   Sync symbol hart weg"). Going to a place without it, the button shrinks and fades into the bar's end while the bar grows into its
   room; coming back, the other way round, with the pill's spring and at the same time. While it goes it cannot be tapped and a screen
   reader does not find it. Whether a place's name fits is told by the bar's width at rest, so no name comes or goes on the way. With
   animations removed it is there or not at once.

## The page "About"

8. The tile and the head show the app's sign on its cookie. Under it the head says "Tiggidy Taggidy" and the version.
9. The page, from top to bottom: "What is new" and the switch "News after an update" (no heading of their own any more); **Join in**:
   report a bug, report a mistake in the texts (`SPEC-languages.md` 7), the source code, the Telegram channel `t.me/tshia_ng` (in German
   its line is the owner's: "Folge misch (aber bitte nicht wie ein Stalker)", after the shrimp in "Finding Nemo", 2026-12-30); **Thanks**: MusicBrainz, the Cover Art Archive, LRCLIB,
   AcoustID, each with what it gives; **Built with AI**: the tokens; the licences.
10. **"Report a bug"** opens GitHub's form in the browser with the version, the phone's model and the Android version written into the text.
    Nothing is sent by the app: the owner sees the text and sends it or not. Nothing about songs is in it.
11. **The tokens** are the sum of `docs/usage/*.json` up to a day, both written down in `AiUsage.kt`; the page says that day, how much
    of it is context read again from the cache, and that work in the cloud is not counted. The figure is never a guess: a test adds up the
    records and compares. It is brought up to date with each release.

## The Easter egg

12. **Five taps** on the button "Work on songs now". The first opens its dialog at once, as ever. Further taps on the same spot
    (the dialog lies over it, a tap beside the dialog lands there) are counted; a pause of 0.9 s closes the dialog, a tap elsewhere closes
    it at once. The fifth closes it and starts the egg. **It never starts a run:** only "Start" in the dialog does (and, apart from the button, a pull: `SPEC-pull-to-start.md`).
13. **What is seen**, about ten seconds: the screen tears apart, a log of nonsense errors runs, a skull says "YOU HAVE BEEN TAGGED"
    among falling notes while a made-up intruder types, the picture collapses as on an old television, and the app says that it
    was a joke and that the songs are fine.
14. **It stays a joke:** it is only inside the app's own window, shows no dialog or sign of Android or of a company, asks for nothing,
    demands nothing, and touches no song, setting or file.
15. **It ends** by itself, by a tap or by back (a tap counts from 0.9 s on, so that the fifth tap's successor does not end it); ended early,
    a short message says the same as its last picture.
16. **Flashes** stay under the limits of WCAG 2.3.1: the whole screen flashes at most three times in any second, never in
    saturated red; faster flicker is only in thin strips, together under 21,800 dp².
17. **With "Remove animations" on** it is one still picture and the ending, without flashes, tears or strips.
18. **Who can start it:** only those five taps. The state is not saved: turning the phone ends it.

## Testing Strategy

- `TileFlightTest`, modelled on `CoverFlightTest`: a tap sends the tile to its page's head and back; a page opened without a tap, or
  with animations removed, starts nothing; back during the way in ends it at once.
- `BeatTest`, in native graphics: every picture moves, stands still at rest or unseen, and shows what is changed.
- `HeadedPageTest`: the head follows the content down to its small height and back, stays with the name, can be dragged itself, folds away in
  a low window, and nothing scrolled to lies under it.
- `PlacesBarTest`: the button beside the bar goes and comes in steps, the bar with it, and does nothing while it goes; the pill is one, lies on the chosen place at rest and between two on the way; on a
  jump the places passed keep their width, nothing passes its target, and a second tap on the way makes no jump.
- `AboutPageTest`: every row opens its address; the form's text has version, model and Android and nothing else; it also
  compares the figure of the tokens with the records.
- `EggTest`: five taps on the spot start the egg and no run; four and a pause do not, a tap elsewhere does not; tap and back
  end it, it ends by itself; the still version. The flashes are a table that a test counts over every window of a second; the strips'
  area is computed.
- On the phone: the settings and all pages, the bar, the egg, light and dark, before the release.

## Out of scope

Sounds and vibration; a way to the egg for screen readers.
