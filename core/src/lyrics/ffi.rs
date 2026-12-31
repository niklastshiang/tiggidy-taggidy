//! The functions Kotlin calls through `UniFFI`: the clean-up, and `align_lyrics`, which opens
//! the song and the two models and hands them to `cores::hear_on_faster_cores`.

use std::io::Seek;
use std::path::Path;
use std::sync::Arc;
use std::thread::Builder;

use super::align::{
    Aligned, CancelToken, Heard, LyricsError, MAX_SONG_MS, Passes, Progress, check_text,
};
use super::clean::{self, CleanText, CleanUp};
use super::cores::{Kernel, Linux, hear_on_faster_cores};
use super::text::clean_lines;
use crate::audio::{Decoded, Target, decode};
use crate::models::ffi::ANDROID_LIBRARY;
use crate::models::networks::{Htd, Mms};
use crate::models::{Settings, init_runtime};
use crate::tags::fd::duplicate;
use crate::tags::{TimedLine, read_tags_from};

/// The file name of the separation model in the models directory.
const HTD_FILE: &str = "htd_16k.onnx";
/// The file name of the alignment model in the models directory.
const MMS_FILE: &str = "mms.onnx";

/// Aligns `text` with the song behind descriptor `fd`, using the models in `models_dir`, with
/// ONNX Runtime loaded from `library`. The caller keeps the descriptor.
///
/// # Errors
///
/// `NoText` for text without alignable lines (before anything is read) or one too long for the
/// memory (before a model runs); `Audio` when the
/// descriptor cannot be duplicated or the song not decoded; `Model` for a missing model file, a
/// runtime that does not load or a network that fails; `LowConfidence` when the song's mean
/// confidence is below the floor; `TooLong` for a song longer than 20 minutes (by its properties,
/// before it is decoded); `Cancelled` when `cancel` is set.
pub fn align_with_library(
    library: &Path,
    fd: i32,
    hint: Option<&str>,
    text: &str,
    models_dir: &Path,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Aligned, LyricsError> {
    align_passes_with_library(library, fd, hint, text, models_dir, progress, cancel)
        .and_then(Passes::into_aligned)
}

/// As `align_with_library`, with each pass's start per line next to the result (for the host
/// evaluation, `core/examples/evaluate_lyrics.rs`).
///
/// # Errors
///
/// As `align_with_library`.
pub fn align_passes_with_library(
    library: &Path,
    fd: i32,
    hint: Option<&str>,
    text: &str,
    models_dir: &Path,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Passes, LyricsError> {
    let lines = clean_lines(text).map_err(|_| LyricsError::NoText)?;
    let song = open_song(fd, hint)?;
    check_text(&song.pcm, &lines)?;
    let offset = song.leading_offset_ms;
    hear_song(
        library,
        song,
        models_dir,
        &Linux::default(),
        progress,
        cancel,
    )?
    .align(&lines, offset)
}

/// Decodes the song behind descriptor `fd`; the caller keeps the descriptor.
///
/// # Errors
///
/// `Audio` when the descriptor cannot be duplicated or the song not decoded; `TooLong` for a song
/// longer than 20 minutes.
pub fn open_song(fd: i32, hint: Option<&str>) -> Result<Decoded, LyricsError> {
    let mut file = duplicate(fd).map_err(|e| LyricsError::Audio(e.to_string()))?;
    // The length comes from the file's properties, before anything is decoded. A file the tags
    // cannot read has no length to go by; the decoder decides about it.
    if read_tags_from(&mut file).is_ok_and(|tags| tags.duration_ms > MAX_SONG_MS) {
        return Err(LyricsError::TooLong);
    }
    file.rewind()
        .map_err(|e| LyricsError::Audio(e.to_string()))?;
    decode(file, hint, Target::Separation).map_err(|e| LyricsError::Audio(e.to_string()))
}

/// The work of the two networks on `song`, on a thread of its own that keeps to the faster CPUs
/// `kernel` tells of (SPEC-lyrics-speed 7 to 9). Any text can be aligned with the result.
///
/// # Errors
///
/// `Model` for a missing model file, a runtime that does not load or a network that fails;
/// `Cancelled` when `cancel` is set.
pub fn hear_song(
    library: &Path,
    song: Decoded,
    models_dir: &Path,
    kernel: &dyn Kernel,
    progress: &dyn Progress,
    cancel: &CancelToken,
) -> Result<Heard, LyricsError> {
    let (htd_path, mms_path) = (models_dir.join(HTD_FILE), models_dir.join(MMS_FILE));
    for path in [&htd_path, &mms_path] {
        if !path.is_file() {
            return Err(LyricsError::Model(format!("{} is missing", path.display())));
        }
    }
    init_runtime(library)?;
    let settings = |threads, lean_memory| Settings {
        threads,
        lean_memory,
    };
    hear_on_faster_cores(
        song.pcm,
        kernel,
        Builder::new().name("lyrics".into()),
        |threads| Htd::open(&htd_path, settings(threads, true)),
        |threads| Mms::open(&mms_path, settings(threads, false)),
        progress,
        cancel,
    )
}

/// Aligns `text` with the song behind descriptor `fd`; see `align_with_library`. `hint` is the
/// file extension or MIME type, when known.
///
/// # Errors
///
/// As `align_with_library`.
#[uniffi::export]
pub fn align_lyrics(
    fd: i32,
    hint: Option<String>,
    text: &str,
    models_dir: &str,
    progress: &Arc<dyn Progress>,
    cancel: &Arc<CancelToken>,
) -> Result<Aligned, LyricsError> {
    // An empty hint is no hint.
    let hint = hint.filter(|h| !h.is_empty());
    align_with_library(
        Path::new(ANDROID_LIBRARY),
        fd,
        hint.as_deref(),
        text,
        Path::new(models_dir),
        &**progress,
        cancel,
    )
}

/// `lines` without credits and adverts; see `clean::clean_up`. `title` and `artist` are blank when the
/// song has none.
#[uniffi::export]
#[must_use]
pub fn clean_up(lines: &[TimedLine], title: &str, artist: &str) -> CleanUp {
    clean::clean_up(lines, Some(title), Some(artist))
}

/// `text`, lyrics without times, without credits and adverts; see `clean::clean_up_text`.
/// `title` and `artist` as in `clean_up`.
#[uniffi::export]
#[must_use]
pub fn clean_up_text(text: &str, title: &str, artist: &str) -> CleanText {
    clean::clean_up_text(text, Some(title), Some(artist))
}
