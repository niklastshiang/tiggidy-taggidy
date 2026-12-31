//! The alignment pipeline of `align_lyrics` on audio that is already decoded: two passes of MMS
//! (on the mix and on the vocals separated by `HTD_16k`), forced alignment of the text over both,
//! and the song's agreement check (SPEC-lyrics, *Two passes*, *Which lines get a time*, *The text
//! must fit the song*).
//!
//! The networks sit behind traits so the pipeline runs on the host with fakes; `ffi.rs` opens the
//! real file and sessions and calls `align_decoded`.

use std::cell::Cell;
use std::fmt;
use std::sync::atomic::{AtomicBool, Ordering};

use super::ctc::{self, CtcError, Emissions, LineAlignment, NETWORK_LABELS};
use super::separate::{self, Network, SeparateError};
use super::text::Line;
use crate::audio::{Pcm, output_frames, resample, to_mono};
use crate::models::ModelError;
use crate::models::networks::{Logits, Mms};

/// Rate MMS takes.
pub const SPEECH_RATE: u32 = 16_000;
/// Samples in one 10 s piece at `SPEECH_RATE`.
pub const PIECE_SAMPLES: usize = 160_000;
/// A last piece shorter than this is dropped (as the spike did).
pub const MIN_PIECE_SAMPLES: usize = 400;
/// Two starts at most this far apart (in milliseconds, inclusive) agree.
pub const AGREEMENT_MS: u64 = 1000;
/// A song whose mean confidence over its aligned lines is below this gets no timestamps
/// (SPEC-lyrics, "The floor on the song's confidence"; the silent test song has 0.01).
pub const CONFIDENCE_FLOOR: f64 = 0.05;
/// A song whose agreement (the share of aligned lines on which pass A and pass B agree) is below
/// this is taken not to match its text: no timestamps (SPEC-lyrics, "The text must fit the song").
pub const AGREEMENT_FLOOR: f32 = 0.4;
/// A song longer than this (20 minutes, in milliseconds) is not aligned: the whole song is decoded
/// into memory, and an hour-long mix needs several GB (SPEC-lyrics, "Boundaries").
pub const MAX_SONG_MS: u64 = 20 * 60 * 1000;
/// Added to the variance of a piece before the square root (the spike's `1e-7`).
const VARIANCE_EPSILON: f32 = 1e-7;
/// A piece of the vocals more than this many decibels below the song's loudest one holds no singing:
/// MMS does not run on it (SPEC-lyrics-speed 4).
const SILENCE_DB: f32 = 40.0;
/// The score of the blank label on a left-out piece; every other label has 0.
const BLANK_SCORE: f32 = 30.0;
/// Samples MMS sees in one output frame and between two of them.
const FRAME_SAMPLES: usize = 400;
const FRAME_HOP: usize = 320;

/// Why a song could not be aligned; Kotlin sees it as `LyricsException`.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum LyricsError {
    /// The song could not be opened or decoded, or its audio does not fit the separation.
    Audio(String),
    /// ONNX Runtime or one of the networks failed, or a model file is missing.
    Model(String),
    /// The text has nothing to align, is too long for the song, or too long for the memory.
    NoText,
    /// The mean confidence over the aligned lines is below `CONFIDENCE_FLOOR`: no timestamps.
    LowConfidence,
    /// The agreement of the two passes is below `AGREEMENT_FLOOR`: the text does not fit the song,
    /// no timestamps.
    LowAgreement,
    /// The song is longer than [`MAX_SONG_MS`]: it is not decoded, let alone aligned.
    TooLong,
    /// The caller cancelled.
    Cancelled,
}

impl fmt::Display for LyricsError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Audio(why) => write!(f, "audio: {why}"),
            Self::Model(why) => write!(f, "model: {why}"),
            Self::NoText => write!(f, "the lyrics cannot be aligned with this song"),
            Self::LowConfidence => write!(f, "the song's alignment confidence is too low"),
            Self::LowAgreement => write!(f, "the lyrics do not fit the song"),
            Self::TooLong => write!(f, "the song is longer than 20 minutes"),
            Self::Cancelled => write!(f, "alignment was cancelled"),
        }
    }
}

impl std::error::Error for LyricsError {}

impl From<SeparateError> for LyricsError {
    fn from(error: SeparateError) -> Self {
        match error {
            SeparateError::Input(_) => Self::Audio(error.to_string()),
            SeparateError::Cancelled => Self::Cancelled,
            SeparateError::Network(_) | SeparateError::Output(_) => Self::Model(error.to_string()),
        }
    }
}

