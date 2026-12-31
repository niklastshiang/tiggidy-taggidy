# Intent: Wrap-Up

Not yet confirmed: the wish is the owner's (2026-12-28, for release 15 on 2026-12-31: "Und für v15 bau das Wrap-Up"), the details below are
Claude's proposal with the drawing `docs/drawings/release15/wrap-up.png`. The spec follows his answer.

- **Outcome:** once a year the app looks back, page by page, as other apps do in December: "aber nicht am Jahresende, sondern an einem
  passenden Tag". The day is 21 June, the Fête de la Musique. It is about the collection and the app's work ("und was sich in meiner App noch
  alles neues ergeben hat und so"), not about listening, which the app does not know.
- **User:** whoever has the app; nothing is set up for it.
- **First version (15.0):**
  - Seven pages: opening, new songs by month, the app's improvements by kind, the artists with the most new songs, genres with mood and
    tempo, the app's own releases with their catchers, and a summary that can be shared as a picture. A page without data is left out.
  - From 21 June on: one notification that day, and a card above the songs until 5 July or until it was seen or put off.
  - Before that: a card in the log says the day, what was counted so far, and opens the pages as they stand ("Zwischenstand").
  - The span is from one 21 June to the next; the first one begins with what the app still knows from December 2026.
  - Everything is counted and kept on the phone. Only the shared picture leaves it, by the owner's own tap.
- **Counting:** the new songs, artists, genres and tempo come from the index. The improvements come from the undo data today, and those go
  with "Delete undo data", with a song that leaves the phone and with a file changed outside. So release 15 keeps a count of its own, filled
  once from the undo data there is, and counts from then on. This is why it has to ship long before June.
- **Success:** the interim result opens on the phone with the owner's songs and its numbers agree with the list and the log; with the date set
  to 21 June the notification and the card come once.
- **Out of scope:** what was listened to and how often; a Wrap-Up for past years.
- **Open:** whether the interim result is shown before June or kept as a surprise (asked 2026-12-31); whether the count goes into the backup, for
  a new phone; what an undone change does to the count.
