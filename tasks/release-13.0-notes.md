<!-- The GitHub release notes of release 13.0 (2026-12-30).
Title (the catcher chosen by the owner, 2026-12-30): Release 13.0: Wi-Fi? Why wait?
The first paragraph was approved by the owner on 2026-12-30 ("Passt"); Taaada announces those two and nothing else. "Tried" says what two rounds on the phone saw. -->

The app no longer waits for Wi-Fi: moods, tempo, loudness and the timing of lyrics need no internet, so only the lookups wait for it. Pull your songs down to start the work, and tap the status card to watch it.

### New

- **Works without internet:** new songs are noticed, names cleaned, moods heard, BPM and loudness measured and files checked with no network at all.
  Lookups for lyrics, tags and covers wait for a network without a data limit and follow by themselves. A song can be written twice for that, first with what the
  phone finds, later with what the lookups bring; each is a step of its own in the log.
- **Lookups on mobile data, if you want:** a second switch under "Work" allows them for the runs the app starts by itself. It is off at first.
- **Models on mobile data, if you want:** a switch on the models' pages and in the setup. It is off at first, too.
- **Pull to start:** pull the songs down at their top, and the app looks for new songs and starts working. It asks first where that would cost battery.
- **A look into the studio:** tap the status card to see which song is in hand, what was found for it, what comes next, and what is missing while the app waits.
- **A tap on a notification** opens the app.

### Changed

- **Finished at a glance:** a tick in place of the words "Meets the bar". Where the app can measure the quality, it is grey until that is done, and only then does the
  song count as finished (Opus, ALAC and WAV are judged by their format). After the update some songs may therefore count as unfinished until the phone has been on the charger.
- **Folders:** `Music` and `Download` have one switch each and count with everything in them. Below are the exceptions. With `Music` off, single folders
  in it can be taken in.
- **What the marks mean** comes up from the bottom edge like the news: a swipe up shows all of it, a swipe down takes it away.
- The automatic work still needs the charger.

### Tried

- On a Pixel 9 Pro XL with Android 17, as a second app beside the owner's own, in two rounds, without and at the charger: folders, pulling to start, the
  look into the studio with a lyric timed while it was open, BPM, mood, loudness and quality measured and the mark going from grey to a tick, the models' download
  with its switch in both positions, songs that wait for a network and go on by themselves, the taps on notifications, "What the marks mean", dark mode and the
  largest letters. The test app changed only its own test files.
- Six smaller faults were found there and mended. The last one, the name of a service on the status card, has only passed its tests.
- A review of the code before the release found five more, mended with tests. The weightiest: one server that could not be reached made the
  app take the whole internet for gone and leave the other songs waiting.
- On a Pixel 6, as a second app: the update from release 12.1 with settings, folders, log and models kept, flight mode, a Wi-Fi with a data limit, and TalkBack on the
  status card and a finished song.
- Not tried on a phone: real mobile data, one service alone out of reach, and TalkBack in the look into the studio.

### Known

- With the largest letters the word for the track number breaks in the middle of the word in the song view, in German at least.
- On the page "Lyrics" the lines move up when the models' download starts, so "Delete models" can come to lie where the switch was. It asks before it deletes.
- On a Wi-Fi with a data limit the app says that it looks things up "when Wi-Fi is there"; it means a network without a data limit.
- For a file whose format cannot be measured, Opus say, the look into the studio says "nothing found".
- "What the marks mean" closes when the look is changed between light and dark, or the size of the letters, while it is open.
- What the notes of releases 12.0 and 12.1 name as known still holds.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
the releases before (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
