# Spec: quality-check — damage and fake quality (release 6)

Status: approved by the owner on 2026-12-11 ("ja, abgenommen": decisions 1, 2 and 3 as recommended). A delta spec of the shipped module `quality` (`SPEC-quality.md`,
its "later part"): it replaces `DeepCheck::NotChecked` with a check of the audio. Intent:
`docs/intent/quality-control.md` (confirmed 2026-12-11). Spike: `spikes/quality/RESULTS.md` (quality-2).

## Objective

The quality light says honestly whether a file has the quality it claims. Today it judges the metadata
only, so a FLAC made from an MP3 at 128 kbit/s is green. After this change the app also listens to the
file's spectrum and counts its damaged places, and says so in one line: "the spectrum ends at 16.1 kHz,
typical of an MP3 at 128 kbit/s", or "damaged: 12 places could not be read". Red only when the case is
clear; when unsure, yellow (owner: "Fehlalarm ist schlimmer, lieber gelb bei Unsicherheit"). It only shows;
nothing is deleted, replaced or re-encoded.

## Decisions (owner, 2026-12-11: as recommended)

1. **Mornye's estimator** (recommended). The cutoff, the frequency where the spectrum ends, is estimated
   with a Rust port of `estimate_spectral_cutoff` from Mornye (`mornyeapp/Mornye`,
   `rust_backend/crates/core/src/native_audio_analysis.rs`, LGPL-3.0, read on 2026-12-11, last push
   2026-12-05). In the spike it found every fake from MP3 128 and 96 % of those from 192; a simpler
   estimator of our own could not be tuned to the 1 % bar on lossy files. LGPL-3.0 code may go into this
   GPL-3.0 app; its notice goes into the file's header and the licences screen. The spectrogram it reads is
   built in the core with `rustfft` (no ffmpeg on the phone).
   Alternative: our own simple estimator (worse on lossy files, 6.3 % of the real ones red at the setting
   that still finds the fakes).
2. **Thresholds** (recommended, from the spike): for a file that claims lossless (FLAC, ALAC, WAV; as built,
   only FLAC reaches the check: ALAC and WAV cannot be checked, rule 7) or a high
   lossy bitrate (MP3 ≥ 256 kbit/s, AAC ≥ 192 kbit/s):

   | Cutoff | Light | Line |
   |---|---|---|
   | ≤ 17.25 kHz | red | "The spectrum ends at <f> kHz, typical of an MP3 at 128 kbit/s." |
   | ≤ 19.0 kHz | yellow | "The spectrum ends at <f> kHz; it may come from an MP3 at 192 kbit/s." |
   | above, or no estimate | as before | (no line of its own; with no estimate the line of rule 3 adds "the spectrum could not be measured") |

   Measured: of the real files 0.3 % lossless and at most 1.0 % lossy red once the owner's judgement is
   counted (4 of the 8 flagged are fakes by ear), 3.7 % yellow each; of the fakes 99.7 % (lossless) and
   97 to 99 % (lossy) red or yellow. Files with a lower bitrate are not checked for this: their metadata
   light already says what they are. The thresholds are measured again on the Rust port before the release
   (success criterion 2), and may move by its measurement.
   Measured on the Rust port (quality-5, `spikes/quality/RESULTS.md`): real lossy 1.01 % red (3 of 297 not
   judged by the owner), one file over the bar; lowering the red line to 16.25 kHz would leave the fakes from
   128 kbit/s only 29 % red. The owner kept 17.25 and 19.0 kHz (2026-12-11).
3. **Damage** (recommended): the core's decoder counts damaged packets since 2026-12-11 (SPEC-audio,
   "Damage"). 1 to 9 damaged packets: yellow, "damaged: <n> places could not be read"; 10 or more, or a
   file the decoder calls `Unreadable`, or one in which not one packet decodes (`Empty`): red. In the spike 100 of the owner's 1,799 files had an error by
   ffmpeg's count, 99 of them one or two places, so about 5 % of the library turns yellow, most of it for a
   glitch one may not hear. Alternative: yellow only from 3 places, so a single glitch is not shown.

## Rules

1. **What is checked, and when.** The check runs in the background job, at the charger only (owner: "nur am
   Ladekabel"), as the tempo does (SPEC-tempo 7): for new songs in the normal run, then once over the
   existing ones while "Also work on existing songs" is on. No network. A song is checked once per file;
   the verdict is remembered with the file's stamp. It runs whether or not "quality" is on the bar (the light is shown
   either way); a file that cannot be read (an I/O error) stays due and is tried again in the next run, a
   format that cannot be checked is remembered as such (pipeline-25).
