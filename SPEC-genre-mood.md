# Spec: genre-mood — a precise genre and a mood for every song

Status: proposed on 2026-12-08, for the owner to approve. Intent: `docs/intent/release-5.md` (confirmed by the
owner on 2026-12-08). Release 5. **The method** is decided (owner, 2026-12-08: "ja, genau so"): MusicBrainz first,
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
| EffNet, `discogs-effnet-bsdynamic-1.onnx` | 18,027,718 B | `a280825b…45e43c` | CC BY-NC-SA 4.0 (essentia.upf.edu/models.html, read on 2026-12-08) |
| Five moods, `mood_<name>-discogs-effnet-1.onnx` | 514 kB each | pinned when built | the same |
| MAEST, quantised, 30 s, 400 styles | 92,155,617 B | `c8a403ce…e8fac` | CC BY-NC-SA 4.0 (the authors' page on Hugging Face, the same day) |

Together about 113 MB. Where the app loads them from: decision 1, open.

### What it provides

```rust
pub fn read_genres(answer: &str) -> Result<Vec<Votes>, GenreError>;       // a MusicBrainz lookup with inc=genres
pub fn known_genres(recording: &[Votes], group: &[Votes]) -> Vec<String>; // 0 to 3 names
pub fn hear_genres(fd: i32, model: &str) -> Result<Vec<String>, GenreError>;   // 1 to 3 (MAEST)
pub fn hear_moods(fd: i32, models: &MoodModels) -> Result<Vec<Mood>, GenreError>; // 1 to 3 (EffNet)
pub enum Mood { Aggressive, Happy, Party, Relaxed, Sad }
// tags
pub fn write_genre(fd: i32, genres: &[String]) -> Result<(), TagsError>;
pub fn write_mood(fd: i32, moods: &[String]) -> Result<(), TagsError>;
```

`GenreError`: `Unsupported`, `Damaged`, `TooShort`, `Model`, `BadAnswer`.

## Rules

1. **Which songs:** those in scope; the genre while "Subgenre" is on the bar, the mood while "Mood" is. New songs before
   existing ones, and existing ones only while "Also work on existing songs" is on.
2. **When the genre is written:** the field is empty, or every value in it is a top category (SPEC-tags-bar). The new
   genres then take the place of the whole value: "Electronic" does not stay beside "Hardstyle". One precise value
   among them, and the field is left as it is, whatever the app would say.
3. **MusicBrainz first**, for a song `identify` has recognised: the genres of the recording, and when none of them
   is precise, those of its chosen release's group. Two lookups at most (`inc=genres`; one answer does not hold both,
   tried on 2026-12-08), through `identify`'s pacer and by its rules for a 503. By votes, the most first, at most three.
   A song that misses only its genre is recognised for it. One that is not recognised, or is "unsure", goes on to 4
   at once and does not wait for its 7 or 30 days.
4. **Else the app listens:** MAEST over three windows of 30 s, starting at 1/4, 1/2 and 3/4 of what is left after the
   window's length; a song under 30 s is filled up with silence, one under 3 s is `TooShort`. The mean of the
   windows. The best style is always written, the best guess if need be (owner); a second and third only from 0.35
   on and at least 0.6 of the first.
5. **The names:** one table in the core says for every name of each source: a genre, a top category, or none
   ("Experimental", "Instrumental", "Spoken Word"; "K-pop" from the model, which says it of pop from anywhere). A genre has one spelling, MusicBrainz's in
   title case ("Drum and Bass", not "Drum n Bass"; "Gangsta Rap", not "Gangsta"), so that Symfonium does not list it
   twice. **Not too detailed** (owner): a MusicBrainz genre that is not in the table is taken
   only when the recording and the album have no other precise one. The table starts from `choose.py` and
   `known.py`, has the genres of the owner's music in it (Frenchcore, Symphonic Metal, Pop Rap), and is shown to the
   owner before it is built in.
6. **The mood:** when the field is empty. EffNet over the whole song, its five mood models on the result, the mean over
   the song, each by its threshold (aggressive 0.65, happy 0.45, party 0.95, relaxed 0.40, sad 0.18). The highest of
   these ratios is always written, two more when they reach their threshold (owner: "bester Tipp oder beste drei").
   In the file in English: "Aggressive", "Happy", "Party", "Relaxed", "Sad". A mood in the file stays.
