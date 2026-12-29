//! Host evaluation of `align_lyrics` on the alignment spike's songs (not part of CI, SPEC-lyrics
//! *Testing Strategy*): runs the real pipeline (`align_passes_with_library`, the code behind
//! `align_with_library`) with the real model files and writes, per song, every line's result and
//! the run time. `spikes/alignment-quality/evaluate_rust.py` turns that into the tables.
//!
//! `evaluate_lyrics <eval.tsv> <models_dir> <out_dir> [song id substring ...]`, with
//! `ORT_DYLIB_PATH` naming the host's `libonnxruntime.so` (`scripts/onnxruntime.sh`). `eval.tsv`
//! comes from `spikes/alignment-quality/export_eval.py`. Output per song, `<out_dir>/<id>.tsv`:
//! `T<TAB>key<TAB>seconds` rows, then `R<TAB>line<TAB>start_ms|-<TAB>confidence<TAB>a_ms|-<TAB>b_ms|-`
//! per reference line (the start the app would write, which is pass A's, then pass A's and pass B's).
//! The `T` rows also hold `agreement` (the song's agreement), `low_agreement` and `low_confidence`
//! (1 when the song would be refused with `LowAgreement` or `LowConfidence`, else 0).

use std::error::Error;
use std::fmt::Write as _;
use std::fs::File;
use std::os::fd::AsRawFd;
use std::path::Path;
use std::sync::Mutex;
use std::time::Instant;

use tiggidy_core::audio::{Target, decode};
use tiggidy_core::lyrics::align::{CancelToken, Passes, Progress};
use tiggidy_core::lyrics::ctc::LABELS;
use tiggidy_core::lyrics::ffi::align_passes_with_library;
use tiggidy_core::lyrics::text::clean_lines;

struct Song {
    id: String,
    path: String,
    duration: f64,
    lines: Vec<String>,
}

/// Parses the file `export_eval.py` writes.
fn parse(text: &str) -> Result<Vec<Song>, Box<dyn Error>> {
    let mut songs: Vec<Song> = Vec::new();
    for row in text.lines() {
        let cols: Vec<&str> = row.splitn(5, '\t').collect();
        match cols[..] {
            ["S", id, path, duration, _] => songs.push(Song {
                id: id.to_owned(),
                path: path.to_owned(),
                duration: duration.parse()?,
                lines: Vec::new(),
            }),
            ["L", _, line] => songs
                .last_mut()
                .ok_or("a line before a song")?
                .lines
                .push(line.to_owned()),
            _ => return Err(format!("cannot parse {row:?}").into()),
        }
    }
    Ok(songs)
}

/// Remembers when every step finished.
struct Clock {
    started: Instant,
    steps: Mutex<Vec<(u32, u32, f64)>>,
}

impl Progress for Clock {
    fn step(&self, done: u32, total: u32) {
        let at = self.started.elapsed().as_secs_f64();
        self.steps.lock().expect("lock").push((done, total, at));
        eprintln!("  step {done}/{total} at {at:.1} s");
    }

    fn note(&self, text: String) {
        eprintln!("  {text}");
    }
}

/// The labels in `mms_vocab.json` (`{"labels": ["-", "a", ...], ...}`).
fn vocabulary(json: &str) -> Vec<String> {
    let list = json.split_once("\"labels\"").map_or("", |(_, rest)| rest);
    let list = list.split_once('[').map_or("", |(_, rest)| rest);
    let list = list.split_once(']').map_or("", |(inner, _)| inner);
    list.split('"')
        .skip(1)
        .step_by(2)
        .map(str::to_owned)
        .collect()
}

/// Chunks and pieces of a run: the steps are c chunks, p pieces of A and p of B, so
/// c + 2p = total, and c is about duration x 44100 / the chunk's length.
fn split_steps(steps: &[(u32, u32, f64)], duration: f64) -> (u32, u32) {
    let total = steps.last().map_or(0, |s| s.1);
    let expected = duration * 44_100.0 / 343_040.0;
    let pieces = (0..=total / 2)
        .min_by(|&p, &q| {
            let off = |p: u32| (f64::from(total - 2 * p) - expected).abs();
            off(p).total_cmp(&off(q))
        })
        .unwrap_or(0);
    (total - 2 * pieces, pieces)
}

fn check_vocabulary(models: &Path) -> Result<(), Box<dyn Error>> {
    let vocab = vocabulary(&std::fs::read_to_string(models.join("mms_vocab.json"))?);
    let ours: Vec<String> = LABELS.iter().map(char::to_string).collect();
    println!(
        "vocabulary check: ctc.rs LABELS {} mms_vocab.json ({} labels)",
        if vocab == ours {
            "equal"
        } else {
            "DIFFER from"
        },
        vocab.len()
    );
    Ok(())
}

