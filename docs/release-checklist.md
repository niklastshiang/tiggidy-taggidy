# Release checklist

For every release (numbered `<major>.<minor>`, ADR 0014). It grows with the product: a release that adds a feature
that matters adds a line under "Tried by hand".

## Before the tag

- [ ] `git fetch`; the checkout is current; `main` is green (`gh run list --branch main --limit 1`).
- [ ] Security alerts of the repository read; `cargo deny check` and `scripts/advisories.py` green (parts of `scripts/check.sh full`).
- [ ] Versions checked on the web with the date (ADR 0003); an update is its own commit; after one
      that Gradle downloads, `scripts/gradle_checksums.sh` runs and its result goes into the same commit.
- [ ] A packaged library that was added or updated: its manifest and the merged manifest read for
      components and permissions it brings (`NoTelemetryTest` holds the known case).
- [ ] `docs/lessons.md` read through to the newest commit; a lesson seen twice is a rule.
- [ ] One fresh-context subagent compared every document with the code; a second one reviewed the
      code changed since the last release. Their findings are fixed or listed as known.
- [ ] `python3 scripts/ai_usage.py --record <device>` on every device that worked on it, then
      `--summary`. The README
      does not show the figures (owner, 2026-12-29).
- [ ] The owner said with the catcher whether it is a major or a minor release (ADR 0014); the number is raised (major: the
      next major and `.0`; minor: the minor plus one) in `gradle.properties` as `<major>.<minor>` and in `core/Cargo.toml`
      and `core/fd/Cargo.toml` as `<major>.<minor>.0`; the tests that hold `versionName` and `versionCode` pass.
- [ ] `tasks/release-<major>.<minor>-notes.md` is final: the comment at its top no longer says DRAFT.
- [ ] `tasks/release-<major>.<minor>-notes.de.md` has New, Changed and Fixed in German, point for point, each with a title in bold;
      `python3 scripts/release.py news v<major>.<minor> /tmp/news.json` passes (ADR 0016).
- [ ] Once, before the first release by tag: the owner ran `python3 scripts/release_setup.py` where the key is (ADR 0013).

## The tag and the draft (ADR 0013)

- [ ] A squash merge's message carries the `Test-deleted:`, `Tests-removed:` and `Exception-approved:` lines of its commits; without them `main` is red
      (lesson, 2026-12-30).
- [ ] The release commit is on `main`. The tag is `v` and the release number, with the title as its message:
      `git tag -a v11.0 -m 'Release 11.0: <catcher>'`, then `git push origin v11.0`.
- [ ] In the run of `release.yml`, "check" and "build" are green; then the owner approves "sign" (Review deployments).
      It signs, compares the certificate with ADR 0006 and the number with the tag, and makes a draft release.
- [ ] The draft's APK is the one tried below. If it fails: delete the draft and the tag
      (`git push origin :v11.0`, `git tag -d v11.0`), mend it on `main`, set the tag again.

## Tried by hand, on the phone, with the draft's APK

- [ ] Install over the previous release: the app starts, settings, queue and index are kept.
- [ ] Fresh install: the setup's steps (up to ten on GrapheneOS, nine elsewhere: `SetupStep` has ten entries, the two model steps come only while the bar needs them, and the Network step shows only on GrapheneOS or when that permission is off), GrapheneOS's own dialogs included; a skipped step
      shows as a notice and can be fixed from the list.
- [ ] A song without lyrics copied into `Music/`: it appears in the list and is looked up; with the app open (or opened
      once since, where the system blocks requests from the background, see the write grants below) it gets LRCLIB's synced
      lyrics without a tap; filled tags are unchanged, empty basic tags are filled, the cover is kept,
      replaced or made smaller as SPEC-cover says (compare the fields).
- [ ] A song without any tags, with an AcoustID key connected: tags, cover and lyrics in one write;
      "Connect AcoustID" and "Remove key" in the settings.
- [ ] The cover swipe: another cover is written on leaving, the file's own writes nothing, nor does one
      that came in by itself without a tap, nor the end; there "Picture from file", and "Covers on COV (browser)"
      opens the browser.
- [ ] A song without a cover whose album the archive has no picture of: another release's, and the song
      view says whose.
- [ ] The BPM: filled in at the charger; ×2, ÷2 and "Use" written on leaving.
- [ ] The switch "Explicit" on and off; the "E" in the list.
- [ ] "Clean up lyrics" for one song and for all: the lines shown are the ones that go; taken back.
- [ ] The list: the search, A–Z with its bar of letters, weeks that fold.
- [ ] The bar while the models download.
- [ ] Undo of one song and of the last run: the files byte for byte as before.
- [ ] An Opus file: tags, cover and synced lyrics written, the audio packets the same.
- [ ] A song for which LRCLIB has only plain text: aligned by the service while charging; the
      progress card and the notification show; Cancel stops it.
