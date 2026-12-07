# Delta spec: download progress — how far the models are, as a bar

Status: approved by the owner on 2026-12-07 ("Ja, freigegeben"), with Claude's choices below.
Built: app-shell-43 (2026-12-07). Intent: `docs/intent/release-4.md`
(confirmed by the owner on 2026-12-07). Release 4.

Changes the shipped module `app-shell`. What does not change: the download itself, its consent, its
network rule and its texts (SPEC-models; SPEC-app-shell, "First start" and "Settings").

## What changes

1. **The setup's model step** shows a bar under its progress text ("Downloading: 120 MB of 441 MB")
   while bytes are on the disk and not every file is ready. It stands for all files together: the
   same two numbers as the text.
2. **The settings' model rows** each show a bar under their line while the model is partly there
   (`ModelCondition.Partial`), with that row's numbers.
3. **The look:** the app's determinate wavy line, as on the scan screen
   (`LinearWavyProgressIndicator`, SPEC-expressive-look 6 and 9).
4. **No bar** where the app does not know how far it is or nothing is under way: waiting for a
   network before the first byte, failed, not downloaded, ready. The text says which, as today.
5. **The line lies flat while nothing arrives.** When two readings in a row bring no new byte (the
   network went, the app waits for one without a data limit), the bar keeps its length and stops
   waving; with the next byte it waves again. A moving line would say that something happens.
6. **A resumed download** starts at the bytes that are there, not at 0.
7. **Where the numbers come from:** the readings the two screens already make every second while
   they are open. No new reading, no new job.
8. **Accessibility:** the bar is described by the text next to it and is not read out a second
   time. With the system's animations off it does not wave.

## Claude's choices, for the owner

- The list's notice about the models keeps its text without a bar: the intent names the setup and
  the settings.
- One bar per model in the settings, because each model has its own row there.

## Testing Strategy

- State (no Compose): the fraction at 0 bytes, partly, all; two files of which one is ready.
- Compose (Robolectric): still and moving over a series of readings, with the test's clock (the bar
  itself decides it, from what it is given); a bar exactly in the states of 1 and 2, none in those of 4; its value;
  one description, not two. In native graphics mode: the texts of both screens are whole in German
  and English with the bar there.
- On the phone or the emulator: a real download, with the network switched off and on in between.

## Boundaries

- **Always:** the bar and its text show the same numbers.
- **Ask first:** another place for the bar; an estimate of the time left.
- **Never:** a bar that moves without bytes arriving.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. After "Delete models" and "Download" on the Pixel 6 the bar in the settings grows with the
   numbers up to "Ready"; after a fresh install the same in the setup.
3. Without a network the bar stands still and goes on from the same place when it is back.
