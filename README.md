<p align="center">
  <img src="docs/showcase/banner.png" width="100%" alt="Tiggidy Taggidy. Lyrics synced. Tags done. You did nothing. Beside it six screens of the app: songs with their covers, synced lyrics, the list and the settings." />
</p>

<p align="center">
  <strong>Every new song, finished by itself: synced lyrics, genre and mood, clean tags and a good cover. On your phone, without a tap.</strong>
</p>

<p align="center">
  The latest release: <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases/tag/v16.1"><strong>Now with liner notes</strong></a>
</p>

<p align="center">
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases/latest"><img src="docs/images/badge_github.png" width="161" alt="Get it on GitHub: the newest release's APK" /></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22ng.tshia.tiggidytaggidy%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fniklastshiang%2Ftiggidy-taggidy%22%2C%22author%22%3A%22niklastshiang%22%2C%22name%22%3A%22Tiggidy%20Taggidy%22%7D"><img src="docs/images/badge_obtainium.png" width="161" alt="Get it on Obtainium" /></a>
</p>

<p align="center">
  <a href="LICENSE"><img src="docs/badges/facts-license.svg" alt="license: GPL-3.0-or-later" /></a>
  <img src="docs/badges/facts-android.svg" alt="Android 16 or newer" />
  <img src="docs/badges/facts-coverage.svg" alt="test coverage of the Rust core and the Kotlin app" />
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases/latest"><img src="docs/badges/facts-version.svg" alt="release" /></a>
  <img src="docs/badges/facts-local.svg" alt="the models run on the phone" />
</p>

<p align="center"><sub>Badges: <a href="scripts/badges.py">scripts/badges.py</a>, rendered with <a href="https://shieldcn.dev">shieldcn</a>. The buttons come from <a href="https://github.com/NeoApplications/Neo-Backup">Neo Backup</a> (AGPL-3.0) and <a href="https://github.com/ImranR98/Obtainium">Obtainium</a> (GPL-3.0).</sub></p>

<p align="center">
  <a href="#-install-the-app"><strong>Install</strong></a> ·
  <a href="#-the-app">The app</a> ·
  <a href="#-warnings-and-limits">Warnings</a> ·
  <a href="#-results">Results</a> ·
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases">Releases</a>
</p>

---

## `> WHAT IS THIS`

**Tiggidy Taggidy** is an Android app that finishes the songs you download, by itself. Copy or download a song into `Music/` or `Download/`; a little later it carries synchronised lyrics with a time for every line, the basic tags it lacked, its genre and mood, and a good cover, and your player shows them. Lyrics come from LRCLIB and are timed on the phone when no times exist; genre and mood come from MusicBrainz or are heard on the phone at the charger, and at the charger the app also checks whether a file is what it claims to be. Every change can be undone, and no audio ever leaves the phone.

