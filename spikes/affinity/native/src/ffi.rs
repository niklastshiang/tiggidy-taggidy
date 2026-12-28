//! The C functions the app calls through JNA. Each returns lines of text for the log; the caller
//! gives the string back to `affinity_probe_free`.

use std::ffi::{CStr, CString, c_char};
use std::fmt::Write;
use std::path::Path;
use std::sync::{Mutex, PoisonError};
use std::time::Duration;

use crate::choose::{Choice, choose, parse_frequency};
use crate::probe::{Load, Thread, allowed, list, restrict, threads};

const CPUS: &str = "/sys/devices/system/cpu";

struct State {
    load: Load,
    /// What the thread was allowed before the probe touched it.
    before: Option<Vec<usize>>,
    /// What the rule chose, or else what was allowed: samples are held against it.
    mask: Vec<usize>,
    /// The threads that appeared while the session was opened.
    pool: Vec<u32>,
}

static STATE: Mutex<Option<State>> = Mutex::new(None);

fn read(path: &str) -> String {
    match std::fs::read_to_string(path) {
        Ok(text) => text.trim().to_owned(),
        Err(error) => format!("ERROR {error}"),
    }
}

fn frequency_path(cpu: usize) -> String {
    format!("{CPUS}/cpu{cpu}/cpufreq/cpuinfo_max_freq")
}

fn frequency(cpu: usize) -> Option<u64> {
    parse_frequency(&std::fs::read_to_string(frequency_path(cpu)).ok()?)
}

fn shown(cpus: Option<&[usize]>) -> String {
    cpus.map_or_else(|| "unreadable".into(), list)
}

fn text(lines: String) -> *mut c_char {
    CString::new(lines.replace('\0', " "))
        .unwrap_or_default()
        .into_raw()
}

fn thread_line(label: &str, thread: &Thread) -> String {
    let last = thread
        .last_cpu
        .map_or_else(|| "?".into(), |c| c.to_string());
    format!(
        "{label} tid={} name={} allowed={} last_cpu={last}",
        thread.tid, thread.name, thread.allowed
    )
}

/// Question 1: the CPUs and their highest frequencies, with the error of each file that fails.
#[unsafe(no_mangle)]
pub extern "C" fn affinity_probe_cpus() -> *mut c_char {
    let mut out = String::new();
    for name in ["possible", "online", "present"] {
        let _ = writeln!(out, "{name}: {}", read(&format!("{CPUS}/{name}")));
    }
    let possible = read(&format!("{CPUS}/possible"));
    let last: usize = possible
        .rsplit(['-', ','])
        .next()
        .and_then(|cpu| cpu.parse().ok())
        .unwrap_or(15);
    for cpu in 0..=last {
        let _ = writeln!(out, "cpu{cpu} max_freq: {}", read(&frequency_path(cpu)));
    }
    let now = allowed();
    let _ = writeln!(out, "allowed: {}", shown(now.as_deref()));
    let _ = writeln!(out, "rule: {:?}", choose(now.as_deref(), frequency));
    text(out)
}

