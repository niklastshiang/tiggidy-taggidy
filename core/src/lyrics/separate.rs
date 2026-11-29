//! Vocal separation around `htdemucs.onnx`: the STFT the network expects, the inverse of its
//! spectral output, and the overlap-add of windows (SPEC-lyrics, *Separation*). The recipe is
//! Demucs' own (`spec.py`, `htdemucs.py`, `apply.py`, MIT), read on 2026-11-29; the graph holds
//! only the inner network, with its normalisation inside, so `mix` and `mag` go in raw.
//!
//! One window is 343,980 samples (7.8 s) of 44.1 kHz stereo; windows start every 257,985 samples
//! and are blended with linear triangular weights.

use std::f32::consts::TAU;
use std::fmt;
use std::sync::Arc;

use rustfft::num_complex::Complex;
use rustfft::{Fft, FftPlanner};

use crate::audio::Pcm;
use crate::models::ModelError;
use crate::models::networks::{Demucs, DemucsOut};

/// Samples per channel the network takes in one window.
pub const SEGMENT: usize = 343_980;
/// Distance between window starts (`int(0.75 * SEGMENT)`).
pub const STRIDE: usize = 257_985;
/// FFT size of the STFT.
pub const FFT_SIZE: usize = 4096;
/// Hop of the STFT.
pub const HOP: usize = 1024;
/// Frequency bins the network sees (the top bin is dropped).
pub const BINS: usize = FFT_SIZE / 2;
/// Time frames the network sees.
pub const FRAMES: usize = 336;
/// Rate of the audio the separation works on.
pub const RATE: u32 = 44_100;

/// Values of one channel of `mag`.
const PLANE: usize = BINS * FRAMES;
/// Values of `mag`: real and imaginary part of two audio channels.
pub const MAG_LEN: usize = 4 * PLANE;
/// Values of the network's spectral output: four sources of `MAG_LEN`.
pub const SPEC_LEN: usize = 4 * MAG_LEN;
/// Values of the network's time output: four sources of two channels.
pub const WAVE_LEN: usize = 4 * 2 * SEGMENT;
/// The source this module keeps (drums, bass, other, vocals).
const VOCALS: usize = 3;
/// The reflect padding in front of the signal (`1.5 * HOP`); also where the output is cut.
const PAD: usize = HOP / 2 * 3;
/// The first of the STFT's frames the network sees (the frames before it are padding).
const FIRST_FRAME: usize = 2;
/// Frames the STFT of a padded window has (`FIRST_FRAME`, the network's, `FIRST_FRAME` again).
const ALL_FRAMES: usize = FRAMES + 2 * FIRST_FRAME;
/// Demucs' `normalized=True`: the transform is scaled by `FFT_SIZE^-1/2`.
const SCALE: f32 = 1.0 / 64.0;
/// Half a window: the weights rise over this many samples and fall over as many.
const HALF_SEGMENT: usize = SEGMENT / 2;
/// The weights are `1..=HALF_SEGMENT` rising, then falling, divided by this.
const WEIGHT_DIVISOR: f32 = 171_990.0;

/// Why a song could not be separated.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum SeparateError {
    /// The audio is not 44.1 kHz stereo.
    Input(String),
    /// The network failed.
    Network(ModelError),
    /// The network's outputs do not have the shapes of `htdemucs`.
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

/// What one run of the network gives, in the layout of the model's outputs.
#[derive(Debug, Clone, PartialEq)]
pub struct NetworkOutput {
    /// `[1, 4, 4, 2048, 336]`: per source, `mag`'s channels as the spectral output.
    pub spec: Vec<f32>,
    /// `[1, 4, 2, 343980]`: per source, the time-branch output.
    pub wave: Vec<f32>,
}

/// The network behind the separation: one window in, both outputs back.
pub trait Network {
    /// Runs one window: `mix` is `[1, 2, SEGMENT]` and `mag` is `[1, 4, 2048, 336]`, both raw.
    ///
    /// # Errors
    ///
    /// `Network` when the model fails, `Output` when its outputs have the wrong shape.
    fn run(&mut self, mix: &[f32], mag: &[f32]) -> Result<NetworkOutput, SeparateError>;
}

