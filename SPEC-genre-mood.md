# Spec: genre-mood — a precise genre and a mood for every song

Status: proposed on 2026-12-08; decision 1 decided and the spec approved by the owner on 2026-12-09 ("Ja,
freigeben"), with Claude's choices below. Intent: `docs/intent/release-5.md` (confirmed by the owner on 2026-12-08). Release 5. **The method** is decided (owner, 2026-12-08: "ja, genau so"): MusicBrainz first,
then the larger model, MAEST; the small one, EffNet, for the mood (`spikes/genre-mood/RESULTS.md`).

Module `genre-mood` from `CAPABILITY-MAP.md`. Depends on `audio`, `tags`, `models` and `identify`. Choosing and
listening are Rust; the requests, the memory, when it runs and the screens are Kotlin.

## Objective

Every song the app can read has one to three precise genres and one to three moods, without a tap, so that the
owner finds them in Symfonium. Genre and mood are the last items of the bar the app cannot fill itself.

### What the spike found (2026-12-08)

- MusicBrainz has a precise genre for the recording or its album for 114 of 200 songs; right for 16 of the 16 the
  owner judged. The artist's genre is right for 19 of 28, no better than a model, and is not used.
- For the 58 songs without, the main genre is right for 44 with MAEST and for 35 with EffNet. MAEST needs its three
  windows; with one its lead is gone.
- The main mood is right for 68 of 75 songs, with a threshold per mood.
- On the Pixel 6, a 4-minute song, small cores / foreground service: EffNet 6.5 s / 5.3 s and 181 MB, MAEST 28.5 s /
  19.2 s and 788 MB, the networks alone.
- In the owner's music on the PC several genres are one value, "Electronic; Hardstyle" (1,347 of 1,739 files with a
  genre); none has several values. Moods are written the same way. 1,232 MP3s have theirs in a comment named
  "Essentia Mood", which is no mood field.

### The models

