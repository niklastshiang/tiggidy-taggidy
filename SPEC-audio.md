# Spec: audio — V1

Status: approved by the owner on 2026-11-29 (Opus: option A, not in V1); built, measured on the
owner's Pixel 6 and accepted by the owner on 2026-11-29.

Module `audio` from `CAPABILITY-MAP.md`. Rust, in `core/`. Depends on no other module; `lyrics`,
`identify` (the fingerprint, `decode_head`), `tempo` and `genre_mood` (`decode_to`) and `quality` (the check of the audio, `decode_planned`) use it (in Rust, so the samples never cross UniFFI).

## Objective

`audio` turns a song into samples a model can use: it decodes the file and resamples it to what
the model expects. MMS (alignment) wants 16 kHz mono; HTD_16k (until release 9 Demucs; vocal separation, on every song,
CAPABILITY-MAP assumption 2 as amended) works at 44.1 kHz stereo. Nothing is written; the song is only
read.

### What it provides

```rust
pub struct Pcm { pub samples: Vec<f32>, pub rate: u32, pub channels: u16 } // interleaved, -1.0..=1.0
pub enum Target { Speech, Separation } // Speech: 16 kHz mono; Separation: 44.1 kHz stereo

/// Decodes the whole song and converts it to the target; the reader is the duplicated descriptor (tags' fd.rs).
pub fn decode<R: Read + Seek + Send + Sync + 'static>(reader: R, hint: Option<&str>, target: Target)
    -> Result<Decoded, AudioError>;
pub struct Decoded { pub pcm: Pcm, pub source_rate: u32, pub source_channels: u16,
                     pub skipped_packets: u32, pub leading_offset_ms: u32 }
pub enum AudioError { Unsupported(String), Unreadable(String), Empty }
```

A UniFFI export is not needed in V1; one debug function (`probe_audio(fd)`: format, rate,
channels, duration, decode time) is exported for the phone check.

