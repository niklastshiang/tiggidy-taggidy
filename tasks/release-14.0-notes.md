<!-- The GitHub release notes of release 14.0 (2026-12-30).
Title (the catcher chosen by the owner, 2026-12-30): Release 14.0: Got the words?
The first paragraph was approved by the owner on 2026-12-30 ("Passt"); Taaada announces those two and nothing else. "Tried" says what the round on the phone saw. -->

A song without lyrics is no longer stuck: paste the words yourself, and the phone works out when each line is sung. The app also searches more widely before it gives up.

### New

- **Your own lyrics:** open a song and tap "Paste lyrics", or "Replace lyrics" in its menu. The phone sets the times at once, also without the charger while the
  battery is above 20 %. A text that brings its times along (LRC) is written as it is. If the text does not fit the singing, you can change it or
  save it without times. It is one step to undo, and the text is not sent anywhere.
- **A wider search for lyrics:** when LRCLIB has nothing for a song, the app looks for another version of it, takes only the words and times them
  on the phone. It writes them only if they fit the singing. Songs that had no lyrics so far are looked up once more after the update.
- **The text thickness shows how it looks:** each button has an "Aa" in its own thickness.

### Changed

- **"Start now"** is the new name of "Work on songs now", and its dialog says only what matters at that moment.
- **"Bold" is bolder:** plain text is about a fifth thicker than with "Medium".
- **Waiting times** are said in minutes, hours or days, no longer as "1154 minutes", and at the charger the card names the earlier retry.
- **"Short break"** stands on the card, with the time the app goes on, where it used to say "Cannot tell what the app is doing" at the charger.
- **A week opens at once** when you tap it, and the rows move in about half the time.

### Tried

- On a Pixel 6, as a second app with a debug build: the update from release 13.0 with settings, songs, suggestions and undo kept; pasted lyrics with the right
  words, with those of another song and with times of their own, and the undo, which brought the file back byte for byte; the words of another
  version, timed to within about a second; "Start now" with and without the charger, in flight mode and under 20 % battery; "Short break" and the
  waiting times; the three thicknesses; weeks, days and months opened and folded. All 1460 songs and lyrics files that were not the test's were unchanged.
- One fault was found there and mended, and seen mended on the phone: a pasted text that waited for the lyrics models was promised a time that was not true. A
  review of the code before the release found five more, mended with tests; two of those were tried on the phone too.
- Not tried on a phone: TalkBack by ear, a wait of days on the card, refusing the words of a version that does not fit, languages other than German, very
  large collections.

### Known

- How well the words of another version must fit (60 %) is an estimate, not a measurement; below it nothing is written.
- A text you pasted is not part of a backup; once it is written, it is in the song's file.
- Right after a tap that opens or folds a week there is one slow frame (0.06 to 0.15 seconds, measured in a debug build with about 125 songs); then the rows move smoothly.
- With the largest letters the narrow fields of the song view break words in the middle.
- The dialog of "Start now" closes when the phone changes between light and dark.
- Without the lyrics models the status card and the notice below it have the same title.
- No native speaker has read the new texts in the nine languages other than English and German.
- What the notes of releases 12.0 to 13.0 name as known still holds, except for the card named above.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
the releases before (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
