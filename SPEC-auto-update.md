# Spec: the app updates itself

Delta spec to `SPEC-app-shell.md` (*Settings*, *About*, the list's cards) and to ADR 0002 (distribution). Release 16. Status: approved by the owner on 2026-12-31, built, tried in part on the Pixel 6 on 2027-01-01.
The owner, 2026-12-31: "Bis die App im App-Store ist ein Auto-Updater"; to the drawing (`docs/drawings/release16/auto-update.png`) and the rules below: "So bauen, für v16".

Changed by `SPEC-update-sheet.md` (release 16.1): "Install now" on the card is a sheet with "Download" and "Install" as two steps; a version can be skipped. The card on "About" has only
"View"; where this file says "Install now", read "Download" and then "Install", and "Allow installing" is in the sheet. A look also fetches the small file with the release's news.

## Objective

Who installed the APK from GitHub by hand gets new releases without looking for them. A store updates its apps itself and forbids or restricts this
(ADR 0015), so a build for a store carries none of it.

## What it does

1. **One switch**, "Install updates by themselves" / "Updates von selbst installieren", on the page "About". **Off at first**, after an update too.
2. **A card above the songs asks once.** "Turn on" sets the switch, "No thanks" leaves it off; either way the card never comes back. The switch on the page is an answer too.
3. **By itself**, at most once a day, on a network without a data limit and at the charger: ask GitHub for the newest published release, download it when it is newer, check it, install it.
   Never while the app is open, and never while a run, a timing, "Accept all" or a write is at work: the download may happen then, the installation waits
   and is tried again later.
4. **"Look for updates now"** asks at any time, with the switch off too, on any network (an answer of a few kilobytes). When there is a newer release a card
   says so, with its size and "Install now".
5. **"Install now"** downloads on any network, because its size stands beside it, and installs with the app open; only a song being written is waited for.
   Android closes the app for it and does not open it again; the card says so.
6. **A version is installed by itself at most once.** What Android did with the first try (asked and was declined, refused) is not repeated every night; the
   card and "Install now" stay. A newer version is a new try. Too little room is the exception: the next day tries again.
7. **Android's permission** ("Install unknown apps") is asked for when the switch is turned on or "Install now" is wanted: the app opens Android's page for it. Without it
   the app still looks for updates, downloads nothing by itself and shows "Allow installing". A daily run that found something newer and ended for want of the
   permission **begins anew once it is given**, and does not wait for the next day (found on the Pixel 6, 2027-01-01: the job runs the moment the switch is
   turned on, before anyone can give the permission on Android's page).
8. **When Android asks after all** (it may at any time), its question opens at once if the app is open, else a notification leads to it.
9. **With the switch off nothing is asked of anyone** except by the owner's tap on 4.
10. **A build for a store** (`-Ptiggidy.updates=false`) has no switch, no card, no job, no receiver, and neither of the two permissions.
11. **The switch is in no backup:** Android's permission belongs to the phone, and a restored switch would claim something that is not so.

## What is checked before Android gets the file

GitHub's answer and the file are untrusted until all of this holds; otherwise the file is deleted, the card says so and nothing is installed.

| What | Where |
|---|---|
| The answer is at most 1 MB, is no draft and no pre-release, its tag is `v<major>.<minor>` | `readRelease` |
| Exactly one asset is called `tiggidy-taggidy-<major>.<minor>.apk`, it is at most 200 MB, and its address begins with this repository's download path | `readRelease` |
| It has a SHA-256 (`digest`), and the download matches it and the size | `ModelStore` |
| Only https, also after a redirect | `HttpModelSource` |
| The number is higher than the installed one | `UpdateLook` |
| The APK has the app's package name, the announced version code, and the certificate of the installed app | `apkFault` |
| The bytes given to Android have the SHA-256 again (if not, the version is left alone; the file stays until the next look) | `PlatformInstaller` |

Android itself refuses an APK with another certificate or a lower version code; the checks above come before, so that a wrong file never opens a question.

**What this does not protect against:** someone who can publish a release of this repository *and* has the signing key (ADR 0013). Someone with only the
repository gets nothing installed, because the certificate is not theirs.

**What GitHub learns:** the phone's IP address and `TiggidyTaggidy/<version>`, about once a day (up to three more tries without an answer) and per tap. Nothing about the owner, the phone or the songs.

## What each source can answer

| Source | Answers | What happens |
|---|---|---|
| GitHub's newest release | a newer one | remembered, shown |
| | the installed one or an older one | "is up to date"; an older find and its file go |
| | no network, a timeout, 403 or 429 (too many requests), 404, 5xx, an unreadable or unusable answer | "GitHub did not answer"; what was found before stays; by itself up to 3 more tries, then the next day |
| The download | complete | checked |
| | cut off, stopped, another status | what is there stays and is continued; up to 3 more tries |
| | another hash, too long | deleted, the version is left alone |
| | no room | told; the next day tries again |
| `canRequestPackageInstalls` | yes / no | 7 |
| The installer | `STATUS_SUCCESS` | what was remembered goes |
| | `STATUS_PENDING_USER_ACTION` | 8 |
| | `STATUS_FAILURE_ABORTED` (the owner said no) | nothing is told, the version is left alone |
| | `STATUS_FAILURE_STORAGE`, or a throw while Android has no room for the file, whatever its words | told, the next day tries again |
| | any other failure or throw while the file is handed over | told, the version is left alone |
| | any of these but a success, about an older version than the one found (an old question declined, an old session dropped) | nothing: every answer names its version |
| | nothing, because the process ended (the usual end of a success) | the next start sees its own version code and clears up |

## Who can change it, and what reacts

- **The switch:** only the owner, by the page, its search or the card. The start of the process, a job and a restore never write it.
- **What reacts:** the daily job begins or ends. At the start of the process the job is compared with the switch once more (kept when it is there).
- **Android's permission:** only the owner gives it, and Android sends no signal. It is read when the app's screen comes to the front and at the start of the process. Only a
  run that ended without it leaves the note ("missed") that makes the daily job begin anew, once; turning the switch takes the note away.
- **The app's own installation** starts the new version: that start clears up, asks for no run and finds no update by itself; the daily job goes on.
- **Two at once** (the daily job and "Install now") wait for each other: one download writes into the file at a time. "Install now" then goes on with what the daily job has downloaded.
- **A write that is interrupted** by the installation is put back at the next start, as after any killed process (`SPEC-library.md`). The check before the last step makes that rare
  for the daily job, which waits for a whole run. "Install now" waits only for the song in hand: in a run that writes one song after another, the next write can begin
  in the moment before Android ends the process (found in the review before release 16.0, known).

## Facts (read on 2026-12-31)

- No question needs answering when the installing app updates itself, asks for `USER_ACTION_NOT_REQUIRED`, targets a recent API and holds `REQUEST_INSTALL_PACKAGES` and
  `UPDATE_PACKAGES_WITHOUT_USER_ACTION`: <https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams>
  (conditions read in Microsoft's copy of that text: <https://learn.microsoft.com/en-us/dotnet/api/android.content.pm.packageinstaller.sessionparams.setrequireuseraction?view=net-android-34.0>).
- An overlay manifest per variant: <https://developer.android.com/reference/tools/gradle-api/9.6/com/android/build/api/variant/ManifestFiles>.
- GitHub's newest release leaves out drafts and pre-releases: <https://docs.github.com/en/rest/releases/releases#get-the-latest-release>. Release 14.0's answer has `digest`.
- From 2027 Google wants developers of apps on certified phones to be registered, whatever way the app is installed: <https://developer.android.com/developer-verification/guides/faq>.
  It concerns every way of installing this app; the owner decides about it separately.

Giving the permission did not end the app's process (Pixel 6, 2027-01-01); no document says so. Nothing depends on it: the switch and the note of 7 are stored.

## What it does not do

- No hint about Obtainium: who uses it leaves the switch off. After one update by the app itself Android asks before Obtainium's next one (concluded, not tried).
- No pre-releases, no older versions, no choice of a version, no part downloads.
- Android's own constraints for "gentle" updates (`InstallConstraints`): meant for the installer on record, which the app is not before its first own update.
- No badge and no notification for a version that was found.

## Tests

`ReadReleaseTest`, `UpdateLookTest`, `UpdateRunTest` (the tables above), `UpdateStoreTest`, `ApkFaultTest`, `PlatformInstallerTest`, `InstallAnswerTest`, `UpdateJobsTest` (triggers),
`UpdateControllerTest`, `UpdatesOnAboutTest`, `UpdateOfferTest`, `UpdateWiringTest`; `scripts/release.py` refuses a release without the two permissions, and
`scripts/emulator.sh` builds without the updater and checks that the APK has neither.

## On the phone (Pixel 6, 2027-01-01)

A build of this branch as 14.9, signed like the releases, over 14.0; the release it found was 15.0.

- [x] The switch on, permission given, charging on Wi-Fi, the app left: 15.0 was there some 10 seconds later, without a question or a notification. Songs, settings, log
  and undo data as before; the app itself is now the installer on record. (The switch had to be turned off and on for it: rule 7 was mended afterwards.)
- [x] "Look for updates now" found 15.0 and its size; in airplane mode it said that GitHub gave no usable answer.
- [x] Without the permission Android's page opens, and the way back shows the right state both ways.
- [x] The card with "No thanks", and the page: light, dark and at the largest font size, nothing cut or broken inside a word. The card stays away.
- [x] Rule 7 as mended (a debug build of 16.0 beside the real app, calling itself 14.9): the switch on, the first run ended for want of the permission; once it was given, a second run began
  by itself and downloaded 15.0. It then refused it, rightly, because the test app has another application id: "is not installed: it is ng.tshia.tiggidytaggidy". So the start is seen, the
  installation after it is not.
- [ ] "Install now" with the app open; the later try after a run found the app open; the run of the next day. Each needs an older version to start from: with the first release after 16.0.
