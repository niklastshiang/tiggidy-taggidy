# Spike: alignment accuracy (does it need vocal separation?)

Measured on 2026-11-28 on the Linux desktop (12 cores, no GPU). This is the accuracy half of the
question in `docs/evaluation.md`; the phone timing half is in `../alignment-phone/RESULTS.md`.
Spike code, not product code.

## Answer

- **Demucs is not needed for most songs, but it matters for hard electronic music.** On rap,
  pop and rock, MMS on the plain mix is as good as MMS on separated vocals. This excludes the
  one song whose reference is shifted. Rap: median 0.23 s vs 0.26 s, 86 % vs 86 % within 1 s,
  6 % vs 6 % beyond 3 s. Pop and rock: median 0.24 s vs 0.24 s, 89 % vs 89 % within 1 s. On the
  four hard-dance/hardstyle songs, separation cuts the share of lines more than 3 s off from
  29 % to 13 % and the mean error from 3.9 s to 1.5 s. That is 4 songs and 144 lines: a strong
  hint, not proof.
- **Whisper (C) places lines less accurately than MMS, but is safer when it answers.** It leaves
  20-40 % of the lines without a timestamp (more on fast rap). The lines it does place are
  less often grossly wrong: about 4 % beyond 3 s for `base`, versus 8-10 % for MMS, both
  without Run This Town. Its accuracy within 0.5 s is much lower, because Whisper word times
  are coarse.
- **The confidence from MMS is only a weak warning.** The 20 % least confident lines hold 24-26 %
  of >3 s errors against a base rate of 8-13 %, and catch 37-63 % of them. One third to one
  half of the grossly wrong lines are not flagged.
- **The risk is the gross error, not the 0.3 s jitter.** Wrong lines are far off (8-60 s) and
  follow a few patterns; see Observations.

## Setup

- **Songs:** 12 from `~/Musik/Sync` (read only), each with synchronised lyrics from LRCLIB whose
  duration is within 2 s of the file (all 12 are within 1.5 s). Of 36 candidates, 31 had a usable LRCLIB match
  (the others had no synced lyrics). Chosen: 4 hard electronic (hardstyle, hard
  dance, hardcore techno; sparse or shouted text), 4 rap / fast text (3 German, 1 English), 4 pop/rock
  (2 German, 2 English). In total 5 German and 7 English songs.
- **Reference:** the LRCLIB line timestamps. Lines without any letter (for example a bare
  music note) are dropped. 687 lines in total. The plain text given to every method is the same
  line list with timestamps removed.
- **Text normalisation (for MMS):** lower case; ä->ae, ö->oe, ü->ue, ß->ss; typographic
  apostrophes -> `'`; accents removed (NFKD); everything except `a-z` and `'` removed (digits,
  punctuation, spaces). So a spoken number is simply lost. MMS has no space symbol, so each line
  is a run of letters.
- **A (Demucs + MMS):** `demucs` 4.1.0 from PyPI (adefossez fork), `htdemucs`, stereo 44.1 kHz,
  `shifts=0`, `split=True`, overlap 0.25 (as on the phone), PyTorch 2.15 CPU, 12 threads.
  Vocals are down-mixed to mono and resampled to 16 kHz with torchaudio, then aligned as in B.
- **B (MMS on the mix):** `mms.onnx` through onnxruntime 1.32 (CPU, 12 intra-op threads). The audio
  is mono 16 kHz, cut into 10 s pieces without overlap, each piece normalised to zero mean and unit
  variance, and the emissions concatenated (20 ms frames). Log-softmax over the 28 outputs, then a
  zero (log-prob 0) `*` column as in the torchaudio MMS_FA tutorial. Alignment with
  `torchaudio.functional.forced_align`, with a `*` token at the start, between every two lines and at
  the end, so that instrumental stretches can be absorbed by `*`. A line's timestamp is the start of its
  first character. **Line confidence** = mean over its characters of the mean per-frame probability of
  that character's span.
  On one song (Shape of You) a quick check preferred per-piece normalisation and the `*` tokens (median
  0.22 s, 0 % >3 s, versus 0.24 s and 5 % without both); not tested on more songs.