impl From<ModelError> for LyricsError {
    fn from(error: ModelError) -> Self {
        Self::Model(error.to_string())
    }
}

impl From<CtcError> for LyricsError {
    fn from(error: CtcError) -> Self {
        match error {
            CtcError::TooFewFrames { .. } | CtcError::TooLarge { .. } => Self::NoText,
            _ => Self::Model(error.to_string()),
        }
    }
}

/// One aligned line of the lyrics.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct AlignedLine {
    /// The line as written.
    pub text: String,
    /// Pass A's start, or `None` when the line has no letters.
    pub start_ms: Option<u32>,
    /// Pass A's mean character probability (0.0 for a line without letters).
    pub confidence: f64,
}

/// The lyrics aligned with a song.
#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct Aligned {
    /// Every line of the cleaned text, in order.
    pub lines: Vec<AlignedLine>,
    /// The song's agreement: the share of aligned lines (those with letters) whose pass A and
    /// pass B starts are at most 1 s apart. At least `AGREEMENT_FLOOR` in any result.
    pub agreement: f32,
}

/// The result with both passes' starts next to it, for measuring each pass on its own.
#[derive(Debug, Clone, PartialEq)]
pub struct Passes {
    /// What `align_decoded` returns.
    pub aligned: Aligned,
    /// Whether the song's mean confidence is below `CONFIDENCE_FLOOR`; `into_aligned` turns it
    /// into `LowConfidence`. The evaluation tooling reads the passes whatever it says.
    pub low_confidence: bool,
    /// Whether the song's agreement is below `AGREEMENT_FLOOR`; `into_aligned` turns it into
    /// `LowAgreement` (after `LowConfidence`). The passes are there whatever it says.
    pub low_agreement: bool,
    /// Pass A's (vocals) start per line in milliseconds, `leading_offset_ms` subtracted, agreed or
    /// not; `None` for a line without letters.
    pub vocals_ms: Vec<Option<u32>>,
    /// Pass B's (mix) start per line, as `vocals_ms`.
    pub mix_ms: Vec<Option<u32>>,
}

impl Passes {
    /// The result, or `LowConfidence` when the song's mean confidence is below the floor, or else
    /// `LowAgreement` when its agreement is.
    ///
    /// # Errors
    ///
    /// `LowConfidence` or `LowAgreement`, as above.
    pub fn into_aligned(self) -> Result<Aligned, LyricsError> {
        if self.low_confidence {
            Err(LyricsError::LowConfidence)
        } else if self.low_agreement {
            Err(LyricsError::LowAgreement)
        } else {
            Ok(self.aligned)
        }
    }
}

/// Whether the mean of the confidences of the aligned lines (`Some`; a line with no text left for
/// MMS is `None` and does not count) is below `CONFIDENCE_FLOOR`. With no aligned line at all
/// there is nothing to trust, which counts as low, as `NoText` does for text with nothing to align.
#[must_use]
pub fn confidence_below_floor(confidences: impl IntoIterator<Item = Option<f64>>) -> bool {
    let (sum, count) = confidences
        .into_iter()
        .flatten()
        .fold((0.0_f64, 0_u32), |(sum, count), c| (sum + c, count + 1));
    count == 0 || sum / f64::from(count) < CONFIDENCE_FLOOR
}

/// The song's agreement: the share of aligned lines whose two starts (pass A's and pass B's, in
/// milliseconds; a line with no text left for MMS has `None` and does not count) are at most
/// `AGREEMENT_MS` apart. `None` when no line was aligned.
#[must_use]
pub fn agreement_share(pairs: impl IntoIterator<Item = (Option<u64>, Option<u64>)>) -> Option<f32> {
    let (agreeing, count) = pairs
        .into_iter()
        .filter_map(|(a, b)| a.zip(b))
        .fold((0_usize, 0_usize), |(agreeing, count), (a, b)| {
            (agreeing + usize::from(agreed(a, b)), count + 1)
        });
    (count > 0).then(|| count_f32(agreeing) / count_f32(count))
}

/// Whether the agreement is below `AGREEMENT_FLOOR`. With no aligned line at all there is nothing
/// to agree on, which counts as low, as for `confidence_below_floor`.
#[must_use]
pub fn agreement_below_floor(pairs: impl IntoIterator<Item = (Option<u64>, Option<u64>)>) -> bool {
    agreement_share(pairs).is_none_or(|share| share < AGREEMENT_FLOOR)
}

