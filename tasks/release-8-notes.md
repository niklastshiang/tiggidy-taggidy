<!-- The GitHub release notes of release 8 (2026-12-28).
Title (settled by the owner, 2026-12-28): Release v8: It tells you what it did last night
The first paragraph was approved by the owner on 2026-12-28 ("passt alles"); Taaada announces those two and nothing else. -->

Tiggidy Taggidy used to work in silence. Now a card at the top of the list says what it is doing and what it is waiting for, and every song shows what the app changed in it, before and after. What you declined is no longer gone for good either: one tap and the app suggests it again.

### New

- **What the app is doing:** a card at the top of the list says "x of y songs done" while it works, and otherwise what it
  waits for: the charger, a network without a data limit, a service that does not answer, or you. The settings show
  the details, with the last five runs.
- **What the app changed:** a song shows its last change item by item, before and after, with both covers. "Undo the last
  run" lists the songs of that run before you confirm.
- **Declined by you:** a declined suggestion has its own mark and its own card in the song. "Suggest it after all" brings
  back that one item. "Start over" in the song's menu looks at the song from scratch and keeps what you declined.
- **Two switches for covers:** "Fill in missing covers" and "Improve existing covers". Whoever had the cover switched off
  has both off after the update.
- **The setup asks more and says more:** which items make up your bar, and that the songs already on the phone are worked
  on too, with a switch.
- **"Just do it" says what it changes** in tags that are already there, in the setup and in the settings.
- **"Work on songs now"** is the new name of "Synchronise now"; a switch in the settings lets it use mobile data.

### Mended

- The app keeps working when its notifications are switched off.
- A write request is sent without the permission to manage media only when you tap something yourself.
- A song for which LRCLIB kept failing under a further artist name was asked again at every run. On the third day the app
  now keeps what the whole artist tag gave.
- Opened in another way than the first time (from the installer, then from its icon), the app was started a second time
  on top of the first and could stay empty for many seconds. Now there is one.
- A song that arrived while the list was still being read was missing from it until the app was opened again.
- A failed model download says why and what to do next.
- A damaged file is called damaged everywhere, no longer "low quality" in one place.

### Tried

On a Pixel 6 (GrapheneOS, 54 test songs, 2026-12-23), in three rounds: the update over an older build kept everything. On
a Pixel 9 Pro XL (Android 17, 2026-12-28), beside release 7 and with changes to one test song only: the setup, the list over
734 songs, suggestions looked for, declined, brought back, accepted and undone, in three rounds. All with debug builds, in
German; what the rounds found was mended and looked at again. Not tried on the second phone: the update from release 7, work at the charger, the models, the
notifications.

### Known

- The number of things waiting can be one higher than the suggestions you see: a title and an artist that are suggested
  together are one suggestion but count as two.
- The bar of "x of y songs done" can step back when songs that were set aside return in the middle of a run.
- A cover switch turned off while the app is already looking a song up does not stop the cover of that one song.
- What exactly an older release changed was not kept; the song says so.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 to 7 (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
