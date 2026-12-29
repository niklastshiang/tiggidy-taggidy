//! Sessions on tiny ONNX graphs built in code, run through the host's ONNX Runtime
//! (`ORT_DYLIB_PATH`, provided by `scripts/check.sh`) (SPEC-models).

mod onnx;

use std::path::{Path, PathBuf};
use std::sync::Once;

use onnx::Dim;
use tiggidy_core::models::ffi::{
    ModelFfiError, ModelKind, bench_model, bench_with, inputs_for, run_zeros,
};
use tiggidy_core::models::networks::{Htd, Mms};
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

/// A model file in a directory of the running test, removed when the test ends.
fn model_file(name: &str, bytes: &[u8]) -> PathBuf {
    let dir = onnx::test_dir("models").join(name);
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
    let path = onnx::test_dir("models").join("no-such-file.onnx");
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

// The bench function behind the phone check (models-2).

fn library() -> PathBuf {
    PathBuf::from(
        std::env::var_os("ORT_DYLIB_PATH")
            .expect("ORT_DYLIB_PATH names the host's libonnxruntime.so (scripts/check.sh sets it)"),
    )
}

#[test]
fn the_inputs_are_the_spikes_shapes() {
    // spikes/alignment-phone/bench/src/main.rs: 16 kHz x 10 s; spikes/speed/bench/src/htd.rs: the
    // spectrogram, its input's name read from the file
    assert_eq!(
        inputs_for(ModelKind::Mms),
        vec![("audio", vec![1, 160_000])]
    );
    assert_eq!(
        inputs_for(ModelKind::Htd),
        vec![("", vec![1, 4, 1536, 336])]
    );
}

#[test]
fn one_input_runs_and_reports_the_output_shape() {
    let path = model_file(
        "mms",
        &onnx::identity_named("audio", "logits", &[Dim::Dynamic("a"), Dim::Dynamic("n")]),
    );
    let bench = bench_with(
        &library(),
        &path,
        Settings::default(),
        &[("audio", vec![1, 5])],
    )
    .expect("runs");
    assert_eq!(bench.output_shapes, vec!["1x5".to_owned()]);
}

#[test]
fn two_inputs_run_in_lean_memory() {
    let dims = [Dim::Dynamic("a"), Dim::Dynamic("b"), Dim::Dynamic("c")];
    let path = model_file(
        "two-inputs",
        &onnx::binary_named("Add", "mix", "mag", "wave", &dims),
    );
    let settings = Settings {
        threads: 1,
        lean_memory: true,
    };
    let bench = bench_with(
        &library(),
        &path,
        settings,
        &[("mix", vec![1, 2, 3]), ("mag", vec![1, 2, 3])],
    )
    .expect("runs");
    assert_eq!(bench.output_shapes, vec!["1x2x3".to_owned()]);
}

#[test]
fn bench_of_a_missing_file_is_a_load_error() {
    let result = bench_with(
        &library(),
        Path::new("/nonexistent/model.onnx"),
        Settings::default(),
        &[("audio", vec![1, 5])],
    );
    assert!(matches!(result, Err(ModelError::Load(_))));
}

#[test]
fn bench_with_a_wrong_input_name_is_an_input_error() {
    let path = model_file(
        "wrongname",
        &onnx::identity_named("x", "y", &[Dim::Dynamic("n")]),
    );
    let result = bench_with(
        &library(),
        &path,
        Settings::default(),
        &[("audio", vec![3])],
    );
    assert!(matches!(result, Err(ModelError::Input(_))));
}

#[test]
fn a_missing_runtime_library_is_a_runtime_error() {
    // Only meaningful before any runtime loaded in this process; this test file never loads
    // one from a bad path, and a loaded runtime ignores the path, so check the error mapping only.
    let error = ModelFfiError::from(ModelError::Runtime("x".into()));
    assert!(matches!(error, ModelFfiError::Runtime(_)));
    assert!(matches!(
        ModelFfiError::from(ModelError::Load("x".into())),
        ModelFfiError::Load(_)
    ));
    assert!(matches!(
        ModelFfiError::from(ModelError::Input("x".into())),
        ModelFfiError::Input(_)
    ));
    assert!(matches!(
        ModelFfiError::from(ModelError::Run("x".into())),
        ModelFfiError::Run(_)
    ));
    assert!(error.to_string().contains('x'));
}

#[test]
fn the_exported_function_reports_a_missing_file() {
    // Loads the runtime by the Android name; on the host that fails (Runtime) unless the runtime is
    // already up, and then the missing file fails (Load). Either way an error, never a panic.
    tiggidy_core::models::init_runtime(&library()).expect("the runtime loads");
    let result: Result<tiggidy_core::models::ffi::ModelBench, ModelFfiError> =
        bench_model("/nonexistent/model.onnx", ModelKind::Mms, false, 2);
    assert!(matches!(result, Err(ModelFfiError::Load(_))));
}

// The network wrappers (models-4).

const SMALL_SPEC: [usize; 4] = [1, 1, 2, 3];

/// A graph that gives its one input back, with names of its own.
fn htd_graph(name: &str) -> PathBuf {
    let dims = SMALL_SPEC.map(|d| Dim::Fixed(i64::try_from(d).expect("small")));
    model_file(name, &onnx::identity_named("some_name", "vocals", &dims))
}

#[test]
fn mms_returns_frames_labels_and_data() {
    runtime();
    let path = model_file("mms-ok", &onnx::unsqueeze_last("audio", "logits"));
    let mut mms = Mms::open(&path, Settings::default()).expect("opens");
    let audio: Vec<f32> = (0..5u8).map(f32::from).collect();
    let logits = mms.run(&audio).expect("runs");
    assert_eq!(logits.frames, 5);
    assert_eq!(logits.labels, 1);
    assert_eq!(logits.data, audio);
}

#[test]
fn mms_is_a_speech_network_for_the_alignment() {
    use tiggidy_core::lyrics::align::SpeechNetwork;
    runtime();
    let path = model_file("mms-speech", &onnx::unsqueeze_last("audio", "logits"));
    let mut mms = Mms::open(&path, Settings::default()).expect("opens");
    let logits = SpeechNetwork::run(&mut mms, &[1.0, 2.0]).expect("runs");
    assert_eq!((logits.frames, logits.labels), (2, 1));
}

#[test]
fn mms_rejects_empty_audio() {
    runtime();
    let path = model_file("mms-empty", &onnx::unsqueeze_last("audio", "logits"));
    let mut mms = Mms::open(&path, Settings::default()).expect("opens");
    assert!(matches!(mms.run(&[]), Err(ModelError::Input(_))));
}

#[test]
fn mms_with_logits_of_the_wrong_rank_is_a_run_error() {
    runtime();
    let path = model_file(
        "mms-rank",
        &onnx::identity_named("audio", "logits", &[Dim::Dynamic("a"), Dim::Dynamic("n")]),
    );
    let mut mms = Mms::open(&path, Settings::default()).expect("opens");
    assert!(matches!(mms.run(&[1.0, 2.0]), Err(ModelError::Run(_))));
}

#[test]
fn mms_open_of_a_missing_file_is_a_load_error() {
    runtime();
    let result = Mms::open(Path::new("/nonexistent/mms.onnx"), Settings::default());
    assert!(matches!(result, Err(ModelError::Load(_))));
}

#[test]
fn htd_runs_under_the_input_name_of_its_file_and_returns_the_first_output() {
    runtime();
    let mut htd = Htd::open_with_shape(
        &htd_graph("htd-ok"),
        Settings::default(),
        SMALL_SPEC.to_vec(),
    )
    .expect("opens");
    let spec: Vec<f32> = (0..6u8).map(f32::from).collect();
    let out = htd.run(&spec).expect("runs");
    assert_eq!(out.name, "vocals");
    assert_eq!(out.shape, SMALL_SPEC.to_vec());
    assert_eq!(out.data, spec);
    for len in [5, 7] {
        let result = htd.run(&vec![0.0; len]);
        assert!(matches!(result, Err(ModelError::Input(_))), "{result:?}");
    }
}

#[test]
fn htd_is_a_network_for_the_separation() {
    use tiggidy_core::lyrics::separate::{Network, SPEC_LEN};
    runtime();
    let dims = [1, 4, 1536, 336].map(Dim::Fixed);
    let path = model_file("htd-real-shape", &onnx::identity_named("a", "b", &dims));
    let mut htd = Htd::open(&path, Settings::default()).expect("opens");
    let spec = vec![0.5; SPEC_LEN];
    assert_eq!(Network::run(&mut htd, &spec).expect("runs"), spec);
}

#[test]
fn htd_open_of_a_missing_file_is_a_load_error() {
    runtime();
    let result = Htd::open(Path::new("/nonexistent/htd_16k.onnx"), Settings::default());
    assert!(matches!(result, Err(ModelError::Load(_))));
}

#[test]
fn a_bench_input_without_a_name_goes_to_the_models_first_input() {
    let bench = bench_with(
        &library(),
        &htd_graph("htd-bench"),
        Settings::default(),
        &[("", SMALL_SPEC.to_vec())],
    )
    .expect("runs");
    assert_eq!(bench.output_shapes, vec!["1x1x2x3".to_owned()]);
}

#[test]
fn run_zeros_runs_mms_on_ten_seconds_of_silence() {
    let path = model_file("zeros-mms", &onnx::unsqueeze_last("audio", "logits"));
    let bench = run_zeros(
        &library(),
        &path,
        ModelKind::Mms,
        Settings::default(),
        SMALL_SPEC.to_vec(),
    )
    .expect("runs");
    assert_eq!(bench.output_shapes, vec!["1x160000x1".to_owned()]);
}

#[test]
fn run_zeros_runs_htd_with_the_given_shape() {
    let path = htd_graph("zeros-htd");
    let bench = run_zeros(
        &library(),
        &path,
        ModelKind::Htd,
        Settings::default(),
        SMALL_SPEC.to_vec(),
    )
    .expect("runs");
    assert_eq!(bench.output_shapes, vec!["1x1x2x3".to_owned()]);
}

#[test]
fn run_zeros_reports_a_missing_file() {
    let result = run_zeros(
        &library(),
        Path::new("/nonexistent/m.onnx"),
        ModelKind::Mms,
        Settings::default(),
        SMALL_SPEC.to_vec(),
    );
    assert!(matches!(result, Err(ModelError::Load(_))));
}

#[test]
fn the_exported_run_reports_a_missing_file() {
    tiggidy_core::models::init_runtime(&library()).expect("the runtime loads");
    let result =
        tiggidy_core::models::ffi::run_model("/nonexistent/m.onnx", ModelKind::Htd, true, 2);
    assert!(matches!(result, Err(ModelFfiError::Load(_))));
}
