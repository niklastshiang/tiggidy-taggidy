//! Audio of a song as samples a model can use: decoding with Symphonia (SPEC-audio).

pub mod ffi;
pub mod flow;
mod mix;
mod resample;

pub use mix::{to_mono, to_stereo};
pub(crate) use resample::output_frames;
pub use resample::resample;

use std::fmt;
use std::io::{self, Read, Seek, SeekFrom};

use symphonia::core::audio::Channels;
use symphonia::core::codecs::CodecParameters;
use symphonia::core::codecs::audio::well_known::{CODEC_ID_AAC, CODEC_ID_OPUS, CODEC_ID_VORBIS};
use symphonia::core::codecs::audio::{AudioDecoder, AudioDecoderOptions};
use symphonia::core::errors::Error;
use symphonia::core::formats::probe::Hint;
use symphonia::core::formats::{FormatOptions, FormatReader, TrackType};
use symphonia::core::io::{MediaSource, MediaSourceStream, MediaSourceStreamOptions};
use symphonia::core::meta::MetadataOptions;
use symphonia::core::units::TimeBase;

/// Decoded audio: interleaved samples between -1.0 and 1.0.
#[derive(Debug, Clone, PartialEq)]
pub struct Pcm {
    /// Interleaved samples, `channels` per frame.
    pub samples: Vec<f32>,
    /// Frames per second.
    pub rate: u32,
    /// Samples per frame.
    pub channels: u16,
}

/// Why a song could not be turned into samples.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum AudioError {
    /// A format or codec the core does not decode (Opus among them); the song is left untouched.
    Unsupported(String),
    /// The file could not be opened as audio at all.
    Unreadable(String),
    /// The file opened but not one packet decoded.
    Empty,
}

impl fmt::Display for AudioError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Unsupported(what) => write!(f, "unsupported audio: {what}"),
            Self::Unreadable(why) => write!(f, "unreadable audio: {why}"),
            Self::Empty => write!(f, "no audio could be decoded"),
        }
    }
}

impl std::error::Error for AudioError {}

/// A song decoded at its own rate and channel count.
#[derive(Debug, Clone, PartialEq)]
pub struct Source {
    /// The samples.
    pub pcm: Pcm,
    /// Packets that failed to decode; their time is silence in `pcm`.
    pub skipped_packets: u32,
    /// Milliseconds of encoder priming at the start that the decoder did not remove (AAC).
    pub leading_offset_ms: u32,
}

/// What a model wants the song as (SPEC-audio).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Target {
    /// 16 kHz mono, for the alignment model.
    Speech,
    /// 44.1 kHz stereo, for vocal separation.
    Separation,
}

impl Target {
    /// Frames per second of the target.
    #[must_use]
    pub const fn rate(self) -> u32 {
        match self {
            Self::Speech => 16_000,
            Self::Separation => 44_100,
        }
    }

    /// Samples per frame of the target.
    #[must_use]
    pub const fn channels(self) -> u16 {
        match self {
            Self::Speech => 1,
            Self::Separation => 2,
        }
    }
}

/// A song converted to a [`Target`], with what the source looked like.
#[derive(Debug, Clone, PartialEq)]
pub struct Decoded {
    /// The samples at the target's rate and channel count.
    pub pcm: Pcm,
    /// The song's own rate before resampling.
    pub source_rate: u32,
    /// The song's own channel count before conversion.
    pub source_channels: u16,
    /// Packets that failed to decode; their time is silence in `pcm`.
    pub skipped_packets: u32,
    /// Milliseconds of encoder priming at the start that the decoder did not remove (AAC).
    pub leading_offset_ms: u32,
}

/// The priming of an AAC-LC encoder in samples, when the file does not say (SPEC-audio, *Timing*).
const AAC_LC_DELAY: u32 = 2112;

/// The most silence, in total, that holes in a file's timestamps and packets that cannot be decoded
/// are filled with: more is taken for a broken timestamp, not for missing audio, and must not make
/// the song gigantic (SPEC-lyrics, "Boundaries": 60 s in all, since release 1; before, 600 s for
/// each hole; the packets count since release 4).
const MAX_GAP_SECONDS: u64 = 60;

