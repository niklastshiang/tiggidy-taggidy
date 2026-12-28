<!-- The GitHub release notes of release 9 (2026-12-28).
Title (chosen by the owner, 2026-12-28): Release v9: Settings, freshly tiled
The first paragraph was shown to the owner on 2026-12-28, who wanted the settings at its centre; Taaada announces those two and nothing else. -->

The settings are tiles now: each one shows with a picture and a line how that part is set, and a tap opens it. Also new: a log of what the app changed, a way to name a song it did not recognise, and folders and songs you can leave out.

### New

- **Settings as tiles:** twelve tiles in place of one long page. Every setting of release 8 is still there, on the page of its
  tile.
- **A bar at the bottom:** Songs, Suggestions, Log and Settings are one tap apart, and the number on Suggestions says how many
  songs wait for you. "Work on songs now" is the button beside it on Songs and Suggestions.
- **The log:** what the app changed in your songs, day by day, before and after. A tap opens the song.
- **Assign a song yourself:** a song that is not recognised, or not for sure, has the button "Assign song". You search
  MusicBrainz, see each match with its cover, album and length, and tick what is written. If none fits, the app writes
  only the title and the artist as you type them.
- **Leave out folders and songs:** audiobooks, voice memos or podcasts no longer stand in the list, and the app does not touch
  them. The files stay as they are, and you can bring everything back.

### Changed

- The filter "With suggestions" is now the place Suggestions, where "Accept all" of "Ask first" is, too.
- "What the app is doing" in the settings is now the tile "What is running".

### Tried

- On a Pixel 9 Pro XL with Android 17, as a second app beside release 7 and with changes to one test song only: the update
  over a build of release 8, the news, the bar at the bottom, all tiles in the light theme, the log, leaving out and bringing
  back, assigning a song with the year left unticked, and undo, after which the file was byte for byte what it had been. None
  of the other 2,867 files changed. The page "What is running" kept one core of the phone busy while it was open; that was
  mended afterwards and not measured on the phone again.
- On an emulator: the dark theme, the largest letters, and leaving out a folder of 800 songs.
- Not tried: the update from release 7 to 9 on a phone, and work at the charger.

### Known

- The log shows the newest 300 changes. A change that was undone, and everything before "Delete undo data", is not in it.
- When Android builds its media index anew, a song left out by itself comes back as a new song; a folder stays left out.
- The card at the top of the list can say "Cannot tell what the app is doing" for a moment, though nothing is wrong.
- "Assign song" can offer the year and the track number of a reissue. You see both before anything is written and can untick them.
- What release 8's notes name as known still holds: the number of things waiting can be one higher than the suggestions
  you see, the bar of "x of y songs done" can step back, and a cover switch turned off during a look-up does not stop that one cover.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 to 8 (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
