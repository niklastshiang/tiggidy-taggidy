# lyrics-12: `clean_up` over real lyrics

Run on 2026-12-07 on the PC, with the core's own `clean_up` and `parse_lrc`, over the owner's music
(`~/Musik`, read only: 1800 files, 1744 different songs). The lyrics, the songs' names and the lines
stay in `work/`, outside git.

**Result: no sung line goes.** 57 lines in 19 texts would go; every one was read and is a credit.

| Where the text is from | Texts | Lines with text | Texts that change | Lines that go |
|---|---|---|---|---|
| `.lrc` next to the song, timed | 534 | 31379 | 19 | 57 |
| `.lrc`, without times (most say only "instrumental") | 55 | 141 | 0 | 0 |
| The song's own field, timed | 12 | 606 | 0 | 0 |
| The song's own field, plain | 54 | 3335 | 0 | 0 |
| LRCLIB, synced | 1134 | 65492 | 0 | 0 |
| LRCLIB, plain | 1296 | 72637 | 0 | 0 |

- **What goes:** only roles in Chinese characters with a colon (作词, 作曲, 制作人 and so on), from
  `.lrc` files another program fetched. No line was cut inside ("Embed"), no advert was found.
- **LRCLIB's texts for this music are clean.** Cleaning them on the way in (rule 8) would have
  changed none of 2430.

## What the lists missed

The first run found 36 lines. A search with wider patterns over the same texts showed:

- **A block of credits at the end of four `.lrc` files** (mixing, mastering, recording, vocals,
  instruments, programming). The last line was an unknown role, so the edge ended there and the
  known credits before it stayed. Twelve roles were added to the spec and the code; the second run
  found all 57.
- **One line in 2430 texts from LRCLIB** still stays: a last line of the form "(Lyrics & Sync. by
  <name>)", in brackets and with a role the list does not have. Left as it is: a pattern for one line.
- **An LRC header in front of three texts without times** ("[ti:…]", "[ar:…]", "[by:<program>
  (source: LRCLIB)]", from another program). `parse_lrc` drops a header only when the text has
  times; here the three lines count as lyrics and stay. They are another kind of line, so the owner
  decides (SPEC-lyrics-cleanup, "Ask first").

The other way round, the search found sung lines with the words of the rules in the middle of a
song ("… produced by …", a web address ending in `.de`). They stay, as rule 1 wants.

## How

1. `work/songs.json`: title, artist, length, the lyrics field and the `.lrc` of every song (a
   throwaway script with `mutagen`).
2. `fetch.py`: LRCLIB's `/api/get` with title, artist and length, one request a second: 1739 asked,
   1398 found.
3. `check/`: `clean_up` over every text; `work/changes.jsonl` has every line that goes. It also
   checks on each text that cleaning twice changes nothing more.
