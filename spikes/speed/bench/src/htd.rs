//! HTD_16k (<https://huggingface.co/KTibow/HTD_16k>): the spectrogram of the mix in, that of the
//! vocals out. As its page says (read 2026-12-28): chunks of 343,040 samples without overlap, a
//! centred STFT with a periodic Hann window of 4096 and a hop of 1024, no scaling, the lowest 1536
//! bins, channels left real, left imaginary, right real, right imaginary; the bins above are zero
//! on the way back. The page does not name the padding; reflect is `torch.stft`'s default.

use std::sync::Arc;

use ort::{session::Session, value::Tensor};
use rustfft::{Fft, FftPlanner, num_complex::Complex};

use crate::Result;

const N: usize = 4096;
const HOP: usize = 1024;
pub const BINS: usize = 1536;
pub const FRAMES: usize = 336;
/// Samples of a channel in one chunk.
pub const CHUNK: usize = HOP * (FRAMES - 1);
/// Values of the network's input and of its output.
pub const VALUES: usize = 4 * BINS * FRAMES;

pub struct Stft {
    forward: Arc<dyn Fft<f32>>,
    inverse: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    /// Sum of the squared windows at each sample, `torch.istft`'s normalisation.
    envelope: Vec<f32>,
}

impl Default for Stft {
    fn default() -> Self {
        let mut planner = FftPlanner::new();
        let window: Vec<f32> = (0..N)
            .map(|i| 0.5 - 0.5 * (std::f32::consts::TAU * i as f32 / N as f32).cos())
            .collect();
        let mut envelope = vec![0.0; CHUNK];
        for t in 0..FRAMES {
            for (j, w) in window.iter().enumerate() {
                if let Some(i) = (t * HOP + j).checked_sub(N / 2).filter(|i| *i < CHUNK) {
                    envelope[i] += w * w;
                }
            }
        }
        Self {
            forward: planner.plan_fft_forward(N),
            inverse: planner.plan_fft_inverse(N),
            window,
            envelope,
        }
    }
}

impl Stft {
    /// One channel of a chunk into the planes `2 * channel` (real) and `2 * channel + 1`.
    pub fn analyse(&self, x: &[f32], channel: usize, spec: &mut [f32]) {
        let period = 2 * (CHUNK - 1);
        let mut buf = vec![Complex::default(); N];
        for t in 0..FRAMES {
            for (j, (slot, w)) in buf.iter_mut().zip(&self.window).enumerate() {
                let p = (t * HOP + j + period - N / 2) % period;
                *slot = Complex::new(x[p.min(period - p)] * w, 0.0);
            }
            self.forward.process(&mut buf);
            for (bin, c) in buf[..BINS].iter().enumerate() {
                spec[(2 * channel * BINS + bin) * FRAMES + t] = c.re;
                spec[((2 * channel + 1) * BINS + bin) * FRAMES + t] = c.im;
            }
        }
    }

    /// The inverse of `analyse` for sound below the 1536th bin.
    pub fn synthesise(&self, spec: &[f32], channel: usize) -> Vec<f32> {
        let mut out = vec![0.0; CHUNK];
        let mut buf = vec![Complex::default(); N];
        for t in 0..FRAMES {
            buf.fill(Complex::default());
            for bin in 0..BINS {
                let re = spec[(2 * channel * BINS + bin) * FRAMES + t];
                let im = spec[((2 * channel + 1) * BINS + bin) * FRAMES + t];
                if bin == 0 {
                    buf[0] = Complex::new(re, 0.0);
                } else {
                    buf[bin] = Complex::new(re, im);
                    buf[N - bin] = Complex::new(re, -im);
                }
            }
            self.inverse.process(&mut buf);
            for (j, (c, w)) in buf.iter().zip(&self.window).enumerate() {
                if let Some(i) = (t * HOP + j).checked_sub(N / 2).filter(|i| *i < CHUNK) {
                    out[i] += c.re * w / N as f32;
                }
            }
        }
        for (sample, envelope) in out.iter_mut().zip(&self.envelope) {
            *sample /= envelope;
        }
        out
    }
}

/// The network: `[1, 4, 1536, 336]` in and out; the names are the file's own.
pub fn run(session: &mut Session, spec: Vec<f32>) -> Result<Vec<f32>> {
    let name = session.inputs()[0].name().to_owned();
    let input = Tensor::from_array(([1_usize, 4, BINS, FRAMES], spec))?;
    let outputs = session.run(ort::inputs![name.as_str() => input])?;
    let (_, value) = outputs.iter().next().ok_or("no output")?;
    let (shape, data) = value.try_extract_tensor::<f32>()?;
    if data.len() != VALUES {
        return Err(format!("unexpected output {shape:?}").into());
    }
    Ok(data.to_vec())
}

/// The vocals of `samples` (44.1 kHz, interleaved stereo), of the same length.
pub fn separate(session: &mut Session, samples: &[f32]) -> Result<Vec<f32>> {
    let stft = Stft::default();
    let mut out = Vec::with_capacity(samples.len());
    for chunk in samples.chunks(2 * CHUNK) {
        let mut spec = vec![0.0; VALUES];
        for channel in 0..2 {
            let mut x: Vec<f32> = chunk.iter().skip(channel).step_by(2).copied().collect();
            x.resize(CHUNK, 0.0);
            stft.analyse(&x, channel, &mut spec);
        }
        let vocals = run(session, spec)?;
        let (left, right) = (stft.synthesise(&vocals, 0), stft.synthesise(&vocals, 1));
        for (l, r) in left.iter().zip(&right).take(chunk.len() / 2) {
            out.extend([l, r]);
        }
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_inverse_gives_a_low_sound_back() {
        let x: Vec<f32> = (0..CHUNK)
            .map(|i| (i as f32 * 0.05).sin() * 0.4 + (i as f32 * 0.31).sin() * 0.2)
            .collect();
        let stft = Stft::default();
        for channel in 0..2 {
            let mut spec = vec![0.0; VALUES];
            stft.analyse(&x, channel, &mut spec);
            let back = stft.synthesise(&spec, channel);
            let worst = x[N..CHUNK - N]
                .iter()
                .zip(&back[N..])
                .map(|(a, b)| (a - b).abs())
                .fold(0.0, f32::max);
            assert!(worst < 1e-3, "worst difference {worst}");
        }
    }

    #[test]
    fn a_steady_wave_has_torchs_unscaled_height() {
        // cos at bin 100: the sum of the window over two is N / 4.
        let x: Vec<f32> = (0..CHUNK)
            .map(|i| (std::f32::consts::TAU * 100.0 * (i % N) as f32 / N as f32).cos())
            .collect();
        let mut spec = vec![0.0; VALUES];
        Stft::default().analyse(&x, 0, &mut spec);
        let at = |plane: usize| spec[(plane * BINS + 100) * FRAMES + 50];
        assert!((at(0).hypot(at(1)) - N as f32 / 4.0).abs() < 1.0);
    }
}
