<!-- Draft of the GitHub release notes, for the owner to read before the tag. -->

**Release 4: the tempo, a list for many songs, cleaner lyrics.**

### New

- **BPM:** measured on the phone while it charges and written where the file has none. The song view
  has buttons for half and double.
- **More covers:** a song whose own album has no picture at the Cover Art Archive gets the one of another
  release it is on, and the song says which. Songs tagged "Song - Single" or "Album (Deluxe)" are now
  recognised.
- **A list for many songs:** a search, A to Z with a bar of letters, and weeks in which every song meets
  your bar fold to one line.
- **Lyrics without credits and adverts:** new lyrics come without them. For the lyrics you have, the song
  view and the settings offer "Clean up lyrics" and show every line before it goes.
- **Explicit:** songs marked so carry an "E"; a switch in the song view sets or removes the mark.
- The two buttons for a cover of your own are at the end of the cover swipe, and a cover that was still
  loading is only taken when you tap it.
- A real progress bar while the models download.

### Mended

- An MP3 with two ID3v2 tags had values of the first replaced by the second's at every write (releases 1
  to 3).
- The run that waits for the charger could start itself again and again without a pause (releases 1 to 3).
- A cover you chose is in the list at once, not some seconds later.
- What the app remembers of a song, such as a cover you chose, is kept when a write fails, is stopped or
  the app is killed in it.

### Tried

On a Pixel 6 (GrapheneOS, Android 17), with release builds installed over an earlier build: new songs as
MP3 and Opus, a cover chosen by hand, BPM, explicit, the clean-up, and undo of a song and of the last
run, byte for byte. A song of 2:24 with plain text only was timed on the phone in four minutes. On an
emulator: 27 copies of real files through a whole run, 25 of them written and taken back byte for byte. On
a PC: the new writes over 1,800 real files, no value lost and the audio the same. The tempo was compared
with the BPM in 155 songs: 88 % right, 97 % when half and double count.

### Known

- After the update every song without a BPM gets one at the charger, and songs that were not recognised
  or got no cover are looked for once more. With a large collection that takes many hours.
- The BPM can be half or double of what you would count, and three times too high for songs in 6/8 or 12/8.
- Opus and ALAC files get no BPM, are not recognised by their sound and not timed on the phone.
- MusicBrainz often refuses requests for a while; the songs are tried again later.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 to 3.
