# quality-2: can the audio alone tell fake quality from real quality

Run on 2026-12-11 on the PC (12 cores, Python 3.15, numpy; ffmpeg with libmp3lame and its native AAC
encoder). Songs, paths and single values stay in `~/.cache/tiggidy-spike-quality/`, outside git. Scripts:
`README.md`.

**Result: a cutoff measure works for fakes made from an MP3 at 128 kbit/s and is only a hint for fakes made
from 192.** Mornye's estimator (ported) finds 100 % of the 128 kbit/s fakes and 96 % of the 192 ones (as
yellow), and flags 0.7 % of the real lossless files red. On the real lossy files it flags 2.0 % red (6 of
300), which is above the intent's 1 %; those six all end at about 16 kHz, so they are probably fakes
themselves, and the owner must judge them (below). The simple estimator is worse on lossy files and
cannot be tuned to the bar there.

## Corpus and fakes

- The library: 1799 files (1281 MP3, 496 FLAC, 20 M4A, 2 WAV); none of them ALAC (the M4A are AAC).
  Eligible: 498 lossless (FLAC, WAV), 1152 lossy with a high bitrate (MP3 >= 256 kbit/s, AAC >= 192).
- **Real, assumed real** (assumption: nothing in the owner's library is a fake; the intent says the same, but
  see the flagged files): 300 lossless (285 FLAC 44.1 kHz, 10 FLAC 96 kHz, 4 FLAC 48 kHz, 1 WAV; 1 mono) and 300
  lossy (284 MP3 44.1 kHz, 12 MP3 48 kHz, 4 AAC 44.1 kHz). `random.Random(20261211).sample`, per kind, over
  the paths in sorted order.
- **Fakes** (windows, see "Method"): 150 lossless sources (stereo, <= 48 kHz, > 30 s; shuffled with seed
  20261212) -> MP3 128 and MP3 192 (libmp3lame CBR) -> FLAC: **300 lossless fakes**. 100 other sources ->
  MP3 128 -> MP3 320 and AAC 256 (ffmpeg's native `aac`): **200 lossy fakes**. Extra: 60 of those sources
  through MP3 **192** -> MP3 320 / AAC 256: 120 more.

## Method

Per song three windows of 20 s at 1/4, 1/2 and 3/4 of the duration, decoded to mono at the file's own rate
(60 s in all; 2580 FFT frames at 44.1 kHz). Fakes are cut and encoded as three windows (not a whole song), so
encoder start-up effects are in them, a whole-song encode would not differ in the cutoff.
Spectrum: Hann, FFT 2048, hop 1024, full-scale sine = 0 dB.

- **(a) simple:** the median over the frames of the dB spectrum (a mean of the power is ruled by a few clicks
  and clipped peaks: their leakage filled the empty band above the cutoff in a first try and made every
  cutoff 22 kHz), smoothed over 200 Hz; the cutoff is the highest bin above 10 kHz within N dB of the median
  level between 10 and 15 kHz. N = 30, 40, 50, 60 tried.
- **(b) Mornye** (`estimate_spectral_cutoff`, LGPL-3.0, read 2026-12-11), ported line by line to Python
  (`estimators.py`) and fed with an 8-bit spectrogram made the way ffmpeg's picture is described: 1024 rows
  (21.5 Hz each at 44.1 kHz), one column per frame, intensity = (dB + 120) / 120 * 255. The exact picture the
  Mornye app feeds it was not available, so the parameters (FFT size, 120 dB range) are my guess; a Rust
  port needs its own tests against this one. It returns a frequency, "no edge" (= Nyquist), or nothing
  (`None`: no clear edge and a high band that falls off gradually, or too quiet).

## Cutoff by group (Mornye, kHz; min / median / max)

| Group | n | cutoff |
|---|---|---|
| Fake FLAC from MP3 128 | 150 | 16.0 / 16.6 / 16.9 |
| Fake FLAC from MP3 192 | 150 | 16.0 / 18.7 / 19.0 |
| Fake MP3 320 from MP3 128 | 100 | 16.0 / 16.8 / 16.8 |
| Fake AAC 256 from MP3 128 | 98 | 16.0 / 16.8 / 17.0 |
| Fake MP3 320 / AAC 256 from MP3 192 | 60 + 60 | 17.5 / 18.8 / 19.5 |
| Real lossless | 300 (15 `None`) | p5 19.2, p25 21.1, median 22.0 |
| Real lossy | 300 (2 `None`) | p5 18.9, p25 20.1, median 20.2 |

Lame's lowpass shows as 16.6-16.8 kHz for 128 and 18.7-19.0 for 192 (the estimator puts the edge in the
middle of the roll-off, 0.2-0.7 kHz after the nominal lowpass). A fake made from 128 is therefore cleanly
separated (max 17.0) from every real lossless file but two. A fake made from 192 sits at 18.7-19.5, where
13 real lossless files (4.3 %) and 17 real lossy ones (5.7 %) also end.

