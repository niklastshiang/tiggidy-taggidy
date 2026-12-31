# Spec: cover — every song a good, right cover

Status: approved by the owner on 2026-12-06 ("cover 1a, 2c, 3b, 4b, 5b"). Built; checked
on the Pixel 6 on 2026-12-07 and 2026-12-08 (`tasks/todo.md`).
Decisions 3, 4 and 5 differ from the recommendation; the rules below follow the owner's choice.
Intent: `docs/intent/cover.md` (confirmed by the owner on 2026-12-05); sources:
`docs/cover-sources.md` (decided by the owner on 2026-12-05). Release 3, together with
`identify` (`SPEC-identify.md`), which finds the release whose picture this module fetches.

Module `cover` from `CAPABILITY-MAP.md`. Depends on `identify`. The decisions (is a picture
good, better, the same, too large; what to do with a song) are pure Rust; fetching, decoding,
shrinking and the swipe are Kotlin, because Android decodes and encodes pictures
(`BitmapFactory`, `Bitmap.compress`) without a new dependency.

## Objective

Without a tap, in the background, as the lyrics: a song without a cover gets one; a cover that is
too small or not square is replaced by a better one; the songs of one album share one cover; a
cover from another release (a sampler's instead of the album's) is recognised and replaced by
the right one; a cover over the size the owner chose is made smaller when they turned that on
(since release 10, `SPEC-cover-steps.md` 6), the picture staying the same. In the
song view the owner swipes through the candidates and keeps another, from the Cover Art Archive,
from a file, or found on COV. Every change is one write with an undo step (SPEC-undo).

### What the source says (read on 2026-12-06)

