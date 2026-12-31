# Spec: identify — which recording and which release a song is

Status: approved by the owner on 2026-12-06 ("identify: alles a": decisions 1 to 5, option a).
Built; checked on the Pixel 6 on 2026-12-07 and 2026-12-08 (`tasks/todo.md`).
Since release 10 the release also gives the album artist and the disc number (`SPEC-more-tags.md` 3 to 5).
Intent: `docs/intent/cover.md` (confirmed by the owner on 2026-12-05): its parts "Recognising
the song", "Which release" and "Basic tags" are this module's; the rest is `SPEC-cover.md`'s.
Release 3, together with `cover` (owner, 2026-12-06: two specs, the module ids of
`CAPABILITY-MAP.md` kept).

Module `identify` from `CAPABILITY-MAP.md`. Depends on `audio` (the fingerprint decodes the
song) and `tags` (reading and writing the basic tags). `cover` uses it. As for the lyrics, the
decisions are pure Rust, the HTTP requests are Kotlin (`HttpURLConnection`, SPEC-lyrics
decision 2), and the work runs in `pipeline`'s job.

## Objective

For a song the job hands over, find the MusicBrainz recording it is and the release it belongs
to, by a text search from its tags or its file name, and, when the owner gave an AcoustID key,
by its fingerprint. With that, fill the basic tags that are empty (title, artist, album, year,
track number) and give `cover` the release whose picture to fetch. A song that cannot be
recognised with confidence is left as it is: a wrong match would write wrong tags and a wrong
cover, which the intent's success line rules out ("no song has a wrong one").

### What the outside services say (read on 2026-12-06)

- **MusicBrainz** (<https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting>): every request
  carries a User-Agent "with enough information … to contact the application maintainers",
  form `Application name/<version> ( contact-url )`; on average 1 request per second per source
  IP, a refusal is HTTP 503. No key. Core data CC0 (`docs/evaluation.md`).
