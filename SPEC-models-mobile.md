# Spec: the models on mobile data too

Delta spec to `SPEC-models.md` (the download), `SPEC-app-shell.md` (*First start*, *Settings*) and `SPEC-backup.md` (1). Release 13.
The owner, 2026-12-30: "Modelle sollen auch mobil heruntergeladen können, nicht standard, aber wer das will". Of two proposals he chose
one switch that holds until it is turned off, not a permission per download.

## What it does

1. **One switch**, "Download models on mobile data too" / "Modelle auch mobil herunterladen", for both groups of models. **Off at first**, after an update too.
   Its line says what holds: off, the download waits for a network without a data limit; on, it may use one with a limit.
2. **Where:** in the settings under the models on the page "Lyrics" and on the page "Genre and mood models" (the same switch, one key: `models_metered` in the settings'
   preferences), in the search of the settings, and in the setup's two model steps under the licence, until the models are there. The size stands beside every
   offer, as before.
3. **It is no consent.** Turning it starts no download and answers no offer; without consent nothing is downloaded, whatever the switch says.
4. **What it changes in the job:** a download asks for any connected network (`NetworkType.CONNECTED`) while the switch is on and for an unmetered one while it is off. The
   hash, the resuming and the retries stay as they are.
5. **A download that waits or runs follows the switch.** The job stays the same one (`WorkManager.updateWork`), it is never replaced: a replaced job
   may still write for a moment while the new one begins, and both would write into the same `.part`.
   - turned on, waiting: it may start on mobile data at once (after a failure, once its waiting time is over);
   - turned on, running: it goes on, and its next attempt may use any network;
   - turned off, waiting: it waits for an unmetered network;
   - turned off, running on a metered network: it stops at the next piece (64 KB), keeps what it has, records no failure, and goes on from there on an unmetered network;
   - turned off, running on an unmetered network: it goes on.
6. **The texts are true for either position:** the setup's steps, the list's two offers, both consents, "Waiting for a network", and what follows an interrupted download.
   A download that has begun and may not use the network there is says what it waits for and how much is left, not "Downloading" (found on the phone, 2026-12-30). Read
   with the state, once a second while the list is open.
7. **A model that an update of the app brings** (SPEC-lyrics-speed 11 to 13) is fetched by the same rule, so with the switch on also on mobile data and without a question. The owner was told so before he chose.
8. **A backup holds the switch** (`models_mobile_data`); a restore sets it and the downloads follow it.

## Who can change it, and what reacts

- **Who writes the switch:** the owner by the settings, their search or the setup, and a restore he asked for (its undo too). No job, no start of the process and no reload writes it.
- **What reacts:** only a download that is queued already, right after the change. At the start of the process both groups are compared once more, for a process
  that ended between the switch and its jobs. A job that has the network already is not touched.
- **A download that begins on a metered network while the switch is off** (such a process) asks for nothing and tries again later.
- A failure of WorkManager is logged; the next start tries again.

## What it does not change

- The library's job and its lookups: they have two switches of their own (`SPEC-work-offline.md` 6). The lyrics' models are followed by a run once they have arrived, also on
  mobile data, because no run waits for a network any more (`SPEC-work-offline.md` 1); that run's lookups ask those two switches, not this one. The genre and mood models wait
  for the next regular run.
- Roaming is not told apart: it counts as mobile data.

## Tests

- `ModelsOnMobileDataTest`: rules 3, 4 and 5 (both ways, waiting, running, stopped in the middle and resumed, before the first request), both groups, the app's own work never writes the switch.
- `ModelsMeteredSettingTest`: rules 1, 2 and 6 in the settings, the owner's tap down to the job. `SetupModelsMeteredTest`: the setup's steps, whole on a Pixel 6's screen in English, German and Ukrainian.
- `ModelsPartTest`, `SetupFactsTest`: a download that stopped in the middle, by every kind of network and both positions.
- `BackupSettingsTest`: rule 8. `ListGenreMoodNoticeTest`, `ListStateBuilderTest`: the list's offers.

## On the phone (open)

1. Mobile data only, switch off, "Download": it waits. Switch on: it starts within seconds, and the bar moves.
2. In the middle, switch off: the bar stands still. Wi-Fi on: it goes on from the same place and ends "Ready".
3. A fresh start with mobile data only: the switch in both model steps, whole at the largest font size (it scrolls).
4. The two pages of the settings, light and dark.
