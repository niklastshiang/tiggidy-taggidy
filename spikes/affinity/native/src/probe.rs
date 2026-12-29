//! What the probe does on the device: affinity, threads, and a small load on ONNX Runtime.

use std::collections::BTreeMap;
use std::path::Path;
use std::sync::{Mutex, PoisonError};
use std::time::{Duration, Instant};

use ort::environment::Environment;
use ort::session::Session;
use ort::value::Tensor;
use rustix::thread::{CpuSet, sched_getaffinity, sched_getcpu, sched_setaffinity};

use crate::model::{SIDE, tiny_model};

/// One thread of this process, from `/proc/self/task`.
#[derive(Debug, Clone)]
pub struct Thread {
    pub tid: u32,
    pub name: String,
    /// `Cpus_allowed_list` as the kernel writes it.
    pub allowed: String,
    /// The CPU the thread ran on last.
    pub last_cpu: Option<usize>,
}

/// What the calling thread was seen doing while it computed.
#[derive(Debug, Default)]
pub struct Work {
    pub runs: u64,
    /// Samples of `sched_getcpu`, by CPU.
    pub cpus: BTreeMap<usize, u64>,
    /// Samples outside the mask that was given.
    pub outside: u64,
}

/// The one environment of the process, set up as the product sets it up.
static ENVIRONMENT: Mutex<Option<Environment>> = Mutex::new(None);

fn environment(library: &Path) -> Result<Environment, String> {
    let mut held = ENVIRONMENT.lock().unwrap_or_else(PoisonError::into_inner);
    if let Some(environment) = held.as_ref() {
        return Ok(environment.clone());
    }
    let built = ort::init_from(library)
        .map_err(|e| e.to_string())?
        .with_name("affinity-probe")
        .with_telemetry(false)
        .build()
        .map_err(|e| e.to_string())?;
    *held = Some(built.clone());
    Ok(built)
}

/// An open session on the tiny model; its pool threads live as long as it does.
pub struct Load {
    session: Session,
}

impl Load {
    /// Opens the tiny model with `threads` threads inside an operator, as `core/src/models` does.
    /// The pool's `threads - 1` threads are created here, by the calling thread.
    pub fn open(library: &Path, threads: usize) -> Result<Self, String> {
        let environment = environment(library)?;
        let session = Session::builder(&environment)
            .map_err(|e| e.to_string())?
            .with_intra_threads(threads)
            .map_err(|e| e.to_string())?
            .commit_from_memory(&tiny_model())
            .map_err(|e| e.to_string())?;
        Ok(Self { session })
    }

    /// Multiplies the all-ones matrix with itself; returns the first element of the product.
    pub fn multiply(&mut self) -> Result<f32, String> {
        let ones = vec![1.0_f32; SIDE * SIDE];
        let input = Tensor::from_array((vec![SIDE, SIDE], ones)).map_err(|e| e.to_string())?;
        let outputs = self
            .session
            .run(vec![("x", input)])
            .map_err(|e| e.to_string())?;
        let (_, data) = outputs[0]
            .try_extract_tensor::<f32>()
            .map_err(|e| e.to_string())?;
        data.first().copied().ok_or_else(|| "empty output".into())
    }

    /// Runs the model again and again for `duration` and asks after each run which CPU the
    /// calling thread is on.
    pub fn work(&mut self, mask: &[usize], duration: Duration) -> Result<Work, String> {
        let mut work = Work::default();
        let start = Instant::now();
        while work.runs == 0 || start.elapsed() < duration {
            self.multiply()?;
            let cpu = sched_getcpu();
            work.runs += 1;
            *work.cpus.entry(cpu).or_default() += 1;
            work.outside += u64::from(!mask.contains(&cpu));
        }
        Ok(work)
    }
}

/// The CPUs the calling thread may use.
pub fn allowed() -> Option<Vec<usize>> {
    let set = sched_getaffinity(None).ok()?;
    Some(
        (0..CpuSet::MAX_CPU)
            .filter(|&cpu| set.is_set(cpu))
            .collect(),
    )
}

/// Restricts the calling thread to `cpus`.
pub fn restrict(cpus: &[usize]) -> Result<(), String> {
    let mut set = CpuSet::new();
    for &cpu in cpus {
        set.set(cpu);
    }
    sched_setaffinity(None, &set).map_err(|e| e.to_string())
}

/// CPUs as `Cpus_allowed_list` writes them: `0-3,6`. `cpus` in ascending order.
pub fn list(cpus: &[usize]) -> String {
    let mut runs: Vec<(usize, usize)> = Vec::new();
    for &cpu in cpus {
        match runs.last_mut() {
            Some(run) if run.1 + 1 == cpu => run.1 = cpu,
            _ => runs.push((cpu, cpu)),
        }
    }
    runs.iter()
        .map(|&(first, last)| {
            if first == last {
                first.to_string()
            } else {
                format!("{first}-{last}")
            }
        })
        .collect::<Vec<_>>()
        .join(",")
}

/// Every thread of this process; one that ends while being read is left out.
pub fn threads() -> Vec<Thread> {
    let Ok(tasks) = std::fs::read_dir("/proc/self/task") else {
        return Vec::new();
    };
    let mut threads: Vec<Thread> = tasks
        .filter_map(|task| {
            let task = task.ok()?;
            let tid = task.file_name().to_str()?.parse().ok()?;
            let status = std::fs::read_to_string(task.path().join("status")).ok()?;
            let field = |name: &str| {
                let value = status.lines().find_map(|line| line.strip_prefix(name))?;
                Some(value.trim().to_owned())
            };
            // Field 39 of `stat`; the name before it, in parentheses, may hold spaces.
            let last_cpu = std::fs::read_to_string(task.path().join("stat"))
                .ok()
                .and_then(|stat| {
                    let (_, rest) = stat.rsplit_once(')')?;
                    rest.split_whitespace().nth(36)?.parse().ok()
                });
            Some(Thread {
                tid,
                name: field("Name:")?,
                allowed: field("Cpus_allowed_list:")?,
                last_cpu,
            })
        })
        .collect();
    threads.sort_by_key(|thread| thread.tid);
    threads
}
