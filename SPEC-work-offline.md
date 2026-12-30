# Spec: work without Wi-Fi

Delta spec to `SPEC-library.md` (*Noticing new songs*), `SPEC-pipeline.md` (*A service that does not answer*), `SPEC-status.md` (states 2d and 6, F6, 14) and
`SPEC-backup.md` (1). Release 13. The owner, 2026-12-30: "Warum wartet die App aktuell auf WLAN? Das meiste läuft doch nicht mobil, oder?", and "ja, bitte" to the
proposal: what needs no internet does not wait for Wi-Fi any more; lookups and covers wait as before, unless he allows mobile data for them; the charger stays a
condition of the automatic work. How it is built, the second switch and the texts are Claude's choice.

## What it does

1. **No run waits for a network.** The trigger, the periodic run, the follow-up, the run for the charger and "Work on songs now" start without one. New songs are noticed,
   names cleaned, moods heard, BPM and loudness measured, files checked and waiting lyrics timed, with no network or on mobile data.
2. **Only a request waits.** Before every request to LRCLIB, MusicBrainz, AcoustID or the Cover Art Archive the run asks whether it may use the network there is now:
   - a validated network without a data limit: yes;
   - a validated network with one: only with a switch of rule 6;
   - none, one that is not validated, or an answer that cannot be read: no.

   The rule is asked again before each further request of one lookup (a redirect, a repeat after a wait), so a lookup under way does not go on over mobile data when
   the Wi-Fi goes. A request that fails while the network went is no failure of the service. A run that finds that no host can be reached although the system
   says there is a network asks nothing more. Neither ends the run. **One host that cannot be found is not "no host"**: it is a failure of its service, counted like
   a timeout (the door closes after three in a row), and the other services and the songs behind go on. Only a second host that cannot be found, in a run in which no
   service has answered yet, says that there is no internet (review of 2026-12-30: one unreachable picture server had held up every song behind it, in every run).
3. **A song whose request waited** is worked on as far as it goes, what was found is written, nothing is remembered as "not found", and the song gets the queue state
   `WAITING_FOR_NETWORK`. It is not taken again while requests would still wait, except for work that needs none.
4. **The run for the lookups** (`library-network`) is queued when a run ends with such songs. It waits for a network without a data limit (any network when rule 6 allows
   it) **and the charger**; after a run the owner started it is manual and waits for the network only, as such a run did before. One at a time; one that ends with songs still
   waiting queues the next behind itself, 15 minutes later at the earliest. When a manual one had a network it may use and songs wait all the same, the next is an automatic
   one: it would come back on battery every 15 minutes otherwise.
5. **A song may be written twice**: first what the phone finds by itself, later what the lookups bring. Each write is a step of its own in the log and can be undone.
6. **Two switches**, both off at first:
   - "“Work on songs now” may use mobile data" (`manual_metered`), as it is: for the runs the owner starts;
   - **"Automatic lookups may use mobile data"** (`lookups_metered`), new, below it: for every run. A run for the lookups that waits follows it at once
     (`WorkManager.updateWork`, never a second one). Turning it starts no run beyond that. Turning it off holds from the next request on.
     While it is on and the first one is off, the first one's line says that mobile data are allowed anyway (found when release 13's parts came together, 2026-12-30).

   Both are in the backup (`mobile_data`, `mobile_data_lookups`). The download of the models has its own (`SPEC-models-mobile.md`).
7. **The status card** says that songs wait for the network only when songs do (`WAITING_FOR_NETWORK`) and the requests may not use the network there is:
   - with a switch of rule 6 on "for every run" only the lack of any network is left: "Back on with the internet";
   - on mobile data with the first switch on, the card has the button "Work on songs now", because a tap goes on at once;
   - unplugged, "and a network without a data limit" is added only when every song left waits for it, and for nothing else: a song that also has something to measure or
     to time counts as work for the charger;
   - after a run the owner started, the run for the lookups needs no charger (4): when every song left waits for it, the card says that and not "at the charger"; when others
     are left too, the card for the charger counts only those and does not name lookups (`status_charger_only_text`). Found on the phone, 2026-12-30: the view behind the
     card said both that lookups go on with Wi-Fi and that they need the charger;
   - between two runs of a stretch it shows "Working on songs", also on mobile data (before, it said that it waits for a network).
8. **After the update** the jobs an older version queued lose their network rule at the start of the process, as the same work (`updateWork`).

9. **A run at work does not hide new songs.** Runs are at work more often now, also offline. When the app comes to the front during one, the run updates the
   queue and the index between two songs, and new and deleted songs show at once; before, the open app waited for the end of the run (up to nine minutes).
   Found by the emulator journeys t5 and t6 on 2026-12-30.

What the owner asks for by hand in a song (looking for suggestions, covers, assigning) asks at once on any network, as before.

## Who can put a song into `WAITING_FOR_NETWORK`, and what takes it out

| Who | What happens |
| --- | --- |
| a run whose request waited | in, at the end of the song's turn, unless the owner's tap queued it meanwhile (`SongQueue.end`) |
| the start of a run that may not ask | in: done and skipped songs with only lookups due, unread |
| the start of a run that may ask | out: all are queued |
| the start of a run that may not ask | out: those with work that needs no network |
| the file changes from outside | out: queued, as a done song; the app's own write does not count (`keep`) |
| the owner's tap (start over, a no taken back, assign) | out: queued (`requeueIn`, `requeue`) |
| the song is left out, or gone | the row goes |
| a run that is stopped or killed | the song in hand stays queued; the others keep their state. The state is in the queue's table, so a later process knows it |

The state is a value of the text column `state`; the database gets no new version. It counts as work left for the card and the journal ("queued"), not for the run
for the charger, which could do nothing for it.

## Tests

`ServiceBreakerNetworkTest` (the gate), `WaitingForNetworkTest` (the table above, on the real queue and run), `ServiceDownTest` (what is written and what waits, on the real pipeline),
`LibrarySchedulerTest`, `LibraryWorkerTest`, `ManualMeteredTest` (the jobs), `RequestNetworkTest` (every answer of the system), the status tests, `SettingsWiringTest`, `BackupSettingsTest`, `RestartDuringATurnTest`.

## On the phone, before the release

1. Wi-Fi off, mobile data on, both switches off, a new song in `Download/`, charger in: BPM, loudness and mood appear, the card says that lookups wait, and the
   app's mobile data (Android's settings) do not grow.
2. Wi-Fi on: lyrics, tags and cover follow without a tap.
3. The first switch on, on mobile data: the card has the button, a tap brings lyrics, tags and cover.
4. The second switch on: the same without a tap, at the charger.
5. Flight mode, "Work on songs now": the work goes on and ends, and the card says "Back on with the internet" only with the second switch on.
6. The update from release 12 with a waiting run: it starts without Wi-Fi.
