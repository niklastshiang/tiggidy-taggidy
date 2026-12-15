# Delta spec: what is new after an update

Status: approved by the owner on 2026-12-15 ("prima", with the drawings), with Claude's choices below. Intent: `docs/intent/release-7.md`
(confirmed by the owner on 2026-12-15). Release 7. Changes `app-shell` only.

## What changes

1. **When:** the first time the app is opened with a higher version code than the one it was last opened with, after the setup
   is complete. Not at a fresh install, not from the job or a notification's work, only once.
2. **What:** a window with the release's catcher and at most three points, each a line and a sentence. The texts are in the
   app, English and German; nothing is loaded. A release without an entry shows nothing.
3. **Several versions skipped:** one window, the newest release first, the skipped ones below it, scrolling.
4. **The tick** "Tell me again after the next update", set by default. Taken out, no news come any more; the version
   is still remembered, so switching it on again does not bring old news.
5. **Settings,** at the end: the switch "News after an update", and "What is new", which opens the window at any time.
6. **Release 6 remembers no version:** a completed setup without one is an update, an incomplete setup is a fresh install.
7. Closing by button, Back or a tap beside it are the same: the tick counts as it stands. When the process dies while the
   window is open, it comes once more.
8. From release 7 on the checklist of a release asks for the entry, and a check fails when the current version has none.

## Claude's choices, for the owner

At most three points; the skipped releases are shown too (3); the button in the settings (5); entries begin with release 7.

## Testing Strategy

Table: fresh, update from 6, from 7 to 8, over two versions, tick out, tick out and in again, process death, downgrade.
Screens in both languages, font scale 2.0, native graphics.

## Success Criteria

The tests pass; on the Pixel 6 the update from release 6 shows the window once, a fresh install none.