The Cover Art Archive (<https://musicbrainz.org/doc/Cover_Art_Archive/API>): `/release/<mbid>/`
lists a release's images as JSON (types, `front`, `approved`, thumbnails `250`, `500`, `1200`),
`/release/<mbid>/front-1200` and `/release-group/<mbid>/front-1200` redirect (307) to the picture
on archive.org; a thumbnail redirect "may resolve to a 404 if the thumbnail does not exist" (the
Internet Archive has a backlog). "There are currently no rate limiting rules in place", yet the
endpoints document a 503 for exceeding one. No key. No licence on the images, no rule against
embedding them (`docs/cover-sources.md`). COV (covers.musichoarders.xyz) may only be opened for
the user to pick by hand, with visible text naming it (`docs/cover-sources.md`).

### What it provides

```rust
// Pure, tested in Rust, exported through UniFFI.
pub struct Picture { width: u32, height: u32, bytes: u64 }
pub fn is_good(p: &Picture, min_side: u32) -> bool;           // the bar's rule (SPEC-tags-bar)
pub fn is_better(new: &Picture, old: &Picture) -> bool;       // rule 2
pub fn is_too_large(p: &Picture, max_side: Option<u32>) -> bool; // rule 6: over the owner's limit
pub fn picture_hash(grey_9x8: Vec<u8>) -> Option<u64>;             // a difference hash, rule 5
pub fn same_picture(a: u64, b: u64) -> bool;                  // Hamming distance ≤ 10
pub fn parse_listing(json: &str) -> Result<Vec<ArchiveImage>, CoverError>;
pub fn plan(facts: &CoverFacts) -> CoverStep;
pub enum CoverStep { Keep, Shrink, TakeFromAlbum { from: String }, Fetch { group_id: String,
                     release_id: String }, Compare { group_id: String },
                     UseFetched, WrongStays { was: String },
                     ReplaceWrong { group_id: String, release_id: String, was: String },
                     NothingToDo { reason: String } }
```

```kotlin
// The shapes; the exact signatures are in the code.
interface CoverArchive { fun front(groupId, releaseId): FrontResult; fun small(groupId): FrontResult; … }
object Pictures { facts, hash, shrink }
class Coverer { fun work(uri, stamp, current, identity, album): CoverResult }
class CoverCandidates { fun load(uri, stamp, inFile) }                   // for the swipe
```

### Rules (tested)

1. **A good cover** is what the bar already calls met (SPEC-tags-bar, SPEC-app-shell): a front
   cover whose sides differ by at most 2 % and whose shorter side is at least the owner's step
   in the settings (500, 800 or 1000 px, `SPEC-cover-steps.md`).
2. **Better** (intent: "a longer shorter side; square beats not square"): a square picture
   beats one that is not; between two that are both square, or both not, the longer shorter side
   wins; equal is not better.
3. **When a song's cover is changed** (decision 1): a song without a cover gets one; a song
   whose cover is not good gets one when the new one is better; a good cover is never replaced
   for its size. It is replaced when it is wrong (5), and shrunk when it is too large (6).
4. **Where a new cover comes from, in this order:**
   - **The album's other songs, without the network** (intent: "when one of them already has a
     good cover, the others take it from that song"): the songs in the app's index with the same
     album and the same album artist (else artist), compared normalised as in SPEC-identify
     rule 2, the album not empty; and when both songs were recognised by `identify`, their
     release groups must be the same too (decision 2: tags, confirmed by the release when
     known; the release group, not the release, because one album has a release per country
     and format). A song recognised as another release group of the same album name (a deluxe
     edition is often one) is therefore not one of the album's songs. Their good covers count when they are
     all the same picture (same SHA-256 of the picture's bytes); when they differ, the album's
     songs do not decide and the archive does.
   - **The Cover Art Archive**, for the release `identify` chose: `front-1200` of its release
     group (the picture the archive takes as the album's front, so every song of the album gets
     the same one whichever country's release it was matched to); without one, `front-1200` of
     the release. When the 1200
     thumbnail answers 404, the original, if it is at most
     10 MB, made smaller by rule 6. (Refined on 2026-12-06, identify-2: one album is many
     releases, one per country and format, which the release's own picture would split.)
   - **For a song `identify` matched without a release** (only samplers, or an album tag no release
     has), the archive's front of its cover releases (SPEC-identify 3), the first that has one
     (cover-5; owner, 2026-12-08: "alle sollen ein Cover bekommen"; the order confirmed the same
     day). The same album under another name ("Album (Deluxe)", "Song - Single") counts as the
     song's release for rule 3. Any other is a **stand-in**: only a song without a cover gets it, for
     a small cover that is there may be the right one, and the song view says where it is from. A
     stand-in is no cover of the album: the album's other songs take it only when they have no
     cover at all and no song of the album has a good one of its own; it is a stand-in there too.
     Rule 5 compares nothing for such a song: there is no right cover to compare with.
   - **For a song with a release the archive has no front for**, the same cover releases, by the same
     rules (cover-6; owner, 2026-12-08: as many songs as possible shall have a cover). Asked that
     day for 80 release groups of real albums, the archive had no front for 6.
   - Nothing found: the song is remembered as "no cover found"; asked again after 30 days, then
     not any more, unless the owner taps Retry.
   After a song's cover is written, the other songs of its album that miss a good cover are
   worked on in the same run (their picture comes from that song), when the cover written is
   good itself; one that is not is no cover they could take (review of release 3, finding 4: 20
   songs of one album took 210 passes).
5. **A wrong cover** (intent: "a cover from another release than the song's … is recognised,
   and the right one is offered"; decision 3: replaced by itself): when `identify` has a match
   with a release (`Text`, `Fingerprint` or `Both`, never `Unsure`) and the song has a
   cover, the cover's difference hash (a 9 × 8 grey version of the picture, each value the mean
   of the pixels it stands for, 64 bits) is
   compared with that of the chosen release group's `front-250`. The same picture (`same_picture`):
   right. Not the same: the `front-250` of up to five other release groups of the recording are
   compared, compilations first (as built, all of them are fetched with the first one). The same as one of them: the cover is **from another release**,
   and the job replaces it with the chosen release's cover (as built always
   from the archive, not from the album's other songs), in the song's write of that run, with its undo step. The song view then
   says "Cover replaced: it was the one of <release title> (<year>)"; the old cover is the
   "before the app" candidate of the swipe (9). When the chosen release has no cover at the
   archive, the wrong one stays and the song view says "Cover from <release title> (<year>)".
   The same as none of them: an unknown picture (a fan's, a store's, a deluxe edition's); it is
   left alone unless rule 3 replaces it for its size. A cover the owner kept by the swipe (13) is
   never replaced by this rule.
   Measured on 2026-12-07 over 61 fronts of the archive (the release groups of the saved answers:
   albums and the samplers they are compared with): a front's 250 px thumbnail is at most 7 bits
   from its 500 and 1200 px ones, its original, the original shrunk by rule 6 and copies
   recompressed at quality 50 and 80; two different pictures are at least 11 apart (1829 pairs;
   the closest two are a name and a logo on a dark ground), an album and the samplers it is
   compared with at least 20. Before, when the grey version was made by `Bitmap.scale`, 28 of
   the 61 were not recognised between 250 and 1200 px.
6. **Too large, since release 10** (owner, 2026-12-28, `SPEC-cover-steps.md` 6 to 8): made smaller only while the owner's
   switch is on (off at first), to 1200, 1500 or 2000 px on the longer side, JPEG at quality 90, no limit of bytes; the picture's
   type and description stay; a cover that is too large and wrong (5) is replaced, not shrunk. **Until release 9** (intent: "several thousand pixels, several MB … to about 1200 px and under
   about 1 MB"; decision 4: everything over the target): a cover whose longer side is over
   1200 px or whose bytes are over 1 MB is made smaller: scaled to 1200 px on its longer side
   when it is longer (the sides' ratio kept), encoded as JPEG at quality 90, and if still over
   1 MB at 85, 80, 75; a picture that is not under 1 MB even at 75 is left as it is.
   The picture's type and description stay. A cover the app fetches or the owner picks from a
   file is shrunk by the same rule before it is written. This rewrites every song whose cover
   is over the target once (a write and an undo step each); a cover of 1200 px or less is only
   re-encoded when it is over 1 MB. A cover that is too large and wrong (5) is replaced, not
   shrunk.
7. **Writing:** the chosen picture (type `CoverFront`, else the first, SPEC-tags-bar) is
   replaced, or a `CoverFront` is added when there is none; every other picture stays (back
   cover, artist photo; several covers in one file are a later item in `tasks/todo.md`).
   Without a `CoverFront`, the first picture is replaced only when it has no type (`Other`, as
   every MP4 picture); a first picture of another type (a back cover alone) stays and a
   `CoverFront` is added, which the bar then reads. The replaced picture keeps its type and
   description. MIME
   type from the bytes (JPEG or PNG; anything else, such as WebP or GIF, is made a JPEG first as
   in rule 6, and not written when that fails). A back cover alone is not the song's cover for
   rules 3 to 6 either, nor one the album's other songs take (review of release 3, findings 1
   and 5). The write check reads the
   chosen picture back and compares its SHA-256.
8. **One write per song:** what the job found for a song in one run (synced lyrics from LRCLIB,
   the basic tags from `identify`, the cover, the BPM) is one `library.write`, so one undo step; an
   alignment later is its own write, as today. What a service did not answer for in this run (2026-12-16)
   is a second write of the same song in a later run, with its own undo step (SPEC-pipeline, "One write,
   then a second"): "one write" is the run's, not the song's for ever.
9. **The cover before the app:** before the app's first change of a song's cover, the picture
   the song had (if any) is kept in `filesDir/covers/before/`, by URI. It is the "before the app"
   candidate of the swipe. It goes at the next start after the song has no undo step left, and with "Delete undo
   data" (SPEC-undo 7, 12). A shrunk cover (6) counts as a change of the cover: the large
   original is kept here too.
10. **Network:** `coverartarchive.org`, which redirects to `archive.org`; the job
    asks for covers only on a network without a data limit, or on mobile data when the owner allows it, as for the lyrics (`SPEC-work-offline.md` 2, 6); the swipe and the write of a
    chosen cover also use mobile data; the User-Agent of SPEC-identify rule 7; at most 10 MB per download and per picture from a file (a larger one is not taken, without a word), one
    download at a time in the job and one in the song view; a 408, a 429, a 5xx or a network failure is "no answer now": nothing is remembered, the archive is not
    asked again in this run, and the song's other finds are written (SPEC-pipeline, "A service that does not
    answer"; before 2026-12-16 it ended the run, `NOT_READY`). A redirect is followed only to an `https` address (since 2026-12-31,
    cover-9); one that is no address, or another scheme, is an error of this one picture and closes no door.
11. **Memory:** per song and stamp, next to `identify`'s (`QueueDatabase` version 11): done (the
    cover is good and right, or was written; since release 10 with the owner's step it was done for,
    so that a larger step makes it work again, `SPEC-cover-steps.md` 3), a stand-in (4, with its release), no cover found (with its date), from another
    release (with the release, while the right one has no cover at the archive; and the
    release of a wrong cover the job replaced, for the song view's line), kept by the owner
    (13). The app's own writes move the memory to the new stamp
    (`WriteOutcome.after`); a change from another app or the user starts over. Who can change a
    song's stamp is as in SPEC-identify rule 8; a test shows that the app's own cover write does
    not make the song be worked on again, and one that it does make the album's other songs be
    worked on (rule 4, a deliberate step of the job, not a reaction to the stamp).
    The alignment service's write moves it too, so a cover the owner chose stays theirs (13). An
    undo does not: what is remembered is of the cover that was taken back ("Cover replaced"), and
    the job leaves the song alone anyway (SPEC-undo 9).

### The swipe (song view)

12. A swipe left or right on the song view's cover goes through the candidates; they are loaded
    at the first swipe, not ahead (intent). In this order:
    - the cover in the file now;
    - the cover before the app (9), when it differs;
    - from the Cover Art Archive: the chosen release group's front, the chosen release's, the cover
      releases' groups (rule 4: what the job would take next, so a sampler can be among them), then the
      fronts of the recording's other releases (regular albums, EPs, singles, compilations), the
      same picture only once (by hash), at most 8; shown from their 500 px thumbnails;
    - from release 6 on, the covers the file had before a write by leaving (rule 13), "Earlier in the
      file" ("Früher in der Datei"), after the archive's;
    - a picture the owner picked from a file ("Your own picture"; a second pick takes its place).
    **The end of the swipe** is the place of the two ways by hand (owner, 2026-12-08: the buttons
    under the cover were restless; they come when one swipes all the way, with a quarter of the last
    cover still there): the last cover stops with its right quarter in view, and beside it stand
    **"Picture from file"** (the system's picture picker) and **"Search on COV"** (now "Covers on COV (browser)")
    (covers.musichoarders.xyz), which opens COV in the browser with the artist and album filled in.
    They are two tiles of the same size, 132 dp high, in the middle of the place beside the cover
    and under the status bar, 20 dp from its sides, 12 dp apart, all their corners 36 dp (owner, the
    same day: the buttons shall fit the place's shape and size; then: a bit smaller than the whole
    place, and every corner equally round).
    Nothing stands under the cover but its name and the dots. The end is there before the candidates
    are, after the page that loads, and stays the page shown when they arrive. It chooses nothing: the
    name under it says that the cover in the file stays, and leaving from it writes nothing, for the
    way to the buttons goes over the last cover (tested). (From 2026-12-07 to then the buttons were
    under the cover, before that two tiles.) Once COV was opened, a line under the cover says how to go on ("Saved a picture on
    COV? Take it with “Picture from file”."), in place of the archive's line (14), until a picture
    is picked or the view is left. Who brings it up: the owner's tap on "Search on COV" alone. A
    phone without a browser stays where it is, without the line.
    A picked picture is the last page and is shown at once. When nothing was swiped yet, the pick
    loads the candidates as a swipe does; they come in before the own picture, which stays the one
    shown. Who can move the pager: the owner's swipe and the owner's pick, not the candidates'
    arrival and not the view being built again (tested). A picture that cannot be decoded is no
    page.
    Each candidate names its size and where it is from ("In the file", "Before the app",
    "<release title> · <year>" with "Cover Art Archive", "compilation" when it is one), under the
    cover with the pager's dots, the end counted; the view's colours follow the
    picture shown (SPEC-expressive-look 15).
    Built in app-shell-40 (Claude's choice, for the owner to confirm): the "other releases" are
    the up to five other release groups `identify` keeps with the song (`other_groups`), albums
    before compilations, so the swipe asks MusicBrainz nothing; the archive's answer for a
    group or release names no country, so the name is "<title> · <year>".
    A network failure stops the archive's part; the fronts already fetched stay.
    COV takes the artist and the album as the query parameters `artist` and `album` (an Mp3tag
    forum thread that builds such links, https://community.mp3tag.de/t/user-defined-tool-for-cover-lookup/59761,
    read on 2026-12-06; COV documents no parameters of its own). Before the
    first swipe the pager has the file's cover and a page that loads; the name under the cover is
    there from the start, and so are the dots, which show that there is more. With no other candidate
    the page that loads gives way to the end, beside the file's cover.
    **From release 5 on** (proposed on 2026-12-08, approved by the owner on 2026-12-09; variant B,
    chosen by the owner on 2026-12-08, `docs/drawings/release5/cover-dots.png`) the dots say what they stand for:
    - **the page that loads** is a small magnifier before the first swipe. While the candidates load it
      is the app's moving loading shape, also when another page is shown; with animations removed the
      shape stands still. Then it gives way to one dot per cover found, or to none;
    - **the end** is a small "+", on a filled circle while the end is shown;
    - **a cover** is a dot, the one shown the long bar, as before.
    The row keeps its height of 22 dp and its place. TalkBack reads it as one, as before ("2 of 5"); the name
    beside it says "Looking for covers" and "Another picture". Who changes the signs: the
    owner's swipe and pick, and the candidates' arrival; the arrival does not move the page shown
    (tested). Nothing about what is loaded, chosen or written changes.
13. **Keeping another** (decision 5: no button): the candidate shown when the owner leaves the
    song view (back to the list, or to another song) is written, when it is not the file's
    cover. While such a candidate is shown, a line under the cover says "This cover is used
    when you leave"; swiping back to "In the file" cancels it. **A cover that comes in under the
    owner**, on the page that was loading, is not chosen by that (owner, 2026-12-08: only a cover
    the owner went to counts): the line says "Tap the cover to use it", the view's colours stay the
    file's, and leaving writes nothing. The tap chooses it, and so does swiping away and back. The app going to the background
    or being closed by the system writes nothing; the candidate shown is kept as long
    as the process lives and written when the owner leaves it later. The write uses the
    archive's 1200 px version (a file's picture made smaller by rule 6), one undo step; the list shows its
    result in one line ("Cover changed", "The cover could not be written: <reason>"). A song
    whose cover the owner chose is not changed by the job any more (rules 3, 5 and 6 included)
    until its file changes from outside or the owner taps Retry. Who writes here: the owner's
    leaving, not a change of state; a test shows that leaving with the file's own cover shown,
    or after a swipe back to it, writes nothing.
    Built in app-shell-41: "leaving" is the shell's back from a song (button, gesture, arrow),
    reported before the stack is popped; the view's controller is then dropped, so a song opened
    again starts on its file's cover and nothing is written twice. The write runs in a scope of
    the process (`OwnersWrites`), not the view's, and the list's line names the song: "<title>:
    cover changed", "<title>: the cover could not be written: <reason>"; it stays until the next
    such write or until that song is taken back (app-shell-49).
    The list shows the chosen cover from the moment the owner leaves (owner, 2026-12-08: it had come
    only once the file was written and read again, some seconds later, which looked as if nothing had
    happened). It gives way to the file's own when that is read, and to the old one when the write fails.
    **From release 6 on: the covers found stay** (owner, 2026-12-11: "die gesuchten Cover sollen als Auswahl
    bleiben und das, auf dem ich zuletzt stand, wird ja zu meinem neuen gespeicherten Cover"). Leaving the song
    view no longer forgets what the swipe found: the archive's covers and a picture picked from a file are kept
    for the song, and a song opened again shows them at once, without the page that loads (the magnifier gives
    way to their dots). The view opens on the cover in the file, which after a write by leaving is the one the
    owner stood on last; the cover the file had before that write stays among the covers (by hash once, as
    always). "In the file" and "Before the app" are read again at every opening, so a write, an undo or a
    change from outside shows at once. What is kept goes when the song's file changes from outside (its stamp,
    as rule 13's "until its file changes from outside") or the owner taps Retry, or when the song leaves the
    library; it is kept across a restart of the app and of the phone (owner, 2026-12-11: "über den Neustart
    hinaus"): the pictures as files in the app's own storage (the archive's covers as their 500 px previews, a picked picture and an earlier cover as the version a write uses, rule 6), their names and order with the song in the
    queue's database, and counted with the undo data's room in the settings. Who changes what is kept: the
    owner's swipe (the first loads it) and pick; opening the song, which adds the file's own cover as an
    earlier one when it is none of the kept ones yet and removes nothing; Retry, the song leaving the
    library and "Delete undo data", which remove. Opening the song writes nothing into the file, and leaving
    it writes only as rule 13 says (a test: opened again and left on the file's cover, nothing is written).
    Task app-shell-63.
    A file changed from outside: its kept covers are no longer shown (they are read by the file's stamp), and
    their rows and pictures go with Retry, with the song leaving the library or with "Delete undo data", not
    at the opening (second release review, 2026-12-15; app-shell-68). The opening cannot tell a change from
    outside from a write of the app whose index row is still behind: the stamp the view holds comes from the
    index, and the job re-indexes before the covers follow, the owner's write and the service after, a
    settled write not until the next scan; dropping "the rows of another stamp" there deleted every kept
    cover of a song opened in that window, the earlier ones and the owner's pick for good. Until then the
    pictures of a changed file count in the undo data's room.
    The cover the file had before a write by leaving is a page of its own among the covers, "Earlier in the
    file" ("Früher in der Datei") (built in app-shell-63; owner, 2026-12-11: it stays). "Delete undo data" in
    the settings deletes the covers found too (owner, 2026-12-11), so the room the settings count is the room
    the button frees; a picture the owner picked from a file and an earlier cover go with them, and a song
    opened afterwards loads its covers again on the first swipe. Task app-shell-66.
    What is kept is never lost by a race (release review, 2026-12-11; app-shell-67): a swipe while the kept
    covers are still being read waits for them; a cover is kept against the file's stamp as it is at that
    moment, not one read before a write of the job or the service; with the archive not asked to the end
    (offline), the archive's covers kept before stay; and a change of what is kept is one transaction.
    A picture picked from a file while the kept covers are still being read waits for them too, as the
    swipe does (a pick that arrives with the view's first build, after the system's picker outlived the
    app's process, replaced the earlier covers by nothing; second release review, 2026-12-15; app-shell-69).
14. When the archive cannot be reached (no network, or its server does not answer) its candidates
    are missing and a line says so, without naming the network: with Wi-Fi on that was wrong (seen on
    the Pixel, 2026-12-08). The two buttons work. A song `identify` did not recognise has no archive candidates; the line says that.
15. All texts in English and German.

### Changes to shipped modules (delta)

- **`tags`:** `write_cover(fd, bytes)` (rule 7); `read_cover` stays; `fillable_items()` adds
  `Cover`. SPEC-tags' "Ask first: … cover" is answered by the intent.
- **`library`:** the write check of rule 7; the batch carries the picture with the lyrics and the
  tags (rule 8).
- **`pipeline`:** after `identify`, the job calls `Coverer`; one write per song (rule 8); the
  album's other songs (rule 4); Retry clears the cover memory too. The cover is worked on only
  while "Cover" is on the bar. No answer from `identify` or the archive no longer ends the run with nothing
  of that song written (pipeline-15, 2026-12-06, changed 2026-12-16, owner: to be fixed): what was found
  (the lyrics, the BPM, the tags identify gave, the cover when only the archive failed) is written in
  the run's one write, the cover waits for identify's answer, and what is missing is a second write and a
  second undo step of the song in a later run (SPEC-pipeline, "A service that does not answer").
- **`library`'s undo (SPEC-undo):** the cover before the app (rule 9) is undo data: counted in the room the settings
  show and deleted with it; from release 6 on so are the covers found (13).
- **`app-shell`:** the swipe and the write on leaving (12–14), the lines "Cover replaced: …" and
  "Cover from …" in the song view (5), the result line in the list (13), the item "Cover"
  marked "the app fills it". The two lines (app-shell-39) are lines of the song view's card
  (SPEC-identify, app-shell): "Cover replaced", "It was the one of <release> (<year>)."; and
  "Cover from <release> (<year>)", "The archive has no cover for this song's release, so this
  one stays."; for a stand-in (4) "Cover from <release> (<year>)", "There was no cover for this song's
  own album, so the app took this one." The settings'
  sub-lines of the basic tags and the cover say the app fills them, in the primary colour. The
  swipe uses Compose's own
  `HorizontalPager`, no new dependency.

## Tech Stack

Rust: `serde_json` (already there), no other. Kotlin: `MessageDigest` for the SHA-256, `HttpURLConnection`, `BitmapFactory` and `Bitmap.compress` for
decoding, the grey 9 × 8 version and shrinking; the system picture picker
(`ActivityResultContracts.PickVisualMedia`, no permission). No new dependency.

## Project Structure

```
core/src/cover/               mod, plan, listing
app/src/main/…/cover/         CoverArchiveClient, PictureHttp, Pictures, Coverer, CoverCandidates,
                              CoverMemory, BeforeCovers, AlbumSongs
app/src/main/…/shell/song/    the swipe
app/src/main/…/shell/owner/   OwnersWrite: the write on leaving (SPEC-explicit 5)
```

## Testing Strategy

- **Rust:** `is_good`, `is_better`, `is_too_large` at their edges (2 %, the three steps, the limit
  and none); `same_picture` over saved hashes of real covers (the same cover in two sizes and as a
  recompressed JPEG count as the same; a sampler's and the album's cover do not); `plan` over every
  combination of facts; broken listings.
- **Kotlin (Robolectric, native graphics mode):** `Pictures.shrink` (size, ratio,
  PNG in, JPEG out, no limit of bytes), the grey version; the client with a fake connection (redirect, 404 thumbnail,
  503, the 10 MB cap); `Coverer` with fakes for each rule; the memory and its stamp rules; the
  swipe's states (loading, offline, not recognised, the line "used when you leave", a write's
  result) and the write on leaving (written once; nothing after a swipe back; nothing when the
  app goes to the background).
- **Files from elsewhere** (CLAUDE.md): before the release, the cover write and its undo over
  real files of every format from the owner's music outside the repository (MP3 ID3v2.3 and
  2.4, FLAC, M4A, Ogg, Opus), each with no cover, a small one, a huge one, and several pictures;
  every file read back, its audio's MD5 unchanged, the undo byte for byte. What breaks becomes a
  built fixture.

## Boundaries

- **Always:** replace only by the rules above; keep every other picture and tag; one undo step
  per write; the source shown for every candidate.
- **Ask first:** another automatic source (fanart.tv waits for its terms); writing `cover.jpg`
  files; changing a good, right cover without the owner.
- **Never:** upscale a picture (intent: out of scope); fetch from COV or any store automatically;
  write a picture that does not decode.

## Success Criteria

1. The rules pass their tests; `scripts/check.sh task` green, coverage as `CONSTRAINTS.md` says.
2. On the Pixel 6, without a tap: a download without a cover gets the album's; a 300 px cover
   gets a better one; the album's other songs get the same picture without a request (the
   network log shows none); with the limit at 1200 px, a 4000 px cover and a 1500 px one are shrunk to it.
3. A song with a sampler's cover gets the album's cover without a tap; its song view says which
   cover it had, and the sampler's is the "before the app" candidate of the swipe.
4. Swipe to another candidate and leave the song view: it is written; "Take back change": the
   file is byte for byte as before; the same for a picture from a file. Leaving after a swipe
   back to "In the file" writes nothing.
5. After a run over the owner's music (intent, "Success"): clearly fewer songs miss a cover (the
   count before and after recorded); in a sample of 50 changed songs checked by hand, none has a
   wrong cover.

## Out of Scope (Deferred)

Upscaling; `cover.jpg` and `folder.jpg`; other automatic sources; several covers per file in the
song view; correcting tags that are filled (`identify`, later).

## Decisions (owner, 2026-12-06: "cover 1a, 2c, 3b, 4b, 5b")

1. **When a cover that exists is replaced** (a): only when it is not good (misses the owner's
   cover step or is not square) and the new one is better; a good cover stays. Not chosen:
   whenever the new one is better.
2. **How the songs of one album are found** (c): by the tags (album plus album artist, else
   artist), and when both songs are recognised, their release groups must agree too. Not chosen: the
   tags alone; the release alone.
3. **A wrong cover** (b, not the recommendation): recognised by comparing the picture with the
   archive's (rule 5) and replaced by the job itself, with an undo step; the old cover stays a
   candidate of the swipe. This goes beyond the intent's "the right one is offered". Not
   chosen: marked and offered only; the tags alone.
4. **What is too large** (b, not the recommendation): anything over 1200 px or 1 MB, made
   smaller to 1200 px and under 1 MB; more songs are rewritten once. Not chosen: over 2000 px or
   2 MB. Changed by the owner on 2026-12-28 for release 10: off at first, the size to choose (rule 6).
5. **When a swiped cover is written** (b, not the recommendation): the candidate shown when the
   owner leaves the song view, without a button; a line says so while it is shown. Not chosen:
   a button "Use this cover".
