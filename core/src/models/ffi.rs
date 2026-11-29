//! The debug function Kotlin calls through `UniFFI` for the phone check: opens a model, runs it
//! once on noise of the shapes the real networks take, and times both (SPEC-models, models-2).

use std::fmt;
use std::path::Path;
use std::time::Instant;

use super::networks::{Demucs, Mms};
use super::{Input, ModelError, Session, Settings, init_runtime};

/// The runtime library by its name; on Android the dynamic loader finds it in the app's libraries.
pub(crate) const ANDROID_LIBRARY: &str = "libonnxruntime.so";

/// Why a model could not be benchmarked; Kotlin sees it as `ModelException`.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
#[uniffi(name = "ModelError")]
pub enum ModelFfiError {
    /// The runtime library could not be loaded.
    Runtime(String),
    /// The model file is missing or not a model.
    Load(String),
    /// The inputs do not fit the model.
    Input(String),
    /// The runtime failed the run.
    Run(String),
}

impl fmt::Display for ModelFfiError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Runtime(why) | Self::Load(why) | Self::Input(why) | Self::Run(why) => {
                f.write_str(why)
            }
        }
    }
}

impl std::error::Error for ModelFfiError {}

impl From<ModelError> for ModelFfiError {
    fn from(error: ModelError) -> Self {
        let text = error.to_string();
        match error {
            ModelError::Runtime(_) => Self::Runtime(text),
            ModelError::Load(_) => Self::Load(text),
            ModelError::Input(_) => Self::Input(text),
            ModelError::Run(_) => Self::Run(text),
        }
    }
}

/// Which network to bench.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum ModelKind {
    /// MMS-300M forced-alignment model: one 10 s piece at 16 kHz.
    Mms,
    /// `HTDemucs`: one 7.8 s window at 44.1 kHz with its spectrogram.
    Demucs,
}

/// What one bench run took.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ModelBench {
    /// Time to open the session, in milliseconds.
    pub open_ms: u64,
    /// Time of the one run, in milliseconds.
    pub run_ms: u64,
    /// The shape of every output as text, such as `1x2x4x343980`.
    pub output_shapes: Vec<String>,
}

/// The input names and shapes of one run of `kind`, as the spike measured them
/// (`spikes/alignment-phone/bench/src/main.rs`).
#[must_use]
pub fn inputs_for(kind: ModelKind) -> Vec<(&'static str, Vec<usize>)> {
    match kind {
        ModelKind::Mms => vec![("audio", vec![1, 16_000 * 10])],
        ModelKind::Demucs => vec![("mix", vec![1, 2, 343_980]), ("mag", vec![1, 4, 2048, 336])],
    }
}

/// Small deterministic noise in [-0.1, 0.1].
fn noise(count: usize) -> Vec<f32> {
    let mut state: u32 = 1;
    (0..count)
        .map(|_| {
            state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            // The top 16 bits as a fraction of 65536.
            f32::from(u16::try_from(state >> 16).unwrap_or(0)) / 65_536.0 * 0.2 - 0.1
        })
        .collect()
}

fn millis(start: Instant) -> u64 {
    u64::try_from(start.elapsed().as_millis()).unwrap_or(u64::MAX)
}

/// Loads the runtime from `library`, opens `model`, runs it once on noise of `inputs` and times
/// opening and running.
///
/// # Errors
///
/// What `init_runtime`, `Session::open` and `Session::run` return.
pub fn bench_with(
    library: &Path,
    model: &Path,
    settings: Settings,
    inputs: &[(&str, Vec<usize>)],
) -> Result<ModelBench, ModelError> {
    init_runtime(library)?;
    let start = Instant::now();
    let mut session = Session::open(model, settings)?;
    let open_ms = millis(start);
    let data: Vec<Vec<f32>> = inputs
        .iter()
        .map(|(_, shape)| noise(shape.iter().product()))
        .collect();
    let given: Vec<Input<'_>> = inputs
        .iter()
        .zip(&data)
        .map(|((name, shape), data)| Input { name, shape, data })
        .collect();
    let start = Instant::now();
    let outputs = session.run(&given)?;
    let run_ms = millis(start);
    let output_shapes = outputs
        .iter()
        .map(|o| {
            o.shape
                .iter()
                .map(ToString::to_string)
                .collect::<Vec<_>>()
                .join("x")
        })
        .collect();
    Ok(ModelBench {
        open_ms,
        run_ms,
        output_shapes,
    })
}