- **C (Whisper):** `faster-whisper` 1.2.1, int8, 12 threads, models `tiny` and `base`, language
  given (de/en), beam 5, word timestamps, no VAD, no conditioning on earlier text. Matching: every
  Whisper word is normalised the same way; for each lyric line a dynamic programme picks, monotonic in
  time and without overlap, a window of consecutive Whisper words (line word count -2 to +3) that
  maximises the sum of (similarity - 0.6), where similarity is the RapidFuzz character ratio
  between the normalised line and the joined words. Windows below similarity 0.6 are not used and the
  line gets **no timestamp**. The timestamp is the start of the first matched word. The confidence is the
  similarity. Thresholds 0.5 and 0.7 are shown as sensitivity. C was also run on the separated
  vocals (`C-*-vocals`).
- **Metrics:** absolute error of the line start against LRCLIB. "<= x s" columns count a line
  without timestamp as a miss (share of all lines). ">3 s (of aligned)" is the share among lines that got a
  timestamp. Signed offset = predicted minus reference, median per song.
  "After per-song offset" removes each song's median signed offset first.

## Results, all variants (687 lines, 12 songs)

| Variant | Lines | Median err (s) | Mean err (s) | <=0.3 s | <=0.5 s | <=1.0 s | >3 s (of aligned) | >3 s (of all lines) | No timestamp | Median err after per-song offset (s) |
|---|---|---|---|---|---|---|---|---|---|---|
| A | 687 | 0.30 | 1.20 | 50% | 62% | 77% | 13% | 13% | 0% | 0.21 |
| B | 687 | 0.33 | 1.73 | 47% | 60% | 74% | 15% | 15% | 0% | 0.23 |
| C-tiny-mix | 687 | 0.41 | 1.83 | 25% | 36% | 48% | 13% | 8% | 38% | 0.28 |
| C-tiny-mix@0.5 | 687 | 0.41 | 1.61 | 27% | 39% | 52% | 11% | 7% | 33% | 0.27 |
| C-tiny-mix@0.7 | 687 | 0.39 | 1.52 | 22% | 32% | 41% | 12% | 6% | 47% | 0.24 |
| C-tiny-vocals | 687 | 0.36 | 1.10 | 28% | 39% | 52% | 10% | 7% | 36% | 0.23 |
| C-tiny-vocals@0.5 | 687 | 0.36 | 0.94 | 30% | 43% | 57% | 9% | 6% | 30% | 0.23 |
| C-tiny-vocals@0.7 | 687 | 0.36 | 1.18 | 25% | 35% | 46% | 11% | 6% | 43% | 0.24 |
| C-base-mix | 687 | 0.35 | 1.21 | 34% | 46% | 61% | 11% | 8% | 24% | 0.24 |
| C-base-mix@0.5 | 687 | 0.35 | 1.10 | 35% | 48% | 64% | 10% | 8% | 20% | 0.26 |
| C-base-mix@0.7 | 687 | 0.34 | 0.99 | 32% | 42% | 56% | 9% | 6% | 31% | 0.24 |
| C-base-vocals | 687 | 0.35 | 1.11 | 36% | 49% | 64% | 10% | 8% | 20% | 0.25 |
| C-base-vocals@0.5 | 687 | 0.36 | 1.10 | 37% | 49% | 65% | 10% | 8% | 18% | 0.25 |
| C-base-vocals@0.7 | 687 | 0.34 | 1.15 | 33% | 45% | 57% | 10% | 7% | 29% | 0.25 |

Reading: A and B always align every line (the CTC alignment must place all of them), so the gross
errors show up as wrong timestamps. C leaves lines out instead. `@0.5` and `@0.7` are the
similarity threshold of the Whisper matching (default 0.6).

