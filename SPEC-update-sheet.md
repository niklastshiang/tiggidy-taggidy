# Delta spec: a new version says what it brings

Changes `SPEC-auto-update.md` (rules 4 to 6, the card on "About") and `SPEC-whats-new.md` (3 and 5). Release 16.1, module `app-shell`. Status: approved by the owner
on 2027-01-01: "Für den Updater inkl der Übersicht über den Changelog: schau dir den aktuellen Stil von Mornye an und mach das auch so", then "So bauen" to the
drawing (`docs/drawings/release16/update-sheet.png`) and to the sheet that opens once by itself. *Claude's choice* marks what he was not asked.

Mornye (5.6.7, read on 2027-01-01) is LGPL-3.0 and written in Flutter: the idea is taken, no code and no picture.

## Rules

1. **A sheet of its own** tells of a newer version: a moving picture, "Version 16.2 is here", the installed version and the size of the download, the three first points
   of its news, and "See all n changes". Below: "Download", "Later", "Skip". It opens at its whole height; a swipe down, Back and a tap above it are "Later".
2. **It opens** when "Look for updates now" finds something, from the card on "About" ("View"), when the owner's own download has ended, and **once per version by
   itself**: when the songs come to the front, the switch is on, and the version was found but not installed yet. Never over the news window (it comes after it), never during the
   setup, never for a skipped version. With the switch off nothing opens by itself.
3. **Downloading and installing are two steps.** "Download" fetches on any network, because the size stands above it. While it runs: "n of m" and about how long it still takes, "Keep going in the
   background" and "Cancel"; what is there stays for the next try.
   The line of the time has its place from the beginning, so that the sheet does not grow under the finger, and that the internet is missing is said only after two
   seconds (seen on the Pixel 6, 2027-01-02). If the daily run is fetching the same file just then, its progress is shown (until now: "Starts as soon as there is internet"). Then "Ready to install", with "Install" and "Later".
4. **What the daily run has fetched is ready too:** the sheet then offers "Install" at once.
5. **Skip** leaves that version alone for good: it is not installed by itself and its sheet does not open by itself. The card on "About" still leads to it. A newer
   version is a new question.
6. **Without Android's permission** the sheet's button is "Allow installing", as on the card before.
7. **All changes** is a page in the same sheet: a tab each for "New", "Changed" and "Fixed" with their numbers (one that is empty is left out), as high as the screen allows for every tab, so that the tabs stay in place; each change with the
   beginning of its text and the rest after a tap on "More". Back leads to the sheet's first page.
8. **The picture** is the app's record (`SPEC-record.md`): the installed version's behind, the new one in front of it, each with its number. During the download the new
   one fills from the rim inwards, by its face from its own rim on and not by its radius, and turns at 33⅓ rounds a minute, with the percentage below; done, it gets a tick.
   While Android installs it, it turns again, whole and without the tick. With Android's animations off it stands still
   and shows each state at once. A screen reader hears the words, not the picture.
9. **The news window after an update** looks the same way: with several versions missed it is called "What you missed" and has a tab per version, newest first,
   in place of one long scroll. The icons of its points stay.
10. **"What is new" in the settings is the overview of the changelog:** every version since 7.0, a tab each, the newest first (*Claude's choice*; until now the newest alone).

## Where the words come from

The installed app cannot know the next version's texts, and GitHub's notes are English. So every release from 16.1 on carries one more file,
`news-<number>.json` (ADR 0016), made by `scripts/release.py news` from what the repository has anyway: the points of the news window in all eleven languages,
and the lists New, Changed and Fixed of the release notes in English and German (`tasks/release-<number>-notes.de.md`). The list in another language is English.

| What the source can give | What the sheet shows |
|---|---|
| the file, whole | points and lists |
| no such file (release 16.0 and before), another address, no or another hash, over 200 kB | title, size and buttons; no points, no list |
| no network, a timeout, another status, a break, unreadable JSON, another number, an unknown format | the same |
| a language that is missing | English |
| a list that is empty | no tab for it |

The file is text from outside: it is shown as plain text, never as links or markup, and no more than 100 changes of 2,000 characters in each list. What fails here never stops the
update itself. It is asked for in the same look that finds the release, and again at the next look if it was missing.

## State, and who can change it

Kept in the updater's preferences, for one version, and in no backup: `news` (the file's text), `ready` (its APK lies here, checked), `shown` (its sheet was open once),
`skipped`, `waited` (the owner's download runs or has ended, and the sheet has not said so yet).

| Who | What happens |
|---|---|
| A look that finds another version, or another file of the same one | all begin anew |
| A look that finds the same version | they stay; a missing `news` is asked for again |
| A look that finds none; the first start of the installed version | all go |
| The owner's download, the daily run | `ready` when the APK has passed every check; it goes when the file is deleted or turns out not to be ours |
| The sheet opening, by itself or not | `shown`, at once: a process that dies then does not open it a second time; `waited` goes unless the download still runs |
| The owner's download ending, ready or with a problem | the sheet opens and says so, if `waited`; without the app open, at the next start |
| "Later", a swipe, Back | nothing: the version still comes by itself |
| "Skip" | `skipped` |
| "Download" or "Install" on a skipped version | it is done; `skipped` stays; "Download" sets `waited` |
| "Cancel" | `waited` goes, the job ends and the progress goes at once; what was downloaded stays; what the ending job still says is not shown |
| The app's own installation | the start of the new version clears everything up (`SPEC-auto-update.md`) |

## Tests

`ReleaseNewsTest` (the source table; the file `scripts/tests` writes is the one it reads), `ReadReleaseTest`, `UpdateLookTest`, `UpdateStoreTest`, `UpdateRunTest`,
`UpdateJobsTest`, `UpdateControllerTest` (the state table), `UpdateSheetTest`, `UpdatesOnAboutTest`, `NewsControllerTest`, `NewsWindowTest`, `NewsLayoutTest`,
`PagesInEveryLanguageTest`; pictures in `app/build/pictures/update-sheet/`. `scripts/tests/test_release.py` for the file.

## On the phone (Pixel 6, 2027-01-02)

Tried with a second app beside the real one, and with a signed 15.9 over the real app, which then fetched release 16.0. No crash.

1. **As described:** the sheet, all changes and their tabs, download, cancel and going on from where it stopped, install, "Keep going in the background" and back; light, dark,
   the largest letters, animations off. The sheet opened by itself once, never after "Skip" and never during the setup. The real app went from 15.9 to 16.0 through the
   sheet with its data as before, and opened again with its news window.
2. **Mended afterwards:** the record looked empty up to a sixth of the download, the sheet changed its height, and the first half second said that the internet was missing
   (app-shell-346, seen mended on the phone); a tapped tab at the edge stayed cut off (app-shell-347, not seen on the phone again).
3. **Left as it is:** with the largest letters the sheet grows once when the downloaded size takes two lines. When dark mode and the size of the letters change at the same
   moment with the sheet open, the icons of the status bar have the wrong colour. After a new version is installed, "About" says that it is current as of the last look, with that look's date.
4. **Not seen:** the time left (each download took about two seconds), and the points and lists of a real release: 16.0 has no news file, so they were tried with a made-up one.

## What it does not do

No forced update, no notes of the versions in between before the update (GitHub names only the newest), no notification when the download is ready.