## The two estimators, same rules

Rules: red when the cutoff <= 17.25 kHz, yellow up to 19.0 kHz (a). Percent of the files; "fakes" is red /
yellow; "from 192" are the extra lossy fakes.

| Estimator | Real lossless red / yel | Fake lossless red / yel | Real lossy red / yel | Fake lossy red / yel | Lossy from 192 red / yel |
|---|---|---|---|---|---|
| **Mornye** | 0.7 / 3.7 | 51.7 / 48.0 (= 99.7) | 2.0 / 3.7 | 99.0 / 0.0 | 0.0 / 96.7 |
| simple N=30 | 0.3 / 3.7 | 71.0 / 28.7 (= 99.7) | 9.0 / 18.7 | 97.0 / 0.0 | 37.5 / 62.5 |
| simple N=40 | 0.0 / 0.0 | 59.3 / 35.0 (= 94.3) | 6.3 / 13.0 | 97.0 / 0.0 | 26.7 / 73.3 |
| simple N=50 | 0.0 / 0.0 | 49.7 / 35.7 (= 85.3) | 4.3 / 10.0 | 88.0 / 0.0 | 15.0 / 78.3 |

- The simple estimator with N=40 is the best on lossless (nothing real flagged, 94 % of fakes), but it is
  wrong where a stray bin (a tone, noise at the top) lies above the threshold: on the lossy files it puts 6-9 %
  red, among them real MP3 files with a clear 16 kHz edge that it misses or overshoots (one 48 kHz file gets 24 kHz where
  Mornye says 16.1). No N meets the bar on lossy (best sets in `analyze.py`: real red <= 1 % only with red
  <= 16.0, where the fakes are not red).
- Mornye needs no tuning of N, and its edge search ignores a stray bin. It gives no value for 15 real
  lossless files (5 %) and none of the fakes; those are no verdict, i.e. neither red nor yellow.

## Proposed thresholds (Mornye's estimator, cutoff in kHz)

| Claimed | Red | Yellow | Real red / yellow | Fakes red / yellow |
|---|---|---|---|---|
| Lossless (FLAC, ALAC, WAV) | <= 17.25 | <= 19.0 | 0.7 % (2 of 300) / 3.7 % (11) | from 128: 100 / 0; from 192: 3 / 96 (total 99.7) |
| MP3 320 / AAC 256 (high-bitrate lossy) | <= 17.25 | <= 19.0 | 2.0 % (6 of 300) / 3.7 % (11) | from 128: 99 / 0 (aac 98, mp3 100); from 192: 0 / 97 |

Yellow at <= 18.0 instead of 19.0 lowers real yellow to 0.3 % (lossless) and 1.3 % (lossy) but then only
4 % of the 192 fakes are found (over both lossless kinds 56 % red or yellow: below the 90 % bar). So yellow
<= 19.0 is what the bar of 90 % asks for. Reason lines can use the cutoff itself: "the spectrum ends at
16.8 kHz, typical of an MP3 at 128 kbit/s" (about 16-17), "... at 19 kHz, typical of 192" (18.5-19.5). Not
tested: AAC fakes from lossy sources other than lame, 64-96 kbit/s sources (they end below 16 kHz and are red
at once), sample rates above 48 kHz (a fake claimed as 96 kHz FLAC: the cutoff would be the same, the rule too).

## The real files that come out red (Mornye, <= 17.25 kHz)

- **Lossless, 2 of 300** (0.7 %): both FLAC, 44.1 kHz stereo, files of 906 and 1066 kbit/s, cutoff 16.0 and
  16.7 kHz, loud (-8 and -9 dBFS rms), real stereo (side/mid -8 and -13 dB). A 16.0 kHz edge in a CD-rate
  FLAC is a lame 128 signature; they are very probably MP3 sources in a FLAC.
- **Lossy, 6 of 300** (2.0 %): all MP3 at 320 kbit/s, four at 48 kHz (of only 12 files at 48 kHz in the
  sample) and two at 44.1 kHz; cutoffs 15.8, 16.1, 16.1, 16.1, 16.3 and 16.8 kHz; one is quiet (-25 dBFS) and
  nearly mono (side/mid -53 dB), the others loud and stereo. A real MP3 at 320 has a lowpass of about 20 kHz,
  so these are most likely 128 kbit/s MP3s re-encoded to 320 (exactly the case the feature is for), which
  means the 2.0 % may be true positives rather than false alarms; the owner can check them in a
  spectrogram (the files are not named here). If they are real, the "at most 1 %" bar is not reachable for
  lossy files with an edge near 16 kHz, and these should be yellow only.