/// Adapts any seekable reader to what Symphonia reads from.
struct Input<R>(R);

impl<R: Read> Read for Input<R> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        self.0.read(buf)
    }
}

impl<R: Seek> Seek for Input<R> {
    fn seek(&mut self, pos: SeekFrom) -> io::Result<u64> {
        self.0.seek(pos)
    }
}

impl<R: Read + Seek + Send + Sync> MediaSource for Input<R> {
    fn is_seekable(&self) -> bool {
        true
    }

    fn byte_len(&self) -> Option<u64> {
        None
    }
}

/// Samples converted to milliseconds at `rate`, rounded to the nearest.
fn samples_to_ms(samples: u32, rate: u32) -> u32 {
    let ms = (u64::from(samples) * 1000 + u64::from(rate) / 2) / u64::from(rate.max(1));
    u32::try_from(ms).unwrap_or(u32::MAX)
}

/// A span of timestamp ticks as frames at `rate`; a missing time base means one tick per frame.
fn frames_of(ticks: u64, time_base: Option<TimeBase>, rate: u32) -> u64 {
    let Some(base) = time_base else { return ticks };
    let frames = u128::from(ticks) * u128::from(base.numer.get()) * u128::from(rate)
        / u128::from(base.denom.get());
    u64::try_from(frames).unwrap_or(u64::MAX)
}

/// The frames missing between where the last packet ended (`expected`) and where this one starts
/// (`pts`), both in ticks; 0 when there is no hole or it is longer than the `left` frames of silence
/// the song may still be given.
fn gap_frames(expected: i64, pts: i64, time_base: Option<TimeBase>, rate: u32, left: u64) -> u64 {
    let ticks = u64::try_from(pts.saturating_sub(expected)).unwrap_or(0);
    let frames = frames_of(ticks, time_base, rate);
    if frames > left { 0 } else { frames }
}

/// Appends `frames` frames of silence.
fn push_silence(samples: &mut Vec<f32>, frames: u64, channels: usize) {
    let count = usize::try_from(frames).map_or(0, |f| f.saturating_mul(channels));
    samples.resize(samples.len().saturating_add(count), 0.0);
}

/// Decodes the whole song at its own rate and channel count (SPEC-audio).
///
/// `hint` is the file extension, if known. A packet that fails to decode is counted in
/// `skipped_packets` and replaced by silence of the same length. So is a hole in the timestamps:
/// FLAC's reader drops a frame whose checksum fails instead of passing it on, and the next
/// packet's timestamp shows what is missing.
///
/// # Errors
///
/// `Unsupported` for Opus and for any other codec without a decoder, `Unreadable` for a file that
/// is not audio Symphonia can open, `Empty` when no packet decodes.
pub fn decode_source<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
) -> Result<Source, AudioError> {
    decode_up_to(reader, hint, None)
}

/// [`decode_source`] up to the first `seconds`, the whole song without them.
fn decode_up_to<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
    seconds: Option<u32>,
) -> Result<Source, AudioError> {
    let mut samples: Vec<f32> = Vec::new();
    let stream = decode_each(
        reader,
        hint,
        move |_| seconds,
        |chunk, _, _| {
            samples.extend_from_slice(chunk);
        },
    )?;
    if let Some(cap) = stream.cap {
        samples.truncate(cap);
    }
    Ok(Source {
        pcm: Pcm {
            samples,
            rate: stream.rate,
            channels: stream.channels,
        },
        skipped_packets: stream.skipped_packets,
        leading_offset_ms: stream.leading_offset_ms,
    })
}

/// Decodes the whole song as [`decode_source`] does, but gives the samples to `sink` (with the rate
/// and the channels) as they come and keeps none: a long song needs no more memory than a short
/// one. Each call gets whole frames.
///
/// # Errors
///
/// As [`decode_source`].
pub fn decode_to<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
    sink: impl FnMut(&[f32], u32, u16),
) -> Result<(), AudioError> {
    decode_each(reader, hint, |_| None, sink).map(drop)
}

