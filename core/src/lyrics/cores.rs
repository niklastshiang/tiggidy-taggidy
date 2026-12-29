//! Which CPUs a song's two networks run on (SPEC-lyrics-speed 7 to 9): a thread of its own per song
//! restricts itself to the faster of the CPUs it may use, looks before every piece of work whether
//! Android has moved the app to other ones, and opens the step's session again when it has (the
//! runtime's threads keep the CPUs their creator had).
//!
//! The kernel sits behind a trait so the rule runs on the host with a fake one.

use std::cell::RefCell;
use std::fmt;
use std::path::PathBuf;
use std::sync::{Mutex, PoisonError};
use std::thread::Builder;
use std::time::{Duration, Instant};

use rustix::thread::{CpuSet, sched_getaffinity, sched_setaffinity};

use super::align::{CancelToken, Heard, LyricsError, Progress, SpeechNetwork, hear};
use super::separate::{Network, SeparateError};
use crate::audio::Pcm;
use crate::models::networks::Logits;
use crate::models::{ModelError, Settings};

/// How often a song's sessions are opened again at most; after that the song goes on as it is.
pub const MAX_REOPENINGS: u32 = 8;
/// Fewer faster CPUs than this are not worth leaving the others for.
const MIN_FASTER: usize = 2;

/// What the rule needs from the system, for the calling thread. CPUs are numbered as the kernel
/// does, in rising order.
pub trait Kernel: Sync {
    /// The CPUs the calling thread may run on.
    ///
    /// # Errors
    ///
    /// Why they cannot be read.
    fn allowed(&self) -> Result<Vec<usize>, String>;

    /// Keeps the calling thread, and the threads it starts from now on, on `cpus`.
    ///
    /// # Errors
    ///
    /// Why the kernel refuses.
    fn restrict(&self, cpus: &[usize]) -> Result<(), String>;

    /// Takes the thread's restriction back by asking for every CPU.
    ///
    /// # Errors
    ///
    /// Why the kernel refuses.
    fn clear(&self) -> Result<(), String>;

    /// The highest frequency of `cpu` in kHz; `None` when it cannot be read.
    fn max_frequency(&self, cpu: usize) -> Option<u64>;
}

/// The kernel the app runs on.
#[derive(Debug, Clone)]
pub struct Linux {
    /// The folder with a folder `cpu<n>` per CPU.
    pub cpus: PathBuf,
}

impl Default for Linux {
    fn default() -> Self {
        Self {
            cpus: "/sys/devices/system/cpu".into(),
        }
    }
}

impl Linux {
    fn set(cpus: impl Iterator<Item = usize>) -> Result<(), String> {
        let mut set = CpuSet::new();
        for cpu in cpus.take_while(|cpu| *cpu < CpuSet::MAX_CPU) {
            set.set(cpu);
        }
        sched_setaffinity(None, &set).map_err(|e| e.to_string())
    }
}

impl Kernel for Linux {
    fn allowed(&self) -> Result<Vec<usize>, String> {
        let set = sched_getaffinity(None).map_err(|e| e.to_string())?;
        Ok((0..CpuSet::MAX_CPU)
            .filter(|cpu| set.is_set(*cpu))
            .collect())
    }

    fn restrict(&self, cpus: &[usize]) -> Result<(), String> {
        Self::set(cpus.iter().copied())
    }

    fn clear(&self) -> Result<(), String> {
        // The kernel cuts the request to the CPUs the thread may have (`sched_setaffinity(2)`).
        Self::set(0..CpuSet::MAX_CPU)
    }

    fn max_frequency(&self, cpu: usize) -> Option<u64> {
        let file = self.cpus.join(format!("cpu{cpu}/cpufreq/cpuinfo_max_freq"));
        std::fs::read_to_string(file).ok()?.trim().parse().ok()
    }
}

/// Why a song keeps today's 4 threads on whatever CPUs it is given.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Keep {
    /// The CPUs the thread may use cannot be read.
    UnknownCpus(String),
    /// The highest frequency of this CPU cannot be read.
    UnknownFrequency(usize),
    /// All CPUs are equally fast.
    AllEqual,
    /// Only one CPU is faster than the slowest.
    OneFaster,
    /// The kernel refused the restriction.
    Refused(String),
    /// After the restriction the thread had these CPUs (`Err`: they could not be read).
    TooFewLeft(Result<Vec<usize>, String>),
}

impl fmt::Display for Keep {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::UnknownCpus(why) => write!(f, "the allowed CPUs cannot be read ({why})"),
            Self::UnknownFrequency(cpu) => write!(f, "the frequency of CPU {cpu} cannot be read"),
            Self::AllEqual => write!(f, "all are equally fast"),
            Self::OneFaster => write!(f, "only one is faster"),
            Self::Refused(why) => write!(f, "the restriction was refused ({why})"),
            Self::TooFewLeft(Ok(left)) => write!(f, "the restriction left {}", Cpus(left)),
            Self::TooFewLeft(Err(why)) => {
                write!(f, "the restriction cannot be read back ({why})")
            }
        }
    }
}

