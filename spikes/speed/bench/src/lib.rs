//! What both programs of the spike share: a session with the settings under test, and the small
//! separator HTD_16k around its network.

pub mod htd;

use std::error::Error;
use std::path::Path;

use ort::{environment::Environment, ep, session::Session};

pub type Result<T> = std::result::Result<T, Box<dyn Error>>;

/// The settings under test.
#[derive(Debug, Clone, Copy)]
pub struct Setup {
    /// Threads of one operator, 0: the runtime's choice.
    pub threads: usize,
    /// `session.dynamic_block_base`, 0: off, as the app has it.
    pub block: u32,
    /// No memory arena and no memory pattern, as the app opens Demucs.
    pub lean: bool,
}

pub fn environment(library: &str) -> Result<Environment> {
    Ok(ort::init_from(library)?.with_telemetry(false).build()?)
}

pub fn open(environment: &Environment, path: &Path, setup: Setup) -> Result<Session> {
    let mut builder = Session::builder(environment)?
        .with_intra_threads(setup.threads)
        .map_err(|e| e.to_string())?;
    if setup.block > 0 {
        builder = builder
            .with_dynamic_block_base(setup.block)
            .map_err(|e| e.to_string())?;
    }
    if setup.lean {
        let cpu = ep::CPU::default()
            .with_arena_allocator(false)
            .build()
            .error_on_failure();
        builder = builder
            .with_memory_pattern(false)
            .map_err(|e| e.to_string())?
            .with_execution_providers([cpu])
            .map_err(|e| e.to_string())?;
    }
    Ok(builder.commit_from_file(path)?)
}