2. **How.** Three windows of 20 s at 1/4, 1/2 and 3/4 of the song (fewer for a short song), decoded by the
   core (`audio`), mixed to mono, a Hann FFT of 2048 with a hop of about 1,024, the magnitudes in dB over a
   range of 120 dB as an 8-bit image as Mornye reads it, then its estimate. The damage count is that of the
   check's own decode, which runs from the start of the song to the end of the last window (about three
   quarters of it); the tempo's whole decode is not added (planned so, not built; found in the release
   review, 2026-12-11, and left: damage in the last quarter alone is not counted).
   The cutoff is judged only when it lies below 95 % of the file's own upper limit (half its sample rate): a
   file sampled at 32 kHz or less cannot reach 19 kHz, so its full band would read as an MP3's edge; its
   metadata light already says what it is (release review, 2026-12-11; quality-6). When the file does not
   say how long it is (an MP3 without a frame count), the check decodes at most its first 15 minutes and
   takes the windows in them, so a long mix cannot fill the phone's memory (quality-6). The limit is in
   samples as well: at most 40 million mono samples (160 MB; 15 minutes at 44.1 kHz), so 3.5 minutes of a
   file at 192 kHz, and the buffer is reserved once at that size; a FLAC written to a pipe has no length,
   and one at 192 kHz took 727 MB under the limit in seconds (second release review, 2026-12-15; quality-7).
   About 60 s of audio and 2,600 FFTs a song; under 1 s on the small cores is the target (SPEC-tempo's
   limit of 15 s holds either way).
3. **The light** is the worst of the metadata's light (SPEC-quality) and the check's; every rule that
   lowered it adds its reason. Not checked yet: the song view says "Damage and fake quality: not checked
   yet (happens at the charger).", and the light is the metadata's. (After release 12 the card is grey and has
   no light's word until then, unless the metadata is red: `SPEC-song-status.md` 4 and 7.) The song view says each finding on
   its own line under the card (app-shell-65; owner, 2026-12-11): the cutoff as in the table of
   decision 2, damage ("Damaged: 3 places could not be read."), "The file cannot be read.", and for a
   checked file with none "Damage and fake quality: none found." (with "; the spectrum could not be
   measured" when there is no estimate, not for a Vorbis file, whose cutoff is not measured). The English text writes the bitrate as "kbps", the German as
   "kbit/s", as everywhere in the app; which cutoff line reads "typical of" and which "may come from"
   follows the reason's `like_kbps` (128 or less: typical).
4. **The bar item** "quality" is met when the light is green or yellow, as before (SPEC-quality decision 2a):
   a red from the check makes the song miss it. Since release 8 (`SPEC-standings.md` C, app-shell-101 to 103) a song that
   misses it for a red light has its own mark, `MarkState.LOW_QUALITY`, or `MarkState.DAMAGED` for ten or more damaged places and a file that cannot be decoded (SPEC-standings F16 and F20: the words, the card's red headline word included, follow the verdict; the mark and the card's sentence use one definition): it stays a gap, is drawn as the
   not-fillable ring and says "Sound quality is low. The app cannot change that; only a better file can." (the damage rows:
   "The file is damaged. The app cannot repair it; only another copy can."). No text of it says "yet" or "in this version"
   (`StringsTest.noTextAboutLowQualityPromisesAFixOrSaysYetOrInThisVersion`).
5. **Memory** (CLAUDE.md, "Memories"). The verdict is kept per file by its stamp and moves along in every
   path that writes the file without changing its audio: the job's write, the alignment service, the owner's
   write, the undo, the settling of an interrupted write. Dropped on purpose when the file changes from
   outside (its audio may have changed), on Retry and when the song leaves the library (`onGone` of the indexer, release review, 2026-12-15). A test runs over all of these paths.
6. **Triggers** (CLAUDE.md, "Triggers"). A song is due when it has no verdict for its stamp. Who can make it
   due: a new song, a file changed from outside, Retry; a song left alone (failed, taken back) is due like the others (8). The app's own writes cannot (the memory moves along,
   5), with a test that the app's write of lyrics does not make a checked song due again.