/// Opens the model at `path` and runs it once on noise of the real input shapes for `kind`.
///
/// # Errors
///
/// `Runtime` when the runtime cannot load, `Load` for a missing or broken file, `Run` or `Input`
/// when the network does not take the shapes.
#[uniffi::export]
pub fn bench_model(
    path: &str,
    kind: ModelKind,
    lean_memory: bool,
    threads: u32,
) -> Result<ModelBench, ModelFfiError> {
    let settings = Settings {
        threads: threads as usize,
        lean_memory,
    };
    Ok(bench_with(
        Path::new(ANDROID_LIBRARY),
        Path::new(path),
        settings,
        &inputs_for(kind),
    )?)
}

fn shape_text(shape: &[usize]) -> String {
    shape
        .iter()
        .map(ToString::to_string)
        .collect::<Vec<_>>()
        .join("x")
}

/// Loads the runtime from `library`, opens `model` as the network of `kind` and runs it once on
/// zeros: 10 s of audio for MMS, one window of `demucs_shapes` (mix, mag) for Demucs.
///
/// # Errors
///
/// What `init_runtime` and the network wrappers return.
pub fn run_zeros(
    library: &Path,
    model: &Path,
    kind: ModelKind,
    settings: Settings,
    demucs_shapes: (Vec<usize>, Vec<usize>),
) -> Result<ModelBench, ModelError> {
    init_runtime(library)?;
    let start = Instant::now();
    match kind {
        ModelKind::Mms => {
            let mut mms = Mms::open(model, settings)?;
            let open_ms = millis(start);
            let start = Instant::now();
            let logits = mms.run(&vec![0.0; 16_000 * 10])?;
            Ok(ModelBench {
                open_ms,
                run_ms: millis(start),
                output_shapes: vec![shape_text(&[1, logits.frames, logits.labels])],
            })
        }
        ModelKind::Demucs => {
            let (mix, mag) = demucs_shapes;
            let (mix_len, mag_len) = (mix.iter().product(), mag.iter().product());
            let mut demucs = Demucs::open_with_shapes(model, settings, mix, mag)?;
            let open_ms = millis(start);
            let start = Instant::now();
            let out = demucs.run_window(&vec![0.0; mix_len], &vec![0.0; mag_len])?;
            Ok(ModelBench {
                open_ms,
                run_ms: millis(start),
                output_shapes: vec![shape_text(&out.first.shape), shape_text(&out.second.shape)],
            })
        }
    }
}

/// Opens the stored model at `path` as the network of `kind`, runs it once on zeros (10 s of audio
/// for MMS, one window for Demucs) and times both; the output shapes are the proof it works.
///
/// # Errors
///
/// `Runtime`, `Load`, `Input` or `Run` as for `bench_model`.
#[uniffi::export]
pub fn run_model(
    path: &str,
    kind: ModelKind,
    lean_memory: bool,
    threads: u32,
) -> Result<ModelBench, ModelFfiError> {
    let settings = Settings {
        threads: threads as usize,
        lean_memory,
    };
    let shapes = inputs_for(ModelKind::Demucs);
    Ok(run_zeros(
        Path::new(ANDROID_LIBRARY),
        Path::new(path),
        kind,
        settings,
        (shapes[0].1.clone(), shapes[1].1.clone()),
    )?)
}