/// Tells the spectral output (rank 5) from the time output (rank 4) by shape, since the file does
/// not promise an order.
///
/// # Errors
///
/// `Output` when the outputs are not one rank-5 and one rank-4 tensor of the expected size.
pub fn network_output(out: DemucsOut) -> Result<NetworkOutput, SeparateError> {
    let (spec, wave) = match (out.first.shape.len(), out.second.shape.len()) {
        (5, 4) => (out.first, out.second),
        (4, 5) => (out.second, out.first),
        (a, b) => {
            return Err(SeparateError::Output(format!(
                "expected one tensor of rank 5 and one of rank 4, got ranks {a} and {b}"
            )));
        }
    };
    if spec.data.len() != SPEC_LEN || wave.data.len() != WAVE_LEN {
        return Err(SeparateError::Output(format!(
            "expected {SPEC_LEN} spectral and {WAVE_LEN} time values, got {} and {}",
            spec.data.len(),
            wave.data.len()
        )));
    }
    Ok(NetworkOutput {
        spec: spec.data,
        wave: wave.data,
    })
}

impl Network for Demucs {
    fn run(&mut self, mix: &[f32], mag: &[f32]) -> Result<NetworkOutput, SeparateError> {
        network_output(self.run_window(mix, mag)?)
    }
}

