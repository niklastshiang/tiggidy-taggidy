# Spike genre-mood: are genre and mood right often enough?

Run on 2026-12-08 on the PC and the Pixel 6, over a random sample of 200 songs of the owner's music
(`~/Musik`, read only). The songs, their names and single values stay in `work/`, the models in `models/`,
both outside git.

**Result: yes, with MusicBrainz first and a model for the rest.** By the owner's verdict on 30 songs the
main genre is right for 26 with the larger model and for 24 with the small one (the intent asks for 25),
and the main mood for 29.

## The candidates

| | Size | Says | From |
|---|---|---|---|
| **EffNet** (Discogs-EffNet) | 18 MB, and 2.6 MB for five moods | 400 Discogs styles; aggressive, happy, party, relaxed, sad | copies on Hugging Face and GitHub, see "Open" |
| **MAEST** (30 s, quantised ONNX) | 92 MB | the same 400 styles, no mood | a conversion of the authors' model `mtg-upf/discogs-maest-30s-pw-73e-ts` (CC BY-NC-SA 4.0 there) |

Both take the same 96 mel bands at 16 kHz. EffNet heard the whole song, MAEST three windows of 30 s.

## The owner's verdict (30 songs, first in the random order, at most two by one artist)

The page named neither the files' own genres nor which model was which (`page.py`, `verdict.py`).

| | Right |
|---|---|
| MusicBrainz, where it has a precise genre | 17 of 17 |
| EffNet alone / where MusicBrainz has none / **after MusicBrainz** | 20 of 30 / 7 of 13 / **24 of 30** |
| MAEST alone / where MusicBrainz has none / **after MusicBrainz** | 21 of 30 / 9 of 13 / **26 of 30** |
| Mood | 29 of 30 |

Three songs (7, 8, 12) have the same main genre from both models and only one of the two marked wrong: there
the further genres seem to have counted. MusicBrainz knows all three, so the figures after it stay. "Alone" is
19 and 19 when the main genre only counts.

## Against the files' own genres (139 songs)

A yardstick, no truth. 19 songs whose genres look like EffNet's own answer are left out (`judge.py`).

| | First right | One of the best three right |
|---|---|---|
| EffNet | 36 % | 64 % |
| MAEST | 41 % | 71 % |

With the draft rules of `choose.py` (one genre, more only when sure) MAEST has a right genre 23 times where
EffNet has none, and 11 times the other way round (by chance: 6 %). Averaging both gains nothing over MAEST.
So MAEST is probably better, by a little; 30 songs alone would not show it.

## MusicBrainz

Asked as the app asks (same title and artist, length within 3 s). After 60 of the 200 songs: 47 found, a
precise genre from the recording or its album for 27, with the artist's genres for 36. To be completed.

## Mood

The raw numbers are no use: "party" is the highest for 148 of 200 songs, "sad" for none. Measured against a
threshold per mood (`choose.py`, `MOOD`) they spread: aggressive 73, party 82, happy 53, relaxed 40, sad 24;
one mood for 135 songs, two for 58, three for 7. The thresholds were set on this sample, which the 30 songs
are part of.

## On the Pixel 6

A song of 4 minutes, four threads, the network only (no decoding, no mel bands), the slowest of three runs
(`bench/`):

| | Small cores (0–3), as a background job | Cores 0–5, as the foreground service | Memory |
|---|---|---|---|
| EffNet | 6.5 s | 5.3 s | 181 MB |
| MAEST | 28.5 s | 19.2 s | 788 MB |

## Open

- **The original files:** essentia.upf.edu did not answer from the evening of 2026-12-08 on. The EffNet copy has
  the size the original's listing named before that; its content and the mood models are still to be compared.
- **The licence of EffNet and the mood models:** CC BY-NC-SA 4.0 on the website according to
  `docs/evaluation.md`, CC BY-NC-ND 4.0 in the LICENSE file beside the models according to a project that ships
  them. To be read at the source before the spec.
- The order of the mood models' two answers comes from two other projects that agree, not from the original.
- The mel bands were Essentia's own; the app needs them in Rust, checked against these.
