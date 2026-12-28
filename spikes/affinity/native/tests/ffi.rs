//! The reports the app writes, end to end on the computer.

use std::ffi::{CStr, CString, c_char};

use affinity_probe::ffi::{
    affinity_probe_close, affinity_probe_cpus, affinity_probe_free, affinity_probe_open,
    affinity_probe_sample,
};

fn take(lines: *mut c_char) -> String {
    // SAFETY: the probe's functions return strings that end with a zero byte.
    let text = unsafe { CStr::from_ptr(lines) }
        .to_string_lossy()
        .into_owned();
    // SAFETY: not used again.
    unsafe { affinity_probe_free(lines) };
    text
}

#[test]
fn a_whole_run_reports_every_step() {
    let cpus = take(affinity_probe_cpus());
    assert!(cpus.contains("cpu0 max_freq:"), "{cpus}");
    let library = std::env::var("ORT_DYLIB_PATH").expect("ORT_DYLIB_PATH");
    let library = CString::new(library).expect("a path");
    // SAFETY: a string that ends with a zero byte.
    let opened = take(unsafe { affinity_probe_open(library.as_ptr()) });
    assert!(opened.contains("(matches: true)"), "{opened}");
    assert!(opened.contains("new tid="), "{opened}");
    let sample = take(affinity_probe_sample(100));
    assert!(sample.contains("work: runs="), "{sample}");
    assert!(sample.contains("pool tid="), "{sample}");
    let closed = take(affinity_probe_close());
    assert!(closed.contains("Ok(())"), "{closed}");
    println!("{cpus}{opened}{sample}{closed}");
}