/// What a song says about itself before its first packet is decoded.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Info {
    /// Frames per second.
    pub rate: u32,
    /// Samples per frame.
    pub channels: u16,
    /// The frames the file's header claims, when it claims any.
    pub claimed_frames: Option<u64>,
    /// Whether the track is Vorbis.
    pub vorbis: bool,
}

/// What [`decode_planned`] says of the part it decoded.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Heard {
    /// What the song said about itself.
    pub info: Info,
    /// Packets that failed to decode in the part decoded; their time went to the sink as silence.
    pub skipped_packets: u32,
}

/// Like [`decode_to`], but `plan` sees the song's [`Info`] first and says how many seconds from
/// the start to decode (`None`: all); the song is read once, and decoding stops once those seconds
/// are read. The damage counted is that of the part decoded.
///
/// # Errors
///
/// As [`decode_source`].
pub fn decode_planned<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
    plan: impl FnOnce(&Info) -> Option<u32>,
    sink: impl FnMut(&[f32], u32, u16),
) -> Result<Heard, AudioError> {
    let stream = decode_each(reader, hint, plan, sink)?;
    Ok(Heard {
        info: stream.info(),
        skipped_packets: stream.skipped_packets,
    })
}

/// What [`decode_each`] says of the stream it decoded.
struct Stream {
    rate: u32,
    channels: u16,
    skipped_packets: u32,
    leading_offset_ms: u32,
    /// The samples of the seconds asked for; the last packet may have given more.
    cap: Option<usize>,
    claimed_frames: Option<u64>,
    vorbis: bool,
}

impl Stream {
    const fn info(&self) -> Info {
        Info {
            rate: self.rate,
            channels: self.channels,
            claimed_frames: self.claimed_frames,
            vorbis: self.vorbis,
        }
    }
}

/// Decodes the song packet by packet into `sink`, up to the first `seconds` when given.
fn decode_each<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
    plan: impl FnOnce(&Info) -> Option<u32>,
    mut sink: impl FnMut(&[f32], u32, u16),
) -> Result<Stream, AudioError> {
    let Opened {
        mut format,
        mut decoder,
        track_id,
        time_base,
        rate,
        channels,
        leading_offset_ms,
        claimed_frames,
        vorbis,
    } = open(reader, hint)?;

    let width = u16::try_from(channels).unwrap_or(u16::MAX);
    let seconds = plan(&Info {
        rate,
        channels: width,
        claimed_frames,
        vorbis,
    });
    let mut given = 0_usize;
    let mut chunk: Vec<f32> = Vec::new();
    let mut decoded_any = false;
    let mut skipped_packets = 0_u32;
    // The packets of the track that reached the decoder, and those it could not decode.
    let mut packets = 0_u64;
    let mut failed = 0_u64;
    let mut expected_pts: Option<i64> = None;
    let mut gap_left = u64::from(rate) * MAX_GAP_SECONDS;
    // The samples of the first `seconds`; the loop stops once they are read.
    let cap = seconds.map(|seconds| {
        usize::try_from(u64::from(seconds) * u64::from(rate))
            .unwrap_or(usize::MAX)
            .saturating_mul(channels)
    });
    // Anything but the end of the stream ends decoding with what has been read so far.
    while let Ok(Some(packet)) = format.next_packet() {
        if cap.is_some_and(|cap| given >= cap) {
            break;
        }
        if packet.track_id != track_id {
            continue;
        }
        let packet_frames = frames_of(packet.dur.get(), time_base, rate);
        let block = i64::try_from(packet.block_dur().get()).unwrap_or(0);
        if let Some(expected) = expected_pts {
            let missing = gap_frames(expected, packet.pts.get(), time_base, rate, gap_left);
            if missing > 0 {
                skipped_packets +=
                    u32::try_from(missing.div_ceil(packet_frames.max(1))).unwrap_or(u32::MAX);
                gap_left -= missing;
                chunk.clear();
                push_silence(&mut chunk, missing, channels);
                given += chunk.len();
                sink(&chunk, rate, width);
            }
        }
        expected_pts = Some(packet.pts.get().saturating_add(block));
        packets += 1;
        match decoder.decode(&packet) {
            Ok(buffer) if buffer.spec().channels().count() == channels => {
                buffer.copy_to_vec_interleaved(&mut chunk);
                decoded_any = true;
            }
            // Every error the decoder gives for one packet is a damaged packet: the AAC decoder
            // answers a corrupt frame with `Unsupported` (SPEC-audio, "Damage").
            result => {
                if matches!(result, Err(Error::ResetRequired)) {
                    // The decoder says it cannot go on as it is: it starts anew and the packet
                    // counts as damaged, so that the packets after it are still heard.
                    decoder.reset();
                }
                failed += 1;
                skipped_packets = skipped_packets.saturating_add(1);
                chunk.clear();
                // The length is what the file says: it counts as a hole does.
                if packet_frames <= gap_left {
                    gap_left -= packet_frames;
                    push_silence(&mut chunk, packet_frames, channels);
                }
            }
        }
        given += chunk.len();
        sink(&chunk, rate, width);
    }
    if !decoded_any {
        return Err(AudioError::Empty);
    }
    // More than half of the packets damaged: what is left is mostly silence, not the song.
    if failed * 2 > packets {
        return Err(AudioError::Unreadable(format!(
            "damaged: {failed} of {packets} packets do not decode"
        )));
    }
    Ok(Stream {
        rate,
        channels: width,
        skipped_packets,
        leading_offset_ms,
        cap,
        claimed_frames,
        vorbis,
    })
}