/// The STFT and its inverse as Demucs defines them for `htdemucs`, with the FFT planned once.
pub struct Stft {
    forward: Arc<dyn Fft<f32>>,
    inverse: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    /// Sum of the squared windows of all `ALL_FRAMES` frames at each output sample (`istft`'s
    /// normalisation).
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
        let mut envelope = vec![0.0_f32; SEGMENT];
        for frame in 0..ALL_FRAMES {
            for (j, w) in window.iter().enumerate() {
                let at = (frame * HOP + j).checked_sub(FIRST_FRAME * HOP + PAD);
                if let Some(slot) = at.and_then(|i| envelope.get_mut(i)) {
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

    /// The network's spectrogram of one channel of a window: `x` (`SEGMENT` samples) is
    /// reflect-padded by `PAD` in front and up to `FIRST_FRAME` frames' worth behind, transformed
    /// with centred reflect padding, scaled, cut to the first `BINS` bins and to the `FRAMES`
    /// frames from `FIRST_FRAME`. The real part goes to channel `2 * pair` of `mag`
    /// (`[4, BINS, FRAMES]`), the imaginary part to channel `2 * pair + 1`.
    ///
    /// # Panics
    ///
    /// When `x` or `mag` have the wrong length, or `pair` is not 0 or 1.
    pub fn analyse(&mut self, x: &[f32], mag: &mut [f32], pair: usize) {
        assert_eq!(x.len(), SEGMENT, "a window is {SEGMENT} samples");
        assert_eq!(mag.len(), MAG_LEN, "mag holds {MAG_LEN} values");
        assert!(pair < 2, "there are two audio channels");
        // Both reflections (the window's, then the transform's) are one reflection of period
        // `2 * (n - 1)`; frame `t` of the network starts `PAD` before the window's start.
        let period = 2 * (SEGMENT - 1);
        let (re_plane, im_plane) = (2 * pair * PLANE, (2 * pair + 1) * PLANE);
        for t in 0..FRAMES {
            for (k, (slot, w)) in self.buf.iter_mut().zip(&self.window).enumerate() {
                let p = (t * HOP + k + period - PAD) % period;
                let at = if p < SEGMENT { p } else { period - p };
                *slot = Complex::new(x[at] * w, 0.0);
            }
            self.forward
                .process_with_scratch(&mut self.buf, &mut self.scratch);
            for (bin, c) in self.buf[..BINS].iter().enumerate() {
                mag[re_plane + bin * FRAMES + t] = c.re * SCALE;
                mag[im_plane + bin * FRAMES + t] = c.im * SCALE;
            }
        }
    }

    /// The inverse of `analyse` on channel pair `pair` of `spec` (`[4, BINS, FRAMES]`): the top
    /// bin and `FIRST_FRAME` frames on each side are zero, the frames are inverse-transformed,
    /// windowed and added, divided by the squared-window envelope as `torch.istft` does, and the
    /// `SEGMENT` samples after the padding are written to `out`.
    ///
    /// # Panics
    ///
    /// When `spec` or `out` have the wrong length, or `pair` is not 0 or 1.
    pub fn synthesise(&mut self, spec: &[f32], pair: usize, out: &mut [f32]) {
        assert_eq!(spec.len(), MAG_LEN, "a source holds {MAG_LEN} values");
        assert_eq!(out.len(), SEGMENT, "a window is {SEGMENT} samples");
        assert!(pair < 2, "there are two audio channels");
        let (re_plane, im_plane) = (2 * pair * PLANE, (2 * pair + 1) * PLANE);
        out.fill(0.0);
        for t in 0..FRAMES {
            self.buf.fill(Complex::new(0.0, 0.0));
            for bin in 0..BINS {
                let re = spec[re_plane + bin * FRAMES + t];
                // The imaginary part of DC is not part of a real signal; `irfft` drops it.
                let im = if bin == 0 {
                    0.0
                } else {
                    spec[im_plane + bin * FRAMES + t]
                };
                self.buf[bin] = Complex::new(re, im);
                if bin > 0 {
                    self.buf[FFT_SIZE - bin] = Complex::new(re, -im);
                }
            }
            self.inverse
                .process_with_scratch(&mut self.buf, &mut self.scratch);
            // `irfft` divides by the size, `normalized=True` multiplies by its root: 1/64.
            for (j, (c, w)) in self.buf.iter().zip(&self.window).enumerate() {
                let at = (t * HOP + j).checked_sub(PAD);
                if let Some(slot) = at.and_then(|i| out.get_mut(i)) {
                    *slot += c.re * SCALE * w;
                }
            }
        }
        for (sample, envelope) in out.iter_mut().zip(&self.envelope) {
            *sample /= envelope;
        }
    }
}

/// How many windows `frames` samples per channel are split into (also how often the progress
/// callback is called).
#[must_use]
pub fn window_count(frames: usize) -> usize {
    frames.div_ceil(STRIDE)
}

/// The triangular weights of one window, `1..=HALF_SEGMENT` and back, over `WEIGHT_DIVISOR`.
fn rising_weights() -> Vec<f32> {
    let mut step = 0.0_f32;
    (0..HALF_SEGMENT)
        .map(|_| {
            step += 1.0;
            step / WEIGHT_DIVISOR
        })
        .collect()
}

/// Separates the vocals from `pcm` (44.1 kHz stereo) and returns them with the same length.
///
/// `progress(done, total)` is called after every window; `cancel` is asked before every window.
///
/// # Errors
///
/// `Input` unless `pcm` is 44.1 kHz stereo; `Network` and `Output` from `network`; `Cancelled`
/// when `cancel` returns true.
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
    let total = window_count(frames);
    let total_u32 = u32::try_from(total).unwrap_or(u32::MAX);
    let rising = rising_weights();
    let weight = |i: usize| {
        if i < HALF_SEGMENT {
            rising[i]
        } else {
            rising[SEGMENT - 1 - i]
        }
    };
    let mut stft = Stft::new();
    let mut out = vec![0.0_f32; frames * 2];
    let mut weights = vec![0.0_f32; frames];
    let mut mix = vec![0.0_f32; 2 * SEGMENT];
    let mut mag = vec![0.0_f32; MAG_LEN];
    let mut time = vec![0.0_f32; SEGMENT];
    for (n, offset) in (0..frames).step_by(STRIDE).enumerate() {
        if cancel() {
            return Err(SeparateError::Cancelled);
        }
        let valid = SEGMENT.min(frames - offset);
        let source = &pcm.samples[offset * 2..(offset + valid) * 2];
        for (c, plane) in mix.as_chunks_mut::<SEGMENT>().0.iter_mut().enumerate() {
            let (head, tail) = plane.split_at_mut(valid);
            for (slot, frame) in head.iter_mut().zip(source.as_chunks::<2>().0) {
                *slot = frame[c];
            }
            tail.fill(0.0);
            stft.analyse(plane, &mut mag, c);
        }
        let result = network.run(&mix, &mag)?;
        if result.spec.len() != SPEC_LEN || result.wave.len() != WAVE_LEN {
            return Err(SeparateError::Output(format!(
                "expected {SPEC_LEN} spectral and {WAVE_LEN} time values, got {} and {}",
                result.spec.len(),
                result.wave.len()
            )));
        }
        let spec = &result.spec[VOCALS * MAG_LEN..(VOCALS + 1) * MAG_LEN];
        for c in 0..2 {
            stft.synthesise(spec, c, &mut time);
            let wave = &result.wave[(VOCALS * 2 + c) * SEGMENT..][..valid];
            let target = &mut out[offset * 2..(offset + valid) * 2];
            for (i, (frame, (t, w))) in target
                .as_chunks_mut::<2>()
                .0
                .iter_mut()
                .zip(time.iter().zip(wave))
                .enumerate()
            {
                frame[c] += weight(i) * (t + w);
            }
        }
        for (i, sum) in weights[offset..offset + valid].iter_mut().enumerate() {
            *sum += weight(i);
        }
        progress(u32::try_from(n + 1).unwrap_or(u32::MAX), total_u32);
    }
    for (frame, sum) in out.as_chunks_mut::<2>().0.iter_mut().zip(&weights) {
        frame[0] /= sum;
        frame[1] /= sum;
    }
    Ok(Pcm {
        samples: out,
        rate: RATE,
        channels: 2,
    })
}
