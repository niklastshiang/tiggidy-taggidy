# Intent: release 5

Confirmed by the owner on 2026-12-08 ("Korrekt" to the summary of the interview, five questions).
The specs: one per part (below, "Open").

- **Outcome:** five parts.
  - **Subgenre** and **mood**: the module `genre-mood`, the last items of the bar the app cannot fill
    itself.
  - **Title and artist checked** (backlog, owner, 2026-12-03).
  - **The dots under the cover**, variant B (chosen on 2026-12-08, `docs/drawings/release5/cover-dots.png`).
  - **Lyrics lines without a timestamp** are in the file's lyrics tag too, not only in the `.lrc`.
- **User:** the owner and their music, played in Symfonium. They want moods although they do not
  filter by them yet, "weil es interessant ist". Songs already on the phone get their turn too, little
  by little while it charges.
- **First version:**
  - **Genre:** every song has one to three precise genres ("lieber ein paar präzise Genres als 1
    Überbegriff. Aber nicht zu detailreich"). The first is always there, the best guess if need be; a
    second and third only when the app is sure ("Immer mindestens ein Genre, nur mehr ggf weglassen").
    A genre that is only a top category ("Electronic") is replaced, not kept beside the new ones. A
    precise genre already in the file stays, even when the app hears something else. Looked up at
    MusicBrainz first, heard by a model otherwise.
  - **Mood:** the best guess, or the best three when several fit. English in the file ("Happy"),
    translated in the app. A mood already in the file stays.
  - **Title and artist:** plain junk goes unasked: "(Official Video)", "[HD]", "(Lyrics)", the artist
    again at the front of the title. "(Remix)", "(Live)", "(feat. …)" stay. Typing errors, title and
    artist swapped, or another name at MusicBrainz are only suggested in the song view, to accept or to
    keep; a name that was kept is not asked about again. Mere spelling (case, "&" for "and") is left
    alone.
  - **Cover:** a magnifier before the first swipe, the loading shape during the search, one dot per
    cover, a "+" at the end.
- **Constraints:** the model runs on the phone and is downloaded once, after consent; only free services
  are asked; everything can be taken back.
- **Afterwards:** the rest of `quality` (damage, transcode), as planned.
- **Distribution:** release 5, as the releases before it (GitHub Releases, Obtainium).
- **Success:** after some nights on the charger every song the app can read has a genre and a mood, and
  both are found in Symfonium. Of 30 songs picked as a sample, the owner finds the main genre right for
  at least 25.
- **Out of scope:** renaming files, correcting album names, editing genre or mood by hand, the manual
  mode, running lyrics, funnier texts.
- **Open:**
  - **A spike first** (`spikes/genre-mood`): how often genre and mood are right on the owner's music, and
    how often MusicBrainz knows a precise genre. If mood is no good, the owner decides whether it is
    dropped.
  - Which genre names count as too detailed, and which moods there are: after the spike.
  - How Symfonium reads several genres and moods from a local file: tried with real files.
  - The specs: `SPEC-genre-mood.md`; delta specs for the names and for the lyrics lines; SPEC-cover 12
    for the dots.