/// Like [`decode_source`], but only the song's first `seconds`: decoding stops once they are read.
///
/// # Errors
///
/// As [`decode_source`].
pub fn decode_head<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
    seconds: u32,
) -> Result<Source, AudioError> {
    decode_up_to(reader, hint, Some(seconds))
}

/// What decoding a song to its end says about whether it is whole (SPEC-library, "A copy before
/// every write, a check after it": the settling of a write that did not end).
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum Completeness {
    /// Every packet decoded, the stream ended where it should, and the frames are as many as the
    /// file's header claims, within one packet.
    Complete,
    /// The file is not audio Symphonia opens, a packet failed or is missing, the stream ended in
    /// an error (a FLAC with fewer frames than its STREAMINFO says), or the frames are not the
    /// ones claimed.
    Incomplete,
    /// Nothing went wrong, but the decoding cannot say: the codec has no decoder here (Opus), or
    /// the header claims no length (an MP3 without a Xing or VBRI header, a raw AAC, Ogg Vorbis).
    Unknown,
}

/// Decodes the song to its end, without keeping its samples, and says whether it is whole.
///
/// The claim is read from the file's header only: the reader gives Symphonia no length, so no
/// demuxer estimates the frames from the file's size or reads them from its last page; a file cut
/// short would agree with such an estimate.
pub fn completeness<R: Read + Seek + Send + Sync + 'static>(reader: R) -> Completeness {
    let mut opened = match open(reader, None) {
        Ok(opened) => opened,
        Err(AudioError::Unsupported(_)) => return Completeness::Unknown,
        Err(_) => return Completeness::Incomplete,
    };
    let mut frames = 0_u64;
    let mut largest_packet = 0_u64;
    let mut expected_pts: Option<i64> = None;
    loop {
        let packet = match opened.format.next_packet() {
            Ok(Some(packet)) => packet,
            Ok(None) => break,
            Err(_) => return Completeness::Incomplete,
        };
        if packet.track_id != opened.track_id {
            continue;
        }
        if expected_pts.is_some_and(|expected| packet.pts.get() > expected) {
            // A hole: FLAC's reader drops a frame whose checksum fails.
            return Completeness::Incomplete;
        }
        let block = i64::try_from(packet.block_dur().get()).unwrap_or(0);
        expected_pts = Some(packet.pts.get().saturating_add(block));
        largest_packet = largest_packet.max(frames_of(
            packet.block_dur().get(),
            opened.time_base,
            opened.rate,
        ));
        match opened.decoder.decode(&packet) {
            Ok(buffer) if buffer.spec().channels().count() == opened.channels => {
                frames += buffer.frames() as u64;
            }
            _ => return Completeness::Incomplete,
        }
    }
    match opened.claimed_frames {
        _ if frames == 0 => Completeness::Incomplete,
        None => Completeness::Unknown,
        Some(claimed) if frames.abs_diff(claimed) <= largest_packet => Completeness::Complete,
        Some(_) => Completeness::Incomplete,
    }
}