fn ms(value: Option<u32>) -> String {
    value.map_or_else(|| "-".to_owned(), |v| v.to_string())
}

/// The line printed after each song.
fn print_summary(passes: &Passes, total_s: f64, duration: f64) {
    println!(
        "  total {total_s:.1} s for {duration:.0} s of audio, agreement {:.2}{}{}",
        passes.aligned.agreement,
        if passes.low_agreement { " (LOW)" } else { "" },
        if passes.low_confidence {
            " (LOW CONFIDENCE)"
        } else {
            ""
        }
    );
}

fn main() -> Result<(), Box<dyn Error>> {
    let args: Vec<String> = std::env::args().collect();
    let [_, eval, models, out_dir, only @ ..] = &args[..] else {
        return Err(
            "usage: evaluate_lyrics <eval.tsv> <models_dir> <out_dir> [song id ...]".into(),
        );
    };
    let models = Path::new(models);
    let library = std::env::var("ORT_DYLIB_PATH")?;

    check_vocabulary(models)?;

    std::fs::create_dir_all(out_dir)?;
    for song in parse(&std::fs::read_to_string(eval)?)? {
        if !only.is_empty() && !only.iter().any(|o| song.id.contains(o.as_str())) {
            continue;
        }
        println!("{}", song.id);
        let text = song.lines.join("\n");
        let kept = clean_lines(&text).map_err(|e| e.to_string())?;
        if kept.len() != song.lines.len() {
            println!(
                "  WARNING: clean_lines keeps {} of {} reference lines, mapping by text",
                kept.len(),
                song.lines.len()
            );
        }

        let started = Instant::now();
        let decode_only = decode(File::open(&song.path)?, None, Target::Separation)?;
        let decode_s = started.elapsed().as_secs_f64();
        drop(decode_only);

        let file = File::open(&song.path)?;
        let hint = Path::new(&song.path).extension().and_then(|e| e.to_str());
        let clock = Clock {
            started: Instant::now(),
            steps: Mutex::new(Vec::new()),
        };
        let passes = align_passes_with_library(
            Path::new(&library),
            file.as_raw_fd(),
            hint,
            &text,
            models,
            &clock,
            &CancelToken::new(),
        )?;
        let total_s = clock.started.elapsed().as_secs_f64();

        let steps = clock.steps.lock().expect("lock").clone();
        let (chunks, pieces) = split_steps(&steps, song.duration);
        let at = |n: u32| {
            steps
                .get(usize::try_from(n).unwrap_or(0).wrapping_sub(1))
                .map_or(0.0, |s| s.2)
        };
        let (sep_end, a_end, b_end) = (at(chunks), at(chunks + pieces), at(chunks + 2 * pieces));

        let mut out = String::new();
        for (key, value) in [
            ("decode_alone", decode_s),
            ("through_separation", sep_end),
            ("mms_pass_a_incl_resample_open", a_end - sep_end),
            ("mms_pass_b", b_end - a_end),
            ("alignment_and_rest", total_s - b_end),
            ("total", total_s),
            ("agreement", f64::from(passes.aligned.agreement)),
            ("low_agreement", f64::from(u8::from(passes.low_agreement))),
            ("low_confidence", f64::from(u8::from(passes.low_confidence))),
            ("chunks", f64::from(chunks)),
            ("pieces", f64::from(pieces)),
        ] {
            writeln!(out, "T\t{key}\t{value:.3}")?;
        }
        // Map every reference line to the cleaned line with the same text, in order.
        let mut next = 0;
        for (i, reference) in song.lines.iter().enumerate() {
            let found = passes.aligned.lines[next..]
                .iter()
                .position(|l| l.text == reference.trim())
                .map(|p| p + next);
            match found {
                Some(j) => {
                    next = j + 1;
                    let line = &passes.aligned.lines[j];
                    writeln!(
                        out,
                        "R\t{i}\t{}\t{:.6}\t{}\t{}",
                        ms(line.start_ms),
                        line.confidence,
                        ms(passes.vocals_ms[j]),
                        ms(passes.mix_ms[j])
                    )?;
                }
                None => writeln!(out, "R\t{i}\t-\t0\t-\t-")?,
            }
        }
        std::fs::write(Path::new(out_dir).join(format!("{}.tsv", song.id)), out)?;
        print_summary(&passes, total_s, song.duration);
    }
    Ok(())
}