`decode_to` (release 4, `tempo`; since release 5 also `genre_mood`'s hearing) gives the samples of a whole song to a sink piece by piece at the song's own rate and channel count and keeps none:
`decode_to(reader, hint, sink: impl FnMut(&[f32], rate, channels)) -> Result<(), AudioError>`.

`decode_planned` (release 6, `quality`'s check of the audio, SPEC-quality-check rule 2) is `decode_to` with a plan:

```rust
pub struct Info { pub rate: u32, pub channels: u16, pub claimed_frames: Option<u64>, pub vorbis: bool }
pub struct Heard { pub info: Info, pub skipped_packets: u32 }

/// `plan` sees the song's `Info` before its first packet is decoded and says how many seconds from the start to decode (`None`: all).
pub fn decode_planned<R: Read + Seek + Send + Sync + 'static>(reader: R, hint: Option<&str>,
    plan: impl FnOnce(&Info) -> Option<u32>, sink: impl FnMut(&[f32], u32, u16)) -> Result<Heard, AudioError>;
```

The song is read once and decoding stops once the planned seconds are read. `claimed_frames` is what the file's header claims, when it claims any (as for `Complete` below); `vorbis` says that the track is Vorbis. `Heard` counts the damaged packets of the part decoded only (`skipped_packets`; their time reaches the sink as silence).

`audio_completeness(fd) -> Completeness` (2026-12-05, review of release 2, finding 1; used by
`library` to settle a write that did not end, SPEC-library) decodes a song to its end without
keeping its samples: `Complete` when every packet decodes, the stream ends without an error and the
frames are as many as the file's header claims, within one packet (FLAC: STREAMINFO; MP3: a Xing or
VBRI header; MP4: the track's duration); `Incomplete` when it does not open, a packet fails or is
missing, the stream ends in an error (a FLAC cut short), or the frames are not the ones claimed;
`Unknown` when the codec has no decoder (Opus) or the header claims no length (an MP3 without a
Xing header, a raw AAC, Ogg Vorbis). The claim comes from the header only: the reader gives
Symphonia no file length, so no demuxer estimates it from the size or the last page, which a file
cut short would agree with.

### Rules (tested)

- **Formats:** MP3, FLAC, Ogg Vorbis, AAC-LC in MP4/M4A and in ADTS, through Symphonia. Opus is
  not in V1 (owner, 2026-11-29): `Unsupported`: the song is neither aligned nor
  fingerprinted; LRCLIB's synced lyrics, tags and cover are still written into it. Decoding Opus was
  tried in a spike on 2026-12-21 (`spikes/opus-decoding/RESULTS.md`) and is not built (owner, 2026-12-21,
  "ja." to Claude's recommendation not to build it now: 3 of about 1800 songs, which get tags, cover and
  LRCLIB's lyrics today); see Decisions, 1. Anything else → `Unsupported`; a file Symphonia cannot open → `Unreadable`.
- **Channels:** more than one channel is mixed to mono by the average of the channels (Speech); a
  mono source is duplicated to both channels (Separation).
- **Resampling:** `rubato`'s FFT resampler for the fixed ratio (44.1 or 48 kHz → 16 kHz, other
  rates → 16 kHz or 44.1 kHz); a source already at the target rate is passed through unchanged.
  The resampler's delay is removed, so sample 0 of the output is sample 0 of the song.
  *Amended 2026-11-29 (owner, SPEC-lyrics checkpoint, option A): one FFT block of 8192 input frames
  per chunk, so the anti-aliasing cutoff for 16 kHz sits at about 7.96 kHz instead of 7.3 kHz; the
  lost 7.3–8 kHz band changed the alignment of hard-dance songs (`tasks/todo.md`, lyrics-4).*
  **As a flow** (genre-mood-4, 2026-12-09, `audio::flow::Flow`): the same mix to one channel and the same
  resampler, fed piece by piece while the song is decoded (`decode_to`), so that a long song is never in memory
  as a whole. For built songs it gives the samples `resample(to_mono(…))` gives, bit for bit.
- **Damage:** a packet that fails to decode is skipped and counted (`skipped_packets`); the
  missing time is filled with silence so later timestamps stay right, at most 60 s in a song, holes
  in its timestamps included: how long a packet is says only the file, and a few damaged bytes could
  ask for gigabytes (2026-12-08, review of release 4). A file with no decodable
  packet → `Empty`.
  *Amended 2026-12-11 (owner, "ja", after the phone check of release 5):* every error the decoder
  gives for one packet counts as a damaged packet, `Unsupported` included: Symphonia's AAC decoder
  reports a corrupt frame as "program config" or "coupling channel element" not supported, and the
  loop used to end there and return the 0.07 s read so far as the whole song (a real M4A of 266 s;
  the mood said "too short", tempo and alignment got 0.07 s without an error). A file in which more
  than half of the packets fail is damaged as a whole → `Unreadable`, so that no part of the app
  takes a song of mostly silence for the song. An `Unsupported` codec found when the file is opened
  (Opus) stays `Unsupported`. Only packets that reach the decoder count: holes in the timestamps stay
  under the 60 s limit above and are not part of the share (Claude's choice, 2026-12-11). Where only
  the head is read (the fingerprint's first seconds) the share is that of the head, so a song whose
  head is mostly damaged is not fingerprinted.
- **Timing:** gapless trimming (encoder delay and padding) is applied where Symphonia supports it
  (MP3, FLAC, Vorbis). For AAC it does not, so the output starts with the encoder's priming
  (about 2112 samples, ~48 ms at 44.1 kHz); `leading_offset_ms` reports it so `lyrics` can
  subtract it.
- **Memory:** the whole song is held once at the target rate (a 6-minute song: about 23 MB for
  Speech, 127 MB for Separation, f32). Streaming is not needed for V1; measured on the phone.
  `tempo` hears a song while it is decoded (`decode_to`, release 4): decided by Claude while building,
  though streaming stood under "Ask first"; confirmed by the owner on 2026-12-08.

## Tech Stack

Rust 1.100.1, Symphonia =0.6.1 (MPL-2.0, ADR 0002; read 2026-11-29: released 2026-08-13, MSRV
1.85; no released Opus decoder), `rubato` =5.1.1 (5.1.0 until 2026-12-21; MIT OR Apache-2.0, approved by the owner
2026-11-29; read the same day: released 2026-11-12, MSRV 1.87, FFT resampler for fixed ratios, Neon
on aarch64). Versions go into ADR 0003's table.

## Commands

```sh
scripts/check.sh fast        # after every change
scripts/check.sh task        # before every commit (Rust coverage as CONSTRAINTS.md says)
```

## Project Structure

```
core/src/audio/mod.rs        decode, Target, Pcm, AudioError
core/src/audio/mix.rs        downmix and upmix (pure)
core/src/audio/resample.rs   rubato wrapper, delay compensation
core/tests/audio_*.rs        decoding generated files
```

## Testing Strategy

- **Pure functions** (mix, resample length and delay, offset reporting) with exact numbers: a sine
  of known frequency resampled to 16 kHz keeps its frequency (zero crossings) and its start.
- **Decoding generated files** (built in code, as for `tags`; no audio files in git): a FLAC with
  VERBATIM subframes carrying a known sine (decoded bit-exact), silent MP3 frames, silent ADTS AAC
  frames, an Ogg Vorbis file if its setup header can be built; a broken file; a file with one
  damaged packet in the middle (skipped, silence, later samples in place).
- **Real lossy decoding** is Symphonia's (tested upstream); on the owner's phone `probe_audio`
  decodes one real MP3, FLAC and M4A each and reports rate, channels, duration and time.

## Boundaries

- **Always:** read only; keep timing exact (no shift from resampling); count what was skipped.
- **Ask first:** a new dependency; streaming or chunked decoding beyond `decode_to` and `decode_planned`; Opus.
- **Never:** write to the file; decode in Kotlin (V1).

## Success Criteria

1. MP3, FLAC, Ogg Vorbis and AAC (M4A, ADTS) decode to 16 kHz mono and to 44.1 kHz stereo with the
   right length (within one sample period of the source duration).
2. A known sine keeps its frequency and its start after resampling; mono/stereo conversion is exact.
3. A damaged packet is skipped and counted, its time filled with silence, whatever error the
   decoder gives for it; an undecodable file gives `Empty`, one with more than half of its packets
   damaged or a broken one `Unreadable`, an unsupported one `Unsupported` — never a panic.
4. AAC reports its leading offset.
5. On the owner's Pixel 6, real songs (MP3, FLAC, M4A) decode; time and peak memory for a
   6-minute song are recorded.
6. `scripts/check.sh task` green; Rust line coverage ≥ 85 % (95 % when this was built; ADR 0010,
   0011).

## Out of Scope (Deferred)

- Opus (owner, 2026-11-29: 3 of about 1800 songs; later version).
- Streaming/chunked decoding for the alignment; ALAC, WAV and others outside `library`'s seven MIME types.

## Decisions (owner, 2026-11-29)

1. **No Opus in V1** (option A). The owner's library on the PC (`~/Musik`): 1281 MP3, 493 FLAC,
   20 M4A, 3 Opus. Opus files are `Unsupported` and skipped. This decision stands: the spike of
   2026-12-21 (`spikes/opus-decoding/RESULTS.md`) tried decoding Opus and it is not built (owner,
   2026-12-21, "ja." to Claude's recommendation not to build it now: 3 of about 1800 songs, which get tags,
   cover and LRCLIB's lyrics today). The pure-Rust decoder `opus-decoder` (0.1.1), named here on 2026-11-29
   as the candidate, is not usable: on the spike's 16 generated files it failed the 5.1 file (every packet
   "invalid") and differed audibly from libopus on the 24 kbit/s stereo file. If Opus is built later, the
   spike's recommendation is libopus through `symphonia-adapter-libopus`, which needs cmake in the
   container and in CI (the container has none today).
2. `rubato` approved as a dependency.