/// Where a long run reports to; Kotlin implements it.
#[uniffi::export(with_foreign)]
pub trait Progress: Send + Sync {
    /// `done` of `total` steps (the separation's chunks and MMS pieces) are finished.
    fn step(&self, done: u32, total: u32);

    /// Something worth a line in the app's log, such as the CPUs the song runs on; the core has no
    /// logger of its own.
    fn note(&self, text: String);
}

/// Set from any thread to stop a run between two steps.
#[derive(Debug, Default, uniffi::Object)]
pub struct CancelToken {
    cancelled: AtomicBool,
}

#[uniffi::export]
impl CancelToken {
    /// A token that has not been cancelled.
    #[uniffi::constructor]
    #[must_use]
    pub fn new() -> Self {
        Self::default()
    }

    /// Asks the run to stop.
    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::SeqCst);
    }

    /// Whether `cancel` was called.
    #[must_use]
    pub fn is_cancelled(&self) -> bool {
        self.cancelled.load(Ordering::SeqCst)
    }
}

/// The speech network behind the passes: 16 kHz mono audio in, logits out.
pub trait SpeechNetwork {
    /// Runs one normalised piece.
    ///
    /// # Errors
    ///
    /// What the network returns.
    fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError>;
}

impl SpeechNetwork for Mms {
    fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
        Mms::run(self, audio)
    }
}

/// Counts finished steps and reports them.
struct Steps<'a> {
    done: Cell<u32>,
    total: u32,
    progress: &'a dyn Progress,
}

impl Steps<'_> {
    fn finish_one(&self) {
        let done = self.done.get() + 1;
        self.done.set(done);
        self.progress.step(done, self.total);
    }
}

/// A count as `f32`; the counts here (samples of a piece, lines of a song) stay far below 2^32.
fn count_f32(n: usize) -> f32 {
    let n = u32::try_from(n).unwrap_or(u32::MAX);
    f32::from(u16::try_from(n >> 16).unwrap_or(u16::MAX)) * 65_536.0
        + f32::from(u16::try_from(n & 0xFFFF).unwrap_or(0))
}

/// The pieces of `samples` MMS is run on: 10 s each, the shorter last one only from
/// `MIN_PIECE_SAMPLES` on.
fn pieces(samples: &[f32]) -> impl Iterator<Item = &[f32]> {
    samples
        .chunks(PIECE_SAMPLES)
        .filter(|piece| piece.len() >= MIN_PIECE_SAMPLES)
}

/// Zero mean and unit variance, as the spike's `emissions()` does it per piece.
fn normalise_piece(piece: &[f32]) -> Vec<f32> {
    let n = count_f32(piece.len());
    let mean = piece.iter().sum::<f32>() / n;
    let variance = piece.iter().map(|x| (x - mean) * (x - mean)).sum::<f32>() / n;
    let scale = (variance + VARIANCE_EPSILON).sqrt();
    piece.iter().map(|x| (x - mean) / scale).collect()
}

/// The root mean square of a piece's samples, before it is normalised.
fn level(piece: &[f32]) -> f32 {
    (piece.iter().map(|x| x * x).sum::<f32>() / count_f32(piece.len())).sqrt()
}

/// Whether a piece of the vocals with this `level` holds no singing: it is more than `SILENCE_DB`
/// below the `loudest` piece of the song. With silent vocals (`loudest` 0) no piece is.
#[must_use]
pub fn left_out(level: f32, loudest: f32) -> bool {
    level < loudest * 10_f32.powf(-SILENCE_DB / 20.0)
}

/// How many frames MMS gives for `samples` samples (at least `MIN_PIECE_SAMPLES`).
#[must_use]
pub fn frame_count(samples: usize) -> usize {
    samples.saturating_sub(FRAME_SAMPLES) / FRAME_HOP + 1
}

/// Whether `lines` can be aligned with the song `decoded` within the memory there is for it; asked
/// before the networks run, which take minutes (SPEC-lyrics, *Boundaries*).
///
/// # Errors
///
/// `NoText` when they cannot.
pub fn check_text(decoded: &Pcm, lines: &[Line]) -> Result<(), LyricsError> {
    let frames = decoded.samples.len() / usize::from(decoded.channels.max(1));
    let texts: Vec<&str> = lines.iter().map(|l| l.normalised.as_str()).collect();
    let samples = output_frames(
        u64::try_from(frames).unwrap_or(u64::MAX),
        decoded.rate,
        SPEECH_RATE,
    );
    let heard = frame_count(usize::try_from(samples).unwrap_or(usize::MAX));
    Ok(ctc::check_size(heard, ctc::token_count(&texts))?)
}