For the lyrics it asks [LRCLIB](https://lrclib.net). When LRCLIB has the lyrics with times, they are
written within seconds, without the credits and adverts some of them carry. When it has only the plain text, or the song already carries
plain lyrics, the app times the text itself: two open models on the phone listen to the song and
place every line. That takes about 5 minutes per song since release 10, which uses a smaller model
and the phone's faster cores (one song of 3:37 on a Pixel 9 Pro XL: 4 minutes, with release 9 it was 10).
When LRCLIB has nothing for a song, the words of another version of it are tried, and you can paste the lyrics yourself; both are timed
on the phone, unless your text brings its times along.

It recognises the song at [MusicBrainz](https://musicbrainz.org) by its tags or its file name, and by
its sound if you connect an [AcoustID](https://acoustid.org) key of your own. Then it fills in the
title, artist, album, year and track number where the file has none, and gets a cover from the
[Cover Art Archive](https://coverartarchive.org) when the song's own is missing, too small or
another release's. A song without any cover whose own album has none there gets the one of another
release it is on, and the app says so. A song it does not recognise for sure gets no tags and no cover
from there.

It measures the tempo on the phone and writes the BPM where the file has none.

On 21 June it looks back: the Wrap-Up shows what came to your collection in a year and what the app did for it, page by page, and each
page can be shared as a picture. Three of the pages also tell something worth knowing about your genres, your tempo and your decades. From
14 June the log has an interim result. All of it is worked out on the phone.

If you switch them on, it also fills the album artist and the disc number, and measures how loud a song is and writes that
as ReplayGain, so that players that know it play all songs equally loud. The music itself is not changed. All three are off
at first.

The app speaks English, German, French, Italian, Spanish, Polish, Romanian, Dutch, Portuguese, Turkish and Ukrainian: the language
of the phone, or one chosen for this app alone in Android's settings.

It also checks each song's audio: it reads the spectrum, and a file that claims to be lossless or a high
bitrate but whose spectrum ends where an MP3's would gets a yellow or red quality light with one line that
says why ("The spectrum ends at 16.5 kHz, typical of an MP3 at 128 kbps."); it counts the damaged places
while it decodes and says how many. It only shows this; no file is changed, deleted or re-encoded.

It finds songs that are there twice, by listening to them on the phone: same sound, same length, same version. A live
recording, a remix or a remaster is never taken for the same song. The suggestions show them side by side, and you say
which file stays. The other goes to Android's trash, and the log brings it back as long as it is there. Nothing is
deleted without your tap.

All of this happens while the phone charges, or when you tap **Start now** (the mood, the tempo, the loudness and the
quality check only on the charger). Lyrics you paste are timed at once, above 20 % battery. Only the lookups of lyrics, tags and covers wait for a network without a data limit;
the rest works offline. A card at the top of the list says what the
app is doing and what it waits for: "x of y songs done" while it works, the charger, a network without a data limit, a
service that does not answer, your answer to suggestions, or write access. It is hidden when nothing is left. In the
settings, the tile "What is running" shows the details behind it, and two switches under "Work" let the lookups use mobile
data, for "Start now" or always (both off by default).

The app can also ask first. In the setup, and later in the settings, you choose between "Just do it" and "Ask first".
"Ask first" prepares everything and writes only when you accept. "Just do it" fills gaps right away and also improves
what is there: it takes "(Official Video)" or "[HD]" and the artist's name at the front out of a title and "- Topic" off
an artist, replaces a broad genre such as "Electronic" by a precise one, turns a BPM range such as "120-130" into one
number, and replaces a cover that is too small or belongs to another release. A different album, year or track number is
never written by itself: in both modes it is shown as a suggestion, "before → after", which you tick and accept song by
song. **Accept all** under Suggestions, offered in "Ask first", takes only what fills a gap or mends a mistake, never such a difference. What you
decline is not suggested again; in the song, under "Declined by you", "Suggest it after all" brings it back.

The app also shows every song against a bar you set: synchronised lyrics, title, artist, album,
year, track number, genre, mood, tempo, cover, file quality, and if you like album artist, disc number and loudness. A song without a precise genre gets
up to three, from MusicBrainz when it knows the recording or its album, else heard on the phone by
a model while it charges; a song without a mood gets up to three moods heard the same way. The
quality is judged from the tags and from the audio, and not changed. What the app wrote can be undone.

A bar at the bottom leads to four places: your songs, the suggestions that wait for you, a log of what the app changed, day
by day and before and after, and the settings. The settings are tiles: each shows with a picture and a line how that part
is set, and a tap opens it. When the app does not recognise a song, you can say which one it is: you search MusicBrainz,
choose the match and tick what is written, or write only the title and the artist as you type them. Folders and single
songs you leave out, audiobooks or voice memos say, are no longer in the list, and the app does not touch them.

---

## `> THE APP`

<p align="center">
  <img src="docs/screenshots/list.png" width="270" alt="The list from A to Z: each song with a strip that shows which items of the bar it meets, and the bar with the four places at the bottom" />
  <img src="docs/screenshots/song.png" width="270" alt="A song: the items of the bar one by one, the synced lyrics, and the file's quality as a traffic light" />
  <img src="docs/screenshots/settings.png" width="270" alt="The settings: tiles that show with a picture and a line how each part is set" />
</p>

<p align="center"><sub><b>The list</b>: what each song still lacks, by time or from A to Z &nbsp;·&nbsp; <b>A song</b>: the bar item by item, in the colours of its cover &nbsp;·&nbsp; <b>Settings</b>: a tile for each part, with how it is set</sub></p>

<p align="center"><sub>The list and the settings are from an emulator with made-up songs; the songs in the song view and in the banner are by Josh Woodward (<a href="https://www.joshwoodward.com">joshwoodward.com</a>), <a href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>. The pictures show an earlier release.</sub></p>

**How it goes**

1. Start the app and walk through the setup: up to nine steps (ten on GrapheneOS), each one permission or setting with the
   reason for it. One step asks whether the app shall just do it or ask first, and whether it also works on the songs
   already on the phone (from 100 songs on it says that this takes many nights); the next asks which items make up your
   bar. A step can be skipped and fixed later from the list.
2. In the last two steps, which come only while your bar needs the models, agree to the download of the lyrics' models (382 MB) and of the genre and
   mood models (113 MB), each once, or skip either: without the first no text is timed on the phone,
   without the second the genre comes only from MusicBrainz and no mood is heard. LRCLIB's timed
   lyrics, tags and covers still come. The list offers the genre and mood models once after the update.
3. Put the phone on the charger. The app reads your songs once and starts on them; new songs are
   picked up when they arrive and at the check interval you set.
4. Open the app whenever you like: the list shows each song and what it still lacks. **Start now**, the button beside the bar on Songs and Suggestions,
   starts a run without the charger, down to 20 % battery. Pulling the songs down at their top does the same, and asks first
   where that would cost battery. A tap on the card at the top shows which song is in hand.
5. If you want another cover: open the song and swipe its cover. The one you went to is written into
   the song when you go back to the list (one that was still loading when you got there, only if you tap it). At the end of the swipe you can take a picture from a file
   or search on COV; leaving from there changes nothing. The covers the swipe found stay with the song,
   also after a restart: opened again, the song shows them at once, and the covers the file had before
   an earlier change come last, as "Earlier in the file".
6. In a song you can also mark it as explicit, halve or double its BPM, and take credits and adverts
   out of its lyrics; the settings do the last for all songs. You see the lines before they go.
   "Start over" in the song's menu, offered when the app remembers that it found nothing or failed, makes it look at the
   song from scratch, after a question; it keeps what you declined.
7. A song that is "Not recognised" or "Not recognised for sure" has the button "Assign song". The match you choose is written in one
   step that can be undone, and what is still missing, such as lyrics and genre, is looked for with it.
8. To leave out a folder, open the tile "Folders" in the settings. `Music` and `Download` have a switch each and count with
   everything in them; "Leave out a folder" makes an exception, and with `Music` off, "Take in a folder" works on that one
   alone. For a single song use "Leave out this song" in its menu. All come back on the same page, as new songs.
9. For another phone, the tile "Backup" saves one file with your settings, what you leave out and what you said about your
   songs. Copy your music yourself, then open the file on the new phone, at the app's first start or on the same page: it
   shows what is in it before anything changes, and the restore can be undone. Your AcoustID key goes along only if you
   say so, and then the file is encrypted with a password.
10. After an update, the first time you open the app, a window tells what is new in that version, at most five points. It does not
   come after a fresh install; a tick in it, or "News after an update" in the settings, turns it off.

---

## `> WARNINGS AND LIMITS`

Read this before you install it.

- **The app writes into your music files.** The lyrics go into the file's lyrics field (and a
  `SYLT` frame in MP3), and an `.lrc` file is put next to the song. Title, artist, album, year and
  track number are filled in where they are empty, and so is the BPM (a range such as "120-130" counts
  as empty), the genre (a genre that is only a broad one such as "Electronic" counts as empty and is
  replaced as a whole) and the mood; the album artist, the disc number and the loudness only when you switch them on. Two changes go further: a title loses a part such as "(Official
  Video)" or "[HD]" and the artist's name at its front, and an artist loses a trailing " - Topic".
  Any other value is never changed unasked. In "Ask first" these changes are suggestions, too. What you change by hand (the explicit mark, the
  BPM, the lyrics' clean-up, the lyrics you paste, the cover) is written too. Lyrics you paste replace every lyrics text in the file. Every other tag stays as it is. Before each write the app keeps a copy of the file, reads the file again
  afterwards and puts the copy back unless it has the same audio format and length as before and
  holds what was meant to be written.
- **A song that arrives while the app is closed can wait.** On GrapheneOS builds from 2026121001 on, the system refuses an app's request
  for write access while the app is in the background. The app therefore takes that access while it is open and keeps writing after you leave it;
  a song that arrives while the app is closed waits, untouched, until you open the app once, and one notification tells you.
  Stock Android 17 did not block this on an emulator on 2026-12-21 ([ADR 0007](docs/adr/0007-storage-access.md)).
- **A cover can be another release's** when the song had none and its own album has none at the
  archive, even a sampler's. The song says which one it is.
- **Covers are replaced without a question in "Just do it"** when they are too small (you choose: under 500, 800 or
  1000 pixels) or belong to another release. Other pictures in the file (a back cover) stay. Large covers are made smaller
  only if you turn that on (off at first; to 1200, 1500 or 2000 pixels). The settings have two switches for the work
  itself: "Fill in missing covers" and "Improve existing covers". Switch the second one off if a cover that is there shall not be touched. Whoever
  had the cover switched off before release 8 has both off after the update.
- **What the app wrote can be undone**, per song ("Undo change") or the last run as a whole ("Undo the last run"), as
  long as the song has not been changed by another program since. The song shows what the app changed, before and after,
  and "Undo the last run" lists its songs; of a change written before release 8 the details were not kept. The app keeps the part of the
  file its write changed and the cover the song had before, and the covers the swipe found; the settings show how much room that takes, and "Delete undo data" removes it, the covers found too. Keep a
  backup of music you cannot replace all the same.
- **It works on your existing songs too**, not only on new ones, unless you switch "Also work on
  existing songs" off in the settings. Since release 5 every song without a genre or a
  mood gets them, the genre from MusicBrainz or heard at the charger. After the update to release 6 every
  song is checked once for damage and fake quality at the charger, too. With a large collection that takes
  many nights of charging.
- **Timing done on the phone is not exact.** On 12 test songs, 78 % of the lines started within one
  second of a reference and 84 % within two (see [`> RESULTS`](#-results)). A text that does not
  belong to the recording is left out as a whole.
- **Release 16.1 was tried on one phone**, a Pixel 6, on 2027-01-02, in its parts: the sheet of a new version with a second app, and with a signed build that called itself 15.9 and fetched release 16.0 through
  it, in light, dark, with the largest letters and without animations; why songs are in the studio again, on the card, in its view and in the notification. Not tried: the Wrap-Up's card on 13 and 14 June, the time a
  download still takes, the sheet with the list of a real release (this is the first that has one), a cut-off tab that comes into view, and the notification that no longer stands behind the card.
- **Release 16.0 was tried on one phone**, a Pixel 6, on 2027-01-01, in its parts: a build with the updater that called itself 14.9 updated itself to release 15.0 without a question, and songs,
  settings, log and undo data stayed; "Did you know?" in the Wrap-Up and its pictures; the buttons in light, dark and with the largest letters. Then the whole as a second app with a debug build: the update from release 15.0
  with "What is new", the look for an update right after the permission is given, the view into the studio, the start from a notification while lyrics are timed, and a backup without access to the music. Not tried:
  "Install now" with the app open, the later try after the app was in use, the run of the next day, TalkBack on "Did you know?" by ear, the buttons of AcoustID, and the start with a large collection.
- **Release 15.0 was tried on one phone**, a Pixel 6, on 2026-12-31, as a second app with debug builds and songs of our own: the update from release 14.0, the Wrap-Up as an interim result
  and, in a build of its own with a changed clock, on 21 June with its notification, its pictures, the turning record, and a pasted AcoustID key beside a password manager. Not tried: sending a picture into
  another app, TalkBack by ear, what the app says when AcoustID takes or refuses a key, pulling to start away from the charger, and very large collections.
- **Release 14.0 was tried on one phone**, a Pixel 6, on 2026-12-30, as a second app with a debug build: the update from release 13.0, pasted lyrics and their undo,
  the words of another version, "Start now", the waiting times, the text thickness, and weeks, days and months opened and folded. Not tried: TalkBack by ear, a wait of
  days on the card, the refusal of words that do not fit, languages other than German, and very large collections.
- **Release 13.0 was tried on two phones**, first a Pixel 9 Pro XL with Android 17, on 2026-12-30, as a second app with a debug build, without and at the charger:
  folders, pulling to start, the look into the studio, timing, the measurements, the models' download, songs waiting for a network, the largest letters and dark
  mode. It worked on test files only. On a Pixel 6 the same day:
  the update from release 12.1, flight mode, a Wi-Fi with a data limit, and TalkBack in part. Not tried: real mobile data, and one service alone out of reach.
- **Release 12.1 was tried on one phone**, a Pixel 9 Pro XL with Android 17, on 2026-12-30: the signed APK installed over release 12.0, and the three
  weights of the text on five screens, in German and in the light look. Not tried: the dark look, large letters, the suggestions and the log.
- **Release 12.0 was tried on one phone**, a Pixel 9 Pro XL with Android 17, on 2026-12-30, as a second app with a debug build: the update from
  release 10, the backup (saved, restored, undone, opened at a first start), the search and the new look, and, with three test files, a pair
  found, trashed and brought back unchanged. None of the phone's own music, video and lyrics files changed. Finding pairs in a whole collection and at the charger,
  pairs on two albums and a backup with a password have only passed their tests: look at what the app says before you put a file in the trash.
- **Release 11 was tried on one phone and on an emulator**, on 2026-12-29. On a Pixel 6 with German Android, as a second app with a
  debug build and without access to the songs: the eleven languages in Android's "App languages", the setup, the settings and "About"
  in Polish and Ukrainian, and the nine words for Android's battery choice against the phone's own. On an emulator with made-up songs:
  the list, a song and A–Z with Ukrainian names. Not tried: suggestions and most notifications in the new languages, and the list with
  real songs on a phone. An AI translated the nine new languages, and no native speaker has read them; "Report a mistake in the texts" in the settings, under "About", is for what reads wrong.
- **Release 10 was tried on one phone**, a Pixel 9 Pro XL with Android 17, on 2026-12-29, as a second app with a debug build and
  changes to one test song only: the update over release 9 kept all 734 songs and the settings and removed the old model; the
  test song's lyrics (3:37) were timed in 3 min 58 s instead of 10 min 9 s, with 1.2 GB of memory at the most instead of 2.6; a
  cover of 2000 pixels was made smaller and undone byte for byte. None of the 1,586 audio files changed in size or time.
  One run each, with the screen on. Not tried on a phone: measuring and writing the loudness, writing the album artist and the
  disc number, the download of the new model by itself, the time on a Pixel 6.
- **Release 9 was tried on one phone**, a Pixel 9 Pro XL with Android 17, on 2026-12-28, as a second app beside release 7 and
  with changes to one test song only: the update over a build of release 8, the bar at the bottom, the tiles in the light
  theme, the log, leaving out and bringing back, assigning a song and undoing it, after which the file was byte for byte
  what it had been; none of the other 2,867 files changed. The page "What is running" kept a core busy while it was open;
  that was mended afterwards and not measured on the phone again. Seen on an emulator only: the dark theme, the largest
  letters, a left-out folder of 800 songs. Not tried: the update from release 7 to 9 on a phone, work at the charger.
- **Release 8 was tried on two phones**, in German and with debug builds. On a Pixel 6 with GrapheneOS, over 54 test songs
  in three rounds on 2026-12-23: the update over an older build kept everything, and a declined year came back with
  "Suggest it after all". On a Pixel 9 Pro XL with Android 17 (build 2026121601) on 2026-12-28, as a second app beside
  release 7 and with changes to one test song only, in three rounds: the setup, the list over 734 songs (there after
  0.4 to 0.5 s on return), suggestions looked for, declined, brought back, accepted and undone; after the undo the file
  was byte for byte what it had been. What the rounds found was mended and looked at again. Not tried there: the update from release 7, work at the charger, the models, the notifications. Not seen
  on a phone: a failed model download, and a long run with "x of y songs done".
- **Release 7 was tried on two phones and on an emulator.** On a Pixel 9 Pro XL with GrapheneOS build 2026121601,
  which blocks the background request, a release build of the code (before its last changes) was installed over
  release 6: the access for 731 songs was taken without a dialog, and the library that had stood still went on, 49
  songs written in twenty minutes, most of them with the phone locked. Two new songs waited, the notification came,
  and after the app was opened both were written, one of them after leaving it; the log held no blocked request.
  On a Pixel 6 with GrapheneOS build 2026113001, which does not block, with debug builds: a song that arrived while
  the app was open was written without leaving it, a second notification came on the same day once everything was
  settled, after a restart of the phone the access was gone and the songs waited and were written after one opening,
  and a song downloaded right after the app was swiped away was noticed. The mode that asks first was tried on the
  Pixel 6 only through "Accept all" over four songs, with the mode set by hand. On an emulator with stock Android 17
  the background request was not blocked, 15 of 15. The final APK was then installed over that build on the same phone and opened: the access for 733 songs was there, and the writing went on. Not tried: a night on the charger with
  the new build, 1000 songs granted at once, a file changed by another app after its access was taken, stock
  Android on a real phone.
- **Release 6 was tried on one phone**, a Pixel 6 with GrapheneOS, with debug builds at the charger: a FLAC
  made from an MP3 at 128 kbit/s turned red with its line ("Das Spektrum endet bei 16,5 kHz, typisch für eine
  MP3 mit 128 kbit/s."), a real FLAC stayed green, and a damaged file of the library turned red; the check took a
  median of 319 ms a song over the first 34 songs. The covers the swipe found were there again after the app's
  process was stopped and started, and nothing was written into the file. A FLAC at 32 kHz was not called a
  fake, a song of one hour was checked in 1.1 seconds, and unplugged at 9 % battery "Synchronise now" started
  no song. The release build was installed over the debug build and starts. The
  limits of the check were measured on a PC (see "Known in release 16.1" below).
- **Release 5 was tried on one phone**, a Pixel 6 with GrapheneOS and Android 17: new songs got genre,
  mood and a cleaned title without a tap, and undo gave the file back byte for byte. Its new writes were
  compared over 1,800 real files on a PC, each taken back byte for byte. The genres heard were compared
  with the owner's judgement on 30 songs: 28 right. The setup from a fresh install was only gone through
  on an emulator.
- **A heard genre is a model's guess.** It names one to three of 400 styles and can miss: in the owner's
  sample a German gangsta rap song was heard as Grime. A genre the file already has is kept.
- **The BPM can be half or double** of what you would count, and three times too high for songs in 6/8
  or 12/8. The song has buttons for half and double.
- **LRCLIB marks some sung songs as instrumental.** The app then writes the line "♪ Instrumental ♪"
  into the song; it can be undone.
- **Not supported:** songs longer than 20 minutes (not timed on the phone), phones that are not
  64-bit ARM, Android 15 and older. Opus files and ALAC
  (`.m4a`) get LRCLIB's timed lyrics, tags and covers, but are not timed on the phone, not recognised by
  their sound, and get no BPM, no loudness and no heard genre or mood (MusicBrainz's genre still comes). Opus, ALAC and
  WAV files are not checked for damage or fake quality, and a Vorbis file is checked for damage only,
  not for where its spectrum ends.
- **The models are for non-commercial use**, see [`> MODELS`](#-models).
- **What leaves the phone** is in the table below. No audio is ever sent. Without an AcoustID key
  nothing names you; with one, each lookup by sound carries your key.

| To | What | When |
|---|---|---|
| `lrclib.net` | title, artist or album artist, album, length | looking for lyrics |
| `musicbrainz.org` | title, artist, album, length; parts of the file name when the title or artist is missing | recognising a song |
| `musicbrainz.org` | the title and the artist as you typed them | only when you tap "Search" under "Assign song" |
| `musicbrainz.org` | the MusicBrainz number of the recording and of its album | looking for a recognised song's genre |
| `coverartarchive.org`, `archive.org` | the MusicBrainz number of the release or its release group | looking for a cover, also when you swipe, and for the matches under "Assign song" |
| `api.acoustid.org` | a fingerprint of the first two minutes, the length, the app's key and yours; the phone's model when you tap "Connect AcoustID" | only if you connect a key |
| `covers.musichoarders.xyz` | artist and album, in your browser | only when you tap "Covers on COV (browser)" |
| Hugging Face | the download of the lyrics' alignment model (MMS) | once, after you agree |
| GitHub (`niklastshiang/models`) | the download of the lyrics' vocal separator (HTD_16k) and of the genre and mood models | once each, after you agree to them; the separator also after the update to release 10, if you had agreed to the lyrics' models |
| GitHub (this repository) | which release is the newest, a small file with what it brings, and its download; the request names the app and its version | once a day while "Install updates by themselves" is on, and when you tap "Look for updates now" or "Download" |

<details>
<summary><b>Known in release 16.1</b>: smaller things that are not fixed yet</summary>

- "Install" waits only for the song that is being written. In a run that writes one song after another Android can end the app in the middle of the next one;
  that song is put back when the app is opened again.
- When you look for updates while a version is downloading, and a still newer one is found, the sheet can say "Ready to install" although that one has to be downloaded first. "Install" then does both.
- When a download ends in the very moment you close its sheet, the sheet does not come back to say so; "View" under "About" leads to it.
- With the largest letters the sheet of a new version grows once when the size takes two lines.
- When Android folds the Wrap-Up's notification into a group with others of the app, a tap on the group opens the app and not the Wrap-Up.
- In landscape the lines of the Wrap-Up's page about the app's releases are low, about half as high as a finger needs.
- The phone can switch its screen off while the Wrap-Up's pages go on by themselves, if it is set to do so after less than about a minute and a half.
- The record stops for a moment (0.05 to 0.1 seconds) when "Start now" opens after a pull.
- What the app improved before release 8, and in songs whose undo data was deleted before release 15, is not in the Wrap-Up's count, and the count is not part of a backup.
- With the largest letters the word for the track number can break in the middle in the song view, and so can a long word in the title of a question.
- On the page "Lyrics" the lines move up when the models' download starts, so "Delete models" can come to lie where the switch was. It asks before it deletes.
- On a Wi-Fi with a data limit the app says that it looks things up "when Wi-Fi is there"; it means a network without a data limit.
- In the look into the studio, a song with only one step or none leaves much of its card empty.
- For a file whose format cannot be measured, Opus say, the look into the studio says "nothing found".
- "What the marks mean" closes when the look is changed between light and dark, or the size of the letters, while it is open.
- With the text thickness "Bold" every text is wider: where there is little room, a line can wrap earlier or be cut off.
- A song that arrives while the app is closed waits until you open the app, on systems that block the request
  (the GrapheneOS builds named above). The notification comes once in 24 hours, and again when everything it
  announced was settled.
- When LRCLIB fails for one of the further names (the album artist, the first name of the artist tag), the song is asked
  again at later runs; on the third day on which it fails, the app keeps what the whole artist tag gave.
- The bar of "x of y songs done" can step back when songs that were set aside return in the middle of a run.
- A cover switch turned off while the app is already looking a song up does not stop the cover of that one song.
- After "Suggest it after all" on mobile data the note does not say that the look waits for a network without a data
  limit; the card at the top of the list does.
- The card at the top of the list can say "Cannot tell what the app is doing" for a moment, though nothing is wrong; since release 14
  no longer at the charger while songs wait for the next run.
- How well the text of another version must fit the singing (60 %) is an estimate and not measured yet; below it nothing is written.
- A text you pasted is not part of a backup; once it is written, it is in the song's file.
- "Assign song" can offer the year and the track number of a reissue; both are shown before anything is written.
- A cover suggestion from release 9 that only makes a cover smaller still waits after the update.
- With "Make large covers smaller" on, a song whose file holds only a back cover over the size you chose is looked at in every
  run, without a change.
- A cover you accept after choosing a size for "Make large covers smaller" is written as it was suggested, and stays that large.
- A BPM that was measured but could not be written, because the phone had no room say, is written only when the app has other
  work with that song.
- The log shows the newest 300 changes. A change that was undone, and everything before "Delete undo data", is not in it.
- The media index gives a file a new number when it is built anew: a song left out by itself is then a new song. Folders
  are not affected.
- A picture over 10 MB taken with "Picture from file" is not used, and the app does not say why.
- MusicBrainz takes one request a second and often refuses for a while. The first run over a large
  collection takes many hours of charging.
- "Delete models" while a download is running can leave the download going.
- Two songs with the same name and different endings in one folder (`Song.mp3`, `Song.flac`) share
  one `.lrc` file.
- A screen may miss one update when two runs end at the same moment; it is right again when the
  app is opened the next time.
- When a write fails and the phone has no room left to put the file back as it was, the song can
  keep the app's write without an undo step for it.
- A heard genre the app cannot write (an MP3 with two ID3v2 tags) leaves the whole song alone until the
  file changes, also a lyrics lookup that would have come later.
- About 1 % of real lossy files read red for fake quality (1.01 % measured on a PC), though they are not
  fake; the line names the frequency where the spectrum ends, not the source.
- Damage in the last quarter of a song is not counted: the check decodes up to the end of its last window.
- A file the quality check cannot read is marked as not checkable until the file changes.
- A very long song that says how long it is takes its time to check at the charger; one that does not say
  is checked on at most its first 15 minutes.
- The covers kept for a file that was changed by another program stay in the undo data's room (and are not
  shown) until you tap "Start over" or "Delete undo data".

</details>

---

## `> INSTALL THE APP`

Every [release](https://github.com/niklastshiang/tiggidy-taggidy/releases) has one file,
`tiggidy-taggidy-<release>.apk`, signed with the same key every time.

| What | How much |
|---|---|
| System | Android 16 or newer on a 64-bit ARM phone |
| The app | 47 MB |
| Download on first start | 382 MB for the lyrics' models and 113 MB for the genre and mood models, each after you agree; on a network without a data limit, or on mobile data too if you switch that on |
| Memory | 1.2 GB at the most while a song was timed on a Pixel 9 Pro XL (release 10, one song; 2.6 GB with release 9) |
| Time | usually seconds for a song LRCLIB has with times, longer when MusicBrainz is busy; about 5 minutes for one timed on the phone (4 minutes measured for a song of 3:37 on a Pixel 9 Pro XL; not measured on a Pixel 6) |

**With [Obtainium](https://obtainium.imranr.dev)** (recommended, it also brings the updates): tap the button at
the top of this page on your phone, or add the app with the address `https://github.com/niklastshiang/tiggidy-taggidy`.

**By hand:** download the APK from the newest release and open it; Android asks once whether your
browser or file manager may install apps. From release 16.0 on the app can bring its updates itself: a
card above the songs asks once, and the switch, off at first, is on the page "About". The app then looks
on GitHub once a day and installs a new version while the phone charges on Wi-Fi and you do not use the
app. Android wants your permission for that once. With Obtainium, leave the switch off.

The setup then asks for what the app needs, one thing per step: access to your music, the
location stored in media files (Android puts this under "Photos and videos" and wants it before
an app may change media files without a question each time), whether the app shall just do it or ask first before it changes a file, which items make up your bar, the right to change media files
without asking, notifications (for the progress while songs are timed), unrestricted
battery use, and the model download. On GrapheneOS it also asks for the Network permission.

**Removing it:** uninstall the app as any other; its models and its data go with it, the undo data too.
The lyrics, tags and covers it wrote stay in your songs.

---

## `> RESULTS`

**How well the phone times a text.** 12 songs (pop, rap, hard dance; 687 lines) whose LRCLIB entry
has times, timed again from the plain text and compared line by line:

| | Within 1 s | Within 2 s |
|---|---|---|
| All 12 songs | 78 % | 84 % |

One of the 12 pulls the figure down, and there the reference is the one that is off: its LRCLIB
times run up to 5 s late against the recording. For such songs the settings have a switch, off by
default, that checks LRCLIB's times against the audio on the phone and replaces them only when
they are clearly off.

**What it costs on a Pixel 6**, measured with real songs before release 10 (not measured there since; on a Pixel 9 Pro XL release 10 needs less than half of release 9's time): 7 to 14 minutes per song of three to
five minutes, a peak of 2.8 GB of memory, the battery up to 38 °C. That is why songs are timed
only while the phone charges (or when you tap "Start now" or paste lyrics yourself), one at a time, in a service that shows a notification and can be
cancelled there or in the app.

The measurements and how they were made: [`spikes/alignment-quality/RESULTS.md`](spikes/alignment-quality/RESULTS.md),
[`spikes/alignment-phone/RESULTS.md`](spikes/alignment-phone/RESULTS.md), [`SPEC-lyrics.md`](SPEC-lyrics.md).

**How well songs are recognised by their sound.** 200 songs whose recording is known, asked at AcoustID
without their tags: 193 were recognised, none of them as another song (2026-12-08,
[`SPEC-identify.md`](SPEC-identify.md)).

---

## `> HOW IT WORKS`

```
  new song ──► noticed ──► LRCLIB ──┬─ lyrics with times ───────────────────────► written
  (Music/,     (background  lookup  │
   Download/)   job)                ├─ plain text ──► timed on the phone ───────► written
                                    │                (while charging)
                                    │                HTD_16k: vocals ─┐
                                    │                 MMS on vocals ──┼─ agree?
                                    │                 MMS on the mix ─┘
                                    └─ nothing ─────► asked again later
```

- **Noticing.** A background job wakes when the media index changes and at the check interval,
  with or without a network. It finds the songs in `Music/` and `Download/` that are new
  or changed.
- **Timing on the phone.** The text is aligned with the audio twice with
  [MMS](https://github.com/facebookresearch/fairseq/tree/main/examples/mms): once on the vocals
  that [HTD_16k](https://huggingface.co/KTibow/HTD_16k) separates, once on the plain mix. Every line
  gets the start from the vocals; the share of lines on which both passes agree says whether the
  text belongs to the song at all.
- **Recognising.** MusicBrainz is searched by the tags or the file name, and with your AcoustID key the
  sound is asked for as well. When the two name different songs, nothing is written. A song without a
  title or an artist is recognised before its lyrics are looked up.
- **Cover.** From the album's other songs on the phone, or from the Cover Art Archive.
- **Tempo.** [`taktus`](https://crates.io/crates/taktus) listens to the whole song on the phone, while it
  charges. LRCLIB's lyrics, the tags, the cover and the BPM of one run are one write with one undo step.
- **Loudness.** [`ebur128`](https://crates.io/crates/ebur128) measures the whole song by EBU R128 while the phone
  charges; the gain that brings it to −18 LUFS and the peak are written as ReplayGain tags.
- **Quality.** While it charges, the core decodes three windows of 20 seconds of the song (at a quarter,
  a half and three quarters), builds their spectrum and estimates where it ends; a packet that cannot be decoded
  counts as a damaged place. The verdict is kept with the file's stamp; this step writes nothing into the song.
- **Writing.** A copy first, then the write, then the file is read again and compared. A write
  that was cut off is repaired from the copy at the next start.
- **The parts.** The interface is Kotlin with Jetpack Compose (`app/`). Tags, decoding, the
  alignment and the model runs are a Rust core (`core/`), bound with UniFFI; the models run on
  ONNX Runtime, whose telemetry is switched off.

The modules and their order are in [`CAPABILITY-MAP.md`](CAPABILITY-MAP.md), each module's rules in
its `SPEC-<module>.md`, the decisions in [`docs/adr/`](docs/adr/).

---

## `> MODELS`

Tiggidy Taggidy ships no model. For the lyrics it downloads two models once, after you agree, from
fixed places and checks each file against a stored SHA-256.

| Model | For | Size | Licence |
|---|---|---|---|
| [MMS forced aligner](https://github.com/facebookresearch/fairseq/tree/main/examples/mms) (Meta) | placing each line in the audio | 356 MB | CC BY-NC 4.0 |
| [HTD_16k](https://huggingface.co/KTibow/HTD_16k) (KTibow) | separating the vocals | 26 MB | declared MIT, but published without a licence text |

MMS comes as an ONNX file from a fixed commit of [`Mes51/potlyrics-align`](https://huggingface.co/Mes51/potlyrics-align) on
Hugging Face, HTD_16k unchanged from the release [`lyrics-2`](https://github.com/niklastshiang/models/releases/tag/lyrics-2) of
[`niklastshiang/models`](https://github.com/niklastshiang/models). The licences of the models HTD_16k learned from are unclear,
possibly non-commercial: it starts from the weights of [HTDemucs](https://github.com/adefossez/demucs), whose author calls their
licence "not clear", and was trained to imitate UVR-MDX-NET Voc_FT, for whose weights no licence was found; its own code is at
[`KTibow/dichroic`](https://github.com/KTibow/dichroic) (MIT). The app names the licences before the download. Read on 2026-12-03
(MMS) and 2026-12-28 (HTD_16k).

For genre and mood it downloads three more files, with a consent of their own, from the release
[`genre-mood-2`](https://github.com/niklastshiang/models/releases/tag/genre-mood-2) of
[`niklastshiang/models`](https://github.com/niklastshiang/models), which holds them unchanged with
their licences; each is checked against a stored SHA-256.

| Model | For | Size | Licence |
|---|---|---|---|
| [EffNet-Discogs](https://essentia.upf.edu/models.html) (Music Technology Group, Universitat Pompeu Fabra) | listening for the mood | 18 MB | CC BY-NC-ND 4.0 |
| MTG-Jamendo mood and theme head on EffNet (the same) | the 30 moods | 2.7 MB | CC BY-NC-ND 4.0 |
| [MAEST](https://huggingface.co/mtg-upf/discogs-maest-30s-pw-73e-ts) (the same), quantised as ONNX by [Xenova](https://huggingface.co/Xenova/discogs-maest-30s-pw-73e-ts) | listening for the genre | 92 MB | CC BY-NC-SA 4.0 |

EffNet: Alonso-Jiménez, Serra, Bogdanov, "Music Representation Learning Based on Editorial Metadata
from Discogs", ISMIR 2022. MAEST: the same authors, "Efficient Supervised Training of Audio
Transformers for Music Representation Learning", ISMIR 2023. The licences as the model files' own
LICENSE file and MAEST's page name them, read on 2026-12-09.

---

## `> ROADMAP`

**Next**

- [ ] Opus: timing on the phone, recognition by sound and the BPM
- [ ] F-Droid

**Done**

- [x] **Release 16.1:** a new version says what it brings before you download it; the news of every version, a tab each; the app says why songs are
  in the studio again; the Wrap-Up's interim result from 14 June
- [x] **Release 16.0:** the app installs its own updates if you turn that on; something worth knowing on three pages of the Wrap-Up; buttons
  whose look says what they do; the app opens without a white screen while it times lyrics
- [x] **Release 15.0:** the Wrap-Up, a look back at your collection on 21 June with pictures to share, and an interim result before it; a
  turning record in place of the loading sign
- [x] **Release 14.0:** lyrics you paste yourself, timed on the phone; a wider search for lyrics; "Start now" with a short dialog; the text
  thickness shows how it looks; a week opens at once; waiting times in hours or days
- [x] **Release 13.0:** what needs no internet works without Wi-Fi; pulling the songs down starts the work; a view of what the app is doing;
  a tick for finished songs, and no verdict on the quality before it is measured; simpler folders; the models on mobile data if you want it
- [x] **Release 12.1:** the thickness of the text in three steps
- [x] **Release 12.0:** a backup of the settings and of what you decided about your songs, for a new phone; songs that are there twice found
  by their sound; a search in the settings; a new look
- [x] **Release 11:** the app in eleven languages, with a way to report a mistake in the texts; artists with Cyrillic names under
  letters of their own in A–Z
- [x] **Release 10:** the loudness measured and written, the album artist and the disc number; larger covers, and large ones
  made smaller only if you want it; a number for the new songs you have not seen
- [x] **Release 9:** the settings as tiles that show how they are set; a bar at the bottom for songs, suggestions, log and
  settings; the log of what the app changed; a song the app did not recognise assigned by hand; folders and songs left out
- [x] **Release 8:** the app says what it is doing and what it waits for; a song shows what the app changed, before and
  after; what you declined has its own mark and a way back; two switches for covers; the setup asks what the app shall
  look after
- [x] **Release 7:** writing again on GrapheneOS builds that refuse a background app its write access: the app takes
  the access while it is open and goes on writing after you leave it, and one notification says when songs wait for you
  to open it; a mode that asks first, with every change shown as "before → after"; a window that says what is new
  after an update
- [x] **Release 6:** the quality of the audio itself: damaged places counted and fake quality named, a
  "lossless" file that was an MP3 shown yellow or red with one line that says why; the covers the swipe
  found stay with the song; a new icon
- [x] **Release 5:** subgenre and mood, from MusicBrainz or heard on the phone at the charger; cleaner titles
  and artists, and a question when a name seems wrong; lyrics lines without a time kept; damaged files named
  as such
- [x] **Release 4:** the tempo; a search, A to Z and weeks that fold for long lists; lyrics without
  credits and adverts; the explicit mark; a cover for more songs; the progress of the model download
- [x] **Release 3:** covers and the basic tags, recognition by sound with an AcoustID key of your own, a
  cover chosen by hand
- [x] **Release 2:** undo, per song or for the last run; a louder look (Material 3 Expressive),
  a song shown in the colours of its cover
- [x] **Release 1:** synchronised lyrics for new songs, without being asked, on the phone

---

## `> BUILD IT YOURSELF`

Linux, with the toolchain from [`CLAUDE.md`](CLAUDE.md) (*Toolchain*): JDK 21, the Android SDK
(platform 37.1, build tools 36.0.0, NDK r30), Rust 1.100.1 through rustup, cargo-llvm-cov and
cargo-deny.

```console
git clone https://github.com/niklastshiang/tiggidy-taggidy.git
cd tiggidy-taggidy/
git config core.hooksPath .githooks   # once per clone: checks before every commit
scripts/check.sh task                 # lint, format, floor guard, tests, coverage
scripts/run.sh                        # build, install on a phone over USB, start
```

Without a phone: `./gradlew -Ptiggidy.emulator=true :app:assembleDebug` adds x86_64 for an Android
17 emulator.

A build of your own has no AcoustID tile in its settings unless you set an application key of your own
as the Gradle property `tiggidy.acoustid.client`.

---

## `> ORIGIN`

<p align="center">
  <img src="docs/badges/origin-built-with.svg" alt="built with Claude Code" />
  <img src="docs/badges/origin-code.svg" alt="code: 100% AI" />
  <img src="docs/badges/origin-decisions.svg" alt="decisions: 100% human" />
</p>

The code of this project comes from an AI: Claude (Anthropic) programmed, tested and documented
it in Claude Code.

The project owner provides the goal and the songs, makes every decision and tries each release on
the phone.

<details>
<summary><b>How the code is kept honest</b>: four rules the repository enforces</summary>

- **Intent and specification first, then code.** What a module does is set out in its
  `SPEC-<module>.md`, the plan in [`tasks/`](tasks/). Decisions are recorded in
  [`docs/adr/`](docs/adr/).
- **Tests first** and a minimum line coverage of 85 %, for the Rust core and the Kotlin app
  each; a mutation run, made when the owner asks for one, shows what the core's tests check.
- **A floor guard checks every diff.** It triggers when checks are silenced, tests are skipped or
  limits are lowered. Such a commit is blocked, see [`CONSTRAINTS.md`](CONSTRAINTS.md).
- **Measure on the phone.** What a song costs and how exact the timing is was measured in spikes
  before it was built ([`spikes/`](spikes/)), and every module ends with a check on the owner's
  phone, recorded in [`tasks/todo.md`](tasks/todo.md). Before the release a reviewer with no
  knowledge of the session read the code; what it found is fixed or listed above.

</details>

---

## `> MORE DETAILS`

<details>
<summary><b>Repository layout</b>: where what is</summary>

```
tiggidy-taggidy/
├── app/                 # the Android app (Kotlin, Compose): library, pipeline, lyrics, identify, cover, tempo, loudness, genremood, quality, shell, models
├── core/                # the Rust core: audio, tags, lyrics, identify, cover, tempo, loudness, genre_mood, models, quality, pipeline
├── CAPABILITY-MAP.md    # the modules; SPEC-<module>.md next to it, one per module
├── CONSTRAINTS.md       # the quality bar and its floor
├── docs/                # intent, evaluation, adr/, drawings/, lessons, usage/, release checklist
├── scripts/             # check.sh, floor_guard.py, run.sh, ai_usage.py, badges.py, licences.py …
├── spikes/              # finished experiments with their results
└── tasks/               # plans and the task list with every phone check
```

</details>

---

## `> LICENSE`

**The code of Tiggidy Taggidy** is under the
[**GNU General Public License, version 3 or later**](LICENSE) (GPL-3.0-or-later). You may use,
study, change and share it; whoever passes on a changed version must pass it on under the same
licence, with its source code. Copyright © 2026 Niklas Tshiang Tshiananga.

**The models** are not affected by this. The app downloads them only when you agree; they are not
in the repository and come with their own licences, see [`> MODELS`](#-models). MMS is for
non-commercial use only, and for HTD_16k that is not clear: whoever downloads them is
bound by those terms.

**The libraries** built into the app keep their own licences; the checks let no Rust library in
whose licence does not fit the GPL. The app lists them all with their licence texts under
*Settings > About > Licences*, without a network. [`rusty-chromaprint`](https://github.com/darksv/rusty-chromaprint),
which makes the fingerprints for AcoustID, publishes no licence text: it is under MIT, as declared
in its `Cargo.toml`. The estimate of where a spectrum ends (`core/src/quality/cutoff.rs`) is ported from
[Mornye](https://github.com/mornyeapp/Mornye) and that file stays under LGPL-3.0, as a part of this
GPL-3.0-or-later app. The idea of settings as tiles comes from Mornye too; no code and no picture of it was taken for them.

**The font** is [Nunito](https://github.com/googlefonts/nunito), unchanged, under the SIL Open Font License 1.1.

**The lyrics** come from [LRCLIB](https://lrclib.net) and belong to their authors. **The covers** come from
the [Cover Art Archive](https://coverartarchive.org) and belong to their owners. **The tags** come from
[MusicBrainz](https://musicbrainz.org), whose core data is in the public domain (CC0).

---

<p align="center">
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/releases">Releases</a> ·
  <a href="https://github.com/niklastshiang/tiggidy-taggidy/issues">Report a bug</a>
</p>
