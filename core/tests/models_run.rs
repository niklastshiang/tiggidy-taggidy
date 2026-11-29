//! Sessions on tiny ONNX graphs built in code, run through the host's ONNX Runtime
//! (`ORT_DYLIB_PATH`, provided by `scripts/check.sh`) (SPEC-models).

mod onnx;

use std::path::{Path, PathBuf};
use std::sync::Once;

use onnx::Dim;
use tiggidy_core::models::{Input, ModelError, Session, Settings, init_runtime};

/// Initialises the runtime from `ORT_DYLIB_PATH`; every test calls it, only the first one loads.
fn runtime() {
    static ONCE: Once = Once::new();
    ONCE.call_once(|| {
        let lib = std::env::var_os("ORT_DYLIB_PATH")
            .expect("ORT_DYLIB_PATH names the host's libonnxruntime.so (scripts/check.sh sets it)");
        init_runtime(Path::new(&lib)).expect("the runtime loads");
    });
}

/// A model file in a fresh directory of its own.
fn model_file(name: &str, bytes: &[u8]) -> PathBuf {
    let dir = std::env::temp_dir().join(format!("tiggidy-models-{}-{name}", std::process::id()));
    std::fs::create_dir_all(&dir).expect("temp dir");
    let path = dir.join("model.onnx");
    std::fs::write(&path, bytes).expect("model written");
    path
}

fn open(name: &str, bytes: &[u8], settings: Settings) -> Session {
    runtime();
    Session::open(&model_file(name, bytes), settings).expect("model opens")
}

const DYN3: [Dim; 3] = [Dim::Dynamic("n"), Dim::Dynamic("c"), Dim::Dynamic("t")];

#[test]
fn identity_returns_values_shape_and_name() {
    let mut session = open("identity", &onnx::identity(&DYN3), Settings::default());
    let data: Vec<f32> = (0..6u8).map(f32::from).collect();
    let outputs = session
        .run(&[Input {
            name: "x",
            shape: &[1, 2, 3],
            data: &data,
        }])
        .expect("runs");
    assert_eq!(outputs.len(), 1);
    assert_eq!(outputs[0].name, "y");
    assert_eq!(outputs[0].shape, vec![1, 2, 3]);
    assert_eq!(outputs[0].data, data);
}

#[test]
fn fixed_dimensions_accept_their_own_size() {
    let dims = [Dim::Fixed(2), Dim::Fixed(2)];
    let mut session = open("fixed", &onnx::identity(&dims), Settings::default());
    let outputs = session
        .run(&[Input {
            name: "x",
            shape: &[2, 2],
            data: &[1.0, 2.0, 3.0, 4.0],
        }])
        .expect("runs");
    assert_eq!(outputs[0].shape, vec![2, 2]);
    assert_eq!(outputs[0].data, vec![1.0, 2.0, 3.0, 4.0]);
}

#[test]
fn two_named_inputs_are_matched_by_name_not_position() {
    let mut session = open("sub", &onnx::binary("Sub", &DYN3), Settings::default());
    let a = [10.0, 20.0, 30.0];
    let b = [1.0, 2.0, 3.0];
    let in_order = [
        Input {
            name: "a",
            shape: &[1, 1, 3],
            data: &a,
        },
        Input {
            name: "b",
            shape: &[1, 1, 3],
            data: &b,
        },
    ];
    let swapped = [in_order[1], in_order[0]];
    for inputs in [in_order, swapped] {
        let outputs = session.run(&inputs).expect("runs");
        assert_eq!(outputs[0].name, "c");
        assert_eq!(outputs[0].data, vec![9.0, 18.0, 27.0]);
    }
}

#[test]
fn a_session_runs_many_times_with_different_sizes() {
    let mut session = open("again", &onnx::binary("Add", &DYN3), Settings::default());
    for n in 1..4_usize {
        let ones = vec![1.0; n];
        let twos = vec![2.0; n];
        let outputs = session
            .run(&[
                Input {
                    name: "a",
                    shape: &[1, 1, n],
                    data: &ones,
                },
                Input {
                    name: "b",
                    shape: &[1, 1, n],
                    data: &twos,
                },
            ])
            .expect("runs");
        assert_eq!(outputs[0].shape, vec![1, 1, n]);
        assert_eq!(
            outputs[0].data,
            twos.iter().map(|x| x + 1.0).collect::<Vec<_>>()
        );
    }
}

#[test]
fn lean_memory_on_and_off_both_run() {
    for lean_memory in [false, true] {
        let settings = Settings {
            threads: 4,
            lean_memory,
        };
        let mut session = open("lean", &onnx::identity(&DYN3), settings);
        let outputs = session
            .run(&[Input {
                name: "x",
                shape: &[1, 1, 2],
                data: &[5.0, 6.0],
            }])
            .expect("runs");
        assert_eq!(
            outputs[0].data,
            vec![5.0, 6.0],
            "lean_memory = {lean_memory}"
        );
    }
}

