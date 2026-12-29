<!-- The GitHub release notes of release 10 (2026-12-29).
Title (chosen by the owner, 2026-12-29): Release v10: Lyrics in double time
The first paragraph was shown to the owner on 2026-12-29, who wanted the speed at its centre; Taaada announces those two and nothing else. -->

Lyrics are timed more than twice as fast: a song that took ten minutes on a Pixel 9 Pro XL now takes four, with less than half the memory. Also new: every song can play equally loud, album artist and disc number, larger covers, and a number for the new songs you have not seen yet.

### New

- **Lyrics are timed in less than half the time** (measured with one song): a smaller model, HTD_16k, separates the
  vocals, stretches nobody sings in are skipped, and the models run on the phone's faster cores. After the update the app removes the old model and downloads the new one by itself: 26 MB,
  on a network without a data limit, if you had agreed to the lyrics' models. Until it has arrived, no song is timed on the phone.
- **Every song equally loud:** switch on "Loudness" under "Your bar", and the app writes the ReplayGain values of a song that has
  none. The music itself is not changed; your player has to know ReplayGain and have it switched on.
- **Album artist and disc number:** two more items for your bar, filled from MusicBrainz where they are empty. They keep albums with
  guests together and double albums in order.
- **A number on Songs:** how many new songs you have not seen yet. It stays while you look at the list and is gone when you leave.

The three new tags (loudness, album artist, disc number) are off until you switch them on.

### Changed

- **Larger covers:** the three steps of "Cover quality" are 500, 800 and 1000 pixels now (they were 500, 600 and 800). If you never
  chose a step, 800 pixels count for you now instead of 600. So songs that had everything can miss a cover again, and with "Improve
  existing covers" on, the app replaces them where it finds a larger one.
- **Large covers stay large:** the app no longer makes covers smaller by itself, neither over 1200 pixels nor over 1 MB. The page
  "Cover" has a switch for it, off after the update for everybody, with 1200, 1500 or 2000 pixels to choose from.
- Some texts have a touch of music now. Where it matters, they are as plain as before.
- After the update the app reads every song once more, to know its album artist, disc number and loudness.

### Tried

- On a Pixel 9 Pro XL with Android 17, as a second app, with changes to one test song only. The update over release 9 kept all 734
  songs and the settings; none of the 1,586 audio files changed in size or time.
- Timing the lyrics of that song (3:37) took 3 min 58 s; release 9 needed 10 min 9 s. At the most the app used 1.2 GB of memory
  instead of 2.6. One run each, with the screen on.
- A cover of 2000 pixels was made smaller and undone byte for byte.
- Not tried on a phone: measuring and writing the loudness, writing the album artist and the disc number, the new model's download
  by itself, and how long timing takes on a Pixel 6.

### Known

- A cover suggestion from release 9 that only makes a cover smaller still waits after the update; decline it if you do not want it.
- Opus files get no loudness.
- What release 9's notes name as known still holds.

Updating keeps your settings, your songs' state and the models, except the vocal separator, which is replaced. The APK is signed with the same key as
releases 1 to 9 (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
