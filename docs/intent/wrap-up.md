# Intent: Wrap-Up

Confirmed by the owner on 2026-12-31: "So bauen, mit Zwischenstand" (a card on the second drawing), and the same day "Bei BPM den Median, nicht schnitt".
The wish is his of 2026-12-28, for release 15 on 2026-12-31 ("Und für v15 bau das Wrap-Up"). The spec is `SPEC-wrap-up.md`. The drawing is
`docs/drawings/release15/wrap-up.html` (its pages in `wrap-up.png`); the card in the log, the notification and the card above the songs are A to C of
`wrap-up-ways-in.png`, from the first drawing.

- **Outcome:** once a year the app looks back, page by page, as other apps do in December: "aber nicht am Jahresende, sondern an einem
  passenden Tag". The day is 21 June, the Fête de la Musique. It is about the collection and the app's work ("und was sich in meiner App noch
  alles neues ergeben hat und so"), not about listening, which the app does not know.
- **User:** whoever has the app; nothing is set up for it.
- **First version (15.0):**
  - Ten pages, colourful, with moving gradients (owner, 2026-12-31, on the first drawing: "Bisschen kreativer, mehr bunt und animiert,
    Farbverläufe und Analysen einbauen"): opening, new songs by month, the hours songs arrive at, the artists with the most new songs, genres
    with what is new among them, tempo (the median), decades, the app's improvements with the share of complete songs then and now, the app's own releases
    as a tour, and a summary that names a collector's type and can be shared as a picture. A page without enough data is left out.
  - Pages go on by themselves, a finger held on one stops it, a tap goes on or back. With "Remove animations" on nothing moves and nothing
    goes on by itself.
  - From 21 June on: one notification that day, and a card above the songs until 5 July or until it was seen or put off.
  - Before that: a card in the log says the day, what was counted so far, and opens the pages as they stand ("Zwischenstand"). Since release 16.1 only
    in the week before (owner, 2027-01-02).
  - The span is from one 21 June to the next; the first one begins with what the app still knows from December 2026.
  - Everything is counted and kept on the phone. Only a shared picture leaves it, by the owner's own tap.
  - Every page can be shared well on all important social media (owner, 2026-12-31): as a picture for a story and one for a post.
- **Counting:** the new songs, their hours, artists, genres, decades and tempo come from the index. The improvements come from the undo data today, and those go
  with "Delete undo data", with a song that leaves the phone and with a file changed outside. So release 15 keeps a count of its own, filled
  once from the undo data there is, and counts from then on, and it keeps the share of complete songs month by month. This is why it has to ship long before June.
- **Success:** the interim result opens on the phone with the owner's songs and its numbers agree with the list and the log; with the date set
  to 21 June the notification and the card come once.
- **Out of scope:** what was listened to and how often; a Wrap-Up for past years.
- **Open:** whether the count goes into the backup, for a new phone (not in 15.0). Settled since: the interim result is shown before June (since release 16.1 from 14 June) (owner,
  2026-12-31); the tempo is the median (owner, 2026-12-31); a change that is undone is taken out of the count (Claude's choice, spec rule 4).
