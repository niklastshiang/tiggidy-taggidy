# Delta spec: names — title and artist checked

Status: proposed on 2026-12-08; approved by the owner on 2026-12-09 ("Ja, freigeben"), with Claude's choices below.
Intent: `docs/intent/release-5.md` (confirmed by the owner on 2026-12-08). Release 5.

Changes the shipped modules `identify` (cleaning, suggesting), `tags` (a write over a filled title or artist), `library` (its
check), `pipeline` (when) and `app-shell` (the suggestion). Until now the app only fills an empty title or artist.

### What was counted (2026-12-08)

Of 1,744 titles on the owner's PC none has such junk, and none of the 35 songs in the Pixel 6's `Music` folder. Two have
"(Official Anthem)" and "(Official Dominator Anthem)", which belong to the song. So the cleaning is for downloads to come,
and its first duty is to leave good titles alone.

## What changes

### Junk goes unasked

1. **In the title:** a part in round or square brackets, or the last part after " | " or " - ", goes when **every** word in it
   is on the list of junk words and at least one is a strong one. Strong: video, musikvideo, videoclip, audio, lyric,
   lyrics, visualizer, visualiser, HD, HQ, 4K, 1080p, 720p. Beside a strong one also: official, offizielles, music, full,
   with, mit, on, screen, clip, and "free download" and "out now" as a whole. So "(Official Video)", "[HD]", "(Lyrics)" go;
   "(Official Anthem)", "(Video Edit)", "(Remix)", "(Live)", "(feat. …)", "(Radio Edit)" stay.
2. **The artist at the front of the title:** "Artist - Title" becomes "Title" when the part before the first " - " (or an en or em
   dash) equals the artist tag or its first name, compared as `identify` compares (SPEC-identify 2), and something is left.
3. **In the artist:** a last " - Topic" goes, YouTube's name for a channel it made itself.
4. A title or artist never becomes empty. Cleaning twice changes nothing more. Nothing else is touched: no case, no "&", no
   spaces inside.
   As built (identify-13, 2026-12-09, `clean_names` in `core/src/identify/names.rs`): the rules run until none finds
   anything, which is what makes twice the same as once ("Artist - Artist - Song" becomes "Song"). A part goes only when
   something is left, so of "[HD] (Lyrics)" the second stays. With a junk part goes one space beside it, and the title's
   spaces at its ends; a title no rule touches keeps even those. "free download" and "out now" are junk only beside a
   strong word, like the other weak ones: "(Free Download)" alone stays. Brackets that do not close are no part.
5. **When:** in the job, before the lyrics and the recognition are looked up, so that they are asked with the clean name; one
   write with all the rest of the song's run. Only while "Title" or "Artist" is on the bar, for songs in scope, existing ones
   only with their switch. No network.

   As built (pipeline-22, 2026-12-09, `NameCleaning` in `pipeline`): with only one of the two on the bar, only that one
   is written; the artist at the front of the title is still found by the cleaned artist. A song that is done and
   whose name would be cleaned is queued again at the start of a run (`NamesDue`, by the index), unless the job
   leaves it alone (failed, or taken back). The names are the first part of the song's one write; when the core
   refuses them (12), the song is left alone until it changes, its lyrics of that run too.

### Everything else is only suggested

6. **What is suggested:** a title and an artist MusicBrainz or AcoustID knows, when the song is
   - **swapped:** it has exactly this artist as title and this title as artist;
   - **misspelt:** the title, the artist or both differ, each in at most two letters and at most a fifth of its length;
   - **another song by its sound:** recognised by the fingerprint alone, with another name than the tags.
   The length is within 3 s in all three. Names that are equal as `identify` compares them are mere spelling: no suggestion.
