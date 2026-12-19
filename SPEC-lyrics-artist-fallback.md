# Delta spec: lyrics-artist-fallback — LRCLIB is also asked with one artist name

Status: decided by the owner on 2026-12-19 for release 7 ("ask additionally with the album artist or the first name when
the whole tag brings nothing or only text without timestamps"); the design below is Claude's, the points the owner was not
asked about are listed at the end. Task `lyrics-15` (`tasks/plan-release-7.md`, phase 8).

Changes the shipped module `lyrics` (SPEC-lyrics, *Lookup*); `pipeline` passes one more tag (SPEC-pipeline, *Order of sources*).

## Why (seen on 2026-12-19)

A FLAC, title "Go Nuts!", artist tag "Matstubs, Chain$aw Huey", album "Sonder", album artist tag "Matstubs", 185977 ms.
The app asks `GET /api/get` with `track_name`, the whole artist tag, `album_name` and `duration=186`, and, on nothing usable,
`GET /api/search` with `track_name` and the whole artist tag. With the whole tag LRCLIB returns plain lyrics only (184 s; the
search adds records of 182, 189, 183, 180 and 186.88 s, all plain). Asked with the artist "Matstubs" alone, LRCLIB has a
record with **synced** lyrics (186 s, album Sonder). The app never reaches it: it aligns the plain text on the phone, about
12 minutes of work for lyrics that exist ready made.

## Today

One lookup is at most two requests, both with the artist tag as it is: `/api/get`, then `/api/search` (SPEC-lyrics, *Lookup*).

## What changes

1. **When.** Only after the requests with the whole artist tag brought no synced lyrics: nothing (`NotFound`) or plain lyrics
   only. Not when they brought synced lyrics, not when they brought the instrumental marker, not after a failure that says
   "try later" (that stays `TryLater`, the song stays open, no further request is made).
2. **Which names, in this order.** Each only when it is not empty and differs from the whole artist tag; "differs" is judged after
   trimming, folding runs of white space to one space and lower-casing, and not after `identify`'s `normalise` (which drops a
   featuring part and would make "A feat. B" equal to "A", so the one case this exists for would never be asked).
   - (a) the **album artist** tag, unless it is a various-artists value: "Various Artists", "Various", "VA", "V.A.", "V/A",
     "Verschiedene Interpreten", "Verschiedene Künstler", "Diverse", "Diverse Interpreten", "Разные исполнители" (compared
     as above). The code and the specs had no such list (cover and identify treat "Various Artists" only through
     MusicBrainz' own id); this list is new and is the one place that names them.
   - (b) the **first name of the artist tag**: the text before the first of "," ";" " feat. " " ft. " " featuring " (the words
     in any case), trimmed. Not cut at "&", " x ", " and " or "/": those are parts of real names (Simon & Garfunkel, AC/DC,
     "Tom and Jerry"). The same various-artists exclusion applies.
   - When (a) and (b) are the same name (as compared above), it is asked once. So at most two further requests.
3. **How.** The kind of request the fallback already uses: `GET /api/search` with `track_name` and the one `artist_name`
   (not `/api/get`: it would have to match the album too). Records within 2 s of the song's duration compete, the same title
   matching and the same choice among them as today (`choose_lrclib` with no `get` body). The politeness is the client's, unchanged:
   one request at a time, at least 500 ms apart, the User-Agent, a 429's `Retry-After` and the door that stays closed after it.
   Nothing else is sent: the same fields as before, `artist_name` now possibly one name out of the artist tag or the album
   artist tag. The album artist tag is sent to LRCLIB only in this place.
4. **What wins.** Synced lyrics of a further request win over plain lyrics of the whole tag (SPEC-lyrics order of sources: LRCLIB's
   synced lyrics come before aligning plain text). Plain lyrics of a further request are used only when the whole tag brought nothing.
   An instrumental flag of a further request is ignored when anything else was found, and taken only when nothing else was found
   (the whole tag and the other further request brought nothing). Order of preference over all answers: synced, plain,
   instrumental; among equals the earlier request. The first synced answer ends the asking.
5. **A failure of a further request.** "Nothing already found is lost": when the whole tag brought plain lyrics, the lookup stays
   an answer with those (a 429, a 5xx or a network failure of a further request does not turn it into `TryLater`, and no more
   further requests are made after it). When nothing at all was found by then, a failure ends the lookup as `TryLater` (as
   everywhere: never as `NotFound`, which would be remembered as a miss for 7 days). A failure of a further request is not
   seen by the doors (`ServiceBreaker`) when it is swallowed this way; they see the lookup's answer, as before. A 429 still closes
   the client's own door, so the next request waits for it. Any other status of a further request (400, 414, redirects) says
   something about that request only and counts as nothing.
6. **Unchanged on purpose** (SPEC-pipeline decision 4): a remembered miss (`Memory.NoLyrics`, 7 days, then 30, then never) is not
   asked earlier because of this. A song that already has a remembered miss profits only when its wait ends; a song that waits for
   alignment (`Memory.Waiting`) is not asked again at all (so one that was written off as plain before this release keeps its
   alignment). Asking again earlier, or a "look again" by hand, goes to release 8 (`tasks/todo.md`).
7. **Where it lives.** Rust: `lrclib_extra_artists(artist, album_artist)` (the names, rule 2) and `merge_lrclib_extra(have, extra)`
   (rule 4), both next to `choose_lrclib`. Kotlin: `LrclibClient.lookup` makes the requests (rules 1, 3, 5); `SongTags` gets
   `album_artist` (read as the album artist tag, the first non-blank text, as `title`), and `Lookup` gets one more argument.
8. Other places that say "once" or list the requests are brought in line: SPEC-lyrics (*Lookup*, *Being a good client*, *Testing
   Strategy*), SPEC-pipeline (*Order of sources*), the header of `Pipeline.kt` and of `LrclibClient.kt`. The README's table of what
   is sent ("title, artist, album, length") stays true.

## The table of outcomes

The whole tag (the requests of today) against one further request. "—" is a request that is not made.

| whole tag \ further request | nothing | plain | synced | instrumental | try later |
|---|---|---|---|---|---|
| **nothing** | nothing | plain (further) | synced (further) | instrumental (further) | TryLater |
| **plain** | plain (whole) | plain (whole) | synced (further) | plain (whole) | plain (whole) |
| **synced** | synced (whole), — | — | — | — | — |
| **instrumental** | instrumental, — | — | — | — | — |
| **try later** | TryLater, — | — | — | — | — |

With two further requests the answers are folded in order by rule 4, and the asking stops at the first synced answer and at the
first failure. Examples: nothing, then (plain, try later) → plain; nothing, then (nothing, try later) → TryLater; nothing, then
(instrumental, plain) → plain; plain, then (nothing, synced) → synced.

## Claude's choices, for the owner (not asked)

- **Open question, the separators.** Not cut at "&", " x ", " and ", "/" and not at "(feat. …)" in brackets; "A & B" and "A x B"
  as tags are asked as they are, and only the album artist helps there. Wanted otherwise?
- **Open question, the instrumental flag** of a further request: ignored next to anything found, taken alone (rule 4). A song
  that the whole tag found nothing for and a further name calls instrumental is written as instrumental (a marker `.lrc`).
- **Open question, plain lyrics and a failed further request** (rule 5): the plain lyrics stay and are aligned, so the synced
  record that the failed request might have found is not looked for again (the song is then waiting for alignment; rule 6).
  The other way, `TryLater` for a song with plain lyrics, would hold the song's other finds until LRCLIB answers.
- The various-artists list (rule 2a) is a guess at what taggers write; "VA" and "Diverse" could be real names.
- Comparison of names without `normalise` (rule 2), see there.
- The further requests are asked also when the song has plain lyrics of its own (SPEC-lyrics order: LRCLIB's synced before the song's
  own plain text); only the cost is a request or two more for such a song.
- No setting: it is always on.

## Testing Strategy

- **Rust** (`core/tests/lyrics_ffi.rs` or its own file): `lrclib_extra_artists` for the case above, each separator, "&", "x", "and"
  and "/" not cut, the same name asked once, case and space only, empty and various-artists values, the order and the bound of
  two; `merge_lrclib_extra` over every cell of the table.
- **Kotlin** (`LrclibClientTest`, a fake connection): the requests and their order for the case above; none after synced, instrumental
  or a failure of the whole tag; none without a different name; at most two; failures of a further request in each row of the table;
  the 500 ms gap, the User-Agent and a 429's wait for them.
- **End to end** (`PipelineTest` or its neighbour, a fake LRCLIB that answers as it did on 2026-12-19): "Go Nuts!" ends with synced lyrics
  written, not waiting for alignment; a remembered miss is not asked earlier.