/// What stands for MMS's answer on a piece of `samples` samples nobody sings in: blank in every
/// frame, and as many frames as the network would have given, so later lines keep their times.
fn blank(samples: usize) -> Logits {
    let frames = frame_count(samples);
    let mut data = vec![0.0; frames * NETWORK_LABELS];
    for score in data.iter_mut().step_by(NETWORK_LABELS) {
        *score = BLANK_SCORE;
    }
    Logits {
        frames,
        labels: NETWORK_LABELS,
        data,
    }
}

/// One pass: every piece through the network.
/// A piece that is `left_out` against the level `loudest` is not run and counts as blank; with
/// `loudest` 0 every piece is run.
fn pass<S: SpeechNetwork>(
    speech: &mut S,
    audio: &[f32],
    loudest: f32,
    steps: &Steps<'_>,
    cancel: &CancelToken,
) -> Result<HeardPass, LyricsError> {
    let mut emissions = Emissions::default();
    let mut piece_frames = Vec::new();
    let mut skipped = 0;
    for piece in pieces(audio) {
        if cancel.is_cancelled() {
            return Err(LyricsError::Cancelled);
        }
        let logits = if left_out(level(piece), loudest) {
            skipped += 1;
            blank(piece.len())
        } else {
            speech.run(&normalise_piece(piece))?
        };
        let next = Emissions::from_logits(&logits)?;
        piece_frames.push(next.frames());
        emissions.append(&next);
        steps.finish_one();
    }
    Ok(HeardPass {
        emissions,
        piece_frames,
        left_out: skipped,
    })
}

/// Mono, 16 kHz, from audio at any rate.
fn speech_input(pcm: Pcm) -> Result<Pcm, LyricsError> {
    resample(to_mono(pcm), SPEECH_RATE).map_err(|e| LyricsError::Audio(e.to_string()))
}

/// Number of steps of the MMS passes for audio of `samples` samples at `SPEECH_RATE`.
fn piece_count(samples: usize) -> usize {
    samples / PIECE_SAMPLES + usize::from(samples % PIECE_SAMPLES >= MIN_PIECE_SAMPLES)
}

/// A line's start in milliseconds in `passes`' frames, `None` for a line without a start.
fn start_ms(alignment: Option<&LineAlignment>, piece_frames: &[usize]) -> Option<u64> {
    ctc::frame_to_ms(piece_frames, alignment?.start_frame)
}

/// A pass A start and a pass B start agree when they are at most `AGREEMENT_MS` apart.
fn agreed(a: u64, b: u64) -> bool {
    a.abs_diff(b) <= AGREEMENT_MS
}

