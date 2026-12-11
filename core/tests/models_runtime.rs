//! The runtime that cannot be loaded, in a binary of its own: the library is process-global, so a
//! test here must not share a process with tests that need a working one (SPEC-models).

use std::path::{Path, PathBuf};

use tiggidy_core::models::{ModelError, Session, Settings, init_runtime};

/// A temp directory, removed on drop (also when the test panics).
struct Scratch(PathBuf);

impl Drop for Scratch {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

#[test]
fn a_missing_runtime_fails_cleanly_and_does_not_poison_the_process() {
    // Before any runtime: opening a model says so instead of panicking.
    let error = Session::open(Path::new("/no/model.onnx"), Settings::default()).expect_err("fails");
    assert!(
        matches!(&error, ModelError::Runtime(why) if why.contains("init")),
        "{error:?}"
    );

    // A library that does not exist.
    let error = init_runtime(Path::new("/no/such/libonnxruntime.so")).expect_err("fails");
    assert!(matches!(error, ModelError::Runtime(_)), "{error:?}");

    // A file that is not a library.
    let dir = Scratch(std::env::temp_dir().join(format!("tiggidy-not-ort-{}", std::process::id())));
    std::fs::create_dir_all(&dir.0).expect("temp dir");
    let not_a_library = dir.0.join("not-ort.so");
    std::fs::write(&not_a_library, b"not an ELF file").expect("written");
    let error = init_runtime(&not_a_library).expect_err("fails");
    assert!(matches!(error, ModelError::Runtime(_)), "{error:?}");

    // The failures left nothing behind: the real library still loads.
    let lib = std::env::var_os("ORT_DYLIB_PATH").expect("set by scripts/check.sh");
    init_runtime(Path::new(&lib)).expect("loads after the failures");
}