- [ ] "Start now" without power; the stop at 20 %.
- [ ] Settings: an item of the bar switched off changes the list at once; the colours (original,
      Material You, own colour); the cover quality; "Delete models" of each group (lyrics, genre and mood)
      asks, leaves the other group alone, and "Download" brings them back.
- [ ] The app's connections during one run: only lrclib.net, musicbrainz.org,
      coverartarchive.org, archive.org, the models' hosts (Hugging Face for the lyrics' models, GitHub's
      release downloads for the genre and mood models) and, with a key connected, api.acoustid.org;
      for updates api.github.com and this repository's release downloads, only with the switch on or after a tap.
- [ ] Genre and mood (release 5): a song without them gets both at the charger, from MusicBrainz or heard;
      the song view says which; a genre of the file's own is kept; both are seen in another player
      (Symfonium); undo takes back only that step.
- [ ] Names (release 5): a title with junk ("(Official Video)") is cleaned before the lookup; a song whose
      name seems swapped or misspelt shows "Title and artist" under Suggestions, with Accept and Decline all.
- [ ] Untimed lines (release 5): a song whose lyrics have lines without a time keeps them in the file.
- [ ] A damaged file (release 5): it says damaged, not too short; nothing is written into it.
- [ ] The quality check (release 6): a known fake FLAC made from an MP3 is red with its line ("The spectrum ends at … kHz"), a real FLAC is
      green, a damaged file is yellow or red with its count; before the charger the song view says "not checked yet".
- [ ] The covers that stay (release 6): found by the swipe, the app stopped, the song opened again: they are there at
      once and nothing is written; "Delete undo data" forgets them.
- [ ] The launcher icon (release 6): light, dark and themed.
- [ ] The mode that asks first (release 7; SPEC-suggestions): in the settings choose "Ask first"; a song copied into `Music/` is
      looked up and nothing is written into its file; its song view shows the suggestion as "before → after" and the file is as
      it was; Accept writes it (seen in another player) and undo takes it back; unticked (declined), it stays a no: the
      app does not suggest it again while the file says what it says now.
- [ ] "Accept all" with the app closed (release 7; SPEC-write-grants 3): start it in the list, leave the app, let the run end;
      the songs are written (seen in the file and in another player), and a song that was not written is counted on the list's card; a suggestion that "differs" is never taken by it.
- [ ] The write grants (release 7; SPEC-write-grants, ADR 0012): with the app closed (swiped away) a new song is looked up and,
      where the system blocks a request from the background (a GrapheneOS build of 2026121001 or later, the Pixel 9), it waits;
      one notification "... wait for you to open the app" comes, not a second one until the number has grown; its tap opens
      the app, which takes the grants, and the song is written after the app is left. Also on a build that does not block
      (stock Android 17, the Pixel 6 before its update) the song is written without the app being opened.
- [ ] The catch-up run (release 7; SPEC-library, library-43): swipe the app away from Recents, then download a song a minute
      later: it is noticed without a second download or a tap on the app.
- [ ] An MP3 with an ID3v1 tag behind its ID3v2 tag (release 7; SPEC-tags): a year, album or name written by the app shows
      the new value in another player (Symfonium) and in the app, not the old ID3v1 one.
- [ ] LRCLIB asked with one artist name (release 7; SPEC-lyrics-artist-fallback): a song by two artists ("A, B") whose synced
      lyrics LRCLIB holds only under "A" gets them; the whole tag is still asked first.
- [ ] The status card (release 8; SPEC-status): "x of y songs done" moves while a run works; unplugged it says that it waits
      for the charger, on mobile data for a network without a data limit; it is gone when nothing is left.
- [ ] Declined by you (release 8; SPEC-standings): a declined item has its own mark, "Suggest it after all" brings it back;
      "Start over" asks first and keeps what was declined.
- [ ] What the app changed (release 8; SPEC-changes-shown): the song shows before and after for a new write, "Undo the last
      run" lists its songs, and a change of an older release says that the details were not kept.
- [ ] The two cover switches (release 8; SPEC-says-what-it-does): the update from a release with the cover off has both off.
- [ ] The settings' tiles (release 9; SPEC-settings-tiles): each tile's line and picture say how it is set, a change on its page
      shows on the tile, back leads to the tiles where they stood.
