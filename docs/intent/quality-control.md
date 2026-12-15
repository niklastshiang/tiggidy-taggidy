# Intent: quality control of the files (release 6)

Confirmed by the owner on 2026-12-11 (interview, "ja"; saved on the owner's "ja, speichern"). The spec
is the later part of `SPEC-quality.md` (damage and upscaled transcodes, then `DeepCheck::NotChecked`);
it was written on 2026-12-11 as `SPEC-quality-check.md` and approved by the owner.

- **Outcome:** the app says honestly whether a file has the quality it claims. Fake quality comes first
  (owner: "Eher fake Qualität, weil man kaputte Dateien schnell bemerkt"): lossless files (FLAC, ALAC,
  WAV) made from an MP3, and lossy files with a high bitrate (MP3, AAC) upscaled from a worse source
  (owner: "Beides"). Damaged files are checked too ("Sollte aber dennoch überprüft werden").
- **User:** the owner, who downloads from mixed sources (Telegram among them) and wants a green "Top"
  to mean something; today the light judges the metadata only, so an upscaled file is green.
- **First version:** in the quality light of the list and the song view, the verdict and one line of
  reason, e.g. "the spectrum ends at 16 kHz, typical of an MP3 at 128 kbit/s", or "damaged: 12 places
  could not be read". Red only when the case is clear; when unsure, yellow (owner: "Fehlalarm ist
  schlimmer, lieber gelb bei Unsicherheit"). It only shows (owner: "nur anzeigen, nichts automatisch
  löschen"). The check runs on the phone, only while it is plugged in (owner: "nur am Ladekabel"), in
  the normal run for new songs, then once over the existing ones while "Also work on existing songs" is
  on; no network.
- **Afterwards:** nothing named in the interview.
- **Distribution:** as the app: GitHub Releases with Obtainium (ADR 0002).
- **Success:** measured on the PC over the owner's real files and over fakes built from them (encoded
  to MP3 at 128 and 192 kbit/s and back to the claimed format): of the real files at most 1 % red, of
  the fakes at least 90 % red or yellow (owner: "ja, so messen"). Downloads the owner suspects are
  added to the measurement.
- **Out of scope:** deleting, replacing or re-encoding a file; a notification of its own; a spectrogram
  picture (owner: "Urteil und eine Zeile reicht"); a search for a better source; loudness values
  (LUFS, peak).
- **Settled on 2026-12-11** (`SPEC-quality-check.md`, decision 1: the estimator was ported, `core/src/quality/cutoff.rs`): whether to take Mornye's cutoff estimator. Read on GitHub on 2026-12-11: Mornye
  (`mornyeapp/Mornye`, LGPL-3.0, last push 2026-12-05) now has an audio analysis in which ffmpeg draws
  a spectrogram and `estimate_spectral_cutoff` in `rust_backend/crates/core/src/native_audio_analysis.rs`
  (about 200 lines) estimates the frequency where the spectrum ends; it shows the frequency only, no
  verdict. LGPL-3.0 code may be taken into this GPL-3.0 app with its notices; the app has no ffmpeg, so
  the spectrum would come from `rustfft`, already in the core. Owner, 2026-12-11: "Kannst du vielleicht
  Code von Mornye übernehmen?" (decided in the spec). The evaluation of 2026-11-28
  (`docs/evaluation.md`, 5) found Mornye's label to show metadata only; that has changed since. Also settled
  in the spec (decisions 2 and 3): the thresholds per claimed format, what counts as "clear", and the damage measure (the decoder counts
  damaged packets since SPEC-audio's amendment of 2026-12-11).
