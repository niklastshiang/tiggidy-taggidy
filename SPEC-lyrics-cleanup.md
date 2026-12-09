# Delta spec: lyrics clean-up — no credits, no adverts

Status: approved by the owner on 2026-12-07 ("Ja, freigegeben"), with Claude's choices below.
Built: lyrics-11 to lyrics-13, tags-17, tags-19, pipeline-16, pipeline-17, app-shell-50 and app-shell-51
(2026-12-08); the steps on the Pixel 6 are open. Intent: `docs/intent/release-4.md` (confirmed by the
owner on 2026-12-07). Release 4.

Changes the shipped modules `lyrics` (it decides which lines go), `tags` (plain lyrics can be
written), `pipeline` (what LRCLIB gives is cleaned; the memories go along) and `app-shell` (the
clean-up on a tap). What does not change: where lyrics come from, how they are aligned, the copy,
the check and the undo step of every write.

## What changes

### `lyrics`: which lines go

```rust
pub fn clean_up(lines: &[TimedLine], title: Option<&str>, artist: Option<&str>) -> CleanUp;
pub struct CleanUp { pub lines: Vec<TimedLine>, pub changes: Vec<LineChange> }
pub struct LineChange { pub before: String, pub after: Option<String> }   // None: the line goes
```

Pure; plain text goes through it as lines without a time:

```rust
pub fn clean_up_text(text: &str, title: Option<&str>, artist: Option<&str>) -> CleanText;
pub struct CleanText { pub text: String, pub changes: Vec<LineChange> }
```

It keeps the line endings the text has; a text in which nothing goes comes back as it was.

1. **The edge.** Most of these lines stand at the start or the end of the lyrics, and that is what
   tells "Written by Jane Doe" from a sung "written by the stars". The *edge* is the run of lines
   from the start, and the run of lines from the end, in which every line is empty, a credit, an
   advert, or (at the start) a title line. The first other line ends it. A title line is the
   song's title, or a line with both its title and its artist; it is recognised only so that
   credits behind it are found, and it stays (owner).
2. **Credits** go, only at the edge. A credit is a whole line of the form
   - `<role> by <name>`: written, composed, produced, co-produced, mixed, mastered, arranged,
     lyrics, music, words; German `<role> von <name>`: geschrieben, komponiert, produziert,
     gemischt, gemastert, Text, Musik;
   - `<role>: <name>`: the roles above and writer(s), songwriter(s), composer(s), lyricist(s),
     producer(s), arranger, mixing, mastering, engineer, Komponist, Texter, Produzent,
     Produktion; 作词, 作曲, 编曲, 制作人 and their traditional and Japanese forms, with `:` or `：`;
     the roles of the block that Chinese `.lrc` files end with, found in real files (lyrics-12):
     混音, 混音师, 录音, 录音师, 人声录音, 母带工程师, 音频工程师, 编程, 艺人制作统筹, 器乐, 人声, 主人声.

   Several roles may be joined by `,`, `&`, `/`, "and" or "und" ("Written & produced by …"), or stand
   next to each other ("Lyrics written by …"). "by" and "von" may have a colon ("Written by: …"). Case
   does not matter. A role without a name is no credit.
3. **Adverts and sources** go:
   - anywhere: a line with `http://`, `https://` or `www.`; a line that is exactly "You might also
     like";
   - only at the edge: a line that is a bare web address ("example.com"; the ending is one of a list
     without words one sings, so "call.me" is none); a line that starts with
     "Lyrics provided by", "Lyrics powered by", "Lyrics licensed by", "Lyrics from" or
     "Songtext von"; at the start, "<number> Contributors … Lyrics";
   - the last line that has text: exactly "Embed", or a number and "Embed".
   - at the start of a text without times: the lines of an LRC header ("[ti:…]", "[ar:…]", "[by:…]"),
     found in three real texts by lyrics-12 (owner, 2026-12-08: they go). Only the names the LRC format
     knows count (ti, ar, al, au, lr, by, la, re, tool, ve, length, offset): "[Chorus: <name>]" has the
     same form, is a section name and stays. With times `parse_lrc` has dropped the header already.
4. **"Embed" stuck to a sung line:** when the last line that has text ends in an optional number
   and "Embed" without a space before it ("see you again12Embed"), that ending is cut and the line
   stays. This is the only change inside a line. A number that is a word of its own may be sung and
   stays: "back in 1999Embed" becomes "back in 1999".
5. **What stays:** section names such as `[Chorus]` (owner), title lines (owner), empty lines
   between verses (also in a song that sings only its title), every other line and every time. When lines go at the edge, the empty lines
   beyond them go too; one between them and the sung lines stays, because with a time it ends the
   line before it. A line that is the title stays also when it reads like a credit or an advert. Section names keep the treatment they have: the alignment drops them
   (SPEC-lyrics, "Text for MMS").
6. **In doubt, nothing.** When more than half of the lines with text would go, or none would be
   left, or synced lyrics would keep no line with a time, the lyrics stay as they are.
7. Cleaning twice gives the same as cleaning once.

The first lists came from general knowledge. lyrics-12 ran them over the owner's 655 texts and
LRCLIB's 2430 for the same songs (2026-12-07, `spikes/lyrics-cleanup/RESULTS.md`): 57 lines in 19
texts go, all of them credits, no sung line; the roles of the Chinese block came from there.

### `pipeline`: what the app fetches