/// A song opened for decoding: its reader, a decoder for its first audio track, and what the
/// track says about itself.
struct Opened {
    format: Box<dyn FormatReader>,
    decoder: Box<dyn AudioDecoder>,
    track_id: u32,
    time_base: Option<TimeBase>,
    rate: u32,
    channels: usize,
    leading_offset_ms: u32,
    /// The frames the file's header claims, when it claims any (see [`completeness`]).
    claimed_frames: Option<u64>,
    /// Whether the track is Vorbis.
    vorbis: bool,
}

/// Probes the song and makes a decoder for its first audio track.
///
/// # Errors
///
/// As [`decode_source`]: `Unsupported`, `Unreadable`, or `Empty` without an audio track.
fn open<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
) -> Result<Opened, AudioError> {
    let stream =
        MediaSourceStream::new(Box::new(Input(reader)), MediaSourceStreamOptions::default());
    let mut probe_hint = Hint::new();
    if let Some(extension) = hint {
        probe_hint.with_extension(extension);
    }
    let format = symphonia::default::get_probe()
        .probe(
            &probe_hint,
            stream,
            FormatOptions::default(),
            MetadataOptions::default(),
        )
        .map_err(|e| AudioError::Unreadable(e.to_string()))?;

    let track = format
        .first_track(TrackType::Audio)
        .ok_or(AudioError::Empty)?;
    let track_id = track.id;
    let time_base = track.time_base;
    let claimed_frames = track.num_frames;
    let Some(CodecParameters::Audio(params)) = &track.codec_params else {
        return Err(AudioError::Unreadable("no audio parameters".to_owned()));
    };
    if params.codec == CODEC_ID_OPUS {
        return Err(AudioError::Unsupported("Opus".to_owned()));
    }
    let vorbis = params.codec == CODEC_ID_VORBIS;
    let leading_offset_ms = match (params.codec == CODEC_ID_AAC, params.sample_rate) {
        (true, Some(rate)) => samples_to_ms(track.delay.unwrap_or(AAC_LC_DELAY), rate),
        _ => 0,
    };
    let decoder = symphonia::default::get_codecs()
        .make_audio_decoder(params, &AudioDecoderOptions::default().gapless(true))
        .map_err(|e| match e {
            Error::Unsupported(_) | Error::LimitError(_) => AudioError::Unsupported(e.to_string()),
            _ => AudioError::Unreadable(e.to_string()),
        })?;
    let (Some(rate), Some(channels)) = (
        params.sample_rate,
        params.channels.as_ref().map(Channels::count),
    ) else {
        return Err(AudioError::Unreadable("no rate or channels".to_owned()));
    };
    Ok(Opened {
        format,
        decoder,
        track_id,
        time_base,
        rate,
        channels,
        leading_offset_ms,
        claimed_frames,
        vorbis,
    })
}

