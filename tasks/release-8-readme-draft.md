# Release 8: README passages for the owner to approve

**Put into `README.md` on 2026-12-28 on the branch of the pull request**, with small changes where the text did not match the
code (the list's button still says "Accept all"); the owner reads it there and approves it with the merge.

Draft of 2026-12-23 (task app-shell-150). `README.md` is not edited: the owner approves README text (CLAUDE.md). Each passage is
"today's text" (from `README.md` as it stands, with its line) and "proposed text". The words are those of `docs/wording.md`;
the facts are read from the code and from the five delta specs of release 8, all built and not yet seen on a phone, so the
owner may want to wait for the phone steps (`tasks/plan-release-8.md`, last list) before he approves the claims.

## 1. The warning about what "Just do it" changes (lines 65 to 68, and 118 to 127)

Today (line 65 to 68):

> The app can also ask first. In the setup, and later in the settings, you choose between "Just do it" and "Ask first": the second prepares everything and writes only when you accept. In both, what would change something that is already there, such as another album, year or genre than the file has, is not written but shown as a suggestion, "before → after", which you tick and accept song by song; **Accept all** takes only what fills a gap or mends a mistake, never such a difference. What you untick is not suggested again.

Why it is wrong: in "Just do it" the app does change some things that are already there, without a question (a title that has a
"(Official Video)" part, an artist's "- Topic", a genre that is only a broad one, a BPM range, a small or wrong cover;
`SPEC-says-what-it-does.md`, "What Just do it changes", C1 to C8). Only a different album, year or track number is left as a
suggestion in both modes. The button of the dialog is "Accept fills and repairs" now, and the owner's noes are kept.

Proposed:

> The app can also ask first. In the setup, and later in the settings, you choose between "Just do it" and "Ask first". "Ask first" prepares everything and writes only when you accept. "Just do it" fills gaps right away and also improves what is there: it takes an upload's "(Official Video)" or "[HD]" and the artist's name off the front of a title, "- Topic" off an artist, replaces a broad genre such as "Electronic" by a precise one, turns a BPM range such as "120-130" into one number, and replaces a cover that is too small or belongs to another release. A different album, year or track number is never written by itself: in both modes it is shown as a suggestion, "before → after", which you tick and accept song by song. **Accept fills and repairs** takes what fills a gap or mends a mistake, never such a difference. What you decline is not suggested again; under "Declined by you" in the song you can bring it back with "Suggest it after all". Every change can be undone.

Today (line 118 to 127, "The app writes into your music files", the sentences "Any other value is never changed unasked."):

> Any other value is never changed unasked.

Proposed: keep, and add after it: "In 'Ask first' the changes of the previous paragraph are suggestions too."

## 2. The cover warning (lines 134 to 136)

Today:

> **Covers are replaced without a question** when they are too small or belong to another release, and made smaller when they are over 1200 pixels or 1 MB. Other pictures in the file (a back cover) stay. Switch "Cover" off in the settings' bar if you do not want that.

Why: the cover has two switches since release 8 (`SPEC-says-what-it-does.md` 17 to 26). "Cover" alone no longer exists as one switch; whoever had it off has both off after the update.

Proposed:

> **Covers are replaced without a question in "Just do it"** when they are too small or belong to another release, and made smaller when they are over 1200 pixels or 1 MB. Other pictures in the file (a back cover) stay. The settings have two switches for it: "Fill in missing covers" and "Improve existing covers" (replace and shrink). Switch the second one off if you do not want a cover that is there to be touched; the cover size you choose applies only while it is on. Whoever had the cover off before release 8 has both off after the update.

## 3. The status card (new; after line 63, "All of this happens while the phone charges …")

Today (lines 62 to 63):

> All of this happens while the phone charges, on a network without a data limit, or when you tap **Synchronise now** (the tempo and the quality check only on the charger).

Proposed (replaces it and adds the card):

> All of this happens while the phone charges, on a network without a data limit, or when you tap **Work on songs now** (the tempo and the quality check only on the charger). A card at the top of the list says what the app is doing and what it waits for: "x of y songs done" while it works, "Waiting for the charger", "Waiting for a network without a data limit", that a service did not answer, that songs wait for your answer or for write access. It is hidden when nothing is left. In the settings, "What the app is doing" shows the details behind it, and a switch lets "Work on songs now" use mobile data (off by default).

Also line 100 (How it goes, 4): "**Synchronise now** starts a run without the charger" becomes "**Work on songs now** starts a run without the charger", and line 167 and 283 ("Synchronise now") likewise.

## 4. "Undo" as the one name (lines 74, 137 to 141, 180, 231)

Today (line 74):

> What the app wrote can be taken back.

Proposed: "What the app wrote can be undone." Line 180 ("it can be taken back") likewise: "it can be undone".

Today (line 137 to 141):

> **What the app wrote can be taken back**, per song or the last run as a whole, as long as the song has not been changed by another program since. The app keeps the part of the file its write changed and the cover the song had before, and the covers the swipe found; …

Proposed:

> **What the app wrote can be undone**, per song ("Undo change") or the last run as a whole ("Undo the last run"), as long as the song has not been changed by another program since. The song shows what the app changed, before and after, and the dialog of "Undo the last run" lists its songs. The app keeps the part of the file its write changed and the cover the song had before, and the covers the swipe found; … (the rest as today). A change written before release 8 says that what exactly changed was not kept.

## 5. "Start over" (line 230 to 231, and the list of the song's buttons)

Today:

> The covers kept for a file that was changed by another program stay in the undo data's room (and are not shown) until you tap Retry or "Delete undo data".

Proposed: "… until you tap Start over or \"Delete undo data\"." Add, where the song's actions are told (How it goes, 6):

> In the song's menu, "Start over" makes the app look at the song from scratch (it forgets what it found and did not find; after a question). It keeps what you declined.

## 6. The setup (lines 92 and 109)

Today (line 92):

> Start the app and walk through the setup: eight steps (nine on GrapheneOS), each one permission or setting with the reason for it.

Proposed:

> Start the app and walk through the setup: nine steps (ten on GrapheneOS), each one permission or setting with the reason for it. The step "Just do it or ask first" also says that the songs already on the phone are worked on too (and, from 100 songs, that this takes many nights), with a switch; the step after it asks which items make up your bar.

(The count: `SetupStep` has ten entries, `NETWORK` shows only on GrapheneOS; release 7 had one entry less. Check it on the phone.)

Today (line 109):

> After an update, the first time you open the app, a window tells what is new in that version, at most three points.

Proposed: "… at most five points."

## 7. The per-song minutes (line 45, 248, 281)

Today (line 45): "That takes minutes per song."

Proposed: "That takes about 10 minutes per song."

Line 248 ("7 to 14 minutes on a Pixel 6 for one timed on the phone") and 281 ("7 to 14 minutes per song of three to five minutes") are measurements and stay. `docs/wording.md` settled "about 10 minutes" for what the app says in its own texts (the dialog, the settings, the setup); the README may say the measured range next to it.

## 8. The README's release entries (not drafted here)

The latest release's catcher near the top, "Release 8 was tried", "Known in release 8", the roadmap line and the AI cost are the release's own task (CLAUDE.md, release notes) and wait for the catcher the owner settles.