### Does the confidence find the gross errors?

Per song, the 20 % lines with the lowest confidence (similarity for C, among aligned lines), pooled over songs.

| Variant | Base rate >3 s | >3 s in flagged 20 % | Share of all >3 s lines caught | AUROC (conf of good > bad) |
|---|---|---|---|---|
| A | 13% | 26% (37/140) | 42% (37/89) | 0.70 |
| B | 15% | 27% (38/140) | 37% (38/102) | 0.67 |
| C-tiny-mix | 13% | 16% (14/88) | 25% (14/55) | 0.55 |
| C-tiny-mix@0.5 | 11% | 11% (11/97) | 22% (11/49) | 0.59 |
| C-tiny-mix@0.7 | 12% | 10% (8/77) | 18% (8/44) | 0.50 |
| C-tiny-vocals | 10% | 12% (11/93) | 24% (11/46) | 0.51 |
| C-tiny-vocals@0.5 | 9% | 13% (13/102) | 30% (13/44) | 0.52 |
| C-tiny-vocals@0.7 | 11% | 12% (10/82) | 23% (10/43) | 0.53 |
| C-base-mix | 11% | 11% (12/110) | 21% (12/56) | 0.55 |
| C-base-mix@0.5 | 10% | 9% (10/114) | 19% (10/54) | 0.53 |
| C-base-mix@0.7 | 9% | 9% (9/100) | 21% (9/42) | 0.58 |
| C-base-vocals | 10% | 7% (8/114) | 15% (8/55) | 0.51 |
| C-base-vocals@0.5 | 10% | 8% (10/118) | 18% (10/57) | 0.51 |
| C-base-vocals@0.7 | 10% | 6% (6/101) | 12% (6/51) | 0.52 |

The AUROC is the chance that a random good line has a higher confidence than a random >3 s line (0.5 = no signal).

### Sensitivity: without Run This Town

LRCLIB's timestamps for Jay-Z, Rihanna, Kanye West - *Run This Town* are about 2.9-3.5 s earlier than every
method places them, with a constant offset, in all variants (A: -2.88 s, B: -2.80 s, Whisper: -3.1 to -3.5 s).
Three unrelated methods agree, so it is almost certainly the reference (a different edit of the
song, or a mis-timed lyric file) and not the models. This song alone holds 43 of the 89 >3 s lines of
A. Totals without it:

| Variant | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | >3 s in flagged 20 % | share of >3 s caught | AUROC |
|---|---|---|---|---|---|---|---|---|---|---|---|
| A | 602 | 0.26 | 0.93 | 57% | 71% | 86% | 8% | 0% | 24% | 63% | 0.90 |
| B | 602 | 0.28 | 1.54 | 53% | 68% | 83% | 10% | 0% | 26% | 52% | 0.83 |
| C-tiny-mix | 602 | 0.33 | 1.64 | 28% | 41% | 53% | 7% | 39% | 8% | 26% | 0.50 |
| C-tiny-mix@0.5 | 602 | 0.33 | 1.39 | 30% | 44% | 57% | 4% | 35% | 6% | 31% | 0.66 |
| C-tiny-mix@0.7 | 602 | 0.33 | 1.30 | 25% | 36% | 46% | 6% | 48% | 6% | 20% | 0.42 |
| C-tiny-vocals | 602 | 0.30 | 0.80 | 31% | 44% | 57% | 4% | 37% | 5% | 29% | 0.50 |
| C-tiny-vocals@0.5 | 602 | 0.31 | 0.64 | 34% | 49% | 63% | 3% | 30% | 8% | 58% | 0.65 |
| C-tiny-vocals@0.7 | 602 | 0.31 | 0.90 | 28% | 40% | 51% | 4% | 43% | 8% | 40% | 0.55 |
| C-base-mix | 602 | 0.29 | 0.92 | 39% | 52% | 68% | 4% | 23% | 5% | 25% | 0.51 |
| C-base-mix@0.5 | 602 | 0.30 | 0.82 | 40% | 54% | 72% | 3% | 19% | 3% | 18% | 0.44 |
| C-base-mix@0.7 | 602 | 0.27 | 0.66 | 36% | 48% | 63% | 2% | 31% | 3% | 38% | 0.44 |
| C-base-vocals | 602 | 0.29 | 0.81 | 41% | 55% | 72% | 4% | 20% | 4% | 20% | 0.45 |
| C-base-vocals@0.5 | 602 | 0.30 | 0.81 | 41% | 56% | 73% | 4% | 18% | 5% | 25% | 0.43 |
| C-base-vocals@0.7 | 602 | 0.28 | 0.86 | 38% | 51% | 64% | 4% | 29% | 2% | 11% | 0.37 |