#[test]
fn any_thread_count_is_accepted() {
    for threads in [0, 1, 4, 8] {
        let settings = Settings {
            threads,
            lean_memory: false,
        };
        let mut session = open("threads", &onnx::identity(&DYN3), settings);
        let outputs = session
            .run(&[Input {
                name: "x",
                shape: &[1, 1, 1],
                data: &[7.0],
            }])
            .expect("runs");
        assert_eq!(outputs[0].data, vec![7.0], "threads = {threads}");
    }
}

#[test]
fn the_default_settings_are_the_spikes() {
    let settings = Settings::default();
    assert_eq!(settings.threads, 4);
    assert!(!settings.lean_memory);
}

#[test]
fn a_missing_file_is_a_load_error() {
    runtime();
    let path = std::env::temp_dir().join("tiggidy-models-no-such-file.onnx");
    let error = Session::open(&path, Settings::default()).expect_err("fails");
    assert!(matches!(error, ModelError::Load(_)), "{error:?}");
}

#[test]
fn garbage_bytes_are_a_load_error() {
    runtime();
    let path = model_file("garbage", b"this is not an onnx model at all");
    let error = Session::open(&path, Settings::default()).expect_err("fails");
    assert!(matches!(error, ModelError::Load(_)), "{error:?}");
}

#[test]
fn an_empty_file_is_a_load_error() {
    runtime();
    let path = model_file("empty", b"");
    let error = Session::open(&path, Settings::default()).expect_err("fails");
    assert!(matches!(error, ModelError::Load(_)), "{error:?}");
}

#[test]
fn a_wrong_input_name_is_an_input_error() {
    let mut session = open("name", &onnx::identity(&DYN3), Settings::default());
    let error = session
        .run(&[Input {
            name: "nope",
            shape: &[1, 1, 1],
            data: &[1.0],
        }])
        .expect_err("fails");
    assert!(
        matches!(&error, ModelError::Input(why) if why.contains("nope")),
        "{error:?}"
    );
}

#[test]
fn a_wrong_fixed_dimension_is_a_run_error() {
    let dims = [Dim::Fixed(1), Dim::Fixed(4)];
    let mut session = open("shape", &onnx::identity(&dims), Settings::default());
    let error = session
        .run(&[Input {
            name: "x",
            shape: &[1, 3],
            data: &[1.0, 2.0, 3.0],
        }])
        .expect_err("fails");
    assert!(matches!(error, ModelError::Run(_)), "{error:?}");
}

#[test]
fn a_wrong_rank_is_a_run_error() {
    let dims = [Dim::Fixed(1), Dim::Fixed(3)];
    let mut session = open("rank", &onnx::identity(&dims), Settings::default());
    let error = session
        .run(&[Input {
            name: "x",
            shape: &[3],
            data: &[1.0, 2.0, 3.0],
        }])
        .expect_err("fails");
    assert!(matches!(error, ModelError::Run(_)), "{error:?}");
}

#[test]
fn data_that_does_not_fill_the_shape_is_an_input_error() {
    let mut session = open("len", &onnx::identity(&DYN3), Settings::default());
    let error = session
        .run(&[Input {
            name: "x",
            shape: &[1, 1, 4],
            data: &[1.0, 2.0],
        }])
        .expect_err("fails");
    assert!(matches!(error, ModelError::Input(_)), "{error:?}");
}

#[test]
fn a_shape_whose_size_overflows_is_an_input_error() {
    let mut session = open("overflow", &onnx::identity(&DYN3), Settings::default());
    let error = session
        .run(&[Input {
            name: "x",
            shape: &[usize::MAX, 2, 1],
            data: &[1.0],
        }])
        .expect_err("fails");
    assert!(matches!(error, ModelError::Input(_)), "{error:?}");
}

#[test]
fn a_missing_input_is_a_run_error() {
    let mut session = open("missing", &onnx::binary("Add", &DYN3), Settings::default());
    let error = session
        .run(&[Input {
            name: "a",
            shape: &[1, 1, 1],
            data: &[1.0],
        }])
        .expect_err("fails");
    assert!(matches!(error, ModelError::Run(_)), "{error:?}");
}

#[test]
fn an_output_that_is_not_a_float_tensor_is_a_run_error() {
    let mut session = open("cast", &onnx::cast_to_int(&DYN3), Settings::default());
    let error = session
        .run(&[Input {
            name: "x",
            shape: &[1, 1, 1],
            data: &[1.0],
        }])
        .expect_err("fails");
    assert!(matches!(error, ModelError::Run(_)), "{error:?}");
}

#[test]
fn the_runtime_can_be_initialised_again() {
    runtime();
    let lib = std::env::var_os("ORT_DYLIB_PATH").expect("set by scripts/check.sh");
    init_runtime(Path::new(&lib)).expect("a second call is fine");
}

#[test]
fn errors_say_what_they_are() {
    let text = |e: ModelError| e.to_string().to_lowercase();
    assert!(text(ModelError::Runtime("a".into())).contains("runtime"));
    assert!(text(ModelError::Load("b".into())).contains("load"));
    assert!(text(ModelError::Input("c".into())).contains("input"));
    assert!(text(ModelError::Run("d".into())).contains("run"));
}
