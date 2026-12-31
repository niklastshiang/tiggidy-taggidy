# Delta spec: one rule for the buttons

Status: the owner asked on 2026-12-31 whether the buttons look different across the app; they do ("Download" has five looks, "Start" and "Cancel" of "Start now"
have the same one). His rule the same day: "Vor Sachen, die unwiderruflich sind, sollte sich ganz klar abheben von normalem Abbrechen. Wenn beide Optionen gleich
'schwer' wiegen dann auch ähnlicher Stil. Ansonsten darf sich das bevorzugte ruhig abheben." He saw `docs/drawings/release16/buttons.png` and chose "So bauen, für
v16". What is marked *Claude's choice* is for his eyes. Release 16, module `app-shell`. Replaces rule 4 of `SPEC-expressive-look.md`. What a button does stays as
it is.

## Rules

1. **The weight decides the look.** Every button has one of four weights:

   | Weight | Look | For |
   |---|---|---|
   | preferred | filled, `primary` | the option the app suggests; at most one in a card, a dialog or at a page's foot |
   | level | filled, `primaryContainer` | options that weigh the same; a button alone in a row; Cancel of work that runs |
   | final | filled, `error` | what the app cannot bring back |
   | quiet | text only, `primary` | leaving without a change: Cancel, Not now, Skip |

2. **Two options of the same weight** are both level and equally wide.
3. **Final** is: delete undo data, delete models, take back a change or a run, remove the AcoustID key, start a song over. The button that opens such a question
   in the settings stays red text, since nothing happens yet. "Move to trash" is preferred, not final: the log brings the file back. Removing the AcoustID key
   asks nothing today and gets no question here; its button is final (*Claude's choice*).
4. **Two sizes:** 56 dp with 16 sp at the foot of a page or sheet and in the setup, 48 dp with 15 sp everywhere else; weight 650. The ends are round and go to
   16 dp corners while pressed, unless the system removes animations: then they change at once.
5. **Order:** the preferred or final button stands right, the other left. Above a font scale of 1.3 a pair that shares a row stands one above the other, the
   preferred or final one on top.
6. **On a coloured card** (the amber notice, the status card, the end of a run) the preferred button takes the card's text colour as its ground and the card's
   ground as its text; a quiet one is written in the card's text colour.
7. **Words:** a window that only informs is closed with "Close" / "Schließen" (today also "Got it" / "Verstanden" and "OK"). A run that finishes the song in
   hand first says "Stop after this song" / "Nach diesem Song anhalten", as the clean-up does (*Claude's choice*).
8. **Kept as they are:** the cover tiles, ÷2 and ×2, toggles, chips and icon buttons, the round button beside the bar, and the Wrap-Up, which has colours of its
   own; order and size hold there too.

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

## Tasks

The first is built on its own branch now. The others change some 25 files that pull requests 49 to 52 change as well, and wait until those are on `main`; the plan
`tasks/plan-release-16.0.md` comes with number 52 and gets these tasks then.

- [x] **app-shell-310**: the shared button and the pair (rules 1, 2, 4, 5, 6). `ButtonsTest` was seen red over a skeleton first (run 52965669537).
- [ ] **app-shell-311**: dialogs and sheets.
- [ ] **app-shell-312**: cards, rows and page feet, the setup.
- [ ] **app-shell-313**: the words of rule 7, in eleven languages.
- [ ] **app-shell-314**: a test that no screen builds a Material button of its own, with the exceptions of rule 8 by name; `MainButton` is gone.

## Testing Strategy

- `ButtonsTest`: the colours of each weight in both themes and on a coloured card, a contrast of at least 4.5 to 1, both sizes, order and stacking of a pair.
- The screens' own tests: which weight a button has, at the places of the table.

## Open phone steps

- [ ] A dialog of each weight, light and dark, and at the largest font size.
- [ ] The corners while pressed, with and without animations.
