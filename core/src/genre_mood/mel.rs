//! The 96 log mel bands the genre and mood models take, the same as Essentia's
//! `TensorflowInputMusiCNN`, with which the models were trained (SPEC-genre-mood, "First" 2):
//! mono audio at 16 kHz in frames of 512 samples every 256, a symmetric Hann window, the power
//! spectrum, 96 triangles spaced by Slaney's mel scale from 0 to 8,000 Hz, each scaled to the
//! area 1, and `log10(1 + 10000 * energy)`. The recipe was read off Essentia 2.1b6 on 2026-12-09
//! by trying its parameters against its own answer.

use std::f32::consts::TAU;
use std::fmt;
use std::sync::Arc;

use rustfft::num_complex::Complex;
use rustfft::{Fft, FftPlanner};

/// The rate of the audio the bands are made of.
pub const RATE: u32 = 16_000;
/// Samples of one frame.
pub const FRAME: usize = 512;
/// Distance between the starts of two frames.
pub const HOP: usize = 256;
/// Bands of one row.
pub const BANDS: usize = 96;

/// Hertz between two bins of the spectrum (`RATE / FRAME`).
const BIN_HZ: f32 = 31.25;
/// Where the highest band ends, in Hertz.
const TOP_HZ: f32 = 8000.0;
/// Below this, Slaney's mel scale is linear, 200/3 Hz a mel; above, each mel is the same ratio.
const BEND_HZ: f32 = 1000.0;
/// The mel of `BEND_HZ`.
const BEND_MEL: f32 = 15.0;

/// One band: its weights for the bins from `first` on.
struct Triangle {
    first: usize,
    weights: Vec<f32>,
}

/// Turns audio into rows of bands, with the transform planned once.
pub struct MelBands {
    fft: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    triangles: Vec<Triangle>,
    buf: Vec<Complex<f32>>,
    scratch: Vec<Complex<f32>>,
}

impl fmt::Debug for MelBands {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("MelBands").finish_non_exhaustive()
    }
}

impl Default for MelBands {
    fn default() -> Self {
        Self::new()
    }
}

/// The numbers 0, 1, 2 … as `f32`.
fn counted() -> impl Iterator<Item = f32> {
    std::iter::successors(Some(0.0_f32), |n| Some(n + 1.0))
}

/// The frequencies where the triangles begin, peak and end: `BANDS + 2` points, evenly spaced in
/// mel from 0 to `TOP_HZ`.
fn edges() -> Vec<f32> {
    let ratio = 6.4_f32.ln() / 27.0;
    let top_mel = BEND_MEL + (TOP_HZ / BEND_HZ).ln() / ratio;
    counted()
        .take(BANDS + 2)
        .map(|n| {
            let mel = top_mel * n / 97.0;
            if mel < BEND_MEL {
                mel * BEND_HZ / BEND_MEL
            } else {
                BEND_HZ * ((mel - BEND_MEL) * ratio).exp()
            }
        })
        .collect()
}

/// The triangle from `low` over `peak` to `high` Hertz, linear in Hertz and of the area 1.
fn triangle(low: f32, peak: f32, high: f32) -> Triangle {
    let weight = |hz: f32| {
        let height = if hz < peak {
            (hz - low) / (peak - low)
        } else {
            (high - hz) / (high - peak)
        };
        height.max(0.0) * 2.0 / (high - low)
    };
    let bins = || counted().map(|bin| weight(bin * BIN_HZ));
    let first = bins().take_while(|w| *w <= 0.0).count();
    Triangle {
        first,
        weights: bins().skip(first).take_while(|w| *w > 0.0).collect(),
    }
}

impl MelBands {
    /// Plans the transform and builds the window and the triangles.
    #[must_use]
    pub fn new() -> Self {
        let fft = FftPlanner::<f32>::new().plan_fft_forward(FRAME);
        let window = counted()
            .take(FRAME)
            .map(|n| 0.5 - 0.5 * (n * TAU / 511.0).cos())
            .collect();
        let edges = edges();
        let triangles = edges
            .windows(3)
            .map(|edge| triangle(edge[0], edge[1], edge[2]))
            .collect();
        let scratch = vec![Complex::new(0.0, 0.0); fft.get_inplace_scratch_len()];
        Self {
            fft,
            window,
            triangles,
            buf: vec![Complex::new(0.0, 0.0); FRAME],
            scratch,
        }
    }

    /// The bands of one frame. A frame shorter than `FRAME` is filled up with silence; of a
    /// longer one the first `FRAME` samples count.
    pub fn row(&mut self, frame: &[f32]) -> [f32; BANDS] {
        let samples = frame.iter().copied().chain(std::iter::repeat(0.0));
        for ((slot, weight), sample) in self.buf.iter_mut().zip(&self.window).zip(samples) {
            *slot = Complex::new(sample * weight, 0.0);
        }
        self.fft
            .process_with_scratch(&mut self.buf, &mut self.scratch);
        let mut row = [0.0; BANDS];
        for (band, triangle) in row.iter_mut().zip(&self.triangles) {
            let energy: f32 = triangle
                .weights
                .iter()
                .zip(&self.buf[triangle.first..])
                .map(|(weight, bin)| weight * bin.norm_sqr())
                .sum();
            *band = (1.0 + 10_000.0 * energy).log10();
        }
        row
    }

    /// The rows of `samples`: one for every `HOP` samples, the last one the first frame that
    /// reaches the end, as Essentia cuts its frames. No samples, no row.
    pub fn rows(&mut self, samples: &[f32]) -> Vec<[f32; BANDS]> {
        let mut rows = Vec::new();
        let mut start = 0;
        while start < samples.len() {
            let end = samples.len().min(start + FRAME);
            rows.push(self.row(&samples[start..end]));
            if end == samples.len() {
                break;
            }
            start += HOP;
        }
        rows
    }
}

/// How many rows `samples` samples give.
#[must_use]
pub fn rows_of(samples: u64) -> u64 {
    match samples {
        0 => 0,
        n => 1 + n.saturating_sub(512).div_ceil(256),
    }
}

/// Rows from audio that comes in pieces: the rows [`MelBands::rows`] gives for the whole of it,
/// while never more than a frame and the newest piece are kept.
#[derive(Debug, Default)]
pub struct Rows {
    bands: MelBands,
    pending: Vec<f32>,
}

impl Rows {
    /// Nothing heard yet.
    #[must_use]
    pub fn new() -> Self {
        Self::default()
    }

    /// Takes the next samples and gives `sink` every row that is complete and not the last.
    pub fn hear(&mut self, samples: &[f32], mut sink: impl FnMut(&[f32; BANDS])) {
        self.pending.extend_from_slice(samples);
        let mut at = 0;
        // A frame that ends with the audio so far may be the last one: finish gives it.
        while self.pending.len() - at > FRAME {
            sink(&self.bands.row(&self.pending[at..at + FRAME]));
            at += HOP;
        }
        self.pending.drain(..at);
    }

    /// Gives `sink` the last row when the audio has ended.
    pub fn finish(&mut self, mut sink: impl FnMut(&[f32; BANDS])) {
        if !self.pending.is_empty() {
            sink(&self.bands.row(&self.pending));
            self.pending.clear();
        }
    }

    /// The samples kept for the next row.
    #[must_use]
    pub fn held(&self) -> usize {
        self.pending.len()
    }
}
