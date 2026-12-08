<!-- Draft of the GitHub release notes, for the owner to read before the tag. -->

**Release 3: covers and the basic tags.**

### New

- **The app recognises your songs** at MusicBrainz, by their title, artist and length, or by the
  file name. Whatever it cannot recognise with confidence it leaves alone.
- **Empty tags are filled:** title, artist, album, year and track number. A field that has a value is
  never changed.
- **Covers** from the Cover Art Archive for songs without one or with a small one. Very large
  covers are made smaller; a back cover or a picture of the artist in the file stays as it is.
- **Choose a cover yourself:** swipe through the covers found for a song, take a picture from a
  file, or search on COV in the browser. It is written when you leave the song, and can be taken
  back.
- **Recognised by its sound,** if you connect an AcoustID key of your own in the settings: a song
  without tags gets its tags, cover and lyrics. A song with wrong tags keeps them and gets its cover
  and what is empty.
- The settings list the licences of the app, its libraries and the models.

All of it is one write per song with one undo step, as before. Songs an earlier release finished
are worked on too. "Also work on existing songs", when off, leaves out only the songs that were there
when the app was set up.

### Tried

On a Pixel 6 (GrapheneOS, Android 17): 98 real files written (24 of 35 songs on
the phone and 74 of 80 from an archive), the audio the same in every one; 78 new covers looked at, none of another song.
Recognition by sound over 200 songs with known recordings, asked without their tags: 193 recognised,
none as another song. These checks were made before the last fixes; with the release APK itself the
update, three test songs, undo, Retry and a cover chosen by hand were tried, and the tags were filled
in copies of 323 real files.

### Known

- MusicBrainz takes one request a second and often refuses for a while. The first run over a large
  collection takes many hours of charging, spread over several days.
- Opus files get lyrics, tags and covers, but are not recognised by their sound and not timed on the phone.
- LRCLIB marks some sung songs as instrumental; the app then writes "♪ Instrumental ♪".

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 and 2.
