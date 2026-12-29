//! Vocal separation around `htd_16k.onnx` (`HTD_16k`, <https://huggingface.co/KTibow/HTD_16k>): the
//! spectrogram of the mix in, that of the vocals out (SPEC-lyrics-speed, *Separation: `HTD_16k`*).
//! The recipe is the one its page gives, read on 2026-12-28, as measured in
//! `spikes/speed/bench/src/htd.rs`. The page does not name the padding; reflect is `torch.stft`'s
//! default.
//!
//! One chunk is 343,040 samples (7.8 s) of 44.1 kHz stereo; chunks do not overlap.

use std::f32::consts::TAU;
use std::fmt;
use std::sync::Arc;

use rustfft::num_complex::Complex;
use rustfft::{Fft, FftPlanner};

use crate::audio::Pcm;
use crate::models::ModelError;
use crate::models::networks::Htd;

/// FFT size of the STFT.
pub const FFT_SIZE: usize = 4096;
/// Hop of the STFT.
pub const HOP: usize = 1024;
/// Frequency bins the network sees (the lowest ones).
pub const BINS: usize = 1536;
/// Time frames the network sees.
pub const FRAMES: usize = 336;
/// Samples per channel in one chunk.
pub const CHUNK: usize = HOP * (FRAMES - 1);
/// Rate of the audio the separation works on.
pub const RATE: u32 = 44_100;
/// Values of the network's input and of its output: real and imaginary part of two channels.
pub const SPEC_LEN: usize = 4 * BINS * FRAMES;

/// Samples a frame reaches back before its centre (the STFT is centred).
const HALF_WINDOW: usize = FFT_SIZE / 2;
/// The inverse transform's scale, `1 / FFT_SIZE`.
const INVERSE_SCALE: f32 = 1.0 / 4096.0;

/// Why a song could not be separated.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum SeparateError {
    /// The audio is not 44.1 kHz stereo.
    Input(String),
    /// The network failed.
    Network(ModelError),
    /// The network's output is not a spectrogram of the size that went in.
    Output(String),
    /// The caller's cancel check said stop.
    Cancelled,
}

impl fmt::Display for SeparateError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Input(why) => write!(f, "cannot separate this audio: {why}"),
            Self::Network(why) => write!(f, "separation network failed: {why}"),
            Self::Output(why) => write!(f, "unexpected separation output: {why}"),
            Self::Cancelled => write!(f, "separation was cancelled"),
        }
    }
}

impl std::error::Error for SeparateError {}

impl From<ModelError> for SeparateError {
    fn from(value: ModelError) -> Self {
        Self::Network(value)
    }
}

/// The network behind the separation: the spectrogram of one chunk in, that of its vocals back.
pub trait Network {
    /// Runs one chunk. `spec` and the result are `[4, BINS, FRAMES]`: left real, left imaginary,
    /// right real, right imaginary.
    ///
    /// # Errors
    ///
    /// `Network` when the model fails.
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError>;
}

impl Network for Htd {
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError> {
        Ok(Htd::run(self, spec)?.data)
    }
}

/// The STFT of one chunk and its inverse (`torch.stft` centred and unscaled, `torch.istft`), with
/// the FFT planned once.
pub struct Stft {
    forward: Arc<dyn Fft<f32>>,
    inverse: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    /// Sum of the squared windows of all frames at each sample (`istft`'s normalisation).
    envelope: Vec<f32>,
    buf: Vec<Complex<f32>>,
    scratch: Vec<Complex<f32>>,
}

impl fmt::Debug for Stft {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("Stft").finish_non_exhaustive()
    }
}

impl Default for Stft {
    fn default() -> Self {
        Self::new()
    }
}

impl Stft {
    /// Plans the transforms and builds the periodic Hann window and the inverse's normalisation.
    #[must_use]
    pub fn new() -> Self {
        let mut planner = FftPlanner::<f32>::new();
        let forward = planner.plan_fft_forward(FFT_SIZE);
        let inverse = planner.plan_fft_inverse(FFT_SIZE);
        let mut step = 0.0_f32;
        let window: Vec<f32> = (0..FFT_SIZE)
            .map(|_| {
                let w = 0.5 - 0.5 * (step * TAU / 4096.0).cos();
                step += 1.0;
                w
            })
            .collect();
        let mut envelope = vec![0.0_f32; CHUNK];
        for frame in 0..FRAMES {
            for (j, w) in window.iter().enumerate() {
                if let Some(slot) = sample_of(frame, j).and_then(|i| envelope.get_mut(i)) {
                    *slot += w * w;
                }
            }
        }
        let scratch_len = forward
            .get_inplace_scratch_len()
            .max(inverse.get_inplace_scratch_len());
        Self {
            forward,
            inverse,
            window,
            envelope,
            buf: vec![Complex::new(0.0, 0.0); FFT_SIZE],
            scratch: vec![Complex::new(0.0, 0.0); scratch_len],
        }
    }