### By genre group (without Run This Town)

| Group | Variant | Lines | Median (s) | Mean (s) | <=0.5 s | <=1.0 s | >3 s (aligned) | No ts |
|---|---|---|---|---|---|---|---|---|
| electronic | A | 144 | 0.33 | 1.49 | 65% | 81% | 13% | 0% |
| electronic | B | 144 | 0.46 | 3.86 | 53% | 67% | 29% | 0% |
| electronic | C-tiny-mix | 144 | 0.43 | 2.99 | 34% | 48% | 15% | 38% |
| electronic | C-base-mix | 144 | 0.48 | 1.21 | 38% | 64% | 5% | 25% |
| electronic | C-base-vocals | 144 | 0.44 | 1.03 | 42% | 63% | 9% | 21% |
| rap (3 German) | A | 180 | 0.26 | 0.93 | 68% | 86% | 6% | 0% |
| rap (3 German) | B | 180 | 0.23 | 0.93 | 69% | 86% | 6% | 0% |
| rap (3 German) | C-tiny-mix | 180 | 0.25 | 2.38 | 29% | 38% | 3% | 57% |
| rap (3 German) | C-base-mix | 180 | 0.26 | 0.86 | 41% | 56% | 2% | 39% |
| rap (3 German) | C-base-vocals | 180 | 0.33 | 1.25 | 49% | 69% | 4% | 24% |
| pop+rock | A | 278 | 0.24 | 0.64 | 75% | 89% | 6% | 0% |
| pop+rock | B | 278 | 0.24 | 0.73 | 75% | 89% | 4% | 0% |
| pop+rock | C-tiny-mix | 278 | 0.31 | 0.74 | 51% | 65% | 4% | 28% |
| pop+rock | C-base-mix | 278 | 0.22 | 0.82 | 67% | 78% | 5% | 12% |
| pop+rock | C-base-vocals | 278 | 0.22 | 0.45 | 66% | 77% | 2% | 17% |

## Per song

Signed offset is predicted minus LRCLIB. Songs are listed with LRCLIB's artist and title.

### A (Demucs + MMS)

