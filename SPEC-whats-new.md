# Delta spec: what is new after an update

Status: approved by the owner on 2026-12-15 ("prima", with the drawings), with Claude's choices below. Intent: `docs/intent/release-7.md`
(confirmed by the owner on 2026-12-15). Release 7. Changes `app-shell` only.

Changed by `SPEC-update-sheet.md` (release 16.1): several versions are tabs in place of one scroll (3), and "What is new" in the settings shows every version (5). What is said below of the newest entry alone and of one long scroll held until then.

## What changes

1. **When:** the first time the app is opened with a higher version code than the one it was last opened with, after the setup
   is complete. Not at a fresh install, not from the job or a notification's work, only once.
2. **What:** a window with the release's catcher and at most five points (three until release 8; owner's brief of 2026-12-23), each a line and a sentence. The texts are in the
   app, English and German; nothing is loaded. A release without an entry shows nothing.
3. **Several versions skipped:** one window, the newest release first, the skipped ones below it, scrolling.
4. **The tick** "Tell me again after the next update", set by default. Taken out, no news come any more; the version
   is still remembered, so switching it on again does not bring old news.
5. **Settings,** at the end (since release 9 on the page "About", since release 12 without a heading of its own): the switch "News after an update", and "What is new", which opens the window at any time.
6. **Release 6 remembers no version:** a completed setup without one is an update, an incomplete setup is a fresh install.
7. Closing by a swipe down (since release 12), button, Back or a tap above it are the same: the tick counts as it stands. When the process dies while the
   window is open, it comes once more.
8. From release 7 on the checklist of a release asks for the entry, and a check fails when the current version has none.

