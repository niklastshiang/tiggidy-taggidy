# Delta spec: why songs are queued again

Status: the owner's irritation of 2027-01-01 ("Es ist dem Nutzer nicht so klar, warum wieder so viele Songs anstehen, obwohl es doch schon einige Läufe gab"). He read the
cause and the proposal the same day and chose "Beides bauen": the count is corrected, and the card says why the songs are there. Release 16.1, tried on the Pixel 6 on 2027-01-02. What is marked
*Claude's choice* is for his eyes. Changes `library` (the run), `pipeline` (its memory) and `app-shell` (the card's words). Builds on `SPEC-status.md` (2a, F10, F15).

## What was wrong

At the start of every run that is no continuation the skipped songs go back into the queue, but for those `PipelineMemory.notDue` names. Two groups were missing there:

- a song whose lyrics are found and wait for their times (or are timed and wait to be written): that is the service's work. The job read the file, said "to be timed"
  once more and counted it. With 200 such songs every run read "0 of 200" and more.
- with lyrics off the bar, every song: such a song ends skipped and nothing is remembered for it.

## Rules

1. **A song whose lyrics wait for the service is no work for the job** (`waiting`, `waiting_other`, `aligned`, for the file as the index has it). It stays skipped at the
   start of a run, in neither x nor y. Other work on it (`moreToDo`) queues it as before. The service's own list, its count and the card's "songs wait" do not change.
2. **With lyrics off the bar no song comes back for its lyrics.** A song whose last attempt threw does, until its third attempt parks it. With lyrics on the bar again
   every song comes back that they are due for: nothing is remembered, nothing has to be undone.
3. **Each song of a run has one reason**, the first that holds:

   | Reason | Holds when |
   | --- | --- |
   | for the first time | no run had ended the song, and no module remembers anything of it |
   | lyrics again | LRCLIB had nothing, and the day to ask again is here (7 days after the first time, 30 after the second) |
   | measure | tempo, loudness, quality, fingerprint or mood is missing, and the phone charges |
   | tags or cover | it has other work that is due (`moreToDo`): a tag, the genre, the cover, a name to clean |
   | once more | everything else: the file changed, a service did not answer |

4. **Where it is said:** on a line of its own under "x of y songs done", on the card and in the view behind it, and in the notification when it is unfolded. Only reasons
   with songs are named, in the order of the table. Without a total nothing is said.
5. **When it is read:** once per stretch, when it hands over its first song; a continuation keeps the answer. It says what the stretch began with, so a song that arrives
   meanwhile raises y and not the reasons (*Claude's choice*: reading again after every song would cost a look at the whole index each time). A continuation whose process
   was killed reads it again. Reasons that cannot be read are not said, and the run goes on.

Nothing is stored: no column, no database version. No song's name is in it.

## The ways back to work (CLAUDE.md, "Work left")

| A song that rule 1 or 2 keeps out | comes back when |
| --- | --- |
| waits for its times | the service times it, or finds that the text does not fit (then it is a miss with its day); its file changes; the owner starts it over |
| anything else is due for it | at once, through `moreToDo` |
| lyrics were off the bar | they are on it again: the next run |

Who changes these rows: the job (remembers a text), the service (times, writes, gives up), the owner (pastes a text, starts over, undoes), another app (changes the file).
None of them starts a run through this change.

## Not in scope

- The reasons while the app waits ("12 songs wait" at the charger): the sentence names the steps already.
- Songs that are due on the same day are not spread over several days.

## Tests

`RememberedMissRunTest` (1, 2, the ways back, the days of a miss), `RunReasonsTest` (3, 5), `ProgressNotifierTest`, `StatusTextsTest`, `StatusResolverTest` (4),
`StatusCardLayoutTest` and `PagesInEveryLanguageTest` (the longest line, whole, in every language).

## On the phone, before the release

1. With songs that wait for their times: two runs after each other; the second does not count them.
2. At the charger with new songs: the card's second line, and the unfolded notification.