/// The CPUs of `allowed` that are faster than the slowest of them, by their highest `frequency`.
///
/// # Errors
///
/// Why there is nothing to restrict a thread to.
pub fn faster(
    allowed: &[usize],
    frequency: impl Fn(usize) -> Option<u64>,
) -> Result<Vec<usize>, Keep> {
    let known = allowed
        .iter()
        .map(|&cpu| frequency(cpu).map(|f| (cpu, f)).ok_or(cpu))
        .collect::<Result<Vec<_>, _>>()
        .map_err(Keep::UnknownFrequency)?;
    let lowest = known.iter().map(|(_, f)| *f).min();
    let faster: Vec<usize> = known
        .iter()
        .filter(|(_, f)| Some(*f) > lowest)
        .map(|(cpu, _)| *cpu)
        .collect();
    match faster.len() {
        0 => Err(Keep::AllEqual),
        n if n < MIN_FASTER => Err(Keep::OneFaster),
        _ => Ok(faster),
    }
}

/// CPUs as the log shows them: the numbers and the mask, `4,5 (mask 30)`.
struct Cpus<'a>(&'a [usize]);

impl fmt::Display for Cpus<'_> {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        let numbers: Vec<String> = self.0.iter().map(ToString::to_string).collect();
        let mask = self
            .0
            .iter()
            .filter_map(|cpu| 1_u128.checked_shl(u32::try_from(*cpu).ok()?))
            .fold(0, |mask, bit| mask | bit);
        write!(f, "{} (mask {mask:x})", numbers.join(","))
    }
}

/// The CPUs of one song's thread, from its first session to its last.
pub struct Cores<'a> {
    /// `None` when the song runs on its caller's thread, which is not to be restricted.
    kernel: Option<&'a dyn Kernel>,
    progress: &'a dyn Progress,
    /// The rule was applied at least once.
    settled: bool,
    /// The CPUs the thread had when they were last read after the rule; `None` when they could not
    /// be read.
    expected: Option<Vec<usize>>,
    threads: usize,
    reopenings: u32,
}

impl<'a> Cores<'a> {
    /// For a thread of the song's own.
    #[must_use]
    pub fn own(kernel: &'a dyn Kernel, progress: &'a dyn Progress) -> Self {
        Self {
            kernel: Some(kernel),
            ..Self::callers(progress)
        }
    }

    /// For the caller's thread: no restriction, 4 threads.
    #[must_use]
    pub fn callers(progress: &'a dyn Progress) -> Self {
        Self {
            kernel: None,
            progress,
            settled: false,
            expected: None,
            threads: Settings::default().threads,
            reopenings: 0,
        }
    }

    /// Whether the thread's CPUs are no longer the expected ones. A read that fails says no, and so
    /// does everything after the last reopening.
    fn moved(&self) -> bool {
        self.reopenings < MAX_REOPENINGS
            && self
                .kernel
                .and_then(|kernel| kernel.allowed().ok())
                .is_some_and(|now| Some(now) != self.expected)
    }

    /// Applies the rule: clears the thread's restriction, reads its CPUs, restricts it to the
    /// faster ones, and expects what it then reads.
    fn settle(&mut self) {
        let Some(kernel) = self.kernel else { return };
        self.settled = true;
        // What the thread really has is read next, so a refusal here needs no answer.
        let cleared = kernel.clear();
        let allowed = kernel.allowed();
        let chosen = match &allowed {
            Err(why) => Err(Keep::UnknownCpus(why.clone())),
            Ok(cpus) => faster(cpus, |cpu| kernel.max_frequency(cpu)).and_then(|faster| {
                kernel.restrict(&faster).map_err(Keep::Refused)?;
                match kernel.allowed() {
                    Ok(left) if left.len() >= MIN_FASTER => Ok(left),
                    left => Err(Keep::TooFewLeft(left)),
                }
            }),
        };
        let allowed = allowed.ok();
        let before = allowed
            .as_ref()
            .map_or_else(|| "unknown".to_owned(), |cpus| Cpus(cpus).to_string());
        let cleared = cleared.map_or_else(
            |why| format!("; an earlier restriction could not be cleared ({why})"),
            |()| String::new(),
        );
        match chosen {
            Ok(left) => {
                self.threads = left.len();
                self.progress.note(format!(
                    "cores: {} threads on CPUs {} of {before}{cleared}",
                    self.threads,
                    Cpus(&left)
                ));
                self.expected = Some(left);
            }
            Err(why) => {
                self.threads = Settings::default().threads;
                let mut stuck = String::new();
                if matches!(why, Keep::TooFewLeft(_))
                    && let Err(error) = kernel.clear()
                {
                    stuck = format!("; the restriction could not be cleared ({error})");
                }
                self.progress.note(format!(
                    "cores: {} threads, no restriction, on CPUs {before}: {why}{cleared}{stuck}",
                    self.threads
                ));
                self.expected = allowed;
            }
        }
    }

