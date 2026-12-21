<!-- The GitHub release notes of release 7 as published on 2026-12-21.
Title (settled by the owner, 2026-12-21): Release v7: It writes again, and asks first if you like
The first paragraph was approved by the owner on 2026-12-21; Taaada announces the title and this paragraph,
nothing else. The figures under "Tried" are those of the builds named there. -->

Newer GrapheneOS builds stopped apps from asking for write access in the background, and Tiggidy Taggidy stood still there. It now takes that access while you have it open, goes on writing after you leave, and tells you with one notification when new songs wait for you to open it. Also new: a mode that asks first, where every change is shown as "before → after" and you tick what you want, and a window that says what is new after an update.

### New

- **Writing again on GrapheneOS:** from build 2026121001 on, GrapheneOS refuses an app's request for write
  access while the app is in the background; release 6 wrote nothing there. The app now asks for the access
  of all your songs while it is open (silently, no dialog) and keeps writing after you leave it, with the
  display off and the phone locked too. A song that arrives while the app is closed waits untouched; one
  notification says how many wait, and opening the app once is enough. After a restart of the phone the
  access is gone and is taken again at the next opening.
- **Ask first:** in the setup and in the settings you choose between "Just do it" and "Ask first". In the
  second mode the app prepares everything and writes only what you accept, song by song or with
  "Accept all".
- **Suggestions:** what would change something that is already in the file (another album, year or genre)
  is never written by itself. It is shown as "before → after"; you tick what you want. A no is remembered.
- **What is new:** after an update a window names up to three new things, once. It can be switched off.
- **Lyrics for songs by several artists:** when LRCLIB has no synced lyrics under the whole artist tag, it
  is also asked with the album artist and with the first name of the tag.

### Mended

- A song that arrived right after the app was swiped away could go unnoticed until the next run, because
  the system's job was cancelled at that moment. The app now looks once at the start of its process.
- An MP3 with an old ID3v1 tag behind its ID3v2 tag kept showing the old year in some players; both tags
  now carry the new values.
- A year of "0000" counts as no year and is filled.
- Songs for which the app had failed, or whose change you took back, are checked for damage and fake
  quality too.
- A service that does not answer no longer ends the run: the song gets what does not depend on it.
- New songs arriving at the top of the list are shown; the legend's last line is no longer cut off.

### Tried

On the owner's Pixel 9 Pro XL (GrapheneOS build 2026121601, which blocks), a release build of this code
installed over release 6: the access for 731 songs was taken without a dialog, and the library that had
stood still went on, 49 songs written in twenty minutes, most of them with the phone locked; two new songs
waited, the notification came, and after the app was opened both were written, one of them after leaving
it; no blocked request in the log. A release build of the final code with the number 7 was then installed over that build and
opened: the access for 733 songs was there, and the writing went on. The APK attached here was built from the tagged commit and differs from that build only in the record of the commit inside it and in the signature over it. On a Pixel 6 (GrapheneOS build 2026113001, which does not block), with
debug builds: a song arriving while the app is open is written without leaving it; a second notification
comes on the same day once everything was settled; after a restart the access is gone, the songs wait and
are written after one opening; a song downloaded right after the app was swiped away is noticed. On an
emulator with stock Android 17 (image 37.2) the background request was not blocked, 15 of 15.

### Known

- A song that arrives while the app is closed waits until you open the app, on systems that block the
  request (the GrapheneOS builds named above). The notification comes once in 24 hours, and again when
  everything it announced was settled.
- Not tried: a night on the charger with the new build, 1000 songs granted at once, a file changed by
  another app after its access was taken, stock Android on a real phone.
- The rest of the suggestions (the status card, a setup step for the bar) is not in this release.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 to 6 (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
