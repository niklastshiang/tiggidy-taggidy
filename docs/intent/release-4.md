# Intent: release 4

Confirmed by the owner on 2026-12-07 ("Ja, passt so" to this file and to A–Z by artist). Written
from the owner's answers of that day (eleven questions with choices, in three rounds). The specs:
one per part (below, "Open").

- **Outcome:** five parts. Four are small things from the backlog (`tasks/todo.md`, "For later"
  and "Feature ideas for later"): a progress bar for the model download, lyrics without credits
  and adverts, a long list one can find something in, and the "E" of explicit songs. The fifth
  is the module `tempo`: the song's BPM (owner: "Wir machen in dem Release auch noch die BPM"),
  which moves ahead of `genre-mood` in `CAPABILITY-MAP.md`.
- **User:** the owner of the phone and their downloads, some 730 songs on the Pixel 6.
- **First version:**
  - **Progress bar:** while the models download, the setup's model step and the settings show
    how far the download is as a bar in the app's look, next to the text that is there today
    (owner, 2026-12-05: "Bei Modelle laden einen passenden Ladebalken").
  - **Lyrics, what goes:** credits ("Written by …", "Produced by …") and adverts and sources
    (web addresses, "Embed", "You might also like", "Lyrics provided by …"). Section names such
    as [Chorus] and a title line at the start stay.
  - **Lyrics, where:** lyrics the app fetches are cleaned before they are written, without
    asking. Lyrics that are already in the files are cleaned only on a tap: in the song view
    for that song, in the settings for all songs. Before anything is written the owner sees the
    lines that go and, for all songs, can leave songs out.
  - **List, search:** a search field that looks in title, artist and album while one types.
  - **List, folding:** a group in which no song misses anything is folded by itself.
  - **List, A–Z:** a switch for the whole list between "by time" (as today) and "A–Z". In A–Z
    new and existing songs stand together, and a bar at the edge jumps to a letter.
  - **Explicit:** a small boxed "E" next to the title, in the list and in the song view, when
    the file says so. The owner can set and remove the mark by hand; the app writes it into the
    file.
  - **BPM, empty field:** the app measures the song and writes the most likely value, also when
    it is unsure. The song view has ×2 and ÷2 to correct it.
  - **BPM, filled field:** the app measures there too and never changes the value by itself. A
    measurement that does not fit is shown in the song view and written only on a tap. Half or
    double the value counts as the same.
  - **BPM, when:** only while the phone charges, as the alignment, existing songs included.
  - **Undo:** every write of these parts leaves an undo step, as every write does (SPEC-undo).
- **Afterwards:** `genre-mood`, then the rest of `quality`, as planned. Not planned yet: grouping
  the list by artist or album.
- **Distribution:** release 4, as the releases before it (GitHub Releases, Obtainium). Nothing of
  this goes into release 3.
- **Success:** on the Pixel 6: the bar moves with the download; a song with known credits has
  none after the clean-up, and no sung line is gone; any of the 730 songs is found in a few
  seconds; a song with the mark in its file shows the "E"; after some nights on the charger no
  song misses its BPM, and a sample checked by hand is right, half and double counted apart.
  Before the release the writes run over real files outside the repository (CLAUDE.md, "Files
  from elsewhere").
- **Out of scope:** removing section names and title lines (offered, not chosen); cleaning
  lyrics in the files without asking; guessing "explicit" from the words of the lyrics;
  overwriting a BPM value without a tap; measuring BPM on battery.
- **Open:**
  - ~~A–Z by what~~: decided by the owner on 2026-12-07: by artist, then title. Proposed for the
    spec: a song without an artist by its title or file name.
  - ~~An online source for "explicit"~~: none. MusicBrainz' documentation names no such field
    (read on 2026-12-07, pages in `SPEC-explicit.md`), so only the file's tag and the owner's
    hand set the mark.
  - **The BPM method:** a spike decides between a small model ("Beat This!", small version
    about 10 MB) and beat tracking in Rust, by accuracy on songs with a known tempo and by time
    per song on the Pixel 6. The licences and the state of the projects are read at the source
    that day. `SPEC-tempo.md` can name its rules before the spike, its method only after it.
  - **For the specs:** how a credit is told from a sung line; how far a measured BPM may lie
    from the file's value and still fit; whether a fold the owner opened stays open; what
    "Synchronise now" does about BPM, since it runs without the charger.
  - **The files:** `SPEC-tempo.md` (new module) and the delta specs
    `SPEC-lyrics-cleanup.md`, `SPEC-long-list.md`, `SPEC-explicit.md` and
    `SPEC-download-progress.md`. New screens are drawn for the owner before they are built.