    /// One session was closed and opened again in the middle of its step.
    fn reopened(&mut self, name: &str, took: Duration) {
        self.reopenings += 1;
        self.progress.note(format!(
            "cores: {name} opened again with {} threads in {} ms, {} of at most {MAX_REOPENINGS}",
            self.threads,
            took.as_millis(),
            self.reopenings
        ));
    }
}

/// The network of one step, opened with a thread per CPU of the song's thread and opened again when
/// those change. It holds this step's session only.
pub struct Steady<'a, N, O> {
    cores: &'a RefCell<Cores<'a>>,
    name: &'static str,
    open: O,
    network: Option<N>,
}

impl<'a, N, O: Fn(usize) -> Result<N, ModelError>> Steady<'a, N, O> {
    /// Opens the network with `open`, which is given the number of threads. The rule is applied
    /// before a song's first network, and before a later one when the CPUs have changed; no session
    /// is open then, so that is no reopening.
    ///
    /// # Errors
    ///
    /// What `open` returns.
    pub fn open(
        cores: &'a RefCell<Cores<'a>>,
        name: &'static str,
        open: O,
    ) -> Result<Self, ModelError> {
        let threads = {
            let mut cores = cores.borrow_mut();
            if !cores.settled || cores.moved() {
                cores.settle();
            }
            cores.threads
        };
        let network = Some(open(threads)?);
        Ok(Self {
            cores,
            name,
            open,
            network,
        })
    }

    /// The network, opened again first when the thread's CPUs have changed.
    fn ready(&mut self) -> Result<&mut N, ModelError> {
        let mut cores = self.cores.borrow_mut();
        let moved = cores.moved();
        // The old session is closed here, before the new one is opened.
        let kept = self.network.take().filter(|_| !moved);
        let network = if let Some(network) = kept {
            network
        } else {
            cores.settle();
            let started = Instant::now();
            let network = (self.open)(cores.threads)?;
            cores.reopened(self.name, started.elapsed());
            network
        };
        Ok(self.network.insert(network))
    }
}

impl<N: Network, O: Fn(usize) -> Result<N, ModelError>> Network for Steady<'_, N, O> {
    fn run(&mut self, spec: &[f32]) -> Result<Vec<f32>, SeparateError> {
        self.ready()?.run(spec)
    }
}

impl<N: SpeechNetwork, O: Fn(usize) -> Result<N, ModelError>> SpeechNetwork for Steady<'_, N, O> {
    fn run(&mut self, audio: &[f32]) -> Result<Logits, ModelError> {
        self.ready()?.run(audio)
    }
}

/// Runs `work` on a thread of its own, made by `thread`, and waits for it; `work` is told `true`.
/// When the thread cannot be started, `work` runs here and is told `false`. A panic of `work`
/// reaches the caller either way.
///
/// # Panics
///
/// When `work` does.
pub fn on_own_thread<T: Send>(thread: Builder, work: impl FnOnce(bool) -> T + Send) -> T {
    // A thread that does not start drops what it was given, so the work is only lent to it.
    let work = Mutex::new(Some(work));
    let take = || work.lock().unwrap_or_else(PoisonError::into_inner).take();
    let finished = std::thread::scope(|scope| {
        let started = thread.spawn_scoped(scope, || take().map(|work| work(true)));
        match started.map(std::thread::ScopedJoinHandle::join) {
            Ok(Ok(result)) => result,
            Ok(Err(panic)) => std::panic::resume_unwind(panic),
            Err(_) => take().map(|work| work(false)),
        }
    });
    finished.expect("the work is taken once, by the thread or by its caller")
}

/// `align::hear` on a thread of the song's own that keeps to the faster CPUs `kernel` tells of. The
/// caller's thread is left as it is. `open_separator` and `open_speech` get the number of threads
/// their session shall have and may be called again in the middle of the song.
///
/// # Errors
///
/// As `align::hear`; `Model` also when a network cannot be opened again.
///
/// # Panics
///
/// When a network panics.
pub fn hear_on_faster_cores<N: Network, S: SpeechNetwork>(
    decoded: Pcm,
    kernel: &dyn Kernel,
    thread: Builder,
    open_separator: impl Fn(usize) -> Result<N, ModelError> + Send,
    open_speech: impl Fn(usize) -> Result<S, ModelError> + Send,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Heard, LyricsError> {
    on_own_thread(thread, move |own| {
        let cores = RefCell::new(if own {
            Cores::own(kernel, progress)
        } else {
            progress.note("cores: no thread of its own could be started, 4 threads".into());
            Cores::callers(progress)
        });
        let separator = Steady::open(&cores, "the separation", open_separator)?;
        hear(
            decoded,
            separator,
            || Ok(Steady::open(&cores, "MMS", open_speech)?),
            progress,
            cancel,
        )
    })
}