- Apart from the one near-mono file above none of the red files is mono or quiet. The 15 real lossless files
  with no result (-8 to -41 dBFS) are not flagged.

Real files in the yellow band (17.25-19.0 kHz): 11 of 300 lossless, 11 of 300 lossy. Not looked at one by one.

## Damage

`ffmpeg -v error -i <file> -f null -` over the whole library (1799 files; counts of error lines, a stand-in
for packets: one damaged spot usually prints two lines, "Header missing" and "Error submitting packet"):

- 100 of 1799 files (5.6 %) print at least one error: 82 of 1281 MP3, 17 of 496 FLAC, 1 of 20 M4A, 0 of 2 WAV.
- In the corpus: 8 of 300 lossless and 22 of 300 lossy files.
- 99 of the 100 print 2-5 lines (or one line) = one to two spots. The one M4A prints thousands (corrupt AAC
  frames) and is a different class.
- So, a rule that fits this: **none** at 0 skipped packets; **yellow** at 1 to 9 skipped packets ("N places
  could not be read"); **red** at 10 or more, or when the decoder gives `Unreadable` (more than half). With
  ffmpeg's counts that makes 99 of the 100 yellow and the one M4A red: a yellow on 5 % of the library is a
  lot, and a single glitch is often harmless (a missing header at the start or end of an MP3). Position
  would tell, the share of packets or the seconds filled with silence: a safer yellow is "at least 2 skipped
  packets in the body or more than 0.5 s of silence filled". This was not measured because ffmpeg gives no
  position, so the core's own counts must be run over the 100 files once the code exists.

## Cost on the phone (estimate, no phone run)

Measured on the PC, serial, 40 real songs (60 s of audio each): decoding the three windows with ffmpeg 0.34 s
(max 0.42), the FFT part 0.035 s (max 0.08), estimator (a) 0.057 s, Mornye 0.068 s (max 0.12; Python, a
Rust port is faster). The phone numbers come from SPEC-tempo's spike (`spikes/tempo/RESULTS.md`): decoding a
4-minute song is 1.8 s of 2.6 s on the small cores.

- **Work:** 3 x 20 s = 60 s decoded (2580 FFTs of 2048 points, the 2.6 MB picture of 1024 x 2580 bytes, under
  Mornye's own 4 MB limit) or, from the whole song, 240 s (10 300 FFTs; the picture must then be cut to
  a part of the columns, or its limit raised). The estimator's own work is a sort per row and about 1000
  small medians: milliseconds.
- **Estimate, small cores:** the FFTs are about 10-15 us each on the PC (numpy; a Rust FFT should not be slower), so
  about 40-60 us on a small core: 0.15 s for 2580, 0.6 s for 10 300; the estimator under 0.2 s. If the song is
  already decoded for tempo (`decode_to`), the spectrum frames come off the same pass and the extra cost is
  **0.3 to 1 s per song**; if the check decodes on its own, 1.8 s for the whole song or less with windows
  (seeking in MP3 without an index is not free), so **2 to 3 s**. Either way far inside the job's 15 s
  (SPEC-tempo, rule 8), also with the alignment service running (tempo's slowest run was 5.2 s).
- **Memory:** the picture 2.6 MB plus one frame; nothing like the decoded song.

## What I am unsure of

- That the real files are real: the six lossy and two lossless red ones suggest not all are.
- The picture the Mornye estimator sees in the app (FFT size, dynamic range, whether it takes mono) is my
  guess; the thresholds above are for this picture and have to be measured again on the Rust port.
- Fakes come from lame at CBR and ffmpeg's native AAC encoder; other encoders (FhG, iTunes, Xing) set other
  lowpasses (FhG 128 is at about 16 kHz; some encoders 17-18 kHz at 128 and 20 kHz at 192), so the red line
  of 17.25 is only proven for lame.
- Windows of 20 s: a song with a quiet part or a spoken intro at those places gives a lower-level picture
  (Mornye gave nothing for 15 lossless; all of them at levels from -8 to -41 dBFS).
- MP3 fakes were decoded back to FLAC bit-exactly, so the FLAC step adds nothing; the owner's "Telegram
  downloads" may carry other chains (AAC to MP3), not tested.
- ffmpeg's error lines are not Symphonia's skipped packets.

## The owner's judgement of the flagged files (2026-12-11)

Of the 8 real files the proposal marks red (2 lossless, 6 lossy), the owner judged 4 by ear and source as
fakes ("klingt scheiße"): 1 lossless and 3 lossy. The other 4 were not judged. Counted with that, the real
files red are 1 of 299 lossless (0.3 %) and at most 3 of 297 lossy (1.0 %), the latter only if none of the
three unjudged lossy files is a fake; they end at 15.8 to 16.1 kHz, as the judged ones do.

## The Rust check (quality-5, 2026-12-11)

`check_audio_of` (the function behind `check_audio(fd)`) and `quality_verdict`, with the file's facts from
`read_song_details_from`, at the code of commit 2abea28 (release build, x86_64 PC), over the same 600 real
files and over the fakes. The fakes were rebuilt with `fakes.py` (same seed; the work files of the first run
were gone): each of the 3 windows of 20 s is a file of its own, so a fake song counts 3 times (1860 files; the
spike joined the windows into one picture). Python numbers are in the sections above.

**Real files** (the owner's 4 judged fakes counted as fakes: 1 lossless, 3 lossy MP3 320 at 48 kHz; the owner judged
two of one artist and one of another, so one of the three counted here may be another file of the same group; the counts stay the same):

| Group | n | Red | Yellow |
|---|---|---|---|
| Real lossless, all | 300 | 3 (1.0 %) | 11 (3.7 %) |
| Real lossless, without the judged fake | 299 | 2 (0.7 %) | 11 (3.7 %) |
| Real lossy, all | 300 | 6 (2.0 %) | 11 (3.7 %) |
| Real lossy, without the 3 judged fakes | 297 | 3 (1.0 %; 1.01 % exactly) | 11 (3.7 %) |

The 2 red lossless are one cutoff (16.7 kHz) and one WAV file (see below), not a cutoff. The 3 red lossy
files end at 15.8 to 16.3 kHz. All 4 judged fakes come out red. Real files together: 5 of 596 red (0.8 %).

**Fakes** (files of 20 s):

| Fake | n files | Red | Yellow | Red or yellow |
|---|---|---|---|---|
| FLAC from MP3 128 | 450 | 100 % | 0 % | 100 % |
| MP3 320 from MP3 128 | 300 | 100 % | 0 % | 100 % |
| AAC 256 from MP3 128 | 300 | 98.3 % | 0 % | 98.3 % |
| FLAC from MP3 192 | 450 | 5.3 % | 94.0 % | 99.3 % |
| MP3 320 from MP3 192 | 180 | 2.2 % | 96.7 % | 98.9 % |
| AAC 256 from MP3 192 | 180 | 1.7 % | 90.6 % | 92.2 % |
| From 128, together | 1050 | 99.5 % | 0 % | 99.5 % |
| From 192, together | 810 | 4.2 % | 93.5 % | 97.7 % |

24 of the 1860 fake files are green (1.3 %): 8 without an estimate (None) and the rest at 19.0 to 19.4 kHz
(just above the yellow line).

**The bar** (real at most 1 % red, fakes at least 90 % red or yellow): met for lossless (0.7 %) and for the
fakes (every row at least 92 %). Real lossy is 3 of 297 = 1.01 %, 0.01 points above the bar (one file). The
three red lossy files not judged end at 15.8, 16.1 and 16.3 kHz; with a red line at 16.25 kHz two of them stay
red (2 of 297, 0.7 %), at 16.0 kHz one (0.3 %). Lowering the red line only moves fakes from red to yellow
(red or yellow does not change, as yellow stays at 19.0 kHz), but the fakes from 128 would then be 29 % red
(16.25 kHz) or 0.2 % (16.0 kHz), whose red is the point of the line; so no change is proposed, and the bar's
miss is one file that may itself be a fake. No threshold was changed.

**Agreement with the Python cutoffs** (Mornye, real files): of 583 files where both give a cutoff, the median
absolute difference is 0.09 Hz (p95 21.6 Hz); 2 files differ by more than 500 Hz (both lossless: 22.05 vs 21.4
kHz, both green in Rust). Both give no estimate for the same 17 files.

**Damage:** Rust calls 1 real file damaged (it cannot open it, see below; no file with skipped packets), ffmpeg
reported errors for 30 real corpus files (8 lossless, 22 lossy, 2 or 4 lines each, none of 10 or more); the
overlap is 0. Symphonia skipped no packet in any of the 600 real files or 1860 fakes. The ffmpeg lines are
therefore not Symphonia's skipped packets (as the "unsure" list above said), and this corpus has no case for
the red line of 10 damaged places.

**Unsupported:** 0 of 2460 files (the corpus holds no Opus, Vorbis or other format outside FLAC, MP3, AAC).

**Surprise:** one real lossless file is a PCM WAV (705 kbit/s). The core's decoders do not include WAV, so
`check_audio` reports `unreadable` for it and the verdict is red ("Unreadable", plus "Unknown codec" from
`tags`), where it should be `Unsupported` (or decoded). That is the lossless red that is not a cutoff.

**Time per file** (the check only, whole songs of about 2 to 5 minutes, release build on the PC, serial, 200
real files): median 0.18 s, p95 0.39 s, max 4.1 s (one MP3). With 8 files in parallel: median 0.4 s, p95 0.8 s.
These are PC times; the phone's stay a phone step.
