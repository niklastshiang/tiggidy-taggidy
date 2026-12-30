# Spec: a wider search for lyrics (release 14)

Delta spec for `lyrics` and `pipeline`. Owner, 2026-12-30: of the ways to lyrics for songs without a hit he wants this one and the one of
`SPEC-own-lyrics.md` ("Das scheint mir sinnvoll zu sein", "für v14 dann?", and "prima :)" to the proposal). Writing lyrics down by speech
recognition waits. Genius and the unofficial Musixmatch stay out (`SPEC-lyrics.md`).

## When

1. Only when today's search, with every fallback of `SPEC-lyrics-artist-fallback.md`, finds nothing. A song it finds something for is asked for
   and written exactly as before.
2. **What must match.** The title and one of the artists, compared as today, after an addition that names a cut of the same recording is taken
   off either title: "Radio Edit", "Extended Mix", "Single Version", "Album Version", "Original Mix", "Remastered 2011" and their
   like, in brackets or behind a dash. Live, acoustic, remix, cover, karaoke, instrumental, sped up, slowed and every word the list does not
   know stay in the title, and then the titles differ. A title or an artist that is empty after this matches nothing.
3. **What is asked.** First the answers of today's search are read again, which costs no request. Only when they hold no such record, and the title has an addition of rule 2, is
   `/api/search` asked once more, with the bare title and the shortest name of the artist tag. A song makes at most five requests (four before).
   An answer that does not come leaves the song waiting for LRCLIB, as in every other step.
4. **What is taken.** A record within 2 s of the song's length is the recording itself and is used as today, its times too. Of any other only
   the text is taken, never the times: they belong to another cut. Of several the one nearest in length wins. The phone sets the times
   (`align_lyrics`), as for LRCLIB's plain lyrics. A plain text in the file comes before another version's.
5. **The stricter floor.** The text of another version is written only when the agreement is at least **0.6**; for a text of the song itself it
   stays 0.4 (`SPEC-lyrics.md`). Below it nothing is written and the song counts as "nothing found". **0.6 is Claude's guess, not a
   measurement:** see "Open".
6. A song whose text of another version waits for the phone is remembered as `waiting_other`, with its misses so far, so that a text that does
   not fit keeps the rhythm of asking again (7 days, 30 days, never) and does not start it anew. It counts as work left like every song that
   waits to be timed, goes along with every write of the file and is dropped where `waiting` is.
7. **Songs remembered as "nothing found"** are due once more after the update (database version 28): the day of their last miss is set back by the
   wait that follows it, a third miss counts as a second. After that the rhythm goes on from there.

## Tested

The choice of records and titles in the core (`core/src/lyrics/lrclib.rs`), with mutations of each rule seen red; the requests in
`LrclibClientTest`; the memory, the floor and the misses in `PipelineMemoryTest` and `AlignmentLoopTest`; the migration in
`QueueDatabaseUpgradeTest`.

## Open

- [ ] **The floor of rule 5** (lyrics-26): over the test songs on NB-NT, each cut short at the front, at the end and in the middle, with its full
      text and with another song's: how many wrong texts pass and how many right ones fall at 0.4, 0.5, 0.6 and 0.7. The cloud has no songs, so it
      was not done with the build. Until then the floor errs on the side of writing nothing.
- [ ] How many of the owner's songs without lyrics this finds: LRCLIB cannot be reached from the cloud. To be read on the phone.