| File | Size | SHA-256 | Licence |
|---|---|---|---|
| EffNet, `discogs-effnet-bsdynamic-1.onnx` | 18,027,718 B | `a280825b…45e43c` | CC BY-NC-ND 4.0 (the LICENSE file beside the models, read on 2026-12-09) |
| Until 2026-12-10 (`genre-mood-1`, no longer loaded): Aggressive, `mood_aggressive-discogs-effnet-1.onnx` | 514,107 B | `de36550b…dbfb400` | the same |
| Happy, `mood_happy-discogs-effnet-1.onnx` | 514,097 B | `0ca32281…6f81e06` | the same |
| Party, `mood_party-discogs-effnet-1.onnx` | 514,097 B | `c50ac210…3745f04` | the same |
| Relaxed, `mood_relaxed-discogs-effnet-1.onnx` | 514,101 B | `8ba6515a…1efdfff` | the same |
| Sad, `mood_sad-discogs-effnet-1.onnx` | 514,093 B | `1a50d11c…4cb08805` | the same |
| From 2026-12-10 in place of the five moods (rule 6): the Jamendo head, `mtg_jamendo_moodtheme-discogs-effnet-1.onnx` | 2,739,322 B | `7d6270ac…99ef10ff` | the same (the MTG's models; its page and the LICENSE file are read again on the day the release is made) |
| MAEST, checkpoint `discogs-maest-30s-pw-73e-ts`, quantised, 400 styles: `discogs-maest-30s-pw-73e-ts-quantized.onnx` | 92,155,617 B | `c8a403ce…e8fac` | CC BY-NC-SA 4.0 (the authors' page on Hugging Face, 2026-12-08 and 2026-12-09) |

What the app loads since 2026-12-10 (models-7): three files, EffNet, the Jamendo head and MAEST, together about
113 MB. The full hashes are in `genre-mood/README.md` of the model repository. Where the app loads them from
(decision 1; `Manifest.kt`): `https://github.com/niklastshiang/models/releases/download/genre-mood-2/<file>`; the
release `genre-mood-1` held the seven files above, five mood heads included.

### What it provides

As built (genre-mood-7 and 10, 2026-12-10; `core/src/genre_mood/`):

```rust
pub fn read_genres(answer: &str) -> Result<Vec<Votes>, GenreError>;       // a MusicBrainz lookup with inc=genres
pub fn known_genres(recording: &[Votes], group: &[Votes]) -> Vec<String>; // 0 to 3 names
pub fn hear_genres(fd: i32, model: &str) -> Result<Vec<String>, GenreError>;   // 1 to 3 (MAEST)
pub fn hear_moods(fd: i32, models: &MoodModels) -> Result<Vec<Mood>, GenreError>; // 1 to 3 (EffNet, Jamendo head)
pub struct MoodModels { pub effnet: String, pub head: String }               // the two files' paths
pub enum Mood { Calm, Cool, Dark, /* … */ }                                   // 30 of the head's 56 classes (rule 6)
// tags
pub fn write_genre(fd: i32, genres: &[String]) -> Result<(), TagsError>;
pub fn write_mood(fd: i32, moods: &[String]) -> Result<(), TagsError>;
```

`GenreError`: `Unsupported`, `Damaged`, `TooShort`, `Model`, `BadAnswer` (the last one comes with `read_genres`,
genre-mood-7).

## Rules

1. **Which songs:** those in scope; the genre while "Subgenre" is on the bar, the mood while "Mood" is. New songs before
   existing ones, and existing ones only while "Also work on existing songs" is on.
2. **When the genre is written:** the field is empty, or every value in it is a top category (SPEC-tags-bar). The new
   genres then take the place of the whole value: "Electronic" does not stay beside "Hardstyle". One precise value
   among them, and the field is left as it is, whatever the app would say, except that a MusicBrainz genre that is kept for the
   file and agrees with none of its values is offered as a suggestion that differs (SPEC-suggestions 3, genre-mood-11); it is
   never written by itself.
3. **MusicBrainz first**, for a song `identify` has recognised: the genres of the recording, and when none of them
   is precise, those of its chosen release's group. Two lookups at most (`inc=genres`; one answer does not hold both,
   tried on 2026-12-08), through `identify`'s pacer and by its rules for a 503. By votes, the most first, at most three.
   A song that misses only its genre is recognised for it. One that is not recognised, or is "unsure", goes on to 4
   at once and does not wait for its 7 or 30 days.
   As built (pipeline-23, 2026-12-10, and its review): `asked` means only "MusicBrainz was asked and had no genre". A
   song that is not recognised keeps its genre "not yet"; the service hears it (pipeline-24), and should `identify`
   recognise it later, the job asks MusicBrainz then. A lookup answered with 404 or 400 has no genres; any other
   failure is "try later" (the song's other finds are written, the genre stays due: SPEC-pipeline, "A service that does not answer"). Only the recording's lookup waits through a 503; the group's is tried once, so that a
   song's waits stay within the job's limit. A `Model` error is not counted against the song, as the aligner's is not
   (SPEC-pipeline): it is the model's, not the file's. The mood counts as work left without the charger, as the
   tempo does (SPEC-tempo 7), so that a run waits for the charger.
4. **Else the app listens:** MAEST over three windows of 30 s, starting at 1/4, 1/2 and 3/4 of what is left after the
   window's length; a song under 30 s is filled up with silence, one under 3 s is `TooShort`. The mean of the
   windows. The best style is always written, the best guess if need be (owner); a second and third only from 0.35
   on and at least 0.6 of the first.
   As built (genre-mood-4, 2026-12-09, `core/src/genre_mood/hear.rs`): the song is decoded twice, once for its length
   and once for the windows, so that only the three windows are kept (2.2 MB), whatever its length. A song that is
   shorter than a window is heard once, not three times: its three windows would be the same. Before the network each
   band is normalised as MAEST's makers do, `(band - 2.0676) / (2 * 1.2683)`; its answer goes through a sigmoid.
   `hear_styles_of` gives the 400 scores and `choose_genres` the choice; `hear_genres`, which names them, needs the
   name table and comes with genre-mood-7.
   As built (genre-mood-5, 2026-12-09): a song in stereo is heard √2 louder than the mean of its channels, for the
   genre and the mood. The spike's ffmpeg mixed stereo to 0.707·(left + right), and the thresholds of 4 and 6 and
   the owner's verdict stand on what the models heard that way; with the plain mean every band was lower by
   log10 2 and the main mood the same for 86 % only. One channel is heard as it is; more than two as their mean
   (the spike met none). Claude's choice, open for the owner: the other way is the plain mean, as Essentia's own
   loader mixes, with new thresholds and a new verdict.
5. **The names:** one table in the core says for every name of each source: a genre, a top category, or none
   ("Experimental", "Instrumental", "Spoken Word"; "K-pop" from the model, which says it of pop from anywhere). A genre has one spelling, MusicBrainz's in
   title case ("Drum and Bass", not "Drum n Bass"; "Gangsta Rap", not "Gangsta"), so that Symfonium does not list it
   twice. **Not too detailed** (owner): a MusicBrainz genre that is not in the table is taken
   only when the recording and the album have no other precise one. The table starts from `choose.py` and
   `known.py`, has the genres of the owner's music in it (Frenchcore, Symphonic Metal, Pop Rap), and is shown to the
   owner before it is built in.
   As built (genre-mood-7, 2026-12-10; the table approved by the owner the same day, `spikes/genre-mood/NAMES.md`):
   `core/src/genre_mood/names.tsv`, written by `names.py`, the script that wrote the proposal, and read by
   `names.rs`: the model's 400 styles in its order, each a genre with its one name (348 styles, 328 names), a top
   category (9) or none (43); the 69 genres added from the owner's music; the names that are never taken. The top
   categories are not in the file: their one list is the bar's (`tags::is_top_category`, 54 names), and tests hold the
   file against it.
   - **What was heard** (`name_styles`, `hear_genres(fd, model)`): styles that are none or a top category are
     passed over, so the next one is written; this is other than in the spike, where `choose.py` wrote top
     categories such as Soul. Styles that stand for one name (Gangsta and Thug Rap; Disco under two groups) count by
     the best of them, as in `choose.py`. A model that does not answer with 400 scores is `Model`.
   - **What MusicBrainz knows** (`read_genres`, `known_genres`): a genre nobody voted for is not taken, and votes
     below 0 count as none. In this order, the first that gives a name, at most three by votes (equal votes by
     name): the recording's genres of the table; the group's genres of the table; the recording's other genres;
     the group's other ones. So a genre outside the table never stands beside one of the table, and an album's
     genre of the table goes before a recording's genre outside it: rule 5's "only when the recording and the
     album have no other precise one", read with "precise" as "of the table". The spike's `known.py` stopped at
     any genre of the recording that was not too wide; over the spike's 200 songs that gave a genre for 114, this
     for 113. **Claude's reading, approved by the owner on 2026-12-10 ("prima").** A genre outside the table is
     written in title case by `names.py`'s rules ("Post-Dubstep", "Chanson à Texte"); two names of MusicBrainz
     for one of the table's give it once.
   - **Never taken** from any source: the top categories and the name of every style that is none ("Interview",
     "Soundtrack", "Story"). The one exception (owner, 2026-12-10: "nehmen"): "Poetry" and "Musical" are
     none as styles of the model and are among the 69 added genres, so MusicBrainz's "poetry" and "musical" are
     taken, and the model's own guess of them is not written; one test names the two.
   - `read_genres` reads `genres` of a lookup answer of a recording or a release group; text that is no such
     answer, an error body included, is `BadAnswer`: the caller looks at the HTTP status first.
6. **The mood:** when the field is empty. EffNet over the whole song, its five mood models on the result, the mean over
   the song, each by its threshold (aggressive 0.65, happy 0.45, party 0.95, relaxed 0.40, sad 0.18). The highest of
   these ratios is always written, two more when they reach their threshold (owner: "bester Tipp oder beste drei").
   In the file in English: "Aggressive", "Happy", "Party", "Relaxed", "Sad". A mood in the file stays.
   **From 2026-12-10 the moods are the Jamendo head's** (owner, after the spike's verdict: "Ja, wir nehmen das
   Jamendo-Modell"; "Open: more moods" below). What changes in this rule, the rest stands (when the field is empty,
   the best always and two more that reach their threshold, a mood in the file stays, `TooShort`):
   - **The network:** on EffNet's embedding of each patch (1280 numbers, the second output) one head,
     `mtg_jamendo_moodtheme-discogs-effnet-1.onnx`, with 56 answers from 0 to 1 that are already probabilities (no
     second column, no sigmoid to add); the mean over the song's patches. The five heads are not used any more.
   - **The moods** are 30 of its 56 classes, by their place in its answer (its own list of classes, `.json` beside
     the model): calm 5, cool 9, dark 11, deep 12, dramatic 15, dream 16, emotional 17, energetic 18, epic 19, fun
     22, funny 23, groovy 25, happy 26, heavy 27, hopeful 29, inspiring 30, love 31, meditative 32, melancholic 33,
     motivational 35, party 38, positive 39, powerful 40, relaxing 41, romantic 43, sad 44, sexy 45, soft 47,
     upbeat 54, uplifting 55. The 26 others are themes, uses, tempo and form (advertising, christmas, film, fast,
     ballad, …) and are never written.
   - **The thresholds**, each class's 90th percentile over the spike's 800 songs, on which the owner's verdict
     stands: calm 0.008093, cool 0.020588, dark 0.081357, deep 0.058078, dramatic 0.011751, dream 0.024791,
     emotional 0.023329, energetic 0.236345, epic 0.080409, fun 0.032373, funny 0.047599, groovy 0.014663, happy
     0.082359, heavy 0.135543, hopeful 0.007486, inspiring 0.022352, love 0.106431, meditative 0.017025,
     melancholic 0.013607, motivational 0.028335, party 0.055942, positive 0.017516, powerful 0.048461, relaxing
     0.025421, romantic 0.022801, sad 0.023246, sexy 0.012295, soft 0.007963, upbeat 0.038707, uplifting 0.019868.
     A mood counts by its number over its threshold; the highest of these ratios first.
   - **In the file** in English with a capital: "Energetic", "Love", "Dark", "Dream" (the head's own words; Claude's
     choice to leave "Dream" and "Love" as they are). The song view may show them in the phone's language
     (app-shell-60; German words proposed in `spikes/genre-mood/jamendo.py`).
   - **To build:** the core's listening with the one head and the 30 moods (genre-mood-10), measured against the
     spike's answers over its songs as genre-mood-5 did for the five; the models' group with the head in place of
     the five (models-7), from a new release `genre-mood-2` of the model repository, since a file of a release is
     never changed or removed. Publishing that release is the owner's yes.
     Published on 2026-12-10 (owner: "ja"): `genre-mood-2` holds EffNet, the head and MAEST, 112,922,657 B.
     As measured (genre-mood-10, 2026-12-10): the core's main mood is the spike's for 96.3 % of 997 songs, the
     set of moods for 92.8 %, the numbers 0.0001 apart in the median; taken as passed by the owner that day.
   As built (genre-mood-4, 2026-12-09, `hear_moods`): patches of 128 rows every 64 (about 2 s, one a second), as the
   spike cut them, 32 at a time; rows at the end that fill no patch are left out. Only the sums are kept: an hour
   keeps no more than a minute (at most 31 patches, 1.6 MB). A song under 3 s is `TooShort` here too (Claude's
   choice; rule 4 says it of the genre). The order of the answer is by how far each mood is over its threshold.
7. **In the file:** several values as one, joined by "; ", as the owner's files have them. Genre: `TCON`, `GENRE`, `©gen`.
   Mood: `TMOO`, `MOOD`, `----:com.apple.iTunes:MOOD`. ID3v2.3 has no `TMOO`: there `TXXX:MOOD`, and that is read
   too. The comment "Essentia Mood" is neither read nor changed. A `gnre` beside `©gen` goes, so that the file does
   not say two things.
   As built (tags-25, 2026-12-10), what the rule left open:
   - **Nothing to write:** no value, or a blank one, is refused (`NothingToWrite`) and the file stays.
   - **A name ID3 would read as something else:** in an ID3v2 tag a genre that is a number ("17"), "RX", "CR" or
     starts with a number in brackets ("(17)", "(17)Rock") is an old reference to a list of genres, and a reader
     shows "Rock", "Remix" or "Cover" for it. The app does not write such a name into an MP3 or AAC
     (`Unsupported`, the file stays); none of the table's 515 rows is one. Any other name with brackets
     ("(Post) Punk") is written and read back as it is: the app reads the genre's text as the tag holds it and
     takes the old meaning only for those references.
   - **The mood's field in the other version:** a `TXXX:MOOD` in an ID3v2.4 tag is read when there is no `TMOO`,
     and a mood write replaces both, as it replaces a freeform MP4 item named `MOOD` of any owner and in any
     case, so that the file does not say two things (the tempo's precedent).
   - **A second ID3v2 tag behind the first:** the write is refused, as for the names.
   - **Two `TCON` frames in an ID3v2.3 tag:** a genre write makes them one; a write of another field alone is
     refused by the guard and the file stays (no file of the owner's has them).
8. **When it listens:** only while the phone is plugged in, read again before each song; "Synchronise now" as for the
   tempo (SPEC-tempo 7). The lookups of 3 need no charger.
9. **Where it listens:** by SPEC-tempo's limit of 15 s on the small cores the mood runs in the background job and the
   genre in the foreground service. So lyrics, tags, cover, BPM, MusicBrainz's genre and the mood of one run are one write;
   a genre that was heard is a second one. In the service such songs come before those that wait for their
   alignment, new before existing. The service also starts for them alone, without the lyrics' models. Its models
   are never open at the same time as the aligner's. Without the battery setting they wait, and the notice counts them.
   As built (pipeline-24, 2026-12-10): the songs are `GenreMoodDue.toHear`: the genre is on the bar and missing, the song
   is not left alone, and its genre is `asked`, or "not yet" while `identify` remembers it as not found or unsure (a
   song with no identity at all is the job's first). The loop hears them while plugged in (a manual loop too) and
   while the MAEST file is ready, one at a time, each at most once per loop and with an attempt counted, between the
   aligner's calls and never inside one. The heard genre is remembered at once, then written; the lyrics' memory
   goes along with the new stamp, so a song that waits for its alignment is aligned with its text right after. The
   service starts for these songs alone (plugged in, battery setting, MAEST ready), without lyrics or their models;
   the loop then aligns nothing. The battery notice counts a song once; with songs that wait for their genre it says
   "Battery setting needed to work on <n> songs" (only alignment: "to align").
   As decided after its review (2026-12-10, Claude's choices, open for the owner): new songs before existing ones over
   both kinds of work, so that a fresh download is not kept from its lyrics by a backlog of genres: the new songs to
   hear, the new songs to align, the existing songs to hear, the existing songs to align, then the checks. The list
   of songs to hear is read once per loop and its head checked again before it is heard. A song whose hearing
   throws three times is failed as a whole, as with the tempo in the job (SPEC-pipeline: one count per song and
   file). The core's hearing cannot be cancelled: Cancel and the time limit take effect after the song (about 20 s).
   A MAEST file that keeps failing ends each loop's listening at its first song and is tried again by the next.
   **Work left for the charger** (found by the review of release 5, 2026-12-11; owner: "ja", mended before the
   release): the songs of `toHear` count as work left for a run that ends unplugged (SPEC-library, "Work that waits
   for the charger"), while the MAEST file is ready, so that the service starts when the phone is plugged in.
   Before, a new song that `identify` did not recognise waited, unplugged, for some other run. Who can make such a
   song due: the job (it asks MusicBrainz and remembers `asked`, or `identify` remembers not found or unsure), the
   owner or another app (a genre emptied); the app's own write of a heard genre ends it. Without the models
   nothing counts, so no run waits for a charger that could do nothing.
   **Known limit of release 5** (the same review; owner, 2026-12-11): a heard genre the core refuses to write (an
   MP3 with two `ID3v2` tags, `TagsError.Unsupported`) or whose write fails makes the song `failed` as a whole, as
   every failed write does (SPEC-pipeline), so what would come after it (a lyrics lookup asked again later, an
   alignment) waits until the file changes. Lyrics, tags, cover and mood of the job's run are written before.
   Later: a refused genre gives up only the genre (`tasks/todo.md`).
10. **The models** are a group of their own beside the lyrics' models: their own consent with the size and the
    licence, their own progress, their own "Delete". The consent given for the lyrics' models does not cover them. After
    the update the list shows a notice that genre and mood need a download, as long as one of the two is on the bar
    and nothing was decided; "Not now" ends it, the settings keep the offer. Without the models rule 3 works; the
    rest waits.
11. **The memory:** per song and stamp, `QueueDatabase` version 15, a table `genre_mood`: the genres with their source
    (MusicBrainz, heard), the moods, or why there are none. A song that was asked about or heard is not again; what
    could not be written in its run is written from the memory. Retry clears it.
    As decided (genre-mood-8's review, 2026-12-10, Claude's choice by SPEC-names 10, open for the owner): a new name
    forgets an `asked` genre as it forgets "not recognised", so that MusicBrainz is asked again under the new name;
    a genre found or written, and the two reasons of rule 12, go along.
12. **Songs that cannot be heard** (Opus, damaged files) keep the gap unless MusicBrainz fills it. The song view says
    why, as for the tempo. Not tried again until the file changes or Retry.
    As decided (genre-mood-8, 2026-12-10, Claude's choice by SPEC-tempo 11, open for the owner): two reasons, as
    the tempo has them. A format without a decoder (`Unsupported`: Opus) is "cannot be heard"; a damaged file
    (`Damaged`) and a song under 3 s (`TooShort`) are "nothing heard", as a damaged file is "No tempo found".
    Both are kept per field and stamp and are not tried again until the file changes or Retry.
13. **One song never stops the others:** attempts are counted as in SPEC-pipeline. `Model` ends the listening of that
    run, not the lookups.
14. **Undo:** every write leaves a step. A song the owner took back is left alone (SPEC-undo 9).
15. **The app's own write does not start work.** Who can change a song's stamp: the job, the service, the owner's change,
    the clean-up, the undo, another app, the user. Only the last two make it new. The memory goes along in every path
    that writes; one test runs over all of them. Who makes a done song due: the update, an item put on the bar, the
    models becoming ready, a file changed from outside.
16. **The song view:** Genre and Mood show what the file says; below a genre the app wrote, "From MusicBrainz" or
    "Heard on this phone". The 30 moods (rule 6, from 2026-12-10; five before) are translated ("Fröhlich"; the German words proposed in `spikes/genre-mood/jamendo.py`, the owner's to change); any other word is shown as it is. All texts in English
    and German.
    As decided after app-shell-60's review (2026-12-10, Claude's choices, open for the owner): the source line only
    while the file holds what the app wrote (after an undo it goes); the reason for an empty genre also when the file
    holds only a top category, with the file's value kept in the row; "Aggressive" and "Relaxed", the five moods' two
    that are not among the 30, translated as the approved drawing shows ("Aggressiv", "Entspannt"); moods read with
    or without spaces around ";" and in any case; "Needs the genre and mood models" keeps the filled pill, because
    the app fills the mood once they are there.

### Changes to shipped modules (delta)

- **`tags`:** the two writes; `fillable_items()` adds `Subgenre` and `Mood`. **Top categories:** "EDM", "Hip-Hop",
  "Rap/Hip Hop", "Folk", "Country", "Soul", "Funk" join the list, and the names of the categories in German and
  Russian ("Elektronisch", "Рок"): the gap SPEC-tags-bar left for this module. How many of the owner's songs that
  turns from met to missing is counted and told before it is built.
- **`library`:** the write's check reads both fields back.
- **`identify`:** also runs for a song that misses only its genre (3).
  As built (identify-16, 2026-12-09, `TagsAndCover`): while "Subgenre" is on the bar, a song whose genre the bar
  reads as missing is searched once, also when its tags and cover are complete; a done one becomes due for it. Nothing
  is written by that: the identity is remembered for the genre's lookup (pipeline-23). Not found or unsure is
  remembered too, and asked again by `identify`'s own days; the listening does not wait for them (3). Who can make
  such a song due: whoever empties its genre or leaves only a top category in it (the owner, another app, an undo);
  a genre the app wrote ends it. The search waits until the job can fill the genre (`fillable_items` names
  "Subgenre", from pipeline-23): before that it would be a request for nothing.
- **`models`:** several groups of files, each with its source, consent and state. "Never download without consent" stays.
  As built (models-6, 2026-12-10, `ModelGroup`): two groups, `lyrics` and `genre-mood`, each with its manifest, its
  consent and its download job; the lyrics' group keeps the keys and the job name of release 4, so nothing is
  migrated. "Delete" of one leaves the other's files, failures and consent. The group's three files are pinned by
  size and SHA-256 at `releases/download/genre-mood-2` (models-7; until 2026-12-10 seven files at `genre-mood-1`).
- **`pipeline`:** the steps of 3, 6 and 9; the memory.
- **`app-shell`:** 10, 12 and 16, and the two items marked "the app fills it". Drawn for the owner first.
- **README and licences:** the models, their authors and their licence.

## Claude's choices, for the owner

- The "; " of rule 7, instead of several real values: it is what the owner's files have. Tried in Symfonium first.
- MusicBrainz's lookups without the charger, the listening only with it (8).
- The heard genre in the service, not the job (9): 28 s a song would fill the job's 10 minutes with 20 songs.
- A separate consent and a notice after the update (10).

## First, before anything else is built

1. **MAEST inside the app on the Pixel 6** (8 GB), in the service: time and memory, with the app's own decoding, and the app
   in the background. If the system stops it, the numbers go to the owner; EffNet, which is loaded anyway, is
   the way out.
   As measured (genre-mood-6, 2026-12-10, `tasks/plan-release-5.md`): not stopped. A song of 4 minutes takes 21 s
   in the service, everything included (the runtime, the model opened, two decodings, the mel bands, three
   windows), and the process peaks at 950 MB; as a plain job the same song takes 84 s. The answers are the PC's
   (Hardstyle 0.914 and 0.802 against 0.916 and 0.799). One song at a time, with 2.2 GB available: many songs in
   a row are the last checkpoint's. The core's `hear_styles(fd, model)` gives the 400 scores of an open file and
   opens the model on every call; `hear_genres` (genre-mood-7) names them. Whether the service keeps the model
   open over its songs is pipeline-24's.
2. **The mel bands in Rust** against Essentia's: over the same songs the same main genre and main mood for at least 99 %.
   As built (genre-mood-3, 2026-12-09, `core/src/genre_mood/mel.rs`): Essentia's `TensorflowInputMusiCNN` is frames
   of 512 samples every 256 (the last one filled up with silence), a symmetric Hann window, the power spectrum, 96
   triangles on Slaney's mel scale from 0 to 8,000 Hz, each of the area 1, and `log10(1 + 10000 * energy)`; read off
   Essentia 2.1b6 by trying its parameters against its own answer. For four built signals the core's bands are within
   0.0003 of Essentia's (`scripts/build_mel_fixtures.py`). The songs themselves are genre-mood-5.
   As measured (genre-mood-5, 2026-12-09) and decided (owner, 2026-12-10: "Bestanden"): over the spike's 997 songs
   that can be heard the main genre is the same for 96.2 % and the main mood for 98.7 %; against the genres in the
   files the app and the spike are level. The 99 % are not reached and are not asked for any more: the rest is the
   decoder and the resampler (Symphonia and rubato here, ffmpeg there), where two styles lie within 0.02.
3. **Symfonium:** one file of each format with three genres and two moods, read there by the owner.
   As read by the owner (2026-12-10): Symfonium shows the genres one by one; only the MP3 with ID3v2.3 and
   several separate values is shown as one genre. The joined form of rule 7 is read in every format, so rule 7
   stands.

## Testing Strategy

- **Rust:** the name table (every style of the model is in it; no two spellings of one genre; property: no top
  category is ever written); `known_genres` over saved answers; the choice of 4 and 6 at the edges of their numbers; the
  mel bands against saved values for built signals; a song shorter than a window, silence, and one of an hour without
  more memory. The writes over every format, with the field empty, one value, several, two tags.
- **Kotlin:** each rule with fakes: top category replaced, precise kept; recognised, not recognised, unsure; plugged out
  between two songs; models missing, ready later, deleted; consent for one group only; 13; 15 over every path that writes.
- **Files from elsewhere:** before the release, write and undo over real files of every format; the spike's 1,000 songs
  once more with the app's code, the numbers compared.

## Boundaries

- **Always:** a precise genre and a mood in the file stay; one undo step per write; consent before the download.
- **Ask first:** another model or source; the artist's genre; writing over a precise genre; listening on battery.
- **Never:** send audio anywhere; write a top category; use a model file whose hash does not match.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green, the coverage as `CONSTRAINTS.md` says.
2. The app's own code reaches the spike's numbers within 2 points.
3. On the Pixel 6, plugged in: a new song without genre and mood gets both without a tap; after some nights no song in
   scope misses them except those of rule 12, which are counted.
4. Both are found in Symfonium.
5. Of 30 songs picked at random the owner finds the main genre right for at least 25.
6. "Take back change" gives the file back byte for byte.

## Out of Scope (Deferred)

Editing genre or mood by hand; the artist's
genre where the model is unsure (it looked better there, on 28 songs); genres for Opus by listening; genre as a filter
in the app.

## Open: more moods, the Jamendo spike

The owner asked on 2026-12-09 whether there are more moods than five ("Essentia kann deutlich mehr") and chose a spike
first ("Jamendo-Spike"). On top of EffNet, which the app runs anyway, the MTG offers `mtg_jamendo_moodtheme-discogs-effnet-1`
(read on 2026-12-09 from its description beside the file): one multi-label head of 2.7 MB with 56 classes, trained on
18,486 songs of the MTG-Jamendo set, its own test figures PR-AUC 0.14 and ROC-AUC 0.76; many of its classes are themes
or uses ("advertising", "trailer", "christmas"), not moods. Besides it, `mood_acoustic`, `mood_electronic` and
`danceability`, two classes each. Models on other backbones (MIREX's five clusters, arousal and valence) would need a
second network and are not tried.

The spike (`spikes/genre-mood`, `jamendo.py`, task genre-mood-9) runs the head over the first spike's songs, keeps the
classes that are moods, sets a threshold per class as rule 6 does, and puts its answer beside the five moods' for the
owner to judge. Rule 6, the five moods in the app's texts and the Out of Scope above change only after the owner's
decision on its numbers; nothing of the mood is wired before it (pipeline-23 waits).

Run and judged on 2026-12-10 (`spikes/genre-mood/RESULTS.md`): of 40 songs the owner held the five moods' main mood
right for 28 and the head's for 37; of the words, 40 of 55 against 65 of 71. The five lose on "party" (8 of 15 wrong).
The head is unsure of everything (thresholds of 0.007 to 0.24), and the verdict counts wrong words, not missing ones,
so wide words (love, cool, deep) pass easily. **The owner's decision on it is open**: the five as they are, the
head's 30 classes instead, or a shorter list of its classes; rule 6 and the mood's wiring wait for it.
**Decided (owner, 2026-12-10): the head's 30 classes instead of the five** ("Ja, wir nehmen das Jamendo-Modell").
Rule 6 says what follows. "More moods than five" leaves Out of Scope.

## Decision 1: where the models come from

**Decided by the owner on 2026-12-09: (a), a public repository of the owner's** ("(a) Eigenes Repo"). The authors' server
answered about one request in four on 2026-12-08, so the app cannot load from it; this project's own repository is private,
and its releases cannot be loaded without a login. The other choice was (b): to load from where the files are now, two
strangers' repositories on Hugging Face and a stranger's GitHub release, which new installs would lose with any of them.

- **What it holds:** the model files alone, unchanged, each with its SHA-256, the authors' names, the copyright and a link to
  where it came from; nothing of the app. The app loads each file by a URL pinned to a fixed tag, and checks its hash.
- **The licence, read on 2026-12-09:** the LICENSE file beside the models (essentia.upf.edu/models/LICENSE) names CC BY-NC-ND
  4.0 in its text for all model files there, "copyrighted by Universitat Pompeu Fabra 2019-2021", and links to the NC-SA
  legal code; models.html and MAEST's page on Hugging Face name CC BY-NC-SA 4.0. Both allow passing on unchanged files for
  non-commercial use with attribution, so EffNet and the five moods go in under NC-ND, as the stricter. The quantised MAEST
  is a conversion by another hand, which only NC-SA allows: it goes in under NC-SA, naming who converted it and that it was
  converted. The repository carries both licence texts and, per file, which one applies.
- **Attribution:** EffNet: Alonso-Jiménez, Serra, Bogdanov, "Music Representation Learning Based on Editorial Metadata
  from Discogs", ISMIR 2022. MAEST: the same authors, "Efficient Supervised Training of Audio Transformers for Music
  Representation Learning", ISMIR 2023. The moods (by Pablo Alonso): their data set, as their own descriptions name it,
  Laurier, Meyers, Serrà, Blech, Herrera, "Music Mood Annotator Design and Integration", CBMI 2009. The README and the
  app's licences say the same.
- **Made on 2026-12-09**, after the owner's yes to its name and contents ("Ja, anlegen"; the name "models", because other
  models may go in later): <https://github.com/niklastshiang/models>, public. The release `genre-mood-1` holds the seven
  files: EffNet and the moods downloaded from essentia.upf.edu, MAEST from `Xenova/discogs-maest-30s-pw-73e-ts` at commit
  `871d594c757456f78484b006da89116d0ed52075` (`onnx/model_quantized.onnx`, renamed). EffNet and MAEST have the hashes
  the spike measured; the moods are the originals, which the spike found its copies to be byte for byte. Every file
  was downloaded back from the release and checked by its hash; a `Range` request is answered with 206, so the download
  can resume. A file in a release is never changed or removed; a new version of a file goes into a new release. The one
  exception is a justified request of a rights holder (`SPEC-lyrics-speed.md`, decision 2, owner, 2026-12-28).
- **The lyrics' models** are there too, as a copy (owner, 2026-12-09: "damit die gesichert sind"): release `lyrics-1`
  holds `mms.onnx`, `mms_vocab.json` and `htdemucs.onnx`, the same bytes as SPEC-models pins. The licence of htdemucs'
  weights is not clear (SPEC-models); the owner chose to pass it on all the same, with a note that says so, claims no
  licence and asks for non-commercial use only (owner, 2026-12-09: "Ja, mit Hinweis"). Since release 10 the release `lyrics-2`
  holds `htd_16k.onnx`, which replaces htdemucs, and the app loads it from there; MMS still comes from `Mes51/potlyrics-align`.
