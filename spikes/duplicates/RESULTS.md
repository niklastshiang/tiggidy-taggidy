# Spike: are two files the same recording?

2026-12-28, in a cloud container. Question: can Chromaprint's fingerprint, which the core already makes for AcoustID, tell on the phone
whether two files are the same song, and where is the line?

**Method.** 138 free pieces of music from Ubuntu's game packages (Ogg, FLAC, MP3 and WAV sources), decoded and fingerprinted with the
same settings as `identify` (first 120 s). For 40 of them `ffmpeg` made variants: other encodings, quieter, silence before the song, two
other masters, faster, a semitone higher, the middle (the voice) taken out. Two fingerprints are moved against each other by up to 17 items
(2.1 s) and the share of differing bits is taken at the best shift. Run again with `python3 run.py <music> <work>`; it works on any folder.

| Compared with the original | Share of differing bits |
|---|---|
| Other encoding (MP3, AAC, Ogg, FLAC), quieter, up to 1.9 s of silence before it | 0.068 at most |
| Another master, lightly equalised | 0.014 to 0.095 |
| Another master, hard compression | 0.033 to 0.163, median 0.088 |
| 1 % faster | 0.145 to 0.263 |
| 3 % faster | 0.258 at least |
| Voice taken out | 0.330 at least |
| A semitone higher | 0.368 at least |
| Two different pieces, 9453 pairs | 0.310 at least (0.350 for the 137 pairs within 2 s of length) |

**Decision.** At most 10 % of the bits differ. With that line, run through the core's own code: all 280 pairs of the first row and all 40 of the light
master are found, 23 of 40 of the hard master, none of the others, and no pair of different pieces.

**Silence and one tone** give the same item again and again and would match each other whatever they are; music had 86 % different items at
least. A fingerprint with fewer than half its items different, or shorter than about 8 s, says nothing and is not compared.

**Cost.** Comparing 5000 made-up songs with one another took 0.5 s on the container's processor.

**Not measured:** commercial remasters and radio edits, the owner's own library, AAC of other encoders, the time on the phone. What only differs
after the first 120 s is not heard; the length, within 2 s, is the guard there. A remaster nobody labelled may count as the same song: the app
only asks, and deletes nothing.
