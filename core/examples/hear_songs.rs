//! Host evaluation of the listening for genre and mood on the spike's songs (not part of CI,
//! SPEC-genre-mood, "First" 2; task genre-mood-5): runs `mood_levels_of` and `hear_styles_of`
//! with the real model files and writes each song's numbers. `spikes/genre-mood/app.py` writes the
//! list and compares the numbers with those the spike got through Essentia.
//!
//! `hear_songs <list.tsv> <models_dir> <out.tsv> [threads]`, with `ORT_DYLIB_PATH` naming the
//! host's `libonnxruntime.so` (`scripts/onnxruntime.sh`). `list.tsv` holds `id<TAB>path` rows;
//! `models_dir` is the spike's `models/`, with its file names (`effnet.onnx`,
//! `mtg_jamendo_moodtheme-discogs-effnet-1.onnx`, `maest_model_quantized.onnx`). Output rows:
//! `id<TAB>M<TAB>seconds<TAB>56 numbers` (the Jamendo head's means over the song, all 56 answers in
//! the head's own order, as `work/jamendo.npz` holds them; the 30 moods are at `Mood::place`),
//! `id<TAB>S<TAB>seconds<TAB>the styles' scores` (in the model's order), or
//! `id<TAB>E<TAB>M|S<TAB>why` when a song could not be heard. No path or name is written.

use std::error::Error;
use std::fmt::Write as _;
use std::fs::File;
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::time::Instant;

use tiggidy_core::genre_mood::hear::{
    GenreError, MoodModels, MoodNets, hear_styles_of, mood_levels_of,
};
use tiggidy_core::models::networks::Maest;
use tiggidy_core::models::{Settings, init_runtime};

/// One thread a network: the songs run side by side instead.
const ONE_THREAD: Settings = Settings {
    threads: 1,
    lean_memory: false,
};

fn mood_models(dir: &Path) -> MoodModels {
    let file = |name: &str| dir.join(name).to_string_lossy().into_owned();
    MoodModels {
        effnet: file("effnet.onnx"),
        head: file("mtg_jamendo_moodtheme-discogs-effnet-1.onnx"),
    }
}

/// Why a song could not be heard, without its text: that may hold a path.
fn kind(error: &GenreError) -> &'static str {
    match error {
        GenreError::Unsupported(_) => "unsupported",
        GenreError::Damaged(_) => "damaged",
        GenreError::TooShort => "too short",
        GenreError::Model(_) => "model",
        GenreError::BadAnswer(_) => "bad answer",
    }
}

fn numbers(values: &[f32]) -> String {
    let mut out = String::new();
    for value in values {
        let _ = write!(out, " {value:.6}");
    }
    out
}

/// The rows of one song.
fn hear(id: &str, path: &Path, nets: &mut MoodNets, maest: &mut Maest) -> String {
    let open = || File::open(path).map_err(|error| GenreError::Damaged(error.kind().to_string()));
    let mut rows = String::new();
    let began = Instant::now();
    let moods = open().and_then(|file| mood_levels_of(file, nets));
    let seconds = began.elapsed().as_secs_f64();
    let _ = match moods {
        Ok(levels) => writeln!(rows, "{id}\tM\t{seconds:.2}\t{}", numbers(&levels).trim()),
        Err(error) => writeln!(rows, "{id}\tE\tM\t{}", kind(&error)),
    };
    let began = Instant::now();
    let styles = hear_styles_of(open, maest);
    let seconds = began.elapsed().as_secs_f64();
    let _ = match styles {
        Ok(scores) => writeln!(rows, "{id}\tS\t{seconds:.2}\t{}", numbers(&scores).trim()),
        Err(error) => writeln!(rows, "{id}\tE\tS\t{}", kind(&error)),
    };
    rows
}

fn main() -> Result<(), Box<dyn Error>> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let [list, models, out, rest @ ..] = &args[..] else {
        return Err("hear_songs <list.tsv> <models_dir> <out.tsv> [threads]".into());
    };
    let threads: usize = rest.first().map_or(Ok(4), |n| n.parse())?;
    let library = std::env::var_os("ORT_DYLIB_PATH").ok_or("ORT_DYLIB_PATH is not set")?;
    init_runtime(Path::new(&library))?;
    let songs: Vec<(String, PathBuf)> = std::fs::read_to_string(list)?
        .lines()
        .filter_map(|row| row.split_once('\t'))
        .map(|(id, path)| (id.to_owned(), PathBuf::from(path)))
        .collect();
    let models = Path::new(models);
    let next = AtomicUsize::new(0);
    let written = Mutex::new(String::new());
    let began = Instant::now();
    std::thread::scope(|scope| {
        let workers: Vec<_> = (0..threads)
            .map(|_| {
                scope.spawn(|| -> Result<(), GenreError> {
                    let mut nets = MoodNets::open(&mood_models(models), ONE_THREAD)?;
                    let maest_file = models.join("maest_model_quantized.onnx");
                    let mut maest = Maest::open(&maest_file, ONE_THREAD)?;
                    loop {
                        let at = next.fetch_add(1, Ordering::Relaxed);
                        let Some((id, path)) = songs.get(at) else {
                            return Ok(());
                        };
                        let rows = hear(id, path, &mut nets, &mut maest);
                        written.lock().expect("no writer panicked").push_str(&rows);
                        if (at + 1).is_multiple_of(25) {
                            eprintln!(
                                "{} of {} songs, {:.0} s",
                                at + 1,
                                songs.len(),
                                began.elapsed().as_secs_f64()
                            );
                        }
                    }
                })
            })
            .collect();
        for worker in workers {
            worker.join().expect("no worker panicked")?;
        }
        Ok::<(), GenreError>(())
    })?;
    std::fs::write(out, written.into_inner()?)?;
    Ok(())
}