7. **What it costs:** one more MusicBrainz search, only for a song the first did not find, under the same pacer. Several songs
   that fit alike: no suggestion.
   As built (identify-15, 2026-12-09; `core/src/identify/suggest.rs`, `MusicBrainzClient.suggest`, `Identifier`):
   - The one more search asks for recordings of the song's length (±3 s) whose title and artist have the tags' words,
     each up to two letters off (Lucene's `word~`), or the tags swapped as phrases; "and" is left out of the words,
     because the tags' "&" is compared as "and" and MusicBrainz does not index it. Tried at MusicBrainz on 2026-12-09
     with a misspelt and a swapped "Bohemian Rhapsody" (the saved answers `suggest_*.json`).
   - "A fifth of its length" is of the tag's name as `identify` compares it: a name of four letters may not be off at
     all, one of five to nine by one letter, a longer one by two. Title and artist are each measured alone.
   - A recording of that length under the song's own name means the name is not wrong: nothing is suggested, whatever
     else was found. Several recordings under one name are one suggestion; two names that fit are none.
   - "By its sound alone" is `Via::Fingerprint` of SPEC-identify 4 with both tags filled and at least one of them
     another name; it needs no search and no memory of its own, it is read from the remembered identity.
   - The suggestion of a song not found is remembered with its "not found" (the same row, so it goes along with the
     app's own writes and is searched again when the song is, after 7 and 30 days). When the one more search gets no
     answer, nothing is remembered and the run stops for now, as for the first search.
   - **A limit:** a song is only searched when one of its basic tags is missing or its cover is to be worked on
     (SPEC-identify "pipeline"), so a song that has every tag and a good cover gets no suggestion, swapped or not.
8. **The song view:** a card "Is this “<title>” by <artist>?" with "Use" and "Keep". "Use" shows at once and is written on
   leaving, with everything else changed in that visit as one write and one undo step (SPEC-explicit 5). "Keep" is
   remembered for the song as long as its title and artist stay the same; it is not asked again, also not after Retry.
   As built (app-shell-58, 2026-12-09; drawing `release5/Main.dc.html`; `NameCard`, `NamesKept`, `NewName`):
   - The card stands under the bar, before the card that says how the song was recognised. After "Use" the card
     goes, the heading shows the new title and artist, and under them stands "Used when you leave", as for the
     tempo; the tags' card below still lists what the file says. There is no way back within the visit; the write
     can be taken back afterwards.
   - "Keep" is written at once (the table `names_kept`: the song, its title and its artist as they are). Retry
     does not clear it; another title or artist is a new question.
   - The card's second line says why, per kind. The misspelt one's is the drawing's; **the other two are Claude's
     wording, for the owner:** "MusicBrainz knows the song by this name; title and artist seem to be swapped." and
     "The song sounds like this recording at MusicBrainz; its tags name another." The list's line after the write
     says "name changed" (also Claude's).
   - A file the app cannot write has no card. A name the core refuses to write (12) is told on the list like every
     other change that was not written.
   - After the write of "Use", "nothing found" of the lyrics, "not recognised" and "no cover found" are forgotten
     (10), and only then is the song queued again and a run started; with nothing forgotten no work starts.
9. **The list** has one line above it, "<n> songs may have a wrong name", which shows these songs; without it nobody would find
   the cards. No notification.
   As built (app-shell-59, 2026-12-09; drawing `release5/List.dc.html`; `NamesLine`, `WrongNames`):
   - The line stands under the notices, in both orders of the list, as long as one song has a card to show. It
     counts the songs `identify` remembers a name for, whose file is still the one it was remembered for, whose own
     name the owner did not keep and which the app can write: the same rule as the card's (`suggestionFor`).
   - A tap shows only these songs, new and existing together, newest first, under "May have a wrong name" with a
     button that closes the filter; Back closes it too. The filter "only songs that miss something" does not count
     there. When the last such song is settled the filter closes by itself and stays closed.
   - The search and the order's switch are not shown while the filter is on.
10. **What follows a new name:** "nothing found" of the lyrics, "not recognised" and "no cover found" are forgotten for that song,
    so the next run asks with the new name. This is the one place where the app's own write starts work, on purpose: for
    1 to 3 and for "Use". Everything found before goes along to the new stamp. It cannot run in a circle: the cleaned name
    cleans to itself (4), and "Use" is the owner's tap. Both are tested.
    As built (pipeline-22, 2026-12-09): in the job the forgetting comes before the lookups of the same run, which
    then ask with the clean name; "not recognised" is both "not found" and "unsure". Who can change the name: the job
    (1 to 3), the owner ("Use", an undo) and other apps. The job's own write does not start it again
    (`theAppsOwnWriteOfANameStartsNoSecondOne`); an undo leaves the song alone (11); another app's change is a new
    file to the app, as always.
11. **Undo:** the old name comes back; the song is then left alone (SPEC-undo 9), its name is not cleaned again.
12. `write_names(fd, title, artist)` changes only these two fields, in the tag the format reads first, by the rules of
    SPEC-tags; the sort names and the album artist stay. `library`'s check reads both back.
    As built (tags-23, 2026-12-09, `core/src/tags/names.rs`): `None` leaves a field as it is; neither given, or a
    blank one, is `NothingToWrite`. A field with several values (two `ARTIST` comments) gets the one. An MP3 with a
    second ID3v2 tag behind the first is refused (`Unsupported`) and stays as it is: the core reads both tags and the
    second one's names win, so the write would not be read back. One of the owner's 1,281 MP3s is such a file.
    As built (library-25, 2026-12-09): the edit writes the names first, so that the basic tags of the same run find
    them there; the check compares each name that was given, trimmed like the basic tags, and the copy goes back when
    one differs.
13. All texts in English and German. The card and the line are drawn for the owner first.

## Claude's choices, for the owner

- The word list of 1, " - Topic" (3), the two letters of 6.
- The line above the list (9): the owner spoke of the song view only.

## Testing Strategy

- **Rust:** a table of titles that change and, longer, of titles that must not; the 1,744 real titles before the release: no
  change that was not read. Property: cleaning twice is cleaning once; never empty. The three kinds of 6 over saved answers.
- **Kotlin:** 5 (the lookups get the clean name; one write), 8 to 11, "Keep" after a restart and after Retry.
- **On the Pixel 6:** a file named like a YouTube download; one with title and artist swapped.

## Boundaries

- **Always:** when in doubt, leave the name.
- **Ask first:** a new kind of junk; changing a name without the owner beyond 1 to 3.
- **Never:** change mere spelling; rename the file; touch the album.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green. None of the owner's good titles changes.
2. On the Pixel 6: "Artist - Title (Official Video)" becomes "Title" without a tap and is recognised; a swapped song shows the card,
   and "Use" mends it; "Keep" is not asked again.

## Out of Scope (Deferred)

Album names; "feat." moved between title and artist; names like "ArtistVEVO"; file names; a switch that suggests the junk too.