| Song | Group | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | Median signed offset |
|---|---|---|---|---|---|---|---|---|---|---|
| Sefa - One Tribe (Defqon.1 2019 Anthem) | electronic | 15 | 0.21 | 0.91 | 73% | 87% | 93% | 7% | 0% | +0.10 |
| Scooter/Harris & Ford - God Save The Rave | electronic | 49 | 0.50 | 2.38 | 16% | 51% | 76% | 18% | 0% | -0.40 |
| Scooter - J'adore Hardcore | electronic | 35 | 0.16 | 1.20 | 69% | 77% | 86% | 14% | 0% | +0.03 |
| Harris & Ford x KYANU x DJ Gollum - Welcome to the Club | electronic | 45 | 0.31 | 0.94 | 49% | 64% | 80% | 9% | 0% | -0.25 |
| Capital Bra & Samra - Tilidin | rap | 65 | 0.13 | 0.16 | 88% | 98% | 100% | 0% | 0% | -0.09 |
| Haftbefehl - 069 | rap | 46 | 0.15 | 0.87 | 76% | 83% | 87% | 7% | 0% | +0.00 |
| Olexesh - Gopnik | rap | 69 | 0.72 | 1.69 | 14% | 30% | 72% | 12% | 0% | +0.70 |
| Jay‐Z feat. Rihanna & Kanye West - Run This Town | rap | 85 | 3.09 | 3.15 | 1% | 4% | 11% | 51% | 0% | -2.88 |
| Ed Sheeran - Shape of You (instrumental) | pop | 92 | 0.20 | 0.88 | 67% | 71% | 79% | 11% | 0% | -0.14 |
| Linkin Park - In the End | rock | 55 | 0.53 | 0.55 | 27% | 47% | 91% | 0% | 0% | +0.49 |
| Alligatoah - Willst du | pop | 77 | 0.19 | 0.36 | 77% | 92% | 96% | 3% | 0% | -0.17 |
| Hämatom - Wir sind keine Band | rock | 54 | 0.20 | 0.71 | 74% | 87% | 93% | 7% | 0% | -0.09 |

### B (MMS on the mix)

| Song | Group | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | Median signed offset |
|---|---|---|---|---|---|---|---|---|---|---|
| Sefa - One Tribe (Defqon.1 2019 Anthem) | electronic | 15 | 0.23 | 6.85 | 60% | 73% | 80% | 20% | 0% | +0.21 |
| Scooter/Harris & Ford - God Save The Rave | electronic | 49 | 0.61 | 2.29 | 16% | 45% | 71% | 22% | 0% | -0.43 |
| Scooter - J'adore Hardcore | electronic | 35 | 0.37 | 5.16 | 43% | 51% | 57% | 40% | 0% | +0.33 |
| Harris & Ford x KYANU x DJ Gollum - Welcome to the Club | electronic | 45 | 0.44 | 3.54 | 38% | 58% | 64% | 31% | 0% | -0.19 |
| Capital Bra & Samra - Tilidin | rap | 65 | 0.12 | 0.15 | 86% | 98% | 100% | 0% | 0% | -0.08 |
| Haftbefehl - 069 | rap | 46 | 0.12 | 0.55 | 83% | 89% | 91% | 4% | 0% | +0.00 |
| Olexesh - Gopnik | rap | 69 | 0.74 | 1.90 | 14% | 29% | 68% | 12% | 0% | +0.72 |
| Jay‐Z feat. Rihanna & Kanye West - Run This Town | rap | 85 | 2.86 | 3.08 | 2% | 4% | 9% | 47% | 0% | -2.80 |
| Ed Sheeran - Shape of You (instrumental) | pop | 92 | 0.22 | 0.38 | 63% | 74% | 88% | 0% | 0% | -0.12 |
| Linkin Park - In the End | rock | 55 | 0.49 | 1.09 | 29% | 51% | 87% | 4% | 0% | +0.48 |
| Alligatoah - Willst du | pop | 77 | 0.22 | 0.46 | 71% | 88% | 92% | 4% | 0% | -0.18 |
| Hämatom - Wir sind keine Band | rock | 54 | 0.20 | 1.36 | 72% | 83% | 89% | 9% | 0% | -0.10 |

### C-tiny-mix (Whisper tiny on the mix)

