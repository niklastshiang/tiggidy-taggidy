# Spike genre-mood: are genre and mood right often enough?

Run on 2026-12-08 on the PC and the Pixel 6, over the owner's music (`~/Musik`, read only): a random sample of
200 songs, and 800 others to test what was set on the first. The songs, their names and single values stay in
`work/`, the models in `models/`, both outside git.

**Result: yes.** MusicBrainz first, where it has a precise genre for the recording or its album; the larger model
(MAEST) for the rest; the small one (EffNet) for the mood. That should give about 27 right main genres in 30 (the
intent asks for 25), with EffNet for the genre about 25. The main mood was right for 68 of 75 songs. Decided
by the owner the same day: so it is built (`SPEC-genre-mood.md`).

## The candidates

| | Size | Says | From |
|---|---|---|---|
| **EffNet** (Discogs-EffNet) | 18 MB, and 2.6 MB for five moods | 400 Discogs styles; aggressive, happy, party, relaxed, sad | essentia.upf.edu |
| **MAEST** (30 s, quantised ONNX) | 92 MB | the same 400 styles, no mood | `Xenova/discogs-maest-30s-pw-73e-ts`, a conversion of the authors' `mtg-upf/discogs-maest-30s-pw-73e-ts` |

Both take the same 96 mel bands at 16 kHz. EffNet heard the whole song, MAEST three windows of 30 s.

## MusicBrainz (200 songs)

Asked close to the app's rule (same title and artist, length within 3 s): 164 found. The most precise source with a
genre that is no top category: the recording for 52 songs, its album for 62, only the artist for 28, none for 58.
For 36 songs no recording was found; for 28 of them the artist alone has a precise genre (`artists.py`).

## The owner's verdict (main genre, main mood)

Two pages, without the files' own genres and without the source of a suggestion (`page.py`, `verdict.py`). Round 1:
the first 30 songs in the random order, at most two by one artist. Round 2: every other song of the sample without a
genre from a found recording.

| | Right |
|---|---|
| MusicBrainz, recording or album | 16 of 16 |
| MusicBrainz, the artist of a found recording | 1 of 1 |
| **The 58 songs without:** MAEST | **44 of 58** (76 %) |
| EffNet | 35 of 58 (60 %) |
| The artist's genre, where there is one | 19 of 28; MAEST on the same 28: 19, EffNet: 18 |
| Round 1 as a whole: MusicBrainz, then MAEST / then EffNet | 26 of 30 / 24 of 30 |
| Mood | 29 of 30 and 39 of 45 |

- Only MAEST right: 14 songs; only EffNet: 5 (by chance: 6 %). EffNet calls German rap "Grime".
- **The artist's genre is no better than the model.** It is right for 5 songs where MAEST is wrong and the other way
  round for 5. It seems to help where MAEST is unsure (below 0.4), but that was read off 28 songs: to be tested
  before it becomes a rule.
- **The estimate for the collection:** 114 of 200 songs by recording or album, taken as right (16 of 16 is few), 86 by
  the model at 76 % or 60 %: 90 % with MAEST, 83 % with EffNet.
- In round 1 three songs (7, 8, 12) have the same main genre from both models and only one marked wrong; MusicBrainz
  knows all three, so no figure above depends on them. Round 2 asks for each genre once.

## Against the files' own genres

A yardstick, no truth. Songs whose genres look like EffNet's own answer are left out (`judge.py`, `compare.py`).

| | First 200: 139 songs | 800 others: 517 songs |
|---|---|---|
| Main genre right: EffNet / MAEST | 37 % / 41 % | 39 % / 43 % |
| One of the best three styles right: EffNet / MAEST | 64 % / 71 % | 60 % / 69 % |

Over the 517, MAEST's main genre is right 75 times where EffNet's is not, and 57 times the other way round (by
chance: 14 %). So the lead is small, but the same in every test, and larger in the owner's verdict.

- **One window instead of three** (39 % on the main genre) loses the lead over EffNet; two (41 %) keep half of it.
- Averaging both models gains nothing over MAEST.

## Mood

The raw numbers are no use: "party" is the highest for 148 of 200 songs, "sad" for none. Measured against a
threshold per mood (`choose.py`, `MOOD`, set on the first 200) they spread on the 800 others too: main mood
aggressive 31 %, happy 24 %, party 21 %, relaxed 16 %, sad 7 %; one mood for 571 songs, two for 208, three for 21.

## On the Pixel 6

A song of 4 minutes, four threads, the network only (no decoding, no mel bands), the slowest of three runs
(`bench/`):

| | Small cores (0–3), as a background job | Cores 0–5, as the foreground service | Memory |
|---|---|---|---|
| EffNet | 6.5 s | 5.3 s | 181 MB |
| MAEST, three windows | 28.5 s | 19.2 s | 788 MB |