7. **In the file:** several values as one, joined by "; ", as the owner's files have them. Genre: `TCON`, `GENRE`, `©gen`.
   Mood: `TMOO`, `MOOD`, `----:com.apple.iTunes:MOOD`. ID3v2.3 has no `TMOO`: there `TXXX:MOOD`, and that is read
   too. The comment "Essentia Mood" is neither read nor changed. A `gnre` beside `©gen` goes, so that the file does
   not say two things.
8. **When it listens:** only while the phone is plugged in, read again before each song; "Synchronise now" as for the
   tempo (SPEC-tempo 7). The lookups of 3 need no charger.
9. **Where it listens:** by SPEC-tempo's limit of 15 s on the small cores the mood runs in the background job and the
   genre in the foreground service. So lyrics, tags, cover, BPM, MusicBrainz's genre and the mood of one run are one write;
   a genre that was heard is a second one. In the service such songs come before those that wait for their
   alignment, new before existing. The service also starts for them alone, without the lyrics' models. Its models
   are never open at the same time as the aligner's. Without the battery setting they wait, and the notice counts them.
10. **The models** are a group of their own beside the lyrics' models: their own consent with the size and the
    licence, their own progress, their own "Delete". The consent given for the lyrics' models does not cover them. After
    the update the list shows a notice that genre and mood need a download, as long as one of the two is on the bar
    and nothing was decided; "Not now" ends it, the settings keep the offer. Without the models rule 3 works; the
    rest waits.
11. **The memory:** per song and stamp, `QueueDatabase` version 15, a table `genre_mood`: the genres with their source
    (MusicBrainz, heard), the moods, or why there are none. A song that was asked about or heard is not again; what
    could not be written in its run is written from the memory. Retry clears it.
12. **Songs that cannot be heard** (Opus, damaged files) keep the gap unless MusicBrainz fills it. The song view says
    why, as for the tempo. Not tried again until the file changes or Retry.
13. **One song never stops the others:** attempts are counted as in SPEC-pipeline. `Model` ends the listening of that
    run, not the lookups.
14. **Undo:** every write leaves a step. A song the owner took back is left alone (SPEC-undo 9).
15. **The app's own write does not start work.** Who can change a song's stamp: the job, the service, the owner's change,
    the clean-up, the undo, another app, the user. Only the last two make it new. The memory goes along in every path
    that writes; one test runs over all of them. Who makes a done song due: the update, an item put on the bar, the
    models becoming ready, a file changed from outside.
16. **The song view:** Genre and Mood show what the file says; below a genre the app wrote, "From MusicBrainz" or
    "Heard on this phone". The five moods are translated ("Fröhlich"); any other word is shown as it is. All texts in English
    and German.

### Changes to shipped modules (delta)

- **`tags`:** the two writes; `fillable_items()` adds `Subgenre` and `Mood`. **Top categories:** "EDM", "Hip-Hop",
  "Rap/Hip Hop", "Folk", "Country", "Soul", "Funk" join the list, and the names of the categories in German and
  Russian ("Elektronisch", "Рок"): the gap SPEC-tags-bar left for this module. How many of the owner's songs that
  turns from met to missing is counted and told before it is built.
- **`library`:** the write's check reads both fields back.
- **`identify`:** also runs for a song that misses only its genre (3).
- **`models`:** several groups of files, each with its source, consent and state. "Never download without consent" stays.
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
2. **The mel bands in Rust** against Essentia's: over the same songs the same main genre and main mood for at least 99 %.
3. **Symfonium:** one file of each format with three genres and two moods, read there by the owner.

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

Editing genre or mood by hand; more moods than five; the artist's genre where the model is unsure (it looked better there,
on 28 songs); genres for Opus by listening; genre as a filter in the app.

## Open: decision 1, where the models come from

The authors' server answered about one request in four on 2026-12-08, so the app cannot load from it.

- **(a, recommended) A public repository of the owner's**, for the model files alone, with the authors' names and the
  licence: one place, pinned, not dependent on strangers. This project's own repository is private, its releases cannot be
  loaded without a login. It is public under the owner's name, so it is only made after a yes to exactly that. Before it, the
  LICENSE file beside the models is read (a project that ships them says it names CC BY-NC-ND 4.0; unchanged files may be
  passed on under both, the converted MAEST only under NC-SA, which its authors' page names).
- **(b) Where they are now:** EffNet and MAEST at fixed commits in two strangers' repositories on Hugging Face, the moods in a
  stranger's GitHub release of 2026-11-30. Nothing to set up; when one goes, new installs get no genre or no mood.
