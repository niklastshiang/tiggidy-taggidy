# Spec: tempo — every song its BPM

Status: approved by the owner on 2026-12-07 ("Ja, freigegeben"), with Claude's choices below.
Built: tempo-1 to tempo-4, tags-18, library-21, pipeline-18 and app-shell-52 (2026-12-08); run over
real files the same day; the steps on the Pixel 6 are open. Intent: `docs/intent/release-4.md`
(confirmed by the owner on 2026-12-07). Release 4. **The method: `taktus`**, by
the spike's own bar (below), confirmed by the owner on 2026-12-08. The rules hold for every method.

Module `tempo` from `CAPABILITY-MAP.md`. Depends on `audio` and `tags`, and on `models` if the
spike chooses a model. Measuring and comparing are Rust; when it runs, the memory and the screens
are Kotlin.

## Objective

While the phone charges, the app measures each song's tempo. A song without a BPM value gets the
most likely one. A song that has one keeps it; when the measurement does not fit, the song view
says so and offers it. ×2 and ÷2 correct the mistake such measurements make most: half or double
the tempo.

### What the sources say (read on 2026-12-07)

| Candidate | Licence | What it is | What it says of itself |
|---|---|---|---|
| Beat This!, small model (<https://github.com/CPJKU/beat_this>) | code and weights MIT | a network of about 2 M parameters, 8.1 MB; 30 s of mono at 22.05 kHz as a 128-band mel spectrogram in, beats at 50 frames a second out | beat F1 on GTZAN 88.8 (the 78 MB model: 89.1); no figure for half and double tempo |
| `stratum-dsp` 2.2.0 (<https://docs.rs/crate/stratum-dsp/latest>) | MIT OR Apache-2.0 | signal processing in Rust; uses `rustfft`, which the core has | GiantSteps: 71.9 % right, 85.9 % with half, double, a third and triple counted as right; 9 % at half, 5 % at double tempo; its confidence is "not calibrated" |
| `taktus` 0.1.0 of 2026-10-09 (<https://docs.rs/crate/taktus/latest>) | Apache-2.0, NOTICE | one Rust file, no dependencies | GiantSteps 81.5 % and 95.9 %, GTZAN 74.5 % and 95.1 % |

- These are the authors' own numbers on different data; they do not decide. "Right" means within
  4 % of the true tempo.
- Beat This!'s authors say that some of the training files are under copyright or limited Creative
  Commons licences and leave the judgement to the user. That is put to the owner with the spike's
  result if the model wins.
- The Rust crate `beat-this` 1.1.0 (MIT) wants `ort` 2.0.0-rc.12; the core has 2.0.0-rc.15. The
  model would run through the core's own `ort`, with the spectrogram computed in the core.

### What Stickler found (owner, 2026-12-07: look how it was done there)

Stickler, the owner's program that writes drum sheets, uses Beat This! with the large model
(`final0`, 78 MB). Read on 2026-12-07 at its commit `a04a6d0`:

- **The tempo is the average over all beats, not the typical gap** (`notation._tempo`: the number
  of gaps by the time from the first beat to the last). The model places beats on a grid of 20 ms,
  so at 140 BPM most gaps read 143 BPM. The average gives 140.
- **The average fails where the beat is lost for a while** (`notation._counted_in_eighths` takes the
  median there for that reason), and **the model can change its level within a song**: eighths in
  the fast parts, quarters elsewhere (`align._normalize_beats`, which brings them to one level and
  fills gaps).
- **Songs in 6/8 and 12/8 can come out at three times the tempo:** of four such songs among the 28
  with a score, three were counted in eighths (SPEC.md, "Compound time"). ×2 and ÷2 do not mend
  that.
- **Cost on a PC's processor:** 15 s and 554 MB for a song of 216 s (Python, the large model); 51 s
  on another laptop.
- **The authors' server was down for two days** in November 2026; Stickler keeps a copy of the large
  model in a release of its own. A model for this app needs a source of that kind too.
- **The correction by hand** is the same there: half, as detected, double.

### The spike (`spikes/tempo/`, before any building)

1. **The songs to judge by:** from the owner's music outside the repository, at least 100 songs of
   different genres that carry a BPM value. Where every candidate contradicts the value, the song
   is tapped by hand, and the tapped tempo counts. Stickler's 28 songs with a score join them where
   they are at hand: the score gives their tempo. No song and no list of songs goes into the
   repository, only the numbers.
2. **Measured per candidate:** the share within 4 % of the true tempo; the share with half and
   double counted as right; the time and the peak memory for a 4-minute song on the Pixel 6, on
   the small cores a background job gets and in the foreground service; what it adds to the APK or
   the download.
3. **The bar:** at least 90 % right with half and double counted as right. Among those that reach
   it, the one with the larger share right outright; within 3 points of each other, the one
   without a model to download.
4. None reaches it: the numbers go to the owner before anything is built.
5. Whether the whole song is needed, or a part from its middle does as well, is measured too.
6. **From beats to a tempo** (for a method that gives beats): the level most of the song has by the
   median gap; beats of another level and lost stretches left out; then the average over what is
   left. Compared with the plain average and the plain median.
7. **Songs in 6/8 and 12/8** are counted apart: how often a candidate gives three times the tempo or
   a third. If it is often, the owner is asked whether the song view needs a way to mend it (rule 5
   has ×2 and ÷2 only) and whether rule 4 counts it as the same.
8. The small model is compared with the large one once, on the PC, to see what the size costs.

### The method (tempo-1, 2026-12-07, `spikes/tempo/RESULTS.md`)

**`taktus` 0.1.0 over the whole song, in the background job.** Over 179 of the owner's songs it is right
for 84.9 %, for 95.5 % with half and double (`stratum-dsp` 76.0 % and 85.5 %, Beat This! small 71.5 %
and 92.7 %). A 4-minute song takes 2.6 s on the Pixel 6's small cores, decoding included (5.2 s while
lyrics are aligned), so rule 8 gives it to the job; there is no model to download, and rule 9 has
nothing to load.

1. **The crate is young:** one author, one day of commits, no users to speak of. It is one file without
   dependencies, under Apache-2.0. Decided (owner, 2026-12-08): it is used at the pinned version; the
   file is taken into the repository if it disappears.
2. **6/8 and 12/8:** of four such songs two came out at three times the tempo. Decided (owner,
   2026-12-08): ×3 and ÷3 are left out, and rule 4 goes on counting triple as a deviation; the owner
   sees it in the song view but has to correct it elsewhere.

### What it provides

```rust
pub fn measure_tempo(fd: i32) -> Result<Option<f64>, TempoError>;   // Unsupported, Damaged
pub fn tempo_fits(file_bpm: u32, measured: f64) -> bool;
// tags
pub fn write_bpm(fd: i32, bpm: u32) -> Result<(), TagsError>;
pub fn bpm_is_open(fd: i32) -> Result<bool, TagsError>;             // no value, 0 or a range (rule 2)
```

`None` is a song without a beat the method can find. The song is heard while it is decoded and not
kept in memory, so an hour of music needs no more than a minute (decided while building, 2026-12-08).

## Rules

1. **Which songs:** those in scope, while "BPM" is on the bar; new songs before existing ones, and
   existing ones only while "Also work on existing songs" is on.
2. **Empty field** (no value, or 0): the most likely value is written, rounded to a whole number,
   also when the method is unsure (owner). A measurement below 40 or above 250 counts as none.
   A range ("120-130", "97.5 – 98.5 BPM": two numbers with a dash between them) counts as empty: the
   measured whole number replaces it (owner, 2026-12-08: "Da will ich ne ganze Zahl statt ne Spanne
   haben"; tempo-4), also when it lies outside the range. Any other text that is no number ("slow",
   "120/60") is a value: the job leaves it alone, as `identify` does with such a track number. So is
   anything in a second `ID3v2` tag, 0 and a range included: the app writes only the first tag, the
   second's would still be read, and the failed write would take the song's lyrics and cover with it
   (2026-12-08, review of release 4).
3. **Filled field:** measured too, never changed by the job (owner). The measurement is remembered.
4. **Fits:** the file's value fits when it is within 4 % of the measurement, of half of it or of
   double of it (owner: half and double count as the same). Anything else is a deviation.
5. **The song view:** the BPM row shows the file's value with ×2 and ÷2; a button whose result
   would lie below 20 or above 400 is off. With a deviation, a line below says "Measured:
   <value>" with "Use <value>"; the same when the file has no value and the measurement is
   remembered, as after an undo. The list shows no deviation.
6. **The owner's change** (×2, ÷2, "Use") shows at once and is written on leaving the song view,
   together with everything else changed in that visit, as one write with one undo step
   (SPEC-explicit 5). ×2 and then ÷2 writes nothing, nor does ÷2 and then ×2 on an odd number.
   From then on the value is the owner's: no
   deviation is shown for it until the file changes from outside or Retry.
7. **When:** only while the phone is plugged in (owner), read again before each song. "Synchronise
   now" measures too when the phone is plugged in; without the charger it leaves the BPM out, and
   its dialog says so. Without the charger a song is not queued for its tempo; it counts as work
   left, so that a run waits for the charger.
8. **Where it runs:** in the background job when a 4-minute song takes at most 15 s on the small
   cores (the spike); then a song's lyrics, tags, cover and BPM of one run are one write. Otherwise
   in the foreground service, before the songs that wait for their alignment, and the service then
   also starts when only BPM is open, without the lyrics' models.
9. **No network.** Only a model, if one is chosen, is downloaded, by the rules of SPEC-models
   (consent, pinned source and sum, unmetered network). Songs wait for it; nothing else does.
10. **The memory:** per song and stamp: the measurement, "no tempo found" or "cannot be decoded", and
    beside it the value the owner chose, which is "the owner's" as long as the file has that value:
    after an undo the old value is no longer theirs and is compared again. A measured song is not
    measured again; a value that could not be written in its run is written from the memory. Retry
    clears it, where the song view offers it (SPEC-app-shell: not for a missing tempo alone).
11. **A tag that cannot be walked** is not filled: the song keeps its gap, and its other finds are
    written. **Songs that cannot be measured:** Opus (the core does not decode it, SPEC-audio) and damaged
    files keep their gap. The song view says "This format cannot be measured" for a format without a
    decoder, and "No tempo found" for a damaged file as for a song without a beat.
    They are not tried again until the file changes or Retry.
12. **One song never stops the others:** attempts are counted as in SPEC-pipeline.
13. **Undo:** every write leaves a step. A song the owner took back is left alone (SPEC-undo 9).
14. **The app's own write does not start work:** who can change a song's stamp: the job, the
    service, the owner's change, the clean-up (SPEC-lyrics-cleanup), the undo, another app, the
    user. Only the last two make it new. After every write of the app this memory goes along to the
    new stamp, and after a BPM write the others do. A test shows that a song whose BPM was just
    written is not measured again by the next run.

### Changes to shipped modules (delta)

- **`tags`:** `write_bpm`: `TBPM` in ID3v2, `tmpo` in MP4, `BPM` in Vorbis comments, always a whole
  number. A decimal value next to it (MP4's `----:com.apple.iTunes:BPM`, a `BPM` with decimals, a
  `TXXX:BPM`) is replaced, so that the file does not say two things. `fillable_items()` adds `Bpm`.
  **Reading** changes too (found while building, 2026-12-08): `tmpo` was never read, because `lofty`'s
  generic tag leaves out every MP4 atom that holds a number, so every M4A with a tempo counted as
  without one; and the format's own tag decides before one in front of a FLAC stream.
- **`library`:** the write's check reads the value back.
- **`pipeline`:** the step of rule 8; the memory in `QueueDatabase` (version 13, a table `tempo`).
- **`app-shell`:** the BPM row (5), the item "BPM" marked "the app fills it", the texts of 7 and 11
  in English and German. Drawn for the owner first.

## Claude's choices, for the owner

- 4 % is the tolerance of rule 4, because it is the one such measurements are judged by.
- Triple and a third count as a deviation; the owner named only half and double.
- "Synchronise now" does not measure without the charger (7): the owner's "nur am Ladegerät" holds
  there too.
- The owner's own value is not questioned again (6).

## Testing Strategy

- **Rust:** click tracks the tests build (60 to 200 BPM, 44.1 and 48 kHz, with noise, with a pause)
  within 1 BPM or at half or double; silence gives `None`; beats on a grid of 20 ms at 140 BPM give
  140, not 143; `tempo_fits` at the edges of 4 % for one, half and double; property: a value always
  fits itself, its half and its double. `write_bpm` over every format, with an integer, a decimal,
  both and none before it.
- **Kotlin:** each rule with a fake measurement: empty, filled and fitting, filled and not; plugged
  out between two songs; Retry; taken back; Opus; rule 14; the write on leaving.
- **Files from elsewhere:** before the release, the write and its undo over real files of every
  format; the spike's songs once more with the code of the app, the numbers compared.

## Boundaries

- **Always:** a filled value changes only on the owner's tap (a range is none, rule 2); one undo step per write.
- **Ask first:** another method than the spike's; a model under another licence; measuring on
  battery; decimals.
- **Never:** send audio anywhere; write a value that was not measured or chosen by the owner.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green, the coverage as `CONSTRAINTS.md` says.
2. The method reaches the spike's bar with the app's own code.
3. On the Pixel 6, plugged in: a new song without a BPM gets one without a tap; after some nights no
   song misses its BPM except those of rule 11, which are counted.
4. A song with a wrong value shows the measurement, and "Use" writes it on leaving; ×2 and ÷2 the
   same; "Take back change" gives the file back byte for byte.
5. Without the charger nothing is measured.

## Out of Scope (Deferred)

The key of a song; beats and downbeats as data; a tempo that changes within a song; BPM from the
network; tapping the tempo in the app.
