# Intent: release 7

Confirmed by the owner on 2026-12-15 ("ja, bestätigt" to the summary of the interview, eight questions). The
specs: below, "Open".

- **Outcome:** the owner of the phone decides what the app writes into the music. Three parts.
  - **A manual mode:** the app prepares everything and writes nothing until it is told to.
  - **Suggestions:** one mechanism for both modes, shown as "before → after".
  - **What is new, after an update** (owner, 2026-12-15), and the five small faults of release 6.
- **User:** the manual mode is for people who have tended their collection for years and trust no app that
  writes into their files unasked. The owner stays with the automatic mode, which stays the default.
- **First version:**
  - **The two modes differ in one point:**

    | | Fills a gap | Changes what is there |
    |---|---|---|
    | Automatic | written by itself | suggested, not ticked |
    | Manual | suggested, ticked | suggested, not ticked |

    What the automatic mode changes by itself today (junk in a title, a cover that is too small, a genre
    that is only a top category and the like) it goes on changing by itself; in the manual mode these are
    suggestions, ticked.
  - **Manual mode:** lookups, covers and the models on the charger run as before ("alles vorbereiten,
    nichts schreiben"); no file is written without consent.
  - **Accepting:** the song view lists each suggestion with a tick. "Accept" writes the ticked ones in one
    go, as one undo step. The list has "Accept all" for many songs: it asks first and names the number of
    songs, and it never takes a suggestion that is not ticked by default.
  - **Declining:** a no is remembered per song and item; the same is not suggested again, and the item
    counts as settled for the bar. "Retry" forgets the noes of a song and fetches anew.
  - **Automatic mode, quiet:** a song with suggestions still counts as done. It gets a small sign in the
    list, and a filter "With suggestions" shows them all. No notification, and no extra lookups for songs
    that are done: only what a lookup shows that was needed anyway. The song view has a button "Look for
    suggestions".
  - **Manual mode, being told:** at most one notification a day, only when something new has come since the
    last, with a channel of its own; a tap opens the filtered list. At the top of the list a card with the
    number of songs and "Accept all".
  - **Choosing:** the setup asks once ("Soll ich einfach machen oder vorher fragen?"), with the automatic
    mode preselected; the settings can change it at any time. An update from release 6 stays automatic and
    is not asked; the news window points to the mode.
  - **Switching:** to manual: nothing more is written, what was written stays and can be taken back.
    To automatic: the waiting suggestions that fill gaps are written, after a question that names the
    number of songs; noes stay valid.
  - **What is new:** the first start after an update shows the newest features, with a tick, set by
    default, that such news are wanted. Nothing at a fresh install.
- **Afterwards:** funnier texts, several covers in one file, incomplete lyrics, the lyrics in Material 3
  Expressive style, more tags, the left-handed mode.
- **Distribution:** release 7, as the releases before it (GitHub Releases, Obtainium).
- **Success:** in manual mode, after a night on the charger, the suggestions are there and no music file or
  `.lrc` has changed (compared byte for byte). After "Accept" the file holds exactly what was ticked, and
  undo gives it back byte for byte.
- **Out of scope:** typing or correcting a value by hand, choosing the mode per song or per item, going
  through finished songs for differences, a separate switch "overwrite existing tags" (the suggestions take
  its place).
- **Open, for the specs:**
  - What becomes of a suggestion when another program changes the file before it is accepted.
  - How the suggestions of title and artist that exist since release 5 join the new mechanism.
  - Cancelling "Accept all" while it runs, and what it does without a charger.
  - The news: after several skipped versions, and the switch in the settings that brings them back.
  - Drawings of the setup step, the song view, the list's card and the news window come before the code.
