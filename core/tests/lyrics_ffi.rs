//! `align_lyrics` with real descriptors and missing or broken models (SPEC-lyrics, lyrics-3). The
//! happy path needs the real models and is run by `core/examples/`, not here.

mod support;

use std::fs::File;
use std::os::fd::AsRawFd;
use std::path::{Path, PathBuf};
use std::sync::Arc;

use tiggidy_core::lyrics::align::{CancelToken, LyricsError, Progress};
use tiggidy_core::lyrics::ffi::{align_lyrics, align_with_library};

struct Silent;

impl Progress for Silent {
    fn step(&self, _: u32, _: u32) {}

    fn note(&self, _: String) {}
}

/// A temp directory with files, removed on drop.
struct Dir(PathBuf);

impl Dir {
    fn new(name: &str) -> Self {
        let path =
            std::env::temp_dir().join(format!("tiggidy-lyrics-ffi-{}-{name}", std::process::id()));
        std::fs::create_dir_all(&path).expect("temp dir");
        Self(path)
    }

    fn put(&self, name: &str, bytes: &[u8]) -> PathBuf {
        let path = self.0.join(name);
        std::fs::write(&path, bytes).expect("written");
        path
    }
}

impl Drop for Dir {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

fn call(fd: i32, text: &str, models: &Path) -> Result<(), LyricsError> {
    align_lyrics(
        fd,
        Some("flac".into()),
        text,
        models.to_str().expect("utf-8"),
        &(Arc::new(Silent) as Arc<dyn Progress>),
        &Arc::new(CancelToken::new()),
    )
    .map(|_| ())
}

#[test]
fn text_without_lines_is_no_text_before_anything_is_read() {
    assert_eq!(
        call(-1, "[Chorus]\n\n", Path::new("/nonexistent")),
        Err(LyricsError::NoText)
    );
}

#[test]
fn a_bad_descriptor_and_a_file_that_is_no_audio_are_audio_errors() {
    let bad = call(-1, "la la la", Path::new("/nonexistent"));
    assert!(matches!(bad, Err(LyricsError::Audio(_))), "{bad:?}");
    let dir = Dir::new("noaudio");
    let file = File::open(dir.put("a.flac", b"not audio at all")).expect("opens");
    let result = call(file.as_raw_fd(), "la la la", &dir.0);
    assert!(matches!(result, Err(LyricsError::Audio(_))), "{result:?}");
}

#[test]
fn a_song_longer_than_twenty_minutes_is_too_long_before_anything_is_decoded() {
    let dir = Dir::new("toolong");
    // 20 minutes and one millisecond by the properties; the bytes are one tenth of a second.
    let file = File::open(dir.put("a.flac", &support::flac_claiming(9_600_008))).expect("opens");
    // No model files either: the length is checked before they are looked for.
    let result = call(file.as_raw_fd(), "la la la", &dir.0);
    assert_eq!(result, Err(LyricsError::TooLong));
    assert!(LyricsError::TooLong.to_string().contains("20 minutes"));
}

#[test]
fn a_song_of_exactly_twenty_minutes_is_not_too_long() {
    let dir = Dir::new("twenty");
    let file = File::open(dir.put("a.flac", &support::flac_claiming(9_600_000))).expect("opens");
    let result = call(file.as_raw_fd(), "la la la", &dir.0);
    assert!(matches!(&result, Err(LyricsError::Model(_))), "{result:?}");
}

#[test]
fn missing_model_files_are_a_model_error_before_any_work() {
    let dir = Dir::new("nomodels");
    let (bytes, _) = support::flac_sine(440.0, 1.0, 44_100, 2);
    let file = File::open(dir.put("a.flac", &bytes)).expect("opens");
    let result = call(file.as_raw_fd(), "la la la", &dir.0);
    assert!(
        matches!(&result, Err(LyricsError::Model(why)) if why.contains("htd_16k.onnx")),
        "{result:?}"
    );
}

#[test]
fn a_runtime_that_does_not_load_is_a_model_error() {
    let dir = Dir::new("noruntime");
    let (bytes, _) = support::flac_sine(440.0, 1.0, 44_100, 2);
    let file = File::open(dir.put("a.flac", &bytes)).expect("opens");
    dir.put("htd_16k.onnx", b"x");
    dir.put("mms.onnx", b"x");
    // No other test in this binary loads the runtime, so this one fails to load it.
    let result = align_with_library(
        Path::new("/nonexistent/libonnxruntime.so"),
        file.as_raw_fd(),
        Some("flac"),
        "la la la",
        &dir.0,
        &Silent,
        &CancelToken::new(),
    );
    assert!(matches!(result, Err(LyricsError::Model(_))), "{result:?}");
}