8. LRCLIB's synced lyrics are cleaned before they are written, its plain lyrics before they are
   aligned. No question and no setting (owner).
9. The song's own plain lyrics, when the app aligns them, are **not** cleaned by this: lyrics in a
   file are cleaned only on a tap (owner). A text that was waiting for its alignment before the
   update is aligned as it was kept.
10. The check of LRCLIB's lyrics on the phone works on the cleaned lines: they are what was
    written.

### Lyrics in the files: on a tap

11. **Song view:** when `clean_up` finds something in the song's lyrics, the lyrics card has
    "Clean up lyrics". A tap opens a sheet with every line that goes and every line that changes
    (before and after), and the button "Clean up". Nothing is written before it.
12. **Settings:** a row "Clean up lyrics". It opens a page with every song in which something is
    found, each with its lines and a tick (all set), and the button "Clean up <n> songs". The page
    reads the index, which holds the lyrics, not the files. With nothing to do it says so. Songs
    the owner took back are left out here; their song view still offers the clean-up.
13. **The write:** the lyrics are replaced **where they stand**, for every format
    `write_synced_lyrics` takes: every lyrics value that is the plain text `read_tags` gives
    (`write_plain_lyrics`), or holds the synced lyrics it gives (`replace_synced_lyrics`: LRC text,
    and `SYLT` for MP3), gets the new one and keeps its field (a `USLT` of any language, `LYRICS`,
    `UNSYNCEDLYRICS`, `©lyr`), language and description, and a `SYLT` its line breaks, which in lyrics by words say where a line
    begins; another text next to it stays. Known limit (second review of release 4): an MP3 whose `USLT`
    has the lines of its `SYLT` and section names besides counts as another text and keeps its credits; gone since
    release 5, which reads such a song's lines from the text (SPEC-untimed-lines 3) and cleans both. Written into
    the app's own field only, the old text would still be the one other players read. Synced
    lyrics do not go through `write_synced_lyrics` (changed while building, 2026-12-08): it leaves out
    the lines without a time, which are to stay (5). A song with synced and plain lyrics has its synced
    ones cleaned, the ones the app shows. Lyrics that stand only in a tag the app
    does not write (an APE tag) are refused, and the song is counted. The app's `.lrc` is cleaned by
    its own lines, because it may hold lines without a time that the file does not; where there is
    none, none is created. The file is read again first: when its stamp is no longer the index's, the
    song is left out and counted.
14. **Undo:** one step per song. The clean-up of all songs counts as a run of its own (SPEC-undo
    5), so "Take back the last run" takes the whole clean-up back.
15. **Not during work:** while a run of the job or the alignment service is at work, the two
    buttons say so and do nothing, as the undo does (SPEC-undo 6). While the clean-up of all songs
    runs, the page shows how far it is and can be stopped after the song at hand; leaving the page
    does not stop it. What the owner asks for in song views (a change on leaving, a clean-up, a take-back)
    is written one after the other. When the process ends, the songs not reached stay as they are and are
    offered again.
16. **The result** in one line: "<n> songs cleaned up", and how many could not be and why.

### The app's own write does not start work

17. Who can change the stamp of a song with lyrics: the app's job and service, the clean-up, the
    undo, another app, the user. Only the last two make a song new. After a clean-up the memories
    of `pipeline`, `identify`, `cover` and `tempo` go along to the new stamp; a text of the song's
    own that waits for its alignment, and the lines of a check still to make, are replaced by the
    cleaned ones, so neither brings the removed lines back. A test shows that the next run neither
    queues the song nor asks LRCLIB about it.

## Claude's choices, for the owner

- Credits count only at the start and the end (1, 2). One in the middle stays; the other way round
  a sung line could go.
- "Embed" is cut off a sung line (4), though the intent speaks only of lines that go.
- The clean-up of all songs can be taken back in one go (14).

## Testing Strategy

- **Rust:** every form of 2 and 3 at the edge and in the middle; a sung "written by the stars" and
  "produced by love" in the middle stay; a title line before credits; 4 with and without a number;
  6 at exactly half; 7 as a property over generated lyrics, and as a second one that no line
  appears and the order and the times stay.
- **Over real lyrics** (CLAUDE.md, "Files from elsewhere"), before the wiring: `clean_up` over the
  lyrics in the owner's music outside the repository and LRCLIB's lyrics for those songs; every
  line that would go is read by hand. A sung line among them is an error in the rule, and its
  pattern becomes a test with words of our own (no lyrics in the repository).
- **Kotlin:** 8 to 10 with fakes; 12 to 17 (the stamp that moved, a run that starts meanwhile, the
  process that ends, the waiting text and the check); the sheet and the page with nothing, one and
  many songs, in both languages.
- `write_plain_lyrics` over every format the tests build and over real files, read back, the audio
  unchanged, the undo byte for byte.

## Boundaries

- **Always:** show the lines before lyrics in a file are changed on a tap; one undo step per write.
- **Ask first:** another kind of line; cleaning files without a tap; a change of 1 or 6.
- **Never:** remove section names or title lines; touch an `.lrc` the app did not create; put
  anyone's lyrics into the repository.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. Over the real lyrics no sung line goes; how many lines go, and of which kind, is recorded.
3. On the Pixel 6: a new song whose LRCLIB text has credits gets lyrics without them; a song with
   credits in its file is cleaned from the song view; the clean-up of all songs shows its lines,
   leaves out an unticked song, and "Take back the last run" brings the files back byte for byte.
