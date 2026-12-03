# Intent: undo

Written on 2026-12-03 from the owner's answers of that day (seven questions in three rounds)
and a measurement on the owner's own files. Every point below is one of those answers or a
figure of the measurement; the owner has not read this file as a whole.

- **Outcome:** what the app wrote into a song can be taken back, and the file is then byte for
  byte what it was before the app touched it. "Die nächste Version braucht dringend ein Undo."
- **User:** the owner of the phone, who notices some time later that a song's lyrics (later:
  its tags or cover) are worse than before, or who does not want the app's change at all.
- **First version:**
  - Before a write, the app keeps what the write will change, not the whole song (owner: "Muss
    man den kompletten Song behalten oder reichen nicht die Tags?"): the bytes between the
    common start and the common end of the file before and after, and a checksum of the file
    before. Measured on 2026-12-03 over the owner's local music (1,281 MP3, 493 FLAC, 20 M4A,
    3 Opus; a lyrics write in memory): median 95 kB for MP3, 125 kB for FLAC, 148 kB for M4A;
    nine in ten under 260 kB; the largest 2.2 MB; 216 MB for 1,756 songs together. It is that
    much and not a few kB because the tag's padding and the cover lie inside that stretch.
  - Ogg and Opus are the exception: a write renumbers every page behind the tag, so the
    stretch is the whole song (all 3 Opus files; 4 to 20 MB each). First version: for these the
    whole file is kept.
  - Undo per song, in the song view: the file becomes what it was, the app's own `.lrc` goes,
    and the app does not touch the song again by itself until the owner asks for Retry.
  - Undo per run, in the list: every song of the last run is taken back.
  - A song whose file was changed from outside since the app's write is not taken back; the
    song view says so.
  - The undo data is kept without a time limit. The settings show the room it takes and have a
    button that deletes it.
- **Afterwards:** a smaller form for Ogg and Opus (the old tag pages and the page numbers
  instead of the whole file), when such files turn out to be common.
- **Distribution:** release 2, as release 1 (GitHub Releases, Obtainium).
- **Success:** on the phone, a song the app wrote is taken back and has the checksum it had
  before the write; the same for a whole run; the settings show the room and the button
  empties it.
- **Out of scope:** taking back single fields of one write; a history of several states per
  song other than the app's own writes; undo for files
  the app did not write.
- **Open:** nothing. The owner's answers of 2026-12-03 to what was open: a song written
  several times is taken back one write at a time, down to the file before the app's first
  write; undo per run is for the last run only; the undo data is not shrunk further (the
  stretch between the common start and end, as measured).
