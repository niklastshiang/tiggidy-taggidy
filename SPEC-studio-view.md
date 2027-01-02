# Delta spec: a look into the studio

Status: the owner's idea of 2026-12-30 ("wenn ich auf "Songs sind im Studio" tippe, dann zeigt es eine Übersicht, was passiert"). He saw the drawing the same day
and chose "Ja, so bauen": a tap on the card opens the view, also while the app waits; then it says what is missing. Everything marked *Claude's choice* is for his
eyes. Release 13. Changes `app-shell` (`SPEC-status.md`, the card) and `pipeline` (the steps tell what they do). Builds on `SPEC-work-offline.md`.
Drawing: `docs/drawings/release13/studio.png`.

## Rules

1. **What opens it:** a tap anywhere on the status card, and on the progress card of the service while it times lyrics or listens for the genre. An arrow says so; a
   screen reader hears "Show what is happening". The card's own button and "Cancel" do what they did. "Done" has no card (SPEC-status), so there is nothing to tap.
2. **The view** is a sheet from the bottom edge, as the news are. What it shows follows the card, also while it is open:

   | The card | The view |
   | --- | --- |
   | a run works | "In the studio", the card's sentence and bar, the song in hand (3), what comes next (4), the last songs (5) |
   | the service times or listens | the same without steps, its bar is the song's own progress, and "Cancel" |
   | waits for the charger or a network | "The studio is quiet", what is missing (6), the card's button, the last songs |
   | every other state, "Done" among them (a run that ends while the view is open) | the card's title, sentence and button, the last songs |

   "All the details" opens the page "What the app is doing" of the settings. A song opens its page. These taps and the card's button close the view first.
3. **The song in hand** has a line for each step that ran, runs or is known to come, in the order the job works: quality, BPM, loudness and mood (at the charger only), lyrics, tags,
   cover, genre, saving. The drawing had the measurements last; the job measures first, and the view says what is (*Claude's choice*). A step that is not due is not shown.
   - runs: "Looking for lyrics"; found: "Lyrics found". Never "added": the file is written once, at the end.
   - "nothing found", "no answer, again later" (the service did not answer) and "waiting for a network" (SPEC-work-offline 2) are three texts.
4. **Next** are the two songs the run takes next and how many are behind them. For the timing, texts the owner pasted come first, as the service takes them (release 14). While the genre is listened for only the number is said: that list is dear to read.
5. **The last songs:** three, each once, the newest first, with what became of them: what was changed (from the undo data), "Nothing changed", or that suggestions wait, also those an earlier
   run found (2026-12-30: "Nothing changed" stood at a song with five suggestions). "Just finished"
   when this process worked on songs, "Last changed" when they are only known from the log. A song that failed or waits is not among them, unless something was written into it. A song that is gone
   or left out is not shown.
6. **What is missing** is said in the sentences of the card's own states, so the view and the card cannot disagree. While the app waits for the charger, songs that wait for a network as well have a line of their own.
7. **It only reads.** At once when it opens and every second while it is open and in front; nothing is read while it is closed. The song in hand each time, the last songs and the counts when a song
   ended or after 15 seconds. A reading that fails keeps what was shown. Opening it starts no run, no lookup and no write.

## Where the song in hand comes from

`SongAtWork`, one holder in the process, is told by the job and its steps; no step reads it, so it cannot change what the job does. It is in no table and no log line: SPEC-status 10
keeps song names out of the run journal, and this holds. A killed process forgets it, and the view then shows the last changes from the log.

| Who | What happens |
| --- | --- |
| the job takes a song | it is in hand, without steps |
| a step begins, ends, or turns out not to come | its line changes; without a song in hand (a lookup the owner started in a song's page) it is dropped |
| the song's turn ends: finished, stopped, or with an error | nothing is in hand any more |
| the turn ended with the song done or skipped, or written while its lookups wait | it is among the last five |
| the owner opens the view, taps in it, closes it | nothing of this changes |

Between two songs nothing is in hand for a moment. For up to five seconds the view keeps the song that was shown, or it would blink (until release 15: for one reading).

## It stands still

The owner on 2027-01-01: "wenn ich darauf klicke, welche Songs im Studio sind, lädt die Anzeige sprunghaft". The view opened with the card's words alone, lower than half the screen; the first
reading then made it higher, and the sheet, which had found its place, went on to another one. Afterwards each step that began and each new song moved everything below it.

8. **Opening:** the sheet is never lower than three fifths of the window, so it comes to half the screen and stays there, whatever the first reading brings. What an earlier opening read is
   forgotten when the view opens: no old song that is replaced at once. Until the first reading the place of what is to come is kept free; after 300 ms the turning record stands there
   (*Claude's choice*). "All the details" and "Cancel" are there from the start, also when the reading fails.
9. **While it is open:** the card of the song in hand keeps the height of the highest song seen since the view opened, so "Up next" stays where it is from song to song; the whole view never gets
   lower either. Another width (the phone turned) starts anew. What does grow, grows smoothly, and at once when the system removes animations.

## Tests

`SongAtWorkTest` (the table above), the tests of the steps (`TempoStepTest`, `LoudnessStepTest`, `QualityStepTest`, `GenreMoodStepTest`, `TagsAndCoverTest`, `PipelineExtrasTest`: what each tells), `StudioReaderTest` (3 to 6),
`StudioControllerTest` (7, 8), `StudioSheetTest` (1, 2, 6, 8, 9 over the real list), `PagesInEveryLanguageTest` (every text of the view in eleven languages at font scale 1 and 2, native graphics).

## On the phone, before the release

1. At the charger with new songs: the card opens the view, the steps change while one looks, the next song takes over without a blink.
2. While lyrics are timed: the percentage moves, "Cancel" works in the view.
3. Unplugged, with songs left: what is missing, and "Work on songs now" opens its dialog after the view has closed.
4. The run ends while the view is open.
5. TalkBack: the card says "Show what is happening", each step is one line.
6. The largest font: the sheet scrolls to "All the details".
7. The view opens in one movement while a run works and while lyrics are timed, and "Up next" stays where it is when the next song comes (release 16).

7 is right on the Pixel 6 (2027-01-01, debug build of 16.0). Left: a song with one step or none leaves much empty room in its card.