| Song | Group | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | Median signed offset |
|---|---|---|---|---|---|---|---|---|---|---|
| Sefa - One Tribe (Defqon.1 2019 Anthem) | electronic | 15 | 0.30 | 0.34 | 40% | 60% | 73% | 0% | 27% | +0.15 |
| Scooter/Harris & Ford - God Save The Rave | electronic | 49 | 0.56 | 1.85 | 20% | 31% | 53% | 12% | 31% | -0.41 |
| Scooter - J'adore Hardcore | electronic | 35 | 0.48 | 3.30 | 14% | 29% | 40% | 16% | 46% | +0.11 |
| Harris & Ford x KYANU x DJ Gollum - Welcome to the Club | electronic | 45 | 0.41 | 5.48 | 22% | 33% | 40% | 24% | 44% | -0.41 |
| Capital Bra & Samra - Tilidin | rap | 65 | 0.16 | 0.25 | 60% | 74% | 83% | 0% | 15% | +0.08 |
| Haftbefehl - 069 | rap | 46 | 0.61 | 47.24 | 2% | 2% | 4% | 33% | 93% | +0.61 |
| Olexesh - Gopnik | rap | 69 | 0.84 | 1.50 | 1% | 6% | 17% | 5% | 71% | +0.79 |
| Jay‐Z feat. Rihanna & Kanye West - Run This Town | rap | 85 | 3.11 | 3.00 | 2% | 4% | 11% | 52% | 27% | -3.11 |
| Ed Sheeran - Shape of You (instrumental) | pop | 92 | 0.21 | 0.24 | 39% | 48% | 53% | 0% | 47% | +0.18 |
| Linkin Park - In the End | rock | 55 | 0.55 | 0.61 | 22% | 45% | 84% | 0% | 5% | +0.55 |
| Alligatoah - Willst du | pop | 77 | 0.28 | 1.39 | 47% | 62% | 70% | 14% | 16% | +0.16 |
| Hämatom - Wir sind keine Band | rock | 54 | 0.35 | 0.44 | 28% | 46% | 59% | 0% | 37% | +0.22 |

### C-base-mix (Whisper base on the mix)

| Song | Group | Lines | Median err | Mean err | <=0.3 | <=0.5 | <=1.0 | >3 s (aligned) | No ts | Median signed offset |
|---|---|---|---|---|---|---|---|---|---|---|
| Sefa - One Tribe (Defqon.1 2019 Anthem) | electronic | 15 | 0.58 | 0.80 | 27% | 33% | 67% | 9% | 27% | -0.13 |
| Scooter/Harris & Ford - God Save The Rave | electronic | 49 | 0.60 | 1.42 | 14% | 27% | 57% | 5% | 22% | -0.58 |
| Scooter - J'adore Hardcore | electronic | 35 | 0.32 | 1.50 | 29% | 51% | 57% | 4% | 34% | -0.21 |
| Harris & Ford x KYANU x DJ Gollum - Welcome to the Club | electronic | 45 | 0.43 | 0.92 | 29% | 42% | 76% | 3% | 20% | -0.43 |
| Capital Bra & Samra - Tilidin | rap | 65 | 0.19 | 0.24 | 68% | 80% | 91% | 0% | 9% | -0.14 |
| Haftbefehl - 069 | rap | 46 | 0.25 | 3.73 | 22% | 22% | 26% | 14% | 70% | +0.05 |
| Olexesh - Gopnik | rap | 69 | 0.68 | 0.76 | 9% | 17% | 43% | 0% | 46% | +0.68 |
| Jay‐Z feat. Rihanna & Kanye West - Run This Town | rap | 85 | 3.45 | 3.30 | 0% | 1% | 7% | 57% | 26% | -3.45 |
| Ed Sheeran - Shape of You (instrumental) | pop | 92 | 0.16 | 1.29 | 57% | 66% | 70% | 7% | 24% | -0.06 |
| Linkin Park - In the End | rock | 55 | 0.35 | 0.43 | 47% | 64% | 93% | 0% | 0% | +0.30 |
| Alligatoah - Willst du | pop | 77 | 0.17 | 0.95 | 51% | 62% | 74% | 12% | 13% | -0.02 |
| Hämatom - Wir sind keine Band | rock | 54 | 0.31 | 0.46 | 46% | 76% | 85% | 0% | 4% | -0.16 |

The other Whisper variants (vocals, thresholds) are in `work/tables.md` and `work/metrics.json`
after a run.