/// Aligns `lines` with the song `decoded` (44.1 kHz stereo; `leading_offset_ms` is the encoder
/// priming still in it).
///
/// Order of the buffers: the separation borrows the decoded song and produces the vocals; then
/// the song is mixed down in place and resampled (pass B), and the vocals the same (pass A), so
/// the stereo song is never held twice. `separator` is dropped before `open_speech` is called, so
/// the two sessions are never open together.
///
/// Steps reported: the separation's chunks, then the pieces of pass A, then the pieces of pass B.
///
/// # Errors
///
/// `Audio` for audio that is not 44.1 kHz stereo; `Model` when a network fails; `NoText` when the
/// text needs more frames than the song has; `LowConfidence` below the confidence floor;
/// `LowAgreement` below the agreement floor; `Cancelled` when `cancel` is set between two steps.
pub fn align_decoded<N: Network, S: SpeechNetwork>(
    decoded: Pcm,
    leading_offset_ms: u32,
    lines: &[Line],
    separator: N,
    open_speech: impl FnOnce() -> Result<S, LyricsError>,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Aligned, LyricsError> {
    align_decoded_passes(
        decoded,
        leading_offset_ms,
        lines,
        separator,
        open_speech,
        progress,
        cancel,
    )
    .and_then(Passes::into_aligned)
}

/// As `align_decoded`, with each pass's start per line next to the result (the host evaluation
/// compares the passes with each other and with the reference).
///
/// # Errors
///
/// As `align_decoded`.
pub fn align_decoded_passes<N: Network, S: SpeechNetwork>(
    decoded: Pcm,
    leading_offset_ms: u32,
    lines: &[Line],
    separator: N,
    open_speech: impl FnOnce() -> Result<S, LyricsError>,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Passes, LyricsError> {
    check_text(&decoded, lines)?;
    hear(decoded, separator, open_speech, progress, cancel)?.align(lines, leading_offset_ms)
}

/// One pass's scores over the whole song, and the frames of each of its pieces.
#[derive(Debug, Clone, PartialEq)]
struct HeardPass {
    emissions: Emissions,
    piece_frames: Vec<usize>,
    /// Pieces the network was not run on.
    left_out: usize,
}

/// What the networks heard in a song, whatever its text is: any text can be aligned with it.
#[derive(Debug, Clone, PartialEq)]
pub struct Heard {
    vocals: HeardPass,
    mix: HeardPass,
}

/// The work of the two networks on the song `decoded`: everything in `align_decoded` that does not
/// depend on the text.
///
/// # Errors
///
/// `Audio`, `Model` and `Cancelled` as `align_decoded`.
pub fn hear<N: Network, S: SpeechNetwork>(
    decoded: Pcm,
    mut separator: N,
    open_speech: impl FnOnce() -> Result<S, LyricsError>,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Heard, LyricsError> {
    let frames = decoded.samples.len() / usize::from(decoded.channels.max(1));
    let speech_samples = usize::try_from(output_frames(
        u64::try_from(frames).unwrap_or(u64::MAX),
        decoded.rate,
        SPEECH_RATE,
    ))
    .unwrap_or(usize::MAX);
    let total = separate::chunk_count(frames) + 2 * piece_count(speech_samples);
    let steps = Steps {
        done: Cell::new(0),
        total: u32::try_from(total).unwrap_or(u32::MAX),
        progress,
    };

    let vocals = separate::separate(
        &decoded,
        &mut separator,
        &|_, _| steps.finish_one(),
        &|| cancel.is_cancelled(),
    )?;
    drop(separator);
    let mix_16k = speech_input(decoded)?;
    let vocals_16k = speech_input(vocals)?;

    let mut speech = open_speech()?;
    let loudest = pieces(&vocals_16k.samples).map(level).fold(0.0, f32::max);
    let vocals = pass(&mut speech, &vocals_16k.samples, loudest, &steps, cancel)?;
    drop(vocals_16k);
    let mix = pass(&mut speech, &mix_16k.samples, 0.0, &steps, cancel)?;
    Ok(Heard { vocals, mix })
}

impl Heard {
    /// How many pieces of the vocals nobody sings in (not run), and how many there are.
    #[must_use]
    pub fn left_out(&self) -> (usize, usize) {
        (self.vocals.left_out, self.vocals.piece_frames.len())
    }

    /// Aligns `lines` with the song; `leading_offset_ms` is the encoder priming still in it.
    ///
    /// # Errors
    ///
    /// `NoText` when the text needs more frames than the song has, `Model` for a text the
    /// vocabulary does not cover.
    pub fn align(&self, lines: &[Line], leading_offset_ms: u32) -> Result<Passes, LyricsError> {
        let texts: Vec<&str> = lines.iter().map(|l| l.normalised.as_str()).collect();
        let aligned_a = ctc::align_lines(&self.vocals.emissions, &texts)?;
        let aligned_b = ctc::align_lines(&self.mix.emissions, &texts)?;

        let offset = u64::from(leading_offset_ms);
        let shifted =
            |ms: Option<u64>| ms.and_then(|ms| u32::try_from(ms.saturating_sub(offset)).ok());
        let mut vocals_ms = Vec::with_capacity(lines.len());
        let mut mix_ms = Vec::with_capacity(lines.len());
        let mut starts = Vec::with_capacity(lines.len());
        let result: Vec<AlignedLine> = lines
            .iter()
            .zip(aligned_a.iter().zip(&aligned_b))
            .map(|(line, (a, b))| {
                let a_ms = start_ms(a.as_ref(), &self.vocals.piece_frames);
                let b_ms = start_ms(b.as_ref(), &self.mix.piece_frames);
                vocals_ms.push(shifted(a_ms));
                mix_ms.push(shifted(b_ms));
                starts.push((a_ms, b_ms));
                AlignedLine {
                    text: line.text.clone(),
                    start_ms: shifted(a_ms),
                    confidence: a.as_ref().map_or(0.0, |a| a.confidence),
                }
            })
            .collect();
        let low_confidence =
            confidence_below_floor(aligned_a.iter().map(|a| a.as_ref().map(|a| a.confidence)));
        let low_agreement = agreement_below_floor(starts.iter().copied());
        Ok(Passes {
            low_confidence,
            low_agreement,
            aligned: Aligned {
                agreement: agreement_share(starts).unwrap_or(0.0),
                lines: result,
            },
            vocals_ms,
            mix_ms,
        })
    }
}