    /// The spectrogram of one channel of a chunk: `x` (`CHUNK` samples) into the planes
    /// `2 * channel` (real) and `2 * channel + 1` (imaginary) of `spec` (`SPEC_LEN` values).
    ///
    /// # Panics
    ///
    /// When `x` or `spec` is shorter than that.
    pub fn analyse(&mut self, x: &[f32], spec: &mut [f32], channel: usize) {
        // Reflection at both ends: the samples repeat with this period, mirrored in its middle.
        let period = 2 * (CHUNK - 1);
        for t in 0..FRAMES {
            for (j, (slot, w)) in self.buf.iter_mut().zip(&self.window).enumerate() {
                let at = (t * HOP + j + period - HALF_WINDOW) % period;
                *slot = Complex::new(x[at.min(period - at)] * w, 0.0);
            }
            self.forward
                .process_with_scratch(&mut self.buf, &mut self.scratch);
            for (bin, value) in self.buf[..BINS].iter().enumerate() {
                spec[(2 * channel * BINS + bin) * FRAMES + t] = value.re;
                spec[((2 * channel + 1) * BINS + bin) * FRAMES + t] = value.im;
            }
        }
    }

    /// The inverse of `analyse` for sound below bin `BINS`; the bins above are zero.
    ///
    /// # Panics
    ///
    /// When `spec` has fewer than `SPEC_LEN` values.
    pub fn synthesise(&mut self, spec: &[f32], channel: usize, out: &mut [f32]) {
        out.fill(0.0);
        for t in 0..FRAMES {
            self.buf.fill(Complex::new(0.0, 0.0));
            for bin in 0..BINS {
                let re = spec[(2 * channel * BINS + bin) * FRAMES + t];
                let im = spec[((2 * channel + 1) * BINS + bin) * FRAMES + t];
                // The sound is real: the upper half mirrors the lower, and bin 0 has no phase.
                if bin == 0 {
                    self.buf[0] = Complex::new(re, 0.0);
                } else {
                    self.buf[bin] = Complex::new(re, im);
                    self.buf[FFT_SIZE - bin] = Complex::new(re, -im);
                }
            }
            self.inverse
                .process_with_scratch(&mut self.buf, &mut self.scratch);
            for (j, (value, w)) in self.buf.iter().zip(&self.window).enumerate() {
                if let Some(slot) = sample_of(t, j).and_then(|i| out.get_mut(i)) {
                    *slot += value.re * w * INVERSE_SCALE;
                }
            }
        }
        for (sample, envelope) in out.iter_mut().zip(&self.envelope) {
            *sample /= envelope;
        }
    }
}

/// The chunk's sample under place `j` of frame `t`'s window; `None` before the chunk's start.
fn sample_of(t: usize, j: usize) -> Option<usize> {
    (t * HOP + j).checked_sub(HALF_WINDOW)
}

/// How many chunks `frames` samples per channel are split into (also how often the progress
/// callback is called).
#[must_use]
pub fn chunk_count(frames: usize) -> usize {
    frames.div_ceil(CHUNK)
}

/// Separates the vocals from `pcm` (44.1 kHz stereo) and returns them with the same length.
///
/// `progress(done, total)` is called after every chunk; `cancel` is asked before every chunk.
///
/// # Errors
///
/// `Input` unless `pcm` is 44.1 kHz stereo; `Network` from `network`; `Output` when what it gives
/// has another size; `Cancelled` when `cancel` returns true.
pub fn separate(
    pcm: &Pcm,
    network: &mut dyn Network,
    progress: &dyn Fn(u32, u32),
    cancel: &dyn Fn() -> bool,
) -> Result<Pcm, SeparateError> {
    if pcm.rate != RATE || pcm.channels != 2 {
        return Err(SeparateError::Input(format!(
            "need {RATE} Hz stereo, got {} Hz with {} channel(s)",
            pcm.rate, pcm.channels
        )));
    }
    let frames = pcm.samples.len() / 2;
    let total = u32::try_from(chunk_count(frames)).unwrap_or(u32::MAX);
    let mut stft = Stft::new();
    let mut out = vec![0.0_f32; frames * 2];
    let mut plane = vec![0.0_f32; CHUNK];
    let mut spec = vec![0.0_f32; SPEC_LEN];
    let chunks = pcm.samples[..frames * 2].chunks(2 * CHUNK);
    for (n, (source, target)) in chunks.zip(out.chunks_mut(2 * CHUNK)).enumerate() {
        if cancel() {
            return Err(SeparateError::Cancelled);
        }
        for channel in 0..2 {
            // The last chunk is filled with zeros.
            plane.fill(0.0);
            for (slot, frame) in plane.iter_mut().zip(source.as_chunks::<2>().0) {
                *slot = frame[channel];
            }
            stft.analyse(&plane, &mut spec, channel);
        }
        let vocals = network.run(&spec)?;
        if vocals.len() != SPEC_LEN {
            return Err(SeparateError::Output(format!(
                "expected {SPEC_LEN} values, got {}",
                vocals.len()
            )));
        }
        for channel in 0..2 {
            stft.synthesise(&vocals, channel, &mut plane);
            for (frame, sample) in target.as_chunks_mut::<2>().0.iter_mut().zip(&plane) {
                frame[channel] = *sample;
            }
        }
        progress(u32::try_from(n + 1).unwrap_or(u32::MAX), total);
    }
    Ok(Pcm {
        samples: out,
        rate: RATE,
        channels: 2,
    })
}
