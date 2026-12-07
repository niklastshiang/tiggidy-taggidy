# tempo-1: which method measures a song's tempo

Run on 2026-12-07 on the PC and the Pixel 6 (GrapheneOS, Android 17, over adb). Songs, paths and
single values stay in `work/` and `models/`, outside git.

**Result: `taktus` 0.1.0.** It is the best of the three on the songs, needs no model, and measures a
4-minute song in under 3 s on the small cores, decoding included. By SPEC-tempo rule 8 (at most
15 s) it can run in the background job.

## How often it is right

Within 4 % of the true tempo, over the whole song:

| | BPM value in the file (155 songs) | Tempo from a score (24 songs) | Both (179) |
|---|---|---|---|
| | right / with half and double | right / with half and double | right / with half and double |
| **`taktus` 0.1.0** | 88.4 % / 97.4 % | 62.5 % / 83.3 % | **84.9 % / 95.5 %** |
| `stratum-dsp` 2.2.0 | 78.7 % / 87.1 % | 58.3 % / 75.0 % | 76.0 % / 85.5 % |
| Beat This!, small | 71.6 % / 94.8 % | 70.8 % / 79.2 % | 71.5 % / 92.7 % |
| Beat This!, large (PC only) | 72.9 % / 97.4 % | not run | |

- **The bar** (SPEC-tempo: 90 % with half and double): `taktus` and the small network reach it over
  both sets, `stratum-dsp` does not. On the 24 scores alone nobody does.
- **The network's weak point is the level:** 20 % of the 155 songs come out at half the tempo.
  `taktus` has 5.8 % at half and 3.2 % at double.
- **The large network** is 1 to 3 points better than the small one; the size buys little here.

## On the Pixel 6

A song of 241 s (MP3) and one of 246 s (FLAC), four threads for the network; decoding and measuring
together, the slowest run, and the most memory the process held:

| | Small cores (0–3), as a background job | Cores 0–5, as the foreground service | Memory |
|---|---|---|---|
| **`taktus`** | 2.6 s | 0.8 s | 193 MB |
| `stratum-dsp` | 29 s | 7.2 s | 805 MB |
| Beat This!, small | 49 s | 28 s | 1572 MB |

The cores were set with `taskset`; three runs each, two for the network, within 0.5 s of each other.
Of `taktus`'s 2.6 s the decoding is 1.8, and its memory is the decoded song. A first series ran
while the app aligned lyrics and was thrown away; it says what the job meets beside the alignment
service: `taktus` 5.2 s at most.

## A part of the song

`taktus` over the middle 60 s: 87.1 % / 97.4 %; over 120 s: 86.5 % / 96.8 %; whole: 88.4 % / 97.4 %
(the 155 songs). A part does nearly as well but saves less than 1 s, because the core decodes the
whole song anyway. So: the whole song.

## From beats to a tempo (Beat This!)

Over the 155 songs, small network: the level most of the song has, then the average over it (SPEC-tempo,
"The spike", 6) 71.6 % / 94.8 %; the median gap 69.0 % / 92.3 %; the plain average 38.7 % / 49.0 %.
Stickler's finding holds: the plain average fails where the beat is lost. `taktus` gives a tempo
itself, so the app does not need this.

## Songs in 6/8 and 12/8

Four of the 24 scores, the beat taken as the dotted quarter. `taktus`: one right, two at three times
the tempo (the eighths), one at 1.87 times. None of the 155 others came out at triple or a third. ×2 and
÷2 do not mend three times the tempo: a question for the owner.

## What these numbers do not show

- **The files' BPM values** are from other programs and may be wrong or come from a similar method.
  Two songs are contradicted by all four candidates, which agree with each other; they were not
  tapped and count as wrong.
- **The scores' tempo** is the printed one; a recording can differ by a few percent. Four scores at
  exactly 120, MIDI's value for "not said", were left out.
- **The songs are the owner's:** much electronic music, hip-hop and rock; two classical pieces.
- `taktus`'s own confidence does not separate right from wrong well: eight misses lie between 0.04
  and 0.64, the median of all songs is 0.43.

## The crate (read on 2026-12-07)

- One file of 1130 lines, no dependency, no `unsafe`; Apache-2.0 with a NOTICE, which the app's
  notices must carry. Apache-2.0 fits GPL-3.0-or-later.
- **Young:** version 0.1.0 of 2026-10-09, one author, all commits from that day, 226 downloads, no
  star. No upkeep can be expected. The version is pinned, and one file without dependencies can be
  taken into the repository if it disappears.
- What it adds to the APK was not measured (its author names 70 KB as WebAssembly).

## How

- `bench/`: the core's decoder, mono mix and resampler; `ort` 2.0.0-rc.15 with ONNX Runtime 1.31.1.
  Checked on click tracks of 60, 90, 140 and 174 BPM: `taktus` within 0.06, the 60 as 120.
- The network: <https://github.com/danigb/beat-this-rs> (MIT), commit `1ae768e`, and its release
  `model-large`. SHA-256: small `a5f8d39d…`, large `5f810deb…`, mel `fdd59e65…`.
- `run.sh` measures, `judge.py` gives the table, `score.py` reads Stickler's scores (`WORK=work/score`).
