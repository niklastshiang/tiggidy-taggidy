//! The probe's device code on the computer, with the host's ONNX Runtime (`ORT_DYLIB_PATH`, from
//! `scripts/onnxruntime.sh`). Linux's affinity calls, not Android's cpusets.

use std::path::PathBuf;
use std::time::Duration;

use affinity_probe::probe::{Load, allowed, list, restrict, threads};

fn library() -> PathBuf {
    std::env::var_os("ORT_DYLIB_PATH")
        .expect("ORT_DYLIB_PATH names the host's libonnxruntime.so (scripts/onnxruntime.sh)")
        .into()
}

/// Two of the CPUs this computer allows.
fn two() -> Vec<usize> {
    let all = allowed().expect("the allowed CPUs can be read");
    all[all.len() - 2..].to_vec()
}

fn tids() -> Vec<u32> {
    threads().iter().map(|thread| thread.tid).collect()
}

#[test]
fn lists_are_written_as_the_kernel_writes_them() {
    assert_eq!(list(&[0, 1, 2, 3, 6]), "0-3,6");
    assert_eq!(list(&[4, 5]), "4-5");
    assert_eq!(list(&[7]), "7");
    assert_eq!(list(&[]), "");
}

#[test]
fn the_kernel_confirms_the_restriction() {
    let two = two();
    restrict(&two).expect("restricted");
    assert_eq!(allowed(), Some(two));
}

#[test]
fn a_restriction_to_a_missing_cpu_fails_and_changes_nothing() {
    let before = allowed();
    assert!(restrict(&[1023]).is_err());
    assert_eq!(allowed(), before);
}

#[test]
fn the_tiny_model_multiplies() {
    let mut load = Load::open(&library(), 2).expect("opened");
    assert_eq!(load.multiply(), Ok(384.0));
}

#[test]
fn pool_threads_inherit_the_mask() {
    std::thread::Builder::new()
        .name("pinned-pool".into())
        .spawn(|| {
            let two = two();
            restrict(&two).expect("restricted");
            let before = tids();
            let _load = Load::open(&library(), 4).expect("opened");
            let pool: Vec<_> = threads()
                .into_iter()
                .filter(|thread| thread.name == "pinned-pool" && !before.contains(&thread.tid))
                .collect();
            assert_eq!(pool.len(), 3, "{pool:?}");
            for thread in pool {
                assert_eq!(thread.allowed, list(&two));
            }
        })
        .expect("spawned")
        .join()
        .expect("passed");
}

#[test]
fn the_computing_thread_stays_within_the_mask() {
    let two = two();
    let mut load = Load::open(&library(), 2).expect("opened");
    restrict(&two).expect("restricted");
    let work = load
        .work(&two, Duration::from_millis(200))
        .expect("computed");
    assert!(work.runs > 0);
    assert_eq!(work.cpus.values().sum::<u64>(), work.runs);
    assert_eq!(work.outside, 0);
    assert!(work.cpus.keys().all(|cpu| two.contains(cpu)));
}