7. **Opus, ALAC and WAV** files are not checked: the core cannot decode them (WAV: the core's Symphonia is built without it, quality-4) (as for the tempo and the heard
   genre); the song view says "Damage and fake quality: cannot be checked for this format". Vorbis files are
   checked for damage, not for the cutoff (the spike did not measure their encoder's edge).
8. **Songs the job leaves alone** (owner, 2026-12-15, release 7; until then they were never checked and read
   "not checked yet" for good). A song that failed (`Memory::Failed`, SPEC-pipeline "Errors") or whose change the
   owner took back (SPEC-undo 9; both are the same memory) is checked like every other, at the charger. The check
   only reads: such a song gets no lookup, no write, no undo step and no attempt counted, and its failed or
   taken-back state stays exactly as it is. The job's step for it (`Pipeline.read`) runs `SongExtras.checkOnly`,
   which only `QualityStep` answers, before it leaves the song alone; the songs due are asked of `QualityDue`
   without an exception for them. **Once per file stamp, whatever comes of it:** a verdict is remembered as for
   any song; a file that cannot be read (an I/O error) or a check that throws is remembered as "cannot be checked"
   for this stamp (the song view's line of rule 7, whose "for this format" is not true then; left as it is), so
   the song is not due again and no run waits for it. **Beginnings of the check are counted per stamp,** as the
   job counts its attempts (a counter of its own name in `counters`, removed when the check ends, whatever its result, and with
   Retry): a song that failed may have failed because the process died in its step three times (native code, out of memory),
   so its check can kill the process again, and since no attempt is counted for it, nothing else would stop that at every
   run. Only when **three beginnings of this stamp came to no end** the next start settles the song as "cannot be checked"
   and does not check it; one ordinary kill by the system costs one beginning and the check is tried again (found in review
   of quality-8, 2026-12-15; amended the same day: settling before the first check ended it for good after a single kill). (A song that is not left alone keeps rule 1: an I/O error
   leaves it due for the next run.) **Who can make such a song due:** a new stamp (a change from outside), Retry
   (it clears the memories, and the song is no longer left alone then), the song coming to the index. **Who
   cannot:** the app's own action. The check writes nothing; the failure's own stamp (the stamp after the copy
   went back) and the undo's stamp are the ones the memory follows (rule 5); a test runs a failed and a taken-back
   song through the job twice and finds one check, no write, the state as it was.

## What it provides

```rust
pub enum DeepCheck { NotChecked, Checked { cutoff_hz: Option<u32>, damaged: u32, unreadable: bool } }
pub enum Reason { /* as before */ ..., LowCutoff { hz: u32, like_kbps: u32 }, Damaged { places: u32 },
                  Unreadable }
pub fn check_audio(fd: i32) -> Result<DeepCheck, QualityError>;      // the decode and the estimate
fn quality_verdict(facts: FileFacts, deep: DeepCheck) -> Verdict;    // now with the check
```

## Testing Strategy

- The port against Mornye's own test cases (silence, full band, invalid input; its `spectral_*` tests) and
  against built spectra with a known edge (white noise low-passed at 16, 19 and 22 kHz in a generated FLAC).
- The table of rule 2 at every boundary (17.25/17.26 kHz, 19.0/19.01 kHz) and of rule 3 (0, 1, 9, 10
  places, `Unreadable`); the worst-of rule with metadata reasons.
- Memory and triggers as rules 5 and 6 say.
- Coverage as `CONSTRAINTS.md` says.

## Success Criteria

1. The tests above, red first where they can be.
2. **On the PC, with the Rust port** over the spike's corpus and fakes (`spikes/quality/`): of the real files
   at most 1 % red (the owner's judged fakes counted as fakes; the Rust port measured 1.01 % and the owner kept the thresholds, decision 2), of the fakes at least 90 % red or yellow (the
   intent's bar). If the port misses it, the thresholds move first, then the owner is asked.
3. On the Pixel 6, at the charger: one known fake red with its line, a real FLAC green, a damaged file yellow
   or red with its count; the check's time per song measured.

## Boundaries

- **Always:** say why the light is not green; yellow when unsure.
- **Ask first:** other thresholds after the Rust measurement; a check of Opus' cutoff.
- **Never:** delete, replace or re-encode a file; a notification of its own; a spectrogram picture; a
  search for a better source; loudness values (the intent's "Out of scope").
