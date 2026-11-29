//! The two networks of V1 with the shapes their files define (SPEC-models). Running only: the
//! alignment search and the spectrogram are the business of `lyrics`.

use std::path::Path;

use super::ffi::{ModelKind, inputs_for};
use super::{Input, ModelError, Output, Session, Settings};

/// What MMS says about a piece of audio: `frames` rows of `labels` scores, row-major in `data`.
#[derive(Debug, Clone, PartialEq)]
pub struct Logits {
    /// Output frames (one per 20 ms of audio).
    pub frames: usize,
    /// Scores per frame, one per label of the vocabulary.
    pub labels: usize,
    /// `frames * labels` scores.
    pub data: Vec<f32>,
}

/// The MMS forced-alignment network: 16 kHz mono audio in, per-frame scores out.
#[derive(Debug)]
pub struct Mms {
    session: Session,
}

impl Mms {
    /// Opens the model at `path`; the runtime must be initialised.
    ///
    /// # Errors
    ///
    /// What `Session::open` returns.
    pub fn open(path: &Path, settings: Settings) -> Result<Self, ModelError> {
        Ok(Self {
            session: Session::open(path, settings)?,
        })
    }

    /// Runs `audio` (any length, input `[1, n]`) and returns the output `[1, frames, labels]`.
    ///
    /// # Errors
    ///
    /// `Input` for empty audio; `Run` when the runtime fails or the output is not `[1, f, l]`.
    pub fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
        if audio.is_empty() {
            return Err(ModelError::Input("no audio to run".into()));
        }
        let outputs = self.session.run(&[Input {
            name: "audio",
            shape: &[1, audio.len()],
            data: audio,
        }])?;
        let output = outputs
            .into_iter()
            .next()
            .ok_or_else(|| ModelError::Run("the model returned no output".into()))?;
        match output.shape[..] {
            [1, frames, labels] => Ok(Logits {
                frames,
                labels,
                data: output.data,
            }),
            _ => Err(ModelError::Run(format!(
                "expected logits of shape [1, frames, labels], got {:?}",
                output.shape
            ))),
        }
    }
}

/// Both outputs of one Demucs window, in the model's order.
#[derive(Debug, Clone, PartialEq)]
pub struct DemucsOut {
    /// The first output (the separated waveform, `wave`).
    pub first: Output,
    /// The second output.
    pub second: Output,
}

/// The `HTDemucs` inner network: one fixed-size window and its spectrogram per run.
#[derive(Debug)]
pub struct Demucs {
    session: Session,
    mix_shape: Vec<usize>,
    mag_shape: Vec<usize>,
}

impl Demucs {
    /// Opens the model at `path` for the shapes of the real network (`inputs_for`).
    ///
    /// # Errors
    ///
    /// What `Session::open` returns.
    pub fn open(path: &Path, settings: Settings) -> Result<Self, ModelError> {
        let mut shapes = inputs_for(ModelKind::Demucs).into_iter().map(|(_, s)| s);
        let mix = shapes.next().unwrap_or_default();
        let mag = shapes.next().unwrap_or_default();
        Self::open_with_shapes(path, settings, mix, mag)
    }

    /// Like `open`, with the shapes of `mix` and `mag` given (small ones for tests).
    ///
    /// # Errors
    ///
    /// What `Session::open` returns.
    pub fn open_with_shapes(
        path: &Path,
        settings: Settings,
        mix_shape: Vec<usize>,
        mag_shape: Vec<usize>,
    ) -> Result<Self, ModelError> {
        Ok(Self {
            session: Session::open(path, settings)?,
            mix_shape,
            mag_shape,
        })
    }

    /// Runs one window: `mix` (the audio) and `mag` (its spectrogram), each with exactly as many
    /// values as its shape holds.
    ///
    /// # Errors
    ///
    /// `Input` for a wrong length; `Run` when the runtime fails or the model has no two outputs.
    pub fn run_window(&mut self, mix: &[f32], mag: &[f32]) -> Result<DemucsOut, ModelError> {
        for (name, shape, data) in [("mix", &self.mix_shape, mix), ("mag", &self.mag_shape, mag)] {
            let expected: usize = shape.iter().product();
            if data.len() != expected {
                return Err(ModelError::Input(format!(
                    "{name} holds {} values, a window needs {expected} (shape {shape:?})",
                    data.len()
                )));
            }
        }
        let outputs = self.session.run(&[
            Input {
                name: "mix",
                shape: &self.mix_shape,
                data: mix,
            },
            Input {
                name: "mag",
                shape: &self.mag_shape,
                data: mag,
            },
        ])?;
        let mut outputs = outputs.into_iter();
        match (outputs.next(), outputs.next(), outputs.next()) {
            (Some(first), Some(second), None) => Ok(DemucsOut { first, second }),
            _ => Err(ModelError::Run("expected exactly two outputs".into())),
        }
    }
}