### Songs

| Song | Language | Group |
|---|---|---|
| Sefa - One Tribe (Defqon.1 2019 Anthem) | en | electronic, hardstyle anthem, sparse vocals |
| Scooter & Harris & Ford - God Save The Rave | en | electronic, hard dance, shouted vocals |
| Scooter - J'adore Hardcore | en | electronic, hardcore techno, shouted vocals |
| Harris & Ford, KYANU, DJ Gollum - Welcome to the Club | en | electronic, hard dance with sung vocals |
| Capital Bra & Samra - Tilidin | de | rap, fast |
| Haftbefehl - 069 | de | rap, fast |
| Olexesh - Gopnik | de | rap |
| Jay-Z, Rihanna, Kanye West - Run This Town | en | hip-hop with sung hook |
| Ed Sheeran - Shape of You | en | pop |
| Linkin Park - In the End | en | rock / nu-metal with rap verses |
| Alligatoah - Willst du | de | pop / rap-pop |
| Haematom - Wir sind keine Band | de | metal / rock |

(The LRCLIB title of the Shape of You entry carries the word "instrumental"; the lyrics and timing match the
vocal track well, 0.2 s median.)

## Run time on this machine

12 threads, no GPU, PyTorch 2.15 CPU, onnxruntime 1.32 CPU, faster-whisper int8. The main run
overlapped with a C++ compile on the same machine (load average above 16 in the first half), so its
timings are inflated and noisy (Demucs 280-290 s per song at the start, 75-100 s later). Clean figures
come from `retime.py`: 3 songs of 172, 219 and 234 s (mean 208 s), one process, only a small
background VM running.

| Step | Mean seconds per 208 s song | Per minute of audio |
|---|---|---|
| Demucs htdemucs (separation only) | 69 (64-72) | 20 s |
| MMS ONNX + alignment, on the mix (B) | 13 (9-17) | 3.8 s |
| MMS ONNX + alignment, on the vocals | 14 (9-17) | 4.0 s |
| **A in total** (decode + Demucs + MMS) | about 83 | about 24 s |
| **B in total** | about 13 | about 3.8 s |
| Whisper tiny on the mix | 14 (6-20) | 4.0 s |
| Whisper base on the mix | 19 (13-26) | 5.5 s |

Demucs is about 83 % of A. Whisper times vary with the number of words it finds; matching takes
well under a second. Memory was not measured on this machine (the phone spike has it). A 12-thread
desktop is not the phone: the phone spike measured 2.5-3.5 min per song for A and about 31 s for B.

## Observations

1. **Where the gross errors come from.** In the 46 (A) to 62 (B) lines that are more than 3 s off outside
   Run This Town, almost all sit in two patterns. (a) *Short repeated lines in sparse songs*, for example the
   hardstyle anthem has "One tribe" (ref 84 s) placed at 145 s by B and "Defqon.1" at 153 s instead of 124 s: a
   line that occurs several times lands on the wrong occurrence when the lines before and after are
   missing in the audio. (b) *Tail drift*: when the song ends with repeated lines that the lyrics list
   but the audio does not sing the same way, the last 5-9 lines pile up 8-12 s late (God Save the Rave, A:
   lines 8-13 s late at the end; Welcome to the Club, last two lines 5-7 s late). Both give the app a
   wrong timestamp that looks confident.
2. **Constant offsets are mostly the reference.** Olexesh - Gopnik is +0.7 s in A, B and Whisper alike; Linkin
   Park +0.3 to +0.5 s; Run This Town -2.9 s. After removing each song's median offset, A has a median error of 0.21 s
   and B 0.23 s on all songs; 8 % (A) and 11 % (B) of lines are still more than 3 s off.
3. **Rap is fine for MMS even without separation**, German rap included: median 0.23-0.26 s, 86 % within
   1 s, 6 % >3 s for both A and B. Whisper loses the fast rap: Haftbefehl 69 got 70 % (base) to 93 % (tiny)
   of its lines without a timestamp.