- **MusicBrainz search** (<https://musicbrainz.org/doc/MusicBrainz_API/Search>): recording
  fields `recording`, `artist`, `release`, `dur` (milliseconds), `tnum`, `primarytype`,
  `secondarytype`, `status`; results carry their releases with the release group's primary type
  (`Album`, `Single`, `EP`, …) and secondary types (`Compilation`, …); a score per result, how
  it is computed is not documented. Limit 1–100, default 25.
- **AcoustID** (<https://acoustid.org/webservice>): every request needs the application's key
  (`client`, or the header `Acoustid-App-Key`); a user's key (`user`, or `Acoustid-User-Key`):
  "Lookups may include one, and from **1 January 2027** they require one." Without it a lookup is
  refused with error 21, `user_key_required`. At most 3 requests per second per user; HTTP 429,
  error 14, when exceeded. "Free for non-commercial use only" and "free to use in open source
  applications". `meta=recordings releasegroups releases` returns recordings with their release
  groups and releases. An app can ask for a user key with `/v2/user/request_link` (returns a key
  and a link the user opens to approve) and poll `/v2/user/link_status` (pending, approved,
  declined, expired, revoked).
  Read again on 2026-12-06 for identify-7: `request_link` answers
  `{"status":"ok","user":{"apikey":…,"link":{"code":…,"url":…,"expires":…}}}` ("Store the key
  straight away"); `link_status` takes the key as `user` or `Acoustid-User-Key` and answers
  `{"status":"ok","key":{"state":…,"expires":…}}`, the states pending, approved, declined,
  expired, revoked and unknown ("No such key"). Both keys may go as headers
  (`Acoustid-App-Key`, `Acoustid-User-Key`; "the header is used" when both are given); GET and
  POST are both accepted. The page shows no error body and does not mention `Retry-After`; the
  client reads the code from `error.code` (the form AcoustID's answers have had) and waits 5 s
  on a 429 without `Retry-After`. Both are checked against a real answer once the app's key
  exists (identify-1).
  Read again on 2026-12-06 for app-shell-38: `link_status` "works with any user key, not only
  linked ones. A key the user copied from this website is always `approved`, or `unknown` once
  they have replaced it"; the key is "shown on their API key page" (`acoustid.org/api-key`); the
  link stops working at `expires`. Asked the same day with a made-up user key: `link_status`
  answers `unknown`, a lookup HTTP 400 with error 6, "invalid user API key".
- **Chromaprint in Rust:** `rusty-chromaprint` 0.3.0 of 2024-10-26, "an in-progress port of
  chromaprint"; it claims no compatibility with the C library's fingerprints, it is under MIT
  as declared in its `Cargo.toml`, without a licence file (ADR 0003) (<https://docs.rs/crate/rusty-chromaprint/latest>,
  <https://github.com/darksv/rusty-chromaprint>). The C library is LGPL 2.1 and would need a C
  build in the NDK and an `unsafe` boundary (`docs/evaluation.md`). Hence the spike identify-1.

### What it provides

```rust
// Pure, tested in Rust, exported through UniFFI.
pub struct SongClues { title: Option<String>, artist: Option<String>, album: Option<String>,
                       duration_ms: Option<u64>, file_name: String }
pub fn search_query(clues: &SongClues) -> Option<String>;          // None: nothing to search by
pub fn identify_by_text(clues: &SongClues, search_body: &str) -> Result<Choice, IdentifyError>;
// inside: parse_recordings (MusicBrainz), parse_acoustid (AcoustID, identify-9), choose
pub enum Choice { Match { identity: Identity }, Unsure { reason: String }, NotFound }
pub struct Identity { recording_id: String, title: String, artist: String,
                      release: Option<Release>, via: Via,
                      other_groups: Vec<OtherGroup>,    // up to 5, compilations first (SPEC-cover 5)
                      cover_releases: Vec<CoverRelease> }   // up to 3 (rule 3)
pub struct CoverRelease { id: String, group_id: String, title: String, year: Option<u16>,
                          same_album: bool, compilation: bool }
pub struct Release { id: String, group_id: String, title: String, year: Option<u16>,
                     track_number: Option<u32> }
pub enum Via { Text, Fingerprint, Both }
pub fn fill_empty(details: &SongDetails, identity: &Identity) -> BasicTags;  // only empty fields
pub fn fingerprint(fd: i32) -> Result<String, IdentifyError>;   // compressed, as fpcalc prints it
pub fn identify_by_fingerprint(clues: &SongClues, acoustid_body: &str,
                               search_body: Option<String>) -> Result<Choice, IdentifyError>;
```

```kotlin
// The shapes; the exact signatures are in the code.
class MusicBrainzClient { fun search(clues, heard): SearchResult }
class AcoustIdClient { fun lookup(fingerprint, durationSeconds, userKey): AcoustIdResult }
class Identifier { fun identify(song, stamp, details, fingerprint): Identified }
```

### Rules (tested)

1. **What is searched by:** title and artist from the tags; when either is empty, the file name
   split at its first ` - ` (or an en or em dash) into artist and title (the file name without its extension and
   without a leading track number such as `03 ` or `03. `). With neither, no text search. The
   album tag, when present, ranks the answer (`release:` as an optional clause, as the tag says it
   and without its addition, rule 3), and the duration (`dur:` ±3 s) narrows it when
   the file has one. A file name alone is never written as a tag: only a match is.
   (Changed on 2026-12-08, cover-5; until then the album was required. Asked that day: "Blinding
   Lights - Single", "After Hours (Deluxe)" and "Abbey Road (Remastered)" gave no recording at all,
   so such a song was not recognised without its sound. As an optional clause the same searches give
   9 to 24 recordings, those on the album the tag names first, also for "Bleach (Deluxe)" among 63
   recordings, of which one answer holds 25.)
2. **When a recording counts as the song** (`choose`, all must hold):
   - its title equals the clue's title, compared normalised: lower case, `&` as `and`,
     punctuation and runs of spaces removed, a trailing `(feat. …)`, `[feat. …]`, `ft.`, `feat.`
     part dropped on both sides; a bracketed version (`(Radio Edit)`, `(Live)`, `(Remix)`) is
     part of the title and must match;
   - one of its credited artists, or the whole credit, equals the clue's artist (or its first
     name before `,`, `&`, `feat.`, `x`), normalised the same way;
   - its length is within 3 s of the file's duration, when both are known; a recording without
     a length passes only when the album also matches (3).
   MusicBrainz holds many recordings of one song that pass alike (the studio take split across
   compilations, live takes of the same length): all that pass are kept together, and the
   release decides (3); the recording is the one the chosen release carries. None that passes:
   `NotFound`; but when a recording would pass once a bracketed version is dropped from its title
   (the tag says "Song", MusicBrainz only "Song (Radio Edit)"), `Unsure`.
   (Refined on 2026-12-06 over the saved answers of identify-2: "the closest length" picked a
   live take of "Bohemian Rhapsody" as readily as the studio one.)
3. **Which release** (intent, "Which release"): among the releases of all recordings that
   passed (`status` Official first; others only when no official one exists). A release is
   *the artist's own* when its artist credit shares an artist with the recording's;
   a release credited to someone else ("Various Artists") is a compilation whatever its type
   says (MusicBrainz marks not every sampler as one: "Do They Know It's Christmas?" found a
   Christmas sampler typed plain `Album`).
   - when the song has an album tag, the release whose title equals it (normalised as above);
     several: the earliest; none: **no release** (as below): the year, the track number and the cover
     of another album do not belong to the album the tag names (review of release 3, finding 8;
     owner, 2026-12-08. Until release 3: as if there were no album tag). The cover comes all the
     same (owner, later on 2026-12-08: "alle sollen ein Cover bekommen"), from the cover releases
     below;
   - without an album tag, the earliest of the artist's own releases whose release group is an `Album` with no
     secondary type (not `Compilation`, `Soundtrack`, `Live`, `Remix`, `DJ-mix`,
     `Mixtape/Street`);
   - else the earliest of the artist's own `EP`s, then `Single`s;
   - else (only compilations, soundtracks, live albums and the like) **no release**: the match
     gives title and artist, but no album, year, track number or cover, so that a sampler's
     name and picture never reach the song (the saved answers for "Ghostbusters" at 3:59 held
     only samplers).
   **Cover releases** (cover-5, 2026-12-08): a match names up to three releases
   `cover` may take a picture from, each of another release group, in this order:
   1. the earliest whose title is the album tag's once the additions of both are dropped: the same
      album under another name (`same_album`). An addition is a last part in brackets or after a
      dash that is "Single" or "EP", or has one of the words deluxe, edition, remaster, remastered,
      expanded, anniversary, reissue, bonus, explicit. "(Live)", "(Volume 2)" and "(Taylor's
      Version)" are none: they name another album;
   2. the one that would be chosen without an album tag;
   3. the earliest of the artist's own of any type (live, soundtrack, best of), else the earliest
      of all, a sampler.
   They give a picture only, never an album, a year or a track number. A match with a release names
   them too, for when the archive has no picture of it (cover-6, 2026-12-08): the chosen release's
   group is left out, and its title stands for the album tag in 1.
   "Earliest" compares the year (a release without a date comes last), then the date, a date
   with only a year or a month counting as the end of it (so "1975-11-21" comes before "1975");
   then MusicBrainz's order. The track number is the position on the medium, which is right
   for vinyl too ("B4" on the 1975 vinyl of "A Night at the Opera" is position 11).
4. **The fingerprint** (only with the owner's AcoustID key, decision 2): Chromaprint over the
   first 120 s, sent with the duration. A recording from AcoustID counts when its score is at
   least 0.9 (decision 3) and its length is within 3 s of the file's. Title and artist are then
   not required to match the tags (that is what a fingerprint is for); the release is chosen as
   in 3. When the text search also finds a match and AcoustID's recording is among those that
   passed it: `Both`. When it is not: `Unsure`; nothing is written, and the song view says so.
   Refined on 2026-12-06 over AcoustID's saved answers (identify-9): the lookup asks
   `meta=recordings sources releasegroups releases tracks` (without `tracks` a release has no medium
   and no position, so no track number); every recording of every result of at least 0.9
   counts, each once, and a recording or a file without a length does not count. AcoustID gives
   no release status, so every release it names counts as official in 3. `Both` chooses the
   release among the text search's passing recordings that were heard, from MusicBrainz's
   answer (which has the status); `Fingerprint` (the text search found none that passes, or
   there was none) from AcoustID's.
   Refined on 2026-12-08 (identify-11), found on the phone: AcoustID links a sound to every
   recording a file was ever reported as, also by a single file with wrong tags, and rule 3 then
   preferred whichever had the earlier album. A song without tags got another song's title, album
   and cover: 1568 files had reported the right recording, one the wrong. So the lookup also asks
   for `sources` (how many files were reported as a recording; missing: one), and for `Fingerprint`
   only the title with the most reports counts (normalised, added up over its recordings and
   over the results), and of its recordings those by the artist with the most reports (an artist's
   recordings added up; review of release 3, finding 6: one much-reported recording of another
   artist outweighed five of the right one). Two titles, or two artists, that lead alike:
   `Unsure`, unless the two artists are always named together. Over 200 songs of the owner's archive with known
   recordings, asked without their tags, 193 were recognised; the old rule took 7 of them for
   another song, the new one none.
5. **Order:** with a key, the fingerprint first and the text search second (to confirm, or as
   the fallback when AcoustID knows nothing); without a key, the text search only. One
   MusicBrainz search per song and run (`limit=25`; its answer holds each release with its
   release group, its artist credit and the song's track on it, so no release lookup is
   needed); at most one AcoustID lookup.
6. **Basic tags** (intent: "only fill empty ones for this version"): `fill_empty` gives title,
   artist, album, year (the chosen release's year) and track number (the track's position on
   the chosen release's medium: `track-offset` plus one, not the printed number, which reads
   `B4` on vinyl); without a release (3) only title and artist for each that is empty in the file, nothing for a field that
   has any value. A value that is no number or no date (a record's "A1", "02.05.1999") is a
   value: the bar shows the item as missing, the app leaves it alone (`empty_basic_fields` says
   which fields a write would fill; review of release 3, finding 3: the check after the write
   missed the number and the song got nothing). In ID3v2.3 such a year stops every write into
   the file (SPEC-tags, "A frame lofty cannot parse"). Written by `library` in one write per song, together with `cover`'s picture
   when there is one (SPEC-cover, "One write per song").
7. **Pacing:** MusicBrainz at most one request per second for the whole process (only the job
   asks it; the pacer is the process's); a 503 is asked again up to five times, after 5,
   10, 20, 40 and 60 s, and not before its `Retry-After`; only when the sixth answer is a 503 too (or a
   `Retry-After` does not fit into the 135 s) is MusicBrainz "not answering": the song's part that
   needs it stays due and its door is closed (not asked again for 10 minutes, then one probe; a new run
   probes at once: SPEC-pipeline, "A service that does not answer"; from 2026-12-16, until then the run stopped handing over songs, `NOT_READY`). The waits are 135 s together, so a song begun at
   the last moment (5 minutes, `WorkBudget`) still fits into JobScheduler's 10 minutes. (Owner,
   2026-12-08; before, one wait of 5 s: at the phone check 80 songs ended 37 runs.) AcoustID at most 2 requests per
   second; a 429 waits for `Retry-After` once, then the same. A request that will never be taken
   is not asked again: an AcoustID error of its own with a 4xx (an invalid fingerprint) leaves the
   text search, a 400, 413, 414 or 431 from MusicBrainz leaves the sound, else "not found"
   (review of release 3, finding 2). The User-Agent is LRCLIB's
   (`Tiggidy-Taggidy/<version> (https://github.com/niklastshiang/tiggidy-taggidy)`).
   An answer of MusicBrainz or AcoustID of more than 16 MB is not read into memory (since 2026-12-31, identify-24): it counts
   as a 413, which speaks for this one query and closes no door; a refusal that long keeps its status and `Retry-After`.
8. **Memory:** per song and stamp, in `QueueDatabase` (version 11, a table `identity`): the
   `Identity` found, or "not found" with its date and number of misses, or "unsure". Not found:
   asked again after 7 days, then 30, then not any more, unless the owner taps Retry or the
   AcoustID key is entered or changed (a new chance for every song not found). Who can change a
   song's stamp: the app's own writes (lyrics, tags, cover, undo; the memory moves with the
   stamp `WriteOutcome.after` names, it does not start over), another app, the user (it starts
   over). A test shows that the app's own write of the basic tags does not make the song be
   identified again.
   The update to release 4 (`QueueDatabase` version 14) forgets once what rules 1 and 3 now answer
   differently: every "not found", every match without a release or
   whose cover was not found, and `cover`'s "no cover found".
   Those songs are due in the next run, not after 7 or 30 days.
   Every write of the app moves the memory: the job's, the alignment service's, the owner's on
   leaving, and an undo (pipeline-20, 2026-12-07, found on the phone: the undo and the service
   left it behind. A song whose wrong cover was just taken back read "not recognised" and had no
   archive covers to swipe to, and an aligned song would have been searched again).
9. **Errors:** a network failure or an answer that does not parse is "no answer now"
   (SPEC-pipeline, "A service that does not answer"; before 2026-12-16 it ended the run, `NOT_READY`),
   nothing is remembered; a song whose audio cannot be decoded for the
   fingerprint, or is too short for one (under about 3 s), is searched by text only.

### Changes to shipped modules (delta)

- **`tags`:** `write_basic_tags(fd, BasicTags)` writes title, artist, album, year and track
  number into the primary tag (ID3v2.4 for MP3, Vorbis comments, MP4 atoms), never over a field
  that has a value, and leaves every other field and picture as it is (SPEC-tags' rules on
  unknown fields hold). SPEC-tags' "Ask first: … basic tags" is answered by the intent.
  `fillable_items()` adds `Title`, `Artist`, `Album`, `Year` and `TrackNumber`.
- **`pipeline`:** after the lyrics step of a song (before it when the title or the artist is
  missing: SPEC-pipeline, pipeline-21), the job calls `Identifier` when the song
  misses a basic tag or `cover` needs a release (SPEC-cover); the memory of rule 8 sits next to
  the lyrics memory; Retry clears both. As for the lyrics (SPEC-pipeline, "For app-shell"), a
  basic tag is filled only while its item is on the bar; with lyrics off the bar the basic tags
  and the cover are still worked on, without a lookup, and a song with none of the job's items on
  the bar is not opened (pipeline-15, 2026-12-06).
  **Which done songs are worked on again** (pipeline-19, 2026-12-07; SPEC-library, "A done song with
  more to do"): those whose row in the index, with the memories for its stamp, shows work that is
  due: the cover is on the bar and nothing is remembered of it, or none was found and its 30 days
  are over (SPEC-cover 4); or a basic tag on the bar is empty and the song was never searched,
  or not found and its 7 or 30 days are over (rule 8). Who makes a song due: an update from a
  release without `identify` and `cover`, an item put on the bar, the days passing, the AcoustID
  key (rule 8), a file changed from outside. Not the app's own write: the memories go along with
  the stamp, and the index reads the file again (tested). A song taken back may be queued again,
  but the job leaves it alone as before (SPEC-undo 9).
- **`audio`:** `decode_head(reader, hint, seconds)`, `decode_source` that stops once the first
  `seconds` are read (identify-9: the fingerprint needs 120 s, not the whole song); the duration
  AcoustID is asked with is the file's, from its tags' properties.
- **`library`:** the write check reads the five fields back and compares them, as it does the
  lyrics lines; nothing else changes (copy, check, undo step: SPEC-library, SPEC-undo).
- **`app-shell`:** Settings, a section "AcoustID" (decision 2; since release 9 a tile with its page); the song view names how a song
  was recognised ("Recognised by its tags", "… by its sound", "… by both") or that it was not,
  or that the two disagreed.
  The view (app-shell-39, drawing `release3/Song.dc.html`): a card between the bar and the
  lyrics, one line per fact, read from this memory and `cover`'s for the file as it is. Found:
  "Recognised by its tags / its sound / its sound and its tags" over "MusicBrainz: <title> ·
  <artist> · <album> (<year>)" ("AcoustID: …" for the sound alone, with "The title tag said
  “…”" when the tag said something else). Not found: "Not recognised", Retry asks again.
  Unsure: "Not recognised for sure", with the reason (sound and tags name different songs; a
  match only without the version in brackets; or none named, when the sound is known under
  several titles); nothing was written. A song not asked about
  yet has no card.
  The section (app-shell-38, drawings `docs/drawings/release3/Settings.dc.html` and
  `AcoustId.dc.html`), only in a build with the app's key. Its states, kept in the app's private
  preferences: not connected; waiting (after "Connect AcoustID": `request_link`, the key kept at
  once as pending, the link opened in the browser); connected; not connected with a reason (the
  link expired or was declined, or AcoustID no longer accepts the key). While waiting, the app
  asks `link_status` when the settings come to the front and every 3 s while they are shown:
  `approved` makes the pending key the owner's key, `pending` or no answer waits, anything else
  ends the wait with its reason; "Cancel" forgets the pending key. "Paste a key" asks
  `link_status` for the pasted key: only `approved` keeps it; otherwise the dialog says
  AcoustID does not accept it (or could not be reached) and nothing is kept. A key that becomes
  the owner's gives every song not found a new chance (rule 8), and the section says how many
  songs that is until the settings are left. "Remove key" forgets the key; songs are searched
  by text again. The key is never logged; the section shows its last three characters. A
  lookup refused with error 6 (the key no longer accepted) is searched by text only, as error
  21, and the section shows "not connected" with that reason. Who changes the key: the owner in
  the section, and the job on error 6.
  Since 2026-12-31 (app-shell-300 and 301): a phone without a browser stays on the page, which goes on waiting; a screen reader
  says by itself (politely) when the section comes to another outcome: why it is not connected, that AcoustID could not be
  reached, that a pasted key is refused, "Connected" (once, not for the tick as well); and the keyboard is asked for a
  password's field for the pasted key, so that it neither learns nor corrects it (the key stays readable on the screen).
  Found on the Pixel 6 the same day (app-shell-293): to Android the field is none that is filled in or saved by another app
  (`ContentDataType.None`), so a password manager neither offers itself nor asks to save the key, whether it is saved or cancelled.
  Saving, by the button or by the keyboard's own key, puts the keyboard away, so that the answer and both buttons are seen; an empty
  field saves nothing.

## Tech Stack

Rust: `serde_json` (already there) for both answers; the fingerprint with
`rusty-chromaprint` 0.3.0 (identify-1, decision 1). `audio`'s
decoder feeds it. Kotlin: `HttpURLConnection`, as `LrclibHttp`. No other new dependency.

## Project Structure

```
core/src/identify/            mod, text, answer, choose, fingerprint, memory
app/src/main/…/identify/      MusicBrainzClient, AcoustIdClient, AcoustIdLinker, AcoustIdWiring,
                              ServiceHttp, Identifier, IdentityMemory, Pacer
```

## Testing Strategy

- **Rust:** table-driven tests of `choose` over real answers saved from MusicBrainz and AcoustID
  for a dozen songs of different kinds (a single also on a sampler, a live and a studio
  recording of one title, a remaster, a song with `feat.` in the title, one only on
  compilations, two recordings of equal length), plus the normalising rules one by one;
  `fill_empty` for every field filled and empty; parsing of broken answers.
- **Kotlin (Robolectric):** the clients with a fake connection (query encoding, User-Agent,
  pacing, 503, 429, error 21); `Identifier` with fakes; the memory and its stamp rules,
  including the app's own write.
- **Spike identify-1** (before any fingerprint code): `rusty-chromaprint` against `fpcalc` over
  20 of the owner's files (MP3, FLAC, M4A, Opus); counts as compatible when AcoustID returns the
  same top recording for both fingerprints for at least 19 of 20. Its licence read from the
  crate's sources. Result in `spikes/chromaprint/RESULTS.md`.
- **Over real files** (CLAUDE.md, "Files from elsewhere"): before the release, `choose` over the
  owner's local music outside the phone (tags and durations exported, MusicBrainz asked at one
  request per second); every match checked by hand on a sample of 50, the share of songs
  recognised and the wrong ones recorded here.

## Boundaries

- **Always:** fill only empty fields; leave a song alone when unsure; one MusicBrainz request
  per second; the owner's AcoustID key only in the app's private settings, never logged, never
  in a crash report.
- **Ask first:** changing a field that has a value (intent: later, with rules of its own);
  writing MusicBrainz ids into the files; any other source of tags.
- **Never:** guess a tag from the file name alone; send anything but the search fields, the
  fingerprint, the duration and the two AcoustID keys to the services (and, on "Connect AcoustID",
  the app's name with the phone's model); ship a user key with the app.

## Success Criteria

1. The rules pass their tests; `scripts/check.sh task` green, coverage as `CONSTRAINTS.md` says.
2. Over the owner's local music: no wrong match in the sample of 50 checked by hand; the share
   recognised by text alone recorded.
3. On the Pixel 6: a new download without album or year gets both, without a tap, and its other
   tags stay byte for byte; "Take back change" restores the file.
4. With an AcoustID key: a song with wrong title tags is recognised by its sound (Pixel 6).
5. The app's sockets go only to the hosts the code names (lrclib.net, Hugging Face's CDN,
   musicbrainz.org, coverartarchive.org and archive.org, api.acoustid.org).

## Out of Scope (Deferred)

Correcting filled tags (typing errors included); album artist, disc number, genre from
MusicBrainz (`genre-mood`); MusicBrainz ids in the files; submitting fingerprints to AcoustID.

## Decisions (owner, 2026-12-06: "identify: alles a")

1. **Fingerprint library:** spike identify-1 first; `rusty-chromaprint` if it passes, else the
   fingerprint waits for a later release and release 3 recognises by text only. Not chosen: the
   C library with its NDK build and an `unsafe` exception, without a spike.
2. **The owner's AcoustID key:** "Connect AcoustID" in the settings (`request_link`, the link
   opened in the browser, approved by the owner while signed in, the key kept), and a field to
   paste a key as well. The app's own application key is registered once by the owner on
   acoustid.org and goes into `~/.gradle/gradle.properties` as a secret (CLAUDE.md); a build
   without it hides the AcoustID section. Not chosen: the field only.
3. **AcoustID score:** at least 0.9 and the length within 3 s. Not chosen: 0.8.
4. **A recording with no length at MusicBrainz:** counts only when the album matches too
   (rule 2). Not chosen: never.
5. **Year:** the chosen release's year. Not chosen: the release group's first release date.

**As built (identify-17, 2026-12-17).** `Identity` has two more fields kept in the remembered JSON: `own_album` (the release the song is on when it is on none that carries the file's album name) and `editions` (year, track number and "later disc" of the other releases of the same album title in the answer, at most 20). `later_disc` is read from the medium's `position` in both the search and the AcoustID answer. `Choice::Match` holds the identity boxed. The rule is `differing` in `core/src/identify/differs.rs`; the fixtures are real answers for two free-licensed songs (`mb_search_differs_*.json`, fetched 2026-12-17). Old rows read without the new keys.
