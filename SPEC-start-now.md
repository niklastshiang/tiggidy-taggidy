# Delta spec: "Start now", a new name and a short dialog

Status: the owner's idea of 2026-12-30 (the window should be called something else, "Jetzt loslegen vielleicht?", and "der Text ist echt lang"). He saw the
texts before and after in German and English with `docs/drawings/release14/start-now.png` and chose "Ja, Name überall ändern" the same day. What is marked
*Claude's choice* is for his eyes. Release 14. Changes `app-shell`: `SPEC-app-shell.md` ("Work on songs now"), `SPEC-status.md` (F6, F14). Only words and which
lines show; what a run does stays as it is.

## Rules

1. **The name** is "Start now" / "Jetzt loslegen" everywhere: the button beside the bar, the dialog's title, the button of the status card, and every text that
   names the button. The nine other languages follow (*Claude's choice*, `docs/wording.md`). An older spec that says "Work on songs now" / "Jetzt bearbeiten"
   means this button. The dialog's own button stays "Start" / "Starten".
2. **The dialog says only what holds at this moment**, one short line each, in this order:

   | Line | When |
   |---|---|
   | The app looks for new songs and fetches missing lyrics, tags and covers. | synced lyrics are on the bar |
   | The app looks for new songs and fetches missing tags and covers. Synced lyrics are switched off in the bar. | they are not |
   | 12 songs are waiting for timing, about 5 minutes each. | songs wait for timing |
   | Without the charger this uses battery. The app stops at 20 %; BPM, loudness and quality are left out. | the phone is not charging; named is what is on the bar, the quality always |
   | It looks up lyrics, tags and covers once there is Wi-Fi. | no network without a data limit, and mobile data is not allowed |
   | The lookups use mobile data. | a network with a data limit, and it is allowed |
   | It looks up lyrics, tags and covers once there is internet. | no network at all, and mobile data is allowed |
   | Nothing will be timed: … | the battery setting or the lyrics models are missing |

3. **At 20 % or less without the charger** there is one line: the app only looks for new songs. **While a song is timed or listened to** there is one line, too: what
   runs, and that Cancel on the progress card stops it.
4. **Gone:** that the phone gets warm, that no song waits, and at the charger the line about the stop at 20 %. The stop itself stays: a phone that is unplugged
   during the run stops there as before.
5. **The network and the charger are read once,** when the dialog opens. "Wi-Fi" stands for a network without a data limit, as on the status card.

## Testing Strategy

- `SyncDialogLinesTest`: the table of rules 2 and 3. `SyncDialogMeteredTest`: the network lines on the screen, both languages. `ListScreenTest`: the texts.
- `WordingTest`: the old name is in no text, and every text that names the button names it as the dialog's title does, in eleven languages.

## Open phone steps

- [x] The dialog without the charger on Wi-Fi, at the charger, and in flight mode (Pixel 6, 2026-12-30). It closes when the phone changes between light and dark.
- [ ] The name on the status card, in Settings under "Work", and read by TalkBack on the round button.