## Licence and source (2026-12-08)

- essentia.upf.edu/models.html: "All the models created by the MTG are licensed under CC BY-NC-SA 4.0"; the authors'
  page of MAEST on Hugging Face says the same. The owner accepted it on 2026-11-28. The LICENSE file beside the models
  could not be fetched; a project that ships them says it names CC BY-NC-ND 4.0. The app would use EffNet and the mood
  models unchanged, which both allow. *Read on 2026-12-09:* its text is CC BY-NC-ND 4.0, though it links to the NC-SA legal
  code (SPEC-genre-mood, decision 1).
- The server answered about one request in four that evening, so the app cannot download from it.
- The copies measured are the originals byte for byte: EffNet and the five moods. The
  originals' descriptions confirm the order of the answers for four moods; that of "party" was not fetched.
  *2026-12-09:* it gives `non_party, party` (`niklastshiang/models`, `genre-mood/`): the answer is the second column,
  as `listen.py` reads it.

## Open

- MAEST's 788 MB inside the app, beside the rest of the job: measured only as a program over USB.
- The mel bands were Essentia's own; the app needs them in Rust, checked against these.
- How Symfonium reads several genres and moods.

## More moods: the Jamendo head (prepared on 2026-12-09, run on 2026-12-10)

The owner asked for more moods than five and chose a spike first (SPEC-genre-mood, "Open: more moods"). `jamendo.py`
puts the MTG-Jamendo mood/theme head on Discogs-EffNet beside the five: one multi-label head, 56 classes, 2,739,322 B,
SHA-256 `7d6270ac…99ef10ff`; its inputs are EffNet's 1280 embeddings of each patch, its outputs 56 activations from
0 to 1. Its own description gives PR-AUC 0.14 and ROC-AUC 0.76 on its test set.

- **The classes that are moods:** 30 of the 56 (`MOODS` in `jamendo.py`); themes and uses (advertising, christmas,
  film, trailer, …), tempo and form are left out. Claude's choice, for the owner.
- **The threshold:** each class's 90th percentile over the 800 others, so that it is said of about one song in ten;
  the best class over its threshold always, two more when they reach theirs, as rule 6.
- **The page:** 40 songs, the 30 of round 1 and 10 more of the sample; for each the five's answer and the head's, as X
  and Y in a random order; the owner taps every word that does not fit.

Tried on 2026-12-09 on made-up songs with the real head (60 songs, random embeddings): it loads, the 30 classes are
all among its 56, the page and the count work. No song of the owner's has been heard by it yet.

**Run on 2026-12-10** on the Linux PC (on the host, where ffmpeg and `.venv` are; the toolbox container has no
ffmpeg), over the first spike's 200 and 800 songs, 6 minutes each with four processes.

- **The head is unsure of everything.** The thresholds, each class's 90th percentile over the 800: 0.007 (hopeful) to
  0.136 (heavy) and 0.236 (energetic); 24 of the 30 are under 0.06.
- **The spread** over the 200: main mood love 25, energetic 22, party 18, heavy 16, cool 12, deep 12, fun 11, dream
  10, funny 8, meditative 8, and 19 more classes with 6 to 1; "relaxing" is never the main mood. One mood for 106
  songs, two for 28, three for 66.
- **The owner's verdict** (40 songs, every word that does not fit tapped; `jamendo.py verdict`):

  | | Main mood right | Words right | Words a song |
  |---|---|---|---|
  | The five moods | 28 of 40 | 40 of 55 (73 %) | 1.4 |
  | The Jamendo head | 37 of 40 | 65 of 71 (92 %) | 1.8 |

  Wrong words of the five: party 8 of 15, sad 3 of 5, happy 2 of 12, aggressive 1 of 16, relaxed 1 of 7. Wrong words
  of the head: party 2 of 6, sad 2 of 3, love 1 of 7, meditative 1 of 3; its other 22 classes on the page were
  never marked.
- **What the verdict does not say:** a word that is missing, only one that is wrong; a wide word (love, cool, deep,
  positive) is harder to call wrong than "party" or "sad". 40 songs, one judge; 26 of the 30 classes were said at
  most 4 times, 4 not at all (soft, romantic, powerful, upbeat).

**To run on the PC**, in `spikes/genre-mood` with the first spike's `work/`, `models/` and environment:

```sh
H=https://essentia.upf.edu/models/classification-heads/mtg_jamendo_moodtheme/mtg_jamendo_moodtheme-discogs-effnet-1
curl -fO "$H.onnx" -fO "$H.json" --output-dir models
python3 jamendo.py listen && python3 jamendo.py listen new   # about 25 minutes, four processes
python3 jamendo.py spread
python3 jamendo.py page                                      # work/jamendo-urteil.html, for the owner
python3 jamendo.py verdict "Falsch: …"                       # the owner's line
```