9. **Since release 12 a sheet from the bottom edge,** as wide as the phone (owner, 2026-12-29: the card was too narrow; "wenn man
   nach oben wischt alles anzeigt und wenn man sie nach unten wegwischt, ist sie weg"). A swipe up shows all of it, a swipe
   down takes it away. "The sheet", below.

## Claude's choices, for the owner

At most three points (five from release 8); the skipped releases are shown too (3); the button in the settings (5); entries begin with release 7.

## Testing Strategy

Table: fresh, update from 6, from 7 to 8, over two versions, tick out, tick out and in again, process death, downgrade.
Screens in both languages, font scale 2.0, native graphics.

## Success Criteria

The tests pass; on the Pixel 6 the update from release 6 shows the window once, a fresh install none.

## As built (app-shell-79, 2026-12-18)

What the specification above leaves open is read as small as it goes. Every line marked "As built; owner not asked" is
Claude's reading, for the owner to confirm or change.

### Who can change the state, and what each does (the trigger table, CLAUDE.md "Triggers")

The state is one number kept by the app: the highest version code it was opened with (`news` preferences, key
`opened`), and the tick (`settings` preferences, key `news_wanted`, true until the owner takes it out). The decision is
made once, when the app starts (the view model's first build), from the version code, the number, the setup's
`finished` and the tick.

| Who | What happens | Window |
|-----|--------------|--------|
| An update (Obtainium, the installer) | the code is higher than the number: the number is set when the window is closed | yes, if the tick is set and a release between has an entry |
| A fresh install, or cleared data | nothing is stored and the setup is not finished: the number is set at once | no, and not when the setup ends in this run (the decision is not made again) |
| Release 6's owner updating | release 6 stores no number; a finished setup without one counts as having opened release 6 (code 7) | yes, the entries after release 6 |
| An update with a setup that is not finished | the number is set at once | no (as a fresh install) |
| A downgrade | the code is lower than the number: nothing is set, the number stays the highest | no (As built; owner not asked) |
| A restore from backup, or a device transfer | nothing comes back: `allowBackup` is false and `data_extraction_rules.xml` excludes the preferences from the cloud backup and the transfer, so the number, the tick and the setup's `finished` are all gone together; it is a fresh install | no |
| The debug build | `scripts/run.sh` does not set an id suffix: the debug build has the release's application id and another signing key, so Android refuses to install it over the release build; installing it after an uninstall is a fresh install. With `-Ptiggidy.idSuffix` it is another application with its own preferences | none from the release's number |
| Two activities at once | one `MainActivity`; the notification's intent is single top. A second instance would build its own view model and decide again (the window twice, both closing the same state); not tested, not seen possible | |
| The job, the alignment service, a notification, the shell's tap on it | none of them reads or writes the number or the tick | never from them |
| The switch "News after an update" | changes the tick only, at once; no window, no number | no |
| The button "What is new" | opens the window with the newest entry; closing it sets the tick as it stands and never lowers the number | yes, on purpose |
| The tick in the window | kept in the window until it is closed (by a swipe down, the button, Back or a tap above it: one path) | |
| The process dies with the window open | nothing was set (the number and the tick are set at the close) | once more at the next start |
| The activity is recreated (turn of the screen) | the view model keeps the window, the tick in it and its scroll | the same one |

With the tick out, an update sets the number at once and shows nothing: the version is remembered (4), so switching the
tick on again brings no old news.

### Entries

- The texts are Android string resources in `values/strings.xml` and `values-de/strings.xml`, named
  `news_<major>_<minor>_catcher`, `news_<major>_<minor>_<n>_title`, `news_<major>_<minor>_<n>_text` (n = 1 to 5; releases up
  to 11 keep `news_<major>_*`), and the table
  `shell/news/NewsEntries.kt` lists, per release, the catcher, and each point's icon, title and text. StringsTest already
  holds both languages to the same names. (As built; owner not asked.)
- A window shows "New in version <major>.<minor>" (release 10 reads "10.0", ADR 0014), the catcher as a heading, then the points. With several releases (3) the newest comes
  first, each with its own label and catcher, below each other in one scroll; the tick and the button stay below the
  scroll, so they are always reachable. (As built; owner not asked.)
- "What is new" in the settings shows the newest entry only, not the skipped ones. (As built; owner not asked.)
- Until release 11 (replaced by "The sheet", below): the window is an `AlertDialog`-style dialog and not the drawing's bottom sheet: `ModalBottomSheet` is experimental in
  the version in use, and `MarksDialog` and the models' consent made the same choice. Content and order are the
  drawing's (`docs/drawings/release7/whats-new.html`). (As built; owner not asked.)
- The tick of the window is set at the close, not at each tap; the switch in the settings is set at each tap.
  (As built; owner not asked.)
- The settings' section is called "News" ("Neuigkeiten"), holds the switch and the button "What is new", and is the last one,
  below "About" (since release 9 on that tile's page). (As built; owner not asked.) Since release 12 the two rows come first on
  the page "About", without a heading (the draft the owner approved on 2026-12-28).

### The sheet (9, app-shell-185, 2026-12-29)

- It opens half way up the screen, with the version, the catcher and the first points; the tick and the button come into view
  with the swipe up, which also begins on the text. At the full height the news scroll between the handle and the tick.
- One swipe down takes it away from the full height as well. material3 stops half way there, on Back too; the owner asked for "weg",
  so the app lets it go on. A pull under 56 dp that is let go slowly returns to where it was.
- `ModalBottomSheet` is still `@ExperimentalMaterial3Api` in material3 1.5.0 (its API file read 2026-12-29). The owner's wish needs a
  sheet, so the one place that opts in is `shell/parts/Sheet.kt`; the other dialogs that name it as a reason stay dialogs, he did
  not ask for them. In release 13 "What the marks mean" follows, at his wish (2026-12-30, SPEC-app-shell).
- Tests: `NewsWindowTest` (both swipes, a slip of the finger, Back and a tap above it at their heights, the tick), `NewsLayoutTest` and
  `NewsPictures` (the full height).
- **Phone steps:** "What is new" on the page "About": swipe up on the text, scroll to the end, swipe down in one go; the same with
  Back, and with the system's animations off.

### The check for a missing entry (8)

`NewsEntriesTest` (a unit test, so it runs in `scripts/check.sh task` and `full`, in the pre-commit hook and in CI) fails
when the release number of the build (`BuildConfig.VERSION_NAME`) is 7.0 or more and `NEWS_ENTRIES` has no entry for it. It
also fails for an entry with no point or more than five, and for entries not in strictly rising order of release.
`docs/release-checklist.md` asks for the entry under "Publishing". Nothing in `check.sh`, the hooks or the workflow
changed for it.

The check fails only when `tiggidy.version` in `gradle.properties` is raised to the release's number (at release 7: every run
before that, in CI and the hook, built version 6, for which no entry is required), so a missing entry shows on the release
commit, not earlier. Seen red with `-Ptiggidy.version=7` and the entry taken out (2026-12-18).

### Major and minor release numbers (2026-12-29, ADR 0014)

- An entry's release is a `ReleaseNumber` (`shell/news/ReleaseNumber.kt`), ordered by the major and then the minor number.
- Its version code is the number plus one up to release 11.0 and `major * 1000 + minor` after it, so a phone that has
  stored 12 (release 11) sees no old news again and sees the entry of 12.0 (12000) once. Tests:
  `ReleaseNumberTest`, `NewsDecisionTest`.
- The label is "New in version 12.0" / "Neu in Version 12.0"; releases 7 to 11 read "7.0" to "11.0" (*Claude's choice*).
- Every release has its entry, a minor one too, as the check asks (8); unchanged.

### Release 7's entry

A draft, as far as the branch has built it; the owner and Claude settle the final text and the catcher before the release
(CLAUDE.md, release notes). The task app-shell-89 (setup-bar spec) and the plan's "Found on 2026-12-18" may change it.

### Release 8's entry (app-shell-150, 2026-12-23)

**Approved by the owner on 2026-12-28** ("passt alles"). Built into
`NEWS_ENTRIES` (`shell/news/NewsEntries.kt`) with five points, which raises `NewsEntry.MAX_POINTS` from three to five
(Claude's choice, on the brief's "at most five"). While the build carried release 7 (`tiggidy.version=7`, code 8; the number was raised to 8 on 2026-12-28, so the window shows the entry after an update from then on):

- the update window does not show it: `decideNews` takes entries whose version code (9) is in `(opened + 1)..current`;
  an owner on release 6 gets release 7's entry only, and an owner on 7 who installs a build of 7 nothing (test:
  `NewsEntriesTest.release8HasItsEntryReadyButTheWindowDoesNotShowItBeforeTheNumberIsRaised`);
- the settings' button "What is new" shows the newest entry (`newestEntry`), so a build of this branch shows release 8's
  entry there; this is how the code was written for a build on its way to a release (see its comment), not changed here;
- `NewsEntriesTest.theReleaseOfThisBuildHasAnEntry` stays green (7 has its entry) and turns to release 8's entry when the
  number is raised.

For a person who updates from release 7 (the setup is never seen again). Words from `docs/wording.md`.

| # | EN title | EN text | DE title | DE text |
|---|----------|---------|----------|---------|
| catcher | The app now says what it is doing and what it changed. | | Die App sagt jetzt, was sie tut und was sie geändert hat. | |
| 1 | What the app is doing | A card at the top of the list says what the app is doing and what it waits for, with “x of y songs done”. | Was die App gerade tut | Oben in der Liste sagt eine Karte, was die App gerade tut und worauf sie wartet, mit „x von y Songs fertig“. |
| 2 | Declined by you | What you declined waits in the song under “Declined by you”. “Suggest it after all” brings it back; “Start over” in the song’s menu begins that song again. | Von dir abgelehnt | Was du abgelehnt hast, wartet im Song unter „Von dir abgelehnt“. „Doch vorschlagen“ holt es zurück, „Neu beginnen“ im Menü des Songs fängt ihn von vorn an. |
| 3 | What the app changed | The song shows what the app changed, before and after. Every change can be undone. | Was die App geändert hat | Der Song zeigt, was die App geändert hat, vorher und nachher. Jede Änderung lässt sich rückgängig machen. |
| 4 | Two switches for covers | In the settings, “Fill in missing covers” and “Improve existing covers” are two switches now. | Zwei Schalter für Cover | In den Einstellungen sind „Fehlende Cover ergänzen“ und „Vorhandene Cover verbessern“ jetzt zwei Schalter. |
| 5 | What “Just do it” changes | The settings now say what “Just do it” really changes, before you switch it on. | Was „Einfach machen“ ändert | Die Einstellungen sagen jetzt, was „Einfach machen“ wirklich ändert, bevor du es einschaltest. |

The German text of point 2 uses the key words of the build ("Doch vorschlagen", `song_declined_back`, not the English
"Suggest it after all" word for word). Point 1 quotes the status card's "x of y songs done", the one place besides the
progress notification where "done" is allowed (`WordingTest` lists `news_8_1_text` among the keys that may say it).
Tests: the window of release 8's entry in German at font scale 2.0, alone and over release 7's entry
(`NewsLayoutTest.release8*`); pictures `app/build/pictures/app-shell-79/*-eight-*.png` (`NewsPictures`).

### Release 9's entry (2026-12-28)

The catcher is the owner's choice of 2026-12-28 ("Settings, freshly tiled"); the points are Claude's wording for his eyes. Five
points, in the order of the notes: the tiles, the bar, the log, assigning, leaving out. An owner who updates from release 7
gets release 8's entry below it. Words from `docs/wording.md` and from the screens ("Jetzt bearbeiten", "Work on songs now"). Tests:
`NewsEntriesTest.release9*`, `NewsLayoutTest.release9*` (German, font scale 1 and 2); pictures `*-nine-*.png`.

### Release 10's entry (2026-12-28)

The catcher ("Lyrics in double time") is the owner's choice of 2026-12-29: he wanted the speed at the centre once it was measured, in
the place of "Turn it up? No need." of the day before. The points are Claude's wording for his eyes. Five points, in the order of the
notes: the faster timing with its new model, the loudness, the album artist and the disc, the covers, the number on Songs. Tests: `NewsEntriesTest.release10*`, `NewsLayoutTest.release10*` (German, font scale 1 and 2); pictures `*-ten-*.png`.

### Release 11's entry (2026-12-29)

The catcher ("This one goes to eleven", German "Der hier geht bis elf") is the owner's choice of 2026-12-29 from three proposals:
release 11 has eleven languages, and Spinal Tap's amplifier goes to eleven. The other nine say it as an amplifier or a scale would
in their language. The points are Claude's wording for the owner's eyes. Four points, in the order of the notes: the nine languages,
choosing one for this app alone, the Cyrillic letters, reporting a mistake. The fourth quotes "About" and "Report a mistake in the
texts"; `WordingTest` holds both in every language. Android's own page is described and not quoted, because its name differs
between phones. Tests: `NewsEntriesTest.release11*`, `NewsLayoutTest.release11*` (German, font scale 1 and 2); pictures `*-eleven-*.png`.

### Release 12's entry (2026-12-29)

The catcher ("Dressed up, backed up", German "Frisch umgezogen", which says both new clothes and a new home) is the owner's choice of 2026-12-30
from three proposals. The other languages speak of new clothes and packed bags, French of "Tout beau, tout sauvegardé". Four points: the new look, the
backup, the songs that are there twice, the search in the settings. The second quotes "Backup" and the third "Suggestions"; `WordingTest` holds both
in every language. The Easter egg is not named. Tests: `NewsEntriesTest.release12*`, `NewsLayoutTest.release12*` (German, font scale 1 and 2);
pictures `*-twelve-*.png`.

### Release 12.1's entry (2026-12-30)

The catcher ("Through thick and thin", German "Durch dick und dünn") is the owner's choice of 2026-12-30 from three proposals. Dutch has the
same saying; the other languages speak of thin and thick. One point, the text thickness; its text is the paragraph the owner saw, with "in
the settings" added. It quotes "Look" and the names of the three steps; `WordingTest` holds all four in every language. Tests:
`NewsEntriesTest.release12Point1*`, `NewsLayoutTest.release12Point1*` (German, font scale 1 and 2).

### Release 13's entry (2026-12-30)

The catcher ("Wi-Fi? Why wait?", German "WLAN? Wozu warten?") is the owner's choice of 2026-12-30 from three proposals; the German words were on the card
as a proposal. Five points, Claude's wording for the owner's eyes: work without internet, the pull, the look into the studio, the tick with the grey
quality, the folders. The third quotes the status card's title; `WordingTest` holds it in every language. The models on mobile data and the tap on a
notification are in the notes only. Tests: `NewsEntriesTest.release13*`, `NewsLayoutTest.release13*` (German, font scale 1 and 2); pictures
`*-thirteen-*.png`.

### Release 14's entry (2026-12-30)

The catcher ("Got the words?", German "Hast du den Text?") is the owner's choice of 2026-12-30 from three proposals, both languages on the card. Five
points, Claude's wording for the owner's eyes: the pasted lyrics, the wider search, "Start now", the text thickness, the waits with the short break.
The first, third and fourth quote "Paste lyrics", "Start now" and "Bold"; `WordingTest` holds them in every language. The weeks that open at once are in
the notes only. Tests: `NewsEntriesTest.release14*`, `NewsLayoutTest.release14*` (German, font scale 1 and 2); pictures `*-fourteen-*.png`.

### Release 15's entry (2026-12-31)

The catcher ("Your year on record", German "Dein Jahr auf Platte") is the owner's choice of 2026-12-31 from three proposals, both languages on the card. The other
languages say it with their word for a record. Four points, Claude's wording for the owner's eyes: the Wrap-Up, its interim result, the pictures to
share, the turning record. The second quotes "Log" and "See it so far", the third "Share picture"; `WordingTest` holds them in every language.
Since release 16.1 the second says that the interim result comes on 14 June (`SPEC-wrap-up.md`, rule 13).
Tests: `NewsEntriesTest.release15*`, `NewsLayoutTest.release15*` (German, font scale 1 and 2); pictures `*-fifteen-*.png`.

### Release 16's entry (2027-01-01)

The catcher ("The last update by hand", German "Das letzte Update von Hand") is the owner's choice of 2027-01-01 from three proposals, both languages on the card.
Four points, Claude's wording for the owner's eyes: updates by themselves, "Install now", "Did you know?" in the Wrap-Up, the buttons. They quote "About",
"Install updates by themselves", "Look for updates now", "Install now" and "Did you know?"; `WordingTest` holds them in every language. The card above the songs asks about
the updates on its own, after this window. Tests: `NewsEntriesTest.release16*`, `NewsLayoutTest.release16*` (German, font scale 1 and 2); pictures `*-sixteen-*.png`.
Since release 16.1 the second point no longer names "Install now", which is gone.

### Release 16.1's entry (2027-01-02)

The catcher ("Now with liner notes", German "Jetzt mit Booklet") is the owner's choice of 2027-01-02 from three proposals. Four points, Claude's wording for the owner's
eyes: what a new version brings, the news of every version, why songs are in the studio again, the interim result from 14 June. They quote "What is new", "About" and
"Songs in the studio"; `WordingTest` holds them in every language.
Tests: `NewsEntriesTest.release16Point1*`, `NewsLayoutTest.release16Point1*` (German, font scale 1 and 2); pictures `*-sixteen-one-*.png`.
