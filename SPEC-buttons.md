# Delta spec: one rule for the buttons

Status: the owner asked on 2026-12-31 whether the buttons look different across the app; they do ("Download" has five looks, "Start" and "Cancel" of "Start now"
have the same one). His rule the same day: "Vor Sachen, die unwiderruflich sind, sollte sich ganz klar abheben von normalem Abbrechen. Wenn beide Optionen gleich
'schwer' wiegen dann auch ähnlicher Stil. Ansonsten darf sich das bevorzugte ruhig abheben." He saw `docs/drawings/release16/buttons.png` and chose "So bauen, für
v16". What is marked *Claude's choice* is for his eyes. Release 16, module `app-shell`. Replaces rule 4 of `SPEC-expressive-look.md`. What a button does stays as
it is.

## Rules

1. **The weight decides the look.** Every button has one of five weights:

   | Weight | Look | For |
   |---|---|---|
   | preferred | filled, `primary` | the option the app suggests; at most one in a card, a dialog or at a page's foot |
   | level | filled, `primaryContainer` | options that weigh the same; a button alone in a row; Close; Cancel of work that runs |
   | final | filled, `error` | what the app cannot bring back |
   | asks | text only, `error` | opens the question before something final |
   | quiet | text only, `primary` | leaving without a change: Cancel, Not now, Skip |

2. **Two options of the same weight** are both level and equally wide.
3. **Final** is: delete undo data, delete models, take back a change or a run, remove the AcoustID key, start a song over. The button that opens such a question
   in the settings stays red text, since nothing happens yet. "Move to trash" is preferred, not final: the log brings the file back. Removing the AcoustID key
   asks nothing today and gets no question here; its button is final (*Claude's choice*).
4. **Two sizes:** 56 dp with 16 sp at the foot of a page or sheet, in the setup and for what the song view's cards are about (accept the suggestions, paste the
   lyrics, take the change back; *Claude's choice*, they are the page's main actions), 48 dp with 15 sp everywhere else; weight 650. The ends are round and go to
   16 dp corners while pressed, unless the system removes animations: then they change at once.
   A button that is text only has no corners to see, so it gets a ground of 12 % of its text colour while pressed (*Claude's choice*).
5. **Order:** the preferred or final button stands right, the other left. Above a font scale of 1.3 a pair that shares a row stands one above the other, the
   preferred or final one on top; so do two at the end of a card whose names do not fit side by side, 8 dp apart. A button beside the words of a row goes under
   them above that font scale, because beside it a long word was broken in two (seen on the phone, 2027-01-01).
6. **On a coloured card** (the amber notice, the amber row of a gap, the status card, the end of a run) the preferred button takes the card's text colour as its ground and the card's
   ground as its text; a level one lies on the card's ground with 12 % of the text colour in it, so that it can be told from a lilac card, too; a quiet one is
   written in the card's text colour. On a lilac card the preferred button stays `primary`.
7. **Words:** a window that only informs is closed with "Close" / "Schließen" (today also "Got it" / "Verstanden" and "OK"). A run that finishes the song in
   hand first says "Stop after this song" / "Nach diesem Song anhalten", as the clean-up does (*Claude's choice*).
8. **Kept as they are:** the cover tiles, ÷2 and ×2, toggles, chips and icon buttons, the round button beside the bar, and the Wrap-Up, which has colours of its
   own; order holds there too.

## Where which weight goes

| Place | Preferred or final | Beside it |
|---|---|---|
| Start now; both download questions; accept all; switch the mode; clean up a song | preferred | Cancel, quiet |
| Move to trash | preferred | Cancel, quiet |
| Delete models, delete undo data, take back (song, last run), start over | final | Cancel, quiet |
| Duplicates: keep both, keep only this one | | both level |
| Welcome: open a backup, start without one | | both level |
| Assign: use this match | preferred | another match, level |
| Restore a backup | preferred | Cancel, quiet |
| A song's suggestions: accept | preferred | decline all, quiet |
| AcoustID: connect; save the key | preferred | paste a key, level; Cancel, quiet |
| Rows: download, fix, bring back, take in, ask again, choose a folder | | level |
| Cancel in the progress card, in the studio view and while AcoustID waits | | level |
| Close, in a sheet, a dialog and the card of a run that ended | | level; undo the last run beside it is quiet, it only asks |
| Setup: the step's action, Continue | preferred | Skip, quiet |
| The owner's text did not fit: change it | preferred | save without times, level |

## Tasks

Built on `main` with release 15.0 and on the updater (pull request 52), whose buttons change as well. The tests were seen red before each step.

- [x] **app-shell-310**: the shared button and the pair (rules 1, 2, 4, 5, 6). `ButtonsTest` was seen red over a skeleton first (run 52965669537).
- [x] **app-shell-311**: dialogs and sheets.
- [x] **app-shell-312**: cards, rows and page feet, the setup.
- [x] **app-shell-313**: the words of rule 7, in eleven languages.
- [x] **app-shell-314**: a test that no screen builds a Material button of its own, with the exceptions of rule 8 by name; `MainButton` is gone.
- [x] **app-shell-315**: what the phone showed: `ButtonsAtEnd` keeps 8 dp and the order when two names do not fit, the offer of a tempo takes the colours of the
      amber row, and `WordsAndButton` puts a row's button under its words in large letters.
- [x] **app-shell-316**: a held text button shows its ground.

## Testing Strategy

- `ButtonsTest`: the colours of each weight in both themes and on a coloured card, a contrast of at least 4.5 to 1, both sizes, order and stacking of a pair.
- The screens' own tests: which weight a button has, at the places of the table. `OnlyTheSharedButtonTest`: no screen builds a button of its own.
- `PagesInEveryLanguageTest` and the layout tests: no word is cut, in eleven languages and at twice the font size.

## Phone steps

On the Pixel 6, in German, 2027-01-01, at a081146:

- [x] Dialogs of each weight, light and dark, and at the largest font size. Found and mended as app-shell-315: two long names at the end of a card touched, the
      offer on the amber BPM row was lilac, and buttons broke the words beside them in large letters.
- [x] The corners while pressed, with and without animations.
- [x] The three mended places again (680b942): right, in light, dark and at twice the font size. A held "Cancel" did not change by a pixel: app-shell-316.
- [x] With the state of 16.0, in light, dark and at twice the font size: the questions before deleting models and before starting over (red), opening a backup, assigning a song, the studio view
      while a song is timed. A held "Cancel" shows its ground. Only looked at: nothing was deleted, started over, restored or assigned.
- [ ] Not seen yet: AcoustID connected or waiting, the card of an update that was found.