/// Questions 2 and 3: restricts the calling thread as the rule says, opens the session and reports
/// which threads appeared and what they may use. `library` is the ONNX Runtime library's name.
///
/// # Safety
///
/// `library` points to a string that ends with a zero byte.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn affinity_probe_open(library: *const c_char) -> *mut c_char {
    // SAFETY: the caller's promise above.
    let library = unsafe { CStr::from_ptr(library) }
        .to_string_lossy()
        .into_owned();
    let mut out = String::new();
    let before = allowed();
    let choice = choose(before.as_deref(), frequency);
    let _ = writeln!(out, "before: allowed={}", shown(before.as_deref()));
    let _ = writeln!(out, "rule: {choice:?}");
    let (mask, count) = match &choice {
        Choice::Faster(faster) => {
            let result = restrict(faster);
            let _ = writeln!(out, "sched_setaffinity({}): {result:?}", list(faster));
            (faster.clone(), faster.len())
        }
        Choice::Keep(_) => (before.clone().unwrap_or_default(), 4),
    };
    let after = allowed();
    let _ = writeln!(
        out,
        "sched_getaffinity: {} (matches: {})",
        shown(after.as_deref()),
        after.as_ref() == Some(&mask)
    );

    let known: Vec<u32> = threads().iter().map(|thread| thread.tid).collect();
    let opened = Load::open(Path::new(&library), count).and_then(|mut load| {
        load.multiply()?;
        Ok(load)
    });
    let new: Vec<Thread> = threads()
        .into_iter()
        .filter(|thread| !known.contains(&thread.tid))
        .collect();
    let _ = writeln!(
        out,
        "session with {count} threads, new threads: {}",
        new.len()
    );
    for thread in &new {
        let _ = writeln!(out, "{}", thread_line("new", thread));
    }
    // A plain child and grandchild, apart from the runtime's pool.
    let child = std::thread::spawn(|| {
        let grandchild = std::thread::spawn(allowed).join().ok().flatten();
        (allowed(), grandchild)
    });
    if let Ok((child, grandchild)) = child.join() {
        let _ = writeln!(
            out,
            "child thread: {}, grandchild: {}",
            shown(child.as_deref()),
            shown(grandchild.as_deref())
        );
    }
    match opened {
        Ok(load) => {
            let pool = new.iter().map(|thread| thread.tid).collect();
            *STATE.lock().unwrap_or_else(PoisonError::into_inner) = Some(State {
                load,
                before,
                mask,
                pool,
            });
        }
        Err(error) => {
            let _ = writeln!(out, "ERROR session: {error}");
        }
    }
    text(out)
}

/// Question 4: computes for `ms` milliseconds on the calling thread, then reports where it ran and
/// what every thread of the process may use now.
#[unsafe(no_mangle)]
pub extern "C" fn affinity_probe_sample(ms: u32) -> *mut c_char {
    let mut held = STATE.lock().unwrap_or_else(PoisonError::into_inner);
    let Some(state) = held.as_mut() else {
        return text("ERROR no session".into());
    };
    let mut out = String::new();
    match state
        .load
        .work(&state.mask, Duration::from_millis(ms.into()))
    {
        Ok(work) => {
            let _ = writeln!(
                out,
                "work: runs={} sampled_cpus={:?} outside_{}={}",
                work.runs,
                work.cpus,
                list(&state.mask),
                work.outside
            );
        }
        Err(error) => {
            let _ = writeln!(out, "ERROR run: {error}");
        }
    }
    let _ = writeln!(
        out,
        "self: allowed={} cgroup={}",
        shown(allowed().as_deref()),
        read("/proc/thread-self/cgroup").replace('\n', " ")
    );
    let all = threads();
    for thread in all.iter().filter(|thread| state.pool.contains(&thread.tid)) {
        let _ = writeln!(out, "{}", thread_line("pool", thread));
    }
    // The main thread was never restricted: its list is what the app's cpuset allows.
    for thread in all.iter().filter(|thread| thread.tid == std::process::id()) {
        let _ = writeln!(out, "{}", thread_line("main", thread));
    }
    let mut counts = std::collections::BTreeMap::new();
    for thread in &all {
        *counts.entry(thread.allowed.as_str()).or_insert(0) += 1;
    }
    let _ = writeln!(out, "all {} threads by allowed list: {counts:?}", all.len());
    text(out)
}

/// Gives the thread its earlier CPUs back and closes the session, as the product would at the end
/// of a song.
#[unsafe(no_mangle)]
pub extern "C" fn affinity_probe_close() -> *mut c_char {
    let Some(state) = STATE.lock().unwrap_or_else(PoisonError::into_inner).take() else {
        return text("close: no session".into());
    };
    let result = state.before.as_deref().map(restrict);
    text(format!(
        "close: restore {} -> {result:?}, allowed now {}",
        shown(state.before.as_deref()),
        shown(allowed().as_deref())
    ))
}

/// Frees a string returned by the functions above.
///
/// # Safety
///
/// `lines` came from one of them and is not used again.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn affinity_probe_free(lines: *mut c_char) {
    if !lines.is_null() {
        // SAFETY: the caller's promise above.
        drop(unsafe { CString::from_raw(lines) });
    }
}
