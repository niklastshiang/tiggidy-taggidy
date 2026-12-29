//! ONNX Runtime sessions: opens a model file and runs it on float tensors (SPEC-models). No model
//! logic lives here; what the networks mean is the business of the modules that use them.
//!
//! `ort` loads the runtime library at run time (`load-dynamic`): on Android the `libonnxruntime.so`
//! of the AAR by its name, on the host a path.

pub mod ffi;
pub mod networks;

use std::fmt;
use std::path::Path;
use std::sync::{Mutex, PoisonError};

use ort::environment::Environment;
use ort::ep;
use ort::session::Session as OrtSession;
use ort::value::Tensor;

/// Why a model could not be opened or run.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ModelError {
    /// The runtime library could not be loaded, or was not initialised.
    Runtime(String),
    /// The model file is missing or is not a model the runtime accepts.
    Load(String),
    /// The inputs do not fit the call: an unknown name, or data that does not fill its shape.
    Input(String),
    /// The runtime refused or failed the run, for example on a shape the model does not allow.
    Run(String),
}

impl fmt::Display for ModelError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Runtime(why) => write!(f, "ONNX Runtime unavailable: {why}"),
            Self::Load(why) => write!(f, "model could not be loaded: {why}"),
            Self::Input(why) => write!(f, "bad model input: {why}"),
            Self::Run(why) => write!(f, "model run failed: {why}"),
        }
    }
}

impl std::error::Error for ModelError {}

/// The one environment of the process; `None` until the runtime has loaded.
static ENVIRONMENT: Mutex<Option<Environment>> = Mutex::new(None);

/// Loads ONNX Runtime from `library` (a path, or on Android the plain name `libonnxruntime.so`,
/// which the dynamic loader resolves). The runtime is loaded once per process: later calls return
/// `Ok` without loading again, whatever `library` says. A failed call leaves nothing behind, so a
/// later call may succeed.
///
/// # Errors
///
/// `Runtime` when the library cannot be loaded or is not a compatible ONNX Runtime.
pub fn init_runtime(library: &Path) -> Result<(), ModelError> {
    let mut environment = ENVIRONMENT.lock().unwrap_or_else(PoisonError::into_inner);
    if environment.is_none() {
        let builder = ort::init_from(library).map_err(|e| ModelError::Runtime(e.to_string()))?;
        let built = builder
            .with_name("tiggidy")
            // The binding leaves ONNX Runtime's telemetry on; the app sends nothing about its use.
            .with_telemetry(false)
            .build()
            .map_err(|e| ModelError::Runtime(e.to_string()))?;
        *environment = Some(built);
    }
    Ok(())
}

/// How a session is set up.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Settings {
    /// Threads inside one operator; 0 lets the runtime choose.
    pub threads: usize,
    /// No memory arena and no memory pattern: slower allocation, but memory goes back to the
    /// system after a run (the separation's setting).
    pub lean_memory: bool,
}

impl Default for Settings {
    /// The spike's setting: 4 threads, normal memory.
    fn default() -> Self {
        Self {
            threads: 4,
            lean_memory: false,
        }
    }
}

/// One named float tensor going into a run.
#[derive(Debug, Clone, Copy)]
pub struct Input<'a> {
    /// The model's name for this input.
    pub name: &'a str,
    /// Dimensions, outermost first.
    pub shape: &'a [usize],
    /// The elements in row-major order; as many as the shape holds.
    pub data: &'a [f32],
}

/// One float tensor coming out of a run.
#[derive(Debug, Clone, PartialEq)]
pub struct Output {
    /// The model's name for this output.
    pub name: String,
    /// Dimensions, outermost first.
    pub shape: Vec<usize>,
    /// The elements in row-major order.
    pub data: Vec<f32>,
}

/// An open model.
pub struct Session {
    inner: OrtSession,
}

impl fmt::Debug for Session {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("Session").finish_non_exhaustive()
    }
}

impl Session {
    /// Opens the model at `path` on the CPU.
    ///
    /// # Errors
    ///
    /// `Runtime` when `init_runtime` has not succeeded yet, `Load` when the file is missing or is
    /// not a model.
    pub fn open(path: &Path, settings: Settings) -> Result<Self, ModelError> {
        let environment = ENVIRONMENT
            .lock()
            .unwrap_or_else(PoisonError::into_inner)
            .clone()
            .ok_or_else(|| ModelError::Runtime("init_runtime has not been called".into()))?;
        let load = |e: &dyn fmt::Display| ModelError::Load(e.to_string());
        let mut builder = OrtSession::builder(&environment)
            .map_err(|e| load(&e))?
            .with_intra_threads(settings.threads)
            .map_err(|e| load(&e))?;
        if settings.lean_memory {
            let cpu = ep::CPU::default()
                .with_arena_allocator(false)
                .build()
                .error_on_failure();
            builder = builder
                .with_memory_pattern(false)
                .map_err(|e| load(&e))?
                .with_execution_providers([cpu])
                .map_err(|e| load(&e))?;
        }
        let inner = builder.commit_from_file(path).map_err(|e| load(&e))?;
        Ok(Self { inner })
    }

    /// The model's name for its first input; `None` for a model without one.
    #[must_use]
    pub fn input_name(&self) -> Option<String> {
        self.inner.inputs().first().map(|i| i.name().to_owned())
    }

    /// Runs the model on `inputs`, matched to the model's inputs by name, and returns every output
    /// as a float tensor.
    ///
    /// # Errors
    ///
    /// `Input` for a name the model does not have or data that does not fill its shape; `Run`
    /// when the runtime fails (a shape the model does not allow, a missing input) or an output
    /// is not a float tensor.
    pub fn run(&mut self, inputs: &[Input<'_>]) -> Result<Vec<Output>, ModelError> {
        let mut values = Vec::with_capacity(inputs.len());
        for input in inputs {
            if !self
                .inner
                .inputs()
                .iter()
                .any(|known| known.name() == input.name)
            {
                return Err(ModelError::Input(format!(
                    "the model has no input named {:?}",
                    input.name
                )));
            }
            let count = input
                .shape
                .iter()
                .try_fold(1_usize, |n, &d| n.checked_mul(d));
            if count != Some(input.data.len()) {
                return Err(ModelError::Input(format!(
                    "input {:?} holds {} values, not what shape {:?} needs",
                    input.name,
                    input.data.len(),
                    input.shape
                )));
            }
            let tensor = Tensor::from_array((input.shape.to_vec(), input.data.to_vec()))
                .map_err(|e| ModelError::Input(e.to_string()))?;
            values.push((input.name, tensor));
        }
        let run = |e: &dyn fmt::Display| ModelError::Run(e.to_string());
        let outputs = self.inner.run(values).map_err(|e| run(&e))?;
        let mut result = Vec::with_capacity(outputs.len());
        for (name, value) in &outputs {
            let (shape, data) = value
                .try_extract_tensor::<f32>()
                .map_err(|e| ModelError::Run(format!("output {name:?}: {e}")))?;
            let shape = shape
                .iter()
                .map(|&d| usize::try_from(d))
                .collect::<Result<Vec<_>, _>>()
                .map_err(|e| run(&e))?;
            result.push(Output {
                name: name.to_owned(),
                shape,
                data: data.to_vec(),
            });
        }
        Ok(result)
    }
}
