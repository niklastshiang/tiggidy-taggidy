<!-- The GitHub release notes of release 12.0 (2026-12-30).
Title (the catcher chosen by the owner, 2026-12-30): Release 12.0: Dressed up, backed up
The first paragraph was approved by the owner on 2026-12-30 ("yes"); Taaada announces those two and nothing else. -->

The app has a new look and can move house: one file takes your settings and everything you decided about your songs to a new phone. It also finds the songs you have twice.

### New

- **Backup:** in the settings, under "Backup", you save one file and open it on another phone, or on the same one after a fresh install; the
  first start asks for it. In it are your settings, the folders and songs you left out, what your songs were recognised as, the covers and tempos you chose, and
  what you declined. The music is not in it: you copy that yourself, and the app finds your songs again, also in the days after.
  Restoring touches no music file and can be undone.
- **Your AcoustID key** goes along only if you want it to, and then a password encrypts the whole file.
- **Songs that are there twice:** found by their sound, on the phone, and shown under "Suggestions" with what sets the files apart. You say which
  one stays. The other goes to Android's trash, and the log brings it back while it is there. Live versions, remixes and the like are not counted as the same song.
- **A search in the settings:** tap the magnifying glass, type, and switch what you find right there.

### Changed

- **A new look:** the app is set in Nunito, the tiles grow into their pages, and the bar at the bottom glides from place to place. All of it stands still when
  Android's animations are off.
- **"About" has a page of its own** in the settings.
- **"What is new"** comes up from the bottom edge and goes away with a swipe.

### Tried

- On a Pixel 9 Pro XL with Android 17, as a second app with a debug build: the update from release 10 kept all songs and settings; the
  backup was saved, restored, undone, and opened at a first start; the search, the bar and the new look, in German, also with large letters. With
  three test files: a FLAC and its MP3 were found as a pair, the MP3 went to the trash and came back unchanged. None of the phone's own music, video and lyrics
  files changed. The first build of 12.0 was installed over release 11 on the owner's own app: all songs and settings were still there.
- Not on a phone: finding pairs in a whole collection and at the charger, pairs on two albums, and a backup with a password. Those only passed their tests.

### Known

- Songs are compared at the charger, along with the quality check. With a large collection it takes a while until every pair is found.
- Files whose sound the app cannot decode, such as Opus, are compared by title and artist only, and the app says so.
- A backup without a password can be read by whoever has the file: it holds the names of songs and folders.
- What release 11's notes name as known still holds.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 to 11 (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
