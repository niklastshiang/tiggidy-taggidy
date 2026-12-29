//! The networks with the shapes their files define (SPEC-models; SPEC-genre-mood for MAEST, `EffNet`
//! and the mood heads). Running only: the alignment search and the spectrogram are the business of
//! `lyrics`, the mel bands and the choice that of `genre_mood`.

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

/// The `HTD_16k` separation network: the spectrogram of one chunk in, that of its vocals out.
#[derive(Debug)]
pub struct Htd {
    session: Session,
    input: String,
    shape: Vec<usize>,
}

impl Htd {
    /// Opens the model at `path` for the shape of the real network (`inputs_for`).
    ///
    /// # Errors
    ///
    /// As `open_with_shape`.
    pub fn open(path: &Path, settings: Settings) -> Result<Self, ModelError> {
        let shape = inputs_for(ModelKind::Htd)
            .into_iter()
            .next()
            .map(|(_, shape)| shape)
            .unwrap_or_default();
        Self::open_with_shape(path, settings, shape)
    }

    /// Like `open`, with the shape of the input given (a small one for tests).
    ///
    /// # Errors
    ///
    /// What `Session::open` returns; `Load` when the model has no input.
    pub fn open_with_shape(
        path: &Path,
        settings: Settings,
        shape: Vec<usize>,
    ) -> Result<Self, ModelError> {
        let session = Session::open(path, settings)?;
        // The file names its one input; its name is not written down anywhere else.
        let input = session
            .input_name()
            .ok_or_else(|| ModelError::Load("the model has no input".into()))?;
        Ok(Self {
            session,
            input,
            shape,
        })
    }

    /// Runs one chunk (as many values as the shape holds) and returns the first output.
    ///
    /// # Errors
    ///
    /// `Input` for a wrong length; `Run` when the runtime fails or gives no output.
    pub fn run(&mut self, spec: &[f32]) -> Result<Output, ModelError> {
        first(self.session.run(&[Input {
            name: &self.input,
            shape: &self.shape,
            data: spec,
        }])?)
    }
}

/// Mel bands of one row, for MAEST and `EffNet`.
pub const MEL_BANDS: usize = 96;
/// Rows of one MAEST window (about 30 s).
pub const MAEST_ROWS: usize = 1876;
/// Rows of one `EffNet` patch (about 2 s).
pub const PATCH_ROWS: usize = 128;

/// The first output of a run, or why there is none.
fn first(outputs: Vec<Output>) -> Result<Output, ModelError> {
    outputs
        .into_iter()
        .next()
        .ok_or_else(|| ModelError::Run("the model returned no output".into()))
}

/// MAEST: one window of normalised mel bands in, a score per style out.
#[derive(Debug)]
pub struct Maest {
    session: Session,
}

impl Maest {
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

    /// Runs one window (`[1, MAEST_ROWS, MEL_BANDS]`, row after row) and returns the scores of
    /// the output `[1, styles]`, before the sigmoid.
    ///
    /// # Errors
    ///
    /// `Input` for a wrong length; `Run` when the runtime fails or the output is not `[1, s]`.
    pub fn run(&mut self, window: &[f32]) -> Result<Vec<f32>, ModelError> {
        if window.len() != MAEST_ROWS * MEL_BANDS {
            return Err(ModelError::Input(format!(
                "a window holds {} values, MAEST needs {}",
                window.len(),
                MAEST_ROWS * MEL_BANDS
            )));
        }
        let output = first(self.session.run(&[Input {
            name: "input_values",
            shape: &[1, MAEST_ROWS, MEL_BANDS],
            data: window,
        }])?)?;
        match output.shape[..] {
            [1, _] => Ok(output.data),
            _ => Err(ModelError::Run(format!(
                "expected scores of shape [1, styles], got {:?}",
                output.shape
            ))),
        }
    }
}

/// `EffNet` (Discogs-EffNet): patches of mel bands in, an embedding per patch out.
#[derive(Debug)]
pub struct EffNet {
    session: Session,
}

impl EffNet {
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

    /// Runs whole patches (`[n, PATCH_ROWS, MEL_BANDS]`) and returns the second output, the
    /// embeddings `[n, size]`; the first, the styles, is not used.
    ///
    /// # Errors
    ///
    /// `Input` for no patch or a broken one; `Run` when the runtime fails or the second output
    /// is not `[n, size]`.
    pub fn run(&mut self, patches: &[f32]) -> Result<Output, ModelError> {
        let patch = PATCH_ROWS * MEL_BANDS;
        let count = patches.len() / patch;
        if count == 0 || !patches.len().is_multiple_of(patch) {
            return Err(ModelError::Input(format!(
                "{} values are no whole patches of {patch}",
                patches.len()
            )));
        }
        let outputs = self.session.run(&[Input {
            name: "melspectrogram",
            shape: &[count, PATCH_ROWS, MEL_BANDS],
            data: patches,
        }])?;
        match outputs.into_iter().nth(1) {
            Some(embeddings) if matches!(embeddings.shape[..], [n, _] if n == count) => {
                Ok(embeddings)
            }
            other => Err(ModelError::Run(format!(
                "expected embeddings of shape [{count}, size] as the second output, got {:?}",
                other.map(|output| output.shape)
            ))),
        }
    }
}

/// Answers of the Jamendo head for each patch: 30 of them are moods.
pub const HEAD_ANSWERS: usize = 56;

/// The Jamendo mood and theme head on `EffNet`'s embeddings: 56 probabilities per patch.
#[derive(Debug)]
pub struct MoodHead {
    session: Session,
}

impl MoodHead {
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

    /// Runs the embeddings of some patches and returns the 56 answers of each, patch after patch.
    ///
    /// # Errors
    ///
    /// `Run` when the runtime fails or the output is not `[n, 56]`.
    pub fn run(&mut self, embeddings: &Output) -> Result<Vec<f32>, ModelError> {
        let output = first(self.session.run(&[Input {
            name: "embeddings",
            shape: &embeddings.shape,
            data: &embeddings.data,
        }])?)?;
        match output.shape[..] {
            [_, HEAD_ANSWERS] => Ok(output.data),
            _ => Err(ModelError::Run(format!(
                "expected {HEAD_ANSWERS} answers a patch, got {:?}",
                output.shape
            ))),
        }
    }
}