- [ ] The bar at the bottom (release 9): the four places, the number on Suggestions, "Start now" beside it; the last
      row of a long list can be scrolled clear of it; back leads to Songs; also at font scale 2.
- [ ] The log (release 9): a new write stands on top with before and after, a tap opens the song; undone, it is gone.
- [ ] Assign (release 9; SPEC-assign): a song that is not recognised is searched, a match written with its cover, and the next
      run looks for lyrics and genre under the new name; a line without its tick stays unwritten after that run.
- [ ] Leave out (release 9; SPEC-leave-out): a folder off: its songs leave the list and the counts; on again: they come back
      as new ones; the same for one song through its menu.
- [ ] The three new tags (release 10; SPEC-more-tags): off after the update; switched on, a song gets its album artist, disc number and
      (at the charger) loudness; another player shows them and plays the song at the level of the others; undo gives the file back.
- [ ] The cover steps (release 10; SPEC-cover-steps): the three sizes on the page "Cover"; "Make large covers smaller" is off after the
      update; switched on, a cover over the size is made smaller, and undone.
- [ ] The number on Songs (release 10; SPEC-new-songs-badge): none after the update; a new song raises it, it stays while the list is looked
      at and is gone after leaving it.
- [ ] The languages (release 11; SPEC-languages): the app's page in Android's settings offers the eleven languages; Polish and Ukrainian once
      each on the list, a song, the suggestions, the settings and a notification; "Report a mistake in the texts" opens GitHub's form.
- [ ] The backup (release 12; SPEC-backup): saved, opened again on the same phone and on a fresh install; the preview counts the songs rightly; the
      undo takes it back; no music file changed.
- [ ] Songs that are there twice (release 12; SPEC-duplicates): two copies of a test song, after the check at the charger; one goes to the trash
      and comes back from the log.
- [ ] The settings' search (release 12; SPEC-settings-search): something found is switched there and shows so on its page.
- [ ] The look (release 12; SPEC-rounder-font, SPEC-lively-look): the bar between all four places, slowly and with quick taps; tiles into their pages; Ukrainian
      and German with large letters; animations switched off.
- [ ] The text thickness (release 12.1; SPEC-rounder-font, 5): the three steps on the list, a song and the settings, light and dark; "Bold" with
      large letters: nothing cut off.
- [ ] The Wrap-Up (release 15; SPEC-wrap-up): with the clock on 14 June the interim result from the log agrees with the list, the day before there is no card; a page shared as a story and as a post into
      another app; with the clock on 21 June the card and one notification.
- [ ] The sheet of a new version (release 16.1; SPEC-update-sheet), with the first release that an installed 16.1 finds: its points and "See all n changes" in German and English;
      "Later", "Skip", "Download", "Install".
- [ ] Why songs are queued again (release 16.1; SPEC-why-again): the line under "x of y songs done" on the card and in the unfolded notification; a second run over songs that wait for their times counts none.
- [ ] The record (release 15; SPEC-record): the pull, a song being timed, the sign under the cover while covers are looked for; standing still without animations.
- [ ] The updater (release 16; SPEC-auto-update), before every release that changes `update/`: a signed build with a lower number finds the published release, and
      "Download" and then "Install", and the daily run, install it; songs, settings and undo data stay.
- [ ] "Did you know?" (release 16; SPEC-did-you-know): the three pages say the fact of their own numbers.
- [ ] The buttons (release 16; SPEC-buttons): a dialog of each weight, light, dark and with large letters.
- [ ] The news after the update (release 12; SPEC-whats-new, 9): half way up, then the whole text, then away with one swipe.
- [ ] Light and dark, German and English, each main screen once.
- [ ] The tag writer run over real files from several sources (other programs' tags), not only
      the built fixtures; each compared before and after.

## Publishing

- [ ] What is new (release 7 on; SPEC-whats-new 8): the release has its entry in `shell/news/NewsEntries.kt` and its strings in
      all eleven languages (`news_<major>_<minor>_*`; releases up to 11 have `news_<major>_*`), the catcher and the points settled with the owner; `NewsEntriesTest` fails
      when the entry is missing once the number is bumped; the window is seen once on the phone after an update, and not
      after a fresh install.
- [ ] The draft read once more: titled `Release <major>.<minor>: <catcher>`, the APK and `news-<major>.<minor>.json` attached, the notes say what is new and what is known
      not to work. Then the owner presses "Publish release"; not a workflow, or the announcement does not start.
- [ ] The release is announced in the Telegram channel by `announce.yml`; check that its run is green.
- [ ] Obtainium finds the release and installs it (first public release: after the repository is
      public, ADR 0005).