/// Decodes the whole song and converts it to `target` (SPEC-audio).
///
/// The channels are converted before the rate, so Speech resamples one channel, not two.
///
/// # Errors
///
/// What [`decode_source`] returns, or `Unreadable` when resampling fails.
pub fn decode<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
    target: Target,
) -> Result<Decoded, AudioError> {
    let source = decode_source(reader, hint)?;
    let (source_rate, source_channels) = (source.pcm.rate, source.pcm.channels);
    let converted = match target {
        Target::Speech => to_mono(source.pcm),
        Target::Separation => to_stereo(source.pcm),
    };
    Ok(Decoded {
        pcm: resample(converted, target.rate())?,
        source_rate,
        source_channels,
        skipped_packets: source.skipped_packets,
        leading_offset_ms: source.leading_offset_ms,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::num::NonZero;

    #[test]
    fn targets_know_their_rate_and_channels() {
        assert_eq!(
            (Target::Speech.rate(), Target::Speech.channels()),
            (16_000, 1)
        );
        assert_eq!(
            (Target::Separation.rate(), Target::Separation.channels()),
            (44_100, 2)
        );
    }

    fn base(numer: u32, denom: u32) -> TimeBase {
        TimeBase::new(
            NonZero::new(numer).expect("not zero"),
            NonZero::new(denom).expect("not zero"),
        )
    }

    #[test]
    fn milliseconds_are_rounded_to_the_nearest() {
        assert_eq!(samples_to_ms(2112, 44_100), 48);
        assert_eq!(samples_to_ms(2112, 48_000), 44);
        assert_eq!(samples_to_ms(0, 44_100), 0);
        assert_eq!(samples_to_ms(u32::MAX, 1), u32::MAX);
        assert_eq!(samples_to_ms(5, 0), 5000);
    }

    #[test]
    fn ticks_become_frames_through_the_time_base() {
        assert_eq!(frames_of(4096, None, 44_100), 4096);
        assert_eq!(frames_of(4096, Some(base(1, 44_100)), 44_100), 4096);
        assert_eq!(frames_of(1000, Some(base(1, 1000)), 16_000), 16_000);
        // A numerator other than 1 counts, and the rate multiplies before the denominator divides.
        assert_eq!(frames_of(1000, Some(base(2, 1000)), 8000), 16_000);
        assert_eq!(frames_of(3, Some(base(1, 2)), 3), 4);
        assert_eq!(
            frames_of(u64::MAX, Some(base(u32::MAX, 1)), u32::MAX),
            u64::MAX
        );
    }

    #[test]
    fn a_hole_is_the_distance_between_expected_and_actual_start() {
        let all = u64::MAX;
        assert_eq!(
            gap_frames(100, 4196, Some(base(1, 44_100)), 44_100, all),
            4096
        );
        assert_eq!(gap_frames(100, 100, None, 44_100, all), 0);
        assert_eq!(
            gap_frames(200, 100, None, 44_100, all),
            0,
            "overlap is not a hole"
        );
        assert_eq!(gap_frames(i64::MAX, i64::MIN, None, 44_100, all), 0);
    }

    #[test]
    fn a_hole_that_does_not_fit_what_is_left_of_the_sixty_seconds_is_not_believed() {
        let minute: i64 = 60 * 44_100;
        let left = u64::try_from(minute).expect("positive");
        assert_eq!(gap_frames(0, minute, None, 44_100, left), left);
        assert_eq!(gap_frames(0, minute + 1, None, 44_100, left), 0);
        assert_eq!(gap_frames(0, 10, None, 44_100, 9), 0);
    }

    #[test]
    fn silence_is_frames_times_channels() {
        let mut samples = vec![1.0];
        push_silence(&mut samples, 3, 2);
        assert_eq!(samples, [1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0]);
        push_silence(&mut samples, u64::MAX, 0);
        assert_eq!(samples.len(), 7);
    }

    #[test]
    fn errors_say_what_happened() {
        assert_eq!(
            AudioError::Unsupported("Opus".to_owned()).to_string(),
            "unsupported audio: Opus"
        );
        assert_eq!(
            AudioError::Unreadable("bad".to_owned()).to_string(),
            "unreadable audio: bad"
        );
        assert_eq!(AudioError::Empty.to_string(), "no audio could be decoded");
        let error: &dyn std::error::Error = &AudioError::Empty;
        assert!(error.source().is_none());
    }

    #[test]
    fn the_input_wrapper_reads_seeks_and_is_seekable() {
        let mut input = Input(std::io::Cursor::new(vec![1_u8, 2, 3, 4]));
        let mut two = [0; 2];
        input.read_exact(&mut two).expect("reads");
        assert_eq!(two, [1, 2]);
        assert_eq!(input.seek(SeekFrom::Start(3)).expect("seeks"), 3);
        assert!(input.is_seekable());
        assert_eq!(input.byte_len(), None);
    }
}