4. **Pop and rock: no gain from separation** (both about 0.24 s median, 75 % within 0.5 s). `base`
   on separated vocals had the lowest mean error in this group (0.45 s) but leaves 17 % of lines open.
5. **MMS confidence is low in absolute value on loud music** (0.05-0.2 even for lines aligned
   to 0.3 s) and high on clean passages. It works as a ranking inside one song, not as a threshold
   across songs. All lines of a hard-dance chorus are low, right or wrong.
6. **Whisper on separated vocals** helped `base` slightly (fewer missing lines 24 % -> 20 %, mean
   error 1.21 -> 1.11 s) and `tiny` somewhat (mean 1.83 -> 1.10 s). The differences are small and
   not tested for significance.
7. **Whisper tiny vs base:** `base` places clearly more lines (24 % vs 38 % without timestamp) and is closer
   to MMS accuracy (within 1 s: 61 % vs 48 %). `tiny` is not good enough.
8. **Frame timing:** no half-frame correction is applied to MMS times (20 ms frames); the receptive-field
   delay is not examined. It would be under 0.05 s and is far below the LRCLIB jitter.

## Limits of this measurement

- 12 songs, 687 lines, 4 per genre group. Per-song and per-group numbers are anecdotal; one song
  (Run This Town) alone moves the pooled numbers a lot.
- The reference is human-timed LRCLIB data with unknown per-line error, at least 0.1-0.3 s, and
  at least one wrong file. Errors below about 0.3 s cannot be judged; the 3 s limit can.
- Song selection: songs came from one personal library, from folders with mostly electronic and rap
  music, and had to exist in LRCLIB with synced lyrics (a bias toward popular songs). The candidate list
  was chosen by title, and the final 12 before any alignment result was seen, but no songs were swapped
  afterwards.
- Lyrics are the ones LRCLIB has: they list the lines, so the problem of wrong or missing lines in
  plain lyrics from other sources is not measured.
- Demucs ran with `shifts=0`; the library default (`shifts=1`) is slower and may be slightly better. Only
  `htdemucs`, not the 6-source or fine-tuned models.
- The MMS model is the 8-bit-quantised one from the phone spike (CC BY-NC 4.0, probe only). Normalisation choices
  (per-piece normalisation, `*` tokens) were checked on one song only. 10 s pieces without overlap
  can hurt at the piece boundaries; not isolated.
- Confidence was one definition (mean character probability); other definitions (minimum,
  gap-based, agreement between A and B) were not tried.
- Whisper only with beam 5 and int8; matching parameters (window sizes, 0.6) were not tuned. Whisper models are
  downloaded weights, used as measurement samples only.
- Timings from a shared, loaded machine; the clean re-timing has three songs only.

## How to repeat

```sh
export PATH=$PATH:/home/linuxbrew/.linuxbrew/bin
cd spikes/alignment-quality
uv sync                          # Python 3.13, CPU torch, onnxruntime, faster-whisper, demucs
python3 fetch_lrclib.py          # reads candidates.txt, queries LRCLIB (0.6 s apart), writes work/lrclib/
uv run python select_songs.py    # writes work/songs.json from the list in common.py
uv run python run_align.py       # variants A and B (Demucs on 12 songs takes about 20-60 min)
for m in tiny base; do for s in mix vocals; do uv run python run_whisper.py $m $s; done; done
uv run python evaluate.py        # writes work/metrics.json and work/tables.md
uv run python genre_tables.py
uv run python retime.py          # optional clean timing on 3 songs
```

`quick.py` is the normalisation check. Audio is only read from `~/Musik/Sync`; everything written goes
to `work/` (about 330 MB: decoded mixes, separated vocals, Whisper transcripts, predictions).
LRCLIB requests use the User-Agent `lyrics-alignment-spike/0` and nothing else about the user.
