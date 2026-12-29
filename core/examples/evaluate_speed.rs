//! Host evaluation of the core's own path with `HTD_16k` over the songs of the alignment spike and
//! every pair of a song and another song's text (SPEC-lyrics-speed, *Success Criteria* 1 to 3; not
//! part of CI: it needs the models and the owner's music).
//!
//! `evaluate_speed <eval.tsv> <models_dir> <spike's work/accuracy> <spike's work/wrong-texts>
//! <out_dir> [song id substring ...]`, with `ORT_DYLIB_PATH` naming the host's `libonnxruntime.so`
//! (`scripts/onnxruntime.sh`). From `spikes/speed`:
//!
//! ```text
//! cargo run --release --example evaluate_speed -- work/eval.tsv models work/accuracy work/wrong-texts work/core
//! python3 table.py work/eval.tsv work/core/accuracy
//! python3 wrong_table.py work/eval.tsv work/core/wrong-texts
//! ```
//!
//! Per song it writes `<out>/accuracy/<id>.tsv` (`T`, `G`, `R` rows) and `<out>/wrong-texts/<id>.tsv`
//! (`P` rows) under the way `core`, next to copies of the spike's `demucs` rows, which the core no
//! longer can compute. It prints and counts what must hold:
//!
//! - every line's start is within 20 ms of the spike's way `htd-skip40`;
//! - the frame count computed for a left-out piece equals the real network's;
//! - on the first song, 2 threads, 4 threads and a reopening between them give the same starts within
//!   20 ms;
//! - the check of LRCLIB's times replaces only Run This Town.
//!
//! It ends with exit code 1 when one of them does not. A song whose files are there is left out, so a
//! run that was stopped goes on; its part of the count is then missing.

use std::error::Error;
use std::fmt::Write as _;
use std::fs::File;
use std::os::fd::AsRawFd;
use std::path::Path;
use std::sync::Mutex;
use std::time::Instant;

use tiggidy_core::audio::Decoded;
use tiggidy_core::lyrics::align::{CancelToken, Heard, LyricsError, Progress, frame_count};
use tiggidy_core::lyrics::cores::{Kernel, Linux};
use tiggidy_core::lyrics::ffi::{hear_song, open_song};
use tiggidy_core::lyrics::text::{Line, clean_lines};
use tiggidy_core::models::networks::Mms;
use tiggidy_core::models::{Settings, init_runtime};
use tiggidy_core::pipeline::{CheckVerdict, check_lyrics};
use tiggidy_core::tags::TimedLine;

type Result<T> = std::result::Result<T, Box<dyn Error>>;

/// Two starts this far apart are the same (SPEC-lyrics-speed 9).
const SAME_SECONDS: f64 = 0.02;
/// The song whose times at LRCLIB are about 3 s off for the owner's file.
const SHIFTED: &str = "Run_This_Town";

struct Song {
    id: String,
    path: String,
    /// LRCLIB's start in seconds and the text.
    lines: Vec<(f64, String)>,
}

impl Song {
    fn text(&self) -> Result<Vec<Line>> {
        let text: Vec<&str> = self.lines.iter().map(|(_, line)| line.as_str()).collect();
        Ok(clean_lines(&text.join("\n")).map_err(|e| e.to_string())?)
    }

    fn open(&self) -> Result<Decoded> {
        let file = File::open(&self.path)?;
        let hint = Path::new(&self.path).extension().and_then(|e| e.to_str());
        Ok(open_song(file.as_raw_fd(), hint)?)
    }
}

/// Parses the file `spikes/alignment-quality/export_eval.py` writes.
fn songs(text: &str) -> Result<Vec<Song>> {
    let mut songs: Vec<Song> = Vec::new();
    for row in text.lines() {
        match row.splitn(5, '\t').collect::<Vec<_>>()[..] {
            ["S", id, path, _, _] => songs.push(Song {
                id: id.into(),
                path: path.into(),
                lines: Vec::new(),
            }),
            ["L", at, line] => songs
                .last_mut()
                .ok_or("a line before a song")?
                .lines
                .push((at.parse()?, line.into())),
            _ => return Err(format!("cannot parse {row:?}").into()),
        }
    }
    Ok(songs)
}

/// Remembers when every step finished and prints the notes.
struct Clock {
    started: Instant,
    seconds: Mutex<Vec<f64>>,
}

impl Clock {
    fn new() -> Self {
        Self {
            started: Instant::now(),
            seconds: Mutex::new(Vec::new()),
        }
    }

    /// Seconds until `steps` steps were finished.
    fn at(&self, steps: usize) -> f64 {
        let seconds = self.seconds.lock().expect("lock");
        steps
            .checked_sub(1)
            .and_then(|n| seconds.get(n).copied())
            .unwrap_or(0.0)
    }

    fn steps(&self) -> usize {
        self.seconds.lock().expect("lock").len()
    }
}

impl Progress for Clock {
    fn step(&self, _: u32, _: u32) {
        let at = self.started.elapsed().as_secs_f64();
        self.seconds.lock().expect("lock").push(at);
    }

    fn note(&self, text: String) {
        println!("  {text}");
    }
}

/// A kernel that only remembers what it is told, so that the core opens its sessions with the
/// wanted number of threads; the threads stay where the host puts them.
struct Pretend {
    state: Mutex<Pretended>,
}

struct Pretended {
    /// The CPUs Android would allow now, and after the move.
    allowed: [Vec<usize>; 2],
    now: Vec<usize>,
    /// Reads left before the move.
    reads_left: usize,
}

impl Pretend {
    /// `before` threads, and `after` ones from the `reads`-th read of the CPUs on.
    fn new(before: usize, after: usize, reads: usize) -> Self {
        // One slow CPU, number 0, and as many faster ones as threads are wanted.
        let allowed = [before, after].map(|threads| (0..=threads).collect::<Vec<_>>());
        Self {
            state: Mutex::new(Pretended {
                now: allowed[0].clone(),
                allowed,
                reads_left: reads,
            }),
        }
    }
}

impl Kernel for Pretend {
    fn allowed(&self) -> std::result::Result<Vec<usize>, String> {
        let mut state = self.state.lock().expect("lock");
        state.reads_left = state.reads_left.saturating_sub(1);
        if state.reads_left == 0 && state.allowed[0] != state.allowed[1] {
            let faster = state.allowed[1].clone();
            state.allowed[0].clone_from(&faster);
            state.now = faster;
        }
        Ok(state.now.clone())
    }

    fn restrict(&self, cpus: &[usize]) -> std::result::Result<(), String> {
        self.state.lock().expect("lock").now = cpus.to_vec();
        Ok(())
    }

    fn clear(&self) -> std::result::Result<(), String> {
        let mut state = self.state.lock().expect("lock");
        let all = state.allowed[0].clone();
        state.now = all;
        Ok(())
    }

    fn max_frequency(&self, cpu: usize) -> Option<u64> {
        Some(if cpu == 0 { 1 } else { 2 })
    }
}

/// The starts of `lines` in seconds, per line of the song's reference (`None`: no time).
fn starts(song: &Song, lines: &[Line], ms: &[Option<u32>]) -> Vec<Option<f64>> {
    // Every reference line, found again by its text, in order (cleaning may drop some).
    let mut next = 0;
    song.lines
        .iter()
        .map(|(_, line)| {
            let found = lines[next..].iter().position(|l| l.text == line.trim())?;
            next += found + 1;
            Some(f64::from(ms[next - 1]?) / 1000.0)
        })
        .collect()
}

/// How many of the starts are not the same; prints each.
fn differences(what: &str, ours: &[Option<f64>], theirs: &[Option<f64>]) -> usize {
    if ours.len() != theirs.len() {
        println!("  {what}: {} lines and {}", ours.len(), theirs.len());
        return 1;
    }
    let differs = |(a, b): (&Option<f64>, &Option<f64>)| match (a, b) {
        // Half a millisecond for the rounding of the written times.
        (Some(a), Some(b)) => (a - b).abs() > SAME_SECONDS + 0.0005,
        (None, None) => false,
        _ => true,
    };
    let mut count = 0;
    for (n, pair) in ours.iter().zip(theirs).enumerate() {
        if differs(pair) {
            println!("  {what}: line {n}: {:?} and {:?}", pair.0, pair.1);
            count += 1;
        }
    }
    count
}

fn number(value: Option<f64>, digits: usize) -> String {
    value.map_or_else(|| "-".to_owned(), |v| format!("{v:.digits$}"))
}

/// The rows of `text` whose second column is `way`.
fn rows<'a>(text: &'a str, way: &str) -> Vec<&'a str> {
    text.lines()
        .filter(|row| row.split('\t').nth(1) == Some(way))
        .collect()
}

/// The way `way`'s starts in the spike's file.
fn spike_starts(text: &str, way: &str) -> Result<Vec<Option<f64>>> {
    rows(text, way)
        .into_iter()
        .filter(|row| row.starts_with("R\t"))
        .map(|row| match row.split('\t').nth(3) {
            Some("-") => Ok(None),
            Some(at) => Ok(Some(at.parse()?)),
            None => Err(format!("cannot parse {row:?}").into()),
        })
        .collect()
}

/// The agreement and mean confidence of `lines` on what was heard; `None` when they do not fit in.
fn judged(heard: &Heard, lines: &[Line]) -> Result<Option<(f64, f64)>> {
    match heard.align(lines, 0) {
        Ok(passes) => {
            let sure: Vec<f64> = passes
                .aligned
                .lines
                .iter()
                .filter(|l| l.start_ms.is_some())
                .map(|l| l.confidence)
                .collect();
            let count = f64::from(u32::try_from(sure.len().max(1))?);
            Ok(Some((
                f64::from(passes.aligned.agreement),
                sure.iter().sum::<f64>() / count,
            )))
        }
        Err(LyricsError::NoText) => Ok(None),
        Err(error) => Err(error.into()),
    }
}

/// Writes `text` completely or not at all: a stopped run must not leave half a song.
fn write_whole(file: &Path, text: &str) -> Result<()> {
    let part = file.with_extension("part");
    std::fs::write(&part, text)?;
    Ok(std::fs::rename(part, file)?)
}

/// Whether the check of LRCLIB's times decides for `song` as it is known to today.
fn check_is_as_today(song: &Song, lines: &[Line], ms: &[Option<u32>]) -> bool {
    let theirs = song.lines.iter().map(|(at, text)| TimedLine {
        text: text.clone(),
        start_ms: u32::try_from(std::time::Duration::from_secs_f64(*at).as_millis()).ok(),
    });
    let ours =
        lines.iter().zip(ms).map(
            |(line, start_ms)| tiggidy_core::lyrics::align::AlignedLine {
                text: line.text.clone(),
                start_ms: *start_ms,
                confidence: 1.0,
            },
        );
    let verdict = check_lyrics(theirs.collect(), ours.collect());
    let replaced = matches!(verdict, CheckVerdict::Replace { .. });
    println!(
        "  LRCLIB's times are {}",
        if replaced { "replaced" } else { "kept" }
    );
    replaced == song.id.contains(SHIFTED)
}

/// `computed_frame_count_equals_the_networks`, on full and short pieces of noise.
fn frame_counts_differ(models: &Path) -> Result<usize> {
    let mut mms = Mms::open(&models.join("mms.onnx"), Settings::default())?;
    let mut wrong = 0;
    for samples in [
        400, 401, 719, 720, 1_000, 31_999, 32_000, 100_000, 159_999, 160_000,
    ] {
        let audio: Vec<f32> = (0..samples)
            .map(|n: usize| if n.is_multiple_of(7) { 0.5 } else { -0.1 })
            .collect();
        let frames = mms.run(&audio)?.frames;
        if frames != frame_count(samples) {
            println!(
                "{samples} samples: {frames} frames, computed {}",
                frame_count(samples)
            );
            wrong += 1;
        }
    }
    println!("frame counts that differ from the real network's: {wrong}");
    Ok(wrong)
}

struct Folders<'a> {
    library: &'a Path,
    models: &'a Path,
}

impl Folders<'_> {
    fn hear(&self, song: &Song, kernel: &dyn Kernel, clock: &Clock) -> Result<(Heard, u32)> {
        let decoded = song.open()?;
        let offset = decoded.leading_offset_ms;
        let cancel = CancelToken::new();
        let heard = hear_song(self.library, decoded, self.models, kernel, clock, &cancel)?;
        Ok((heard, offset))
    }

    /// `a_reopening_does_not_change_the_result`, with the real models.
    fn reopening_changes(&self, song: &Song, lines: &[Line]) -> Result<usize> {
        let mut results = Vec::new();
        // The third hearing is moved at the fifth read, two before the first session and one before
        // each chunk: before the third chunk of the separation.
        for kernel in [
            Pretend::new(2, 2, 0),
            Pretend::new(4, 4, 0),
            Pretend::new(2, 4, 5),
        ] {
            let (heard, offset) = self.hear(song, &kernel, &Clock::new())?;
            let passes = heard.align(lines, offset)?;
            results.push(starts(song, lines, &passes.vocals_ms));
        }
        Ok(differences("2 and 4 threads", &results[0], &results[1])
            + differences("2 threads and a reopening", &results[0], &results[2]))
    }
}

fn main() -> Result<()> {
    let args: Vec<String> = std::env::args().collect();
    let [_, eval, models, accuracy, wrong_texts, out, only @ ..] = &args[..] else {
        return Err(
            "usage: evaluate_speed <eval.tsv> <models> <spike's accuracy> \
                    <spike's wrong-texts> <out> [song id ...]"
                .into(),
        );
    };
    let library = std::env::var("ORT_DYLIB_PATH")?;
    let folders = Folders {
        library: Path::new(&library),
        models: Path::new(models),
    };
    let songs = songs(&std::fs::read_to_string(eval)?)?;
    let texts = songs.iter().map(Song::text).collect::<Result<Vec<_>>>()?;
    let (out_accuracy, out_wrong) = (
        Path::new(out).join("accuracy"),
        Path::new(out).join("wrong-texts"),
    );
    std::fs::create_dir_all(&out_accuracy)?;
    std::fs::create_dir_all(&out_wrong)?;

    init_runtime(folders.library)?;
    let mut faults = frame_counts_differ(folders.models)?;
    let mut first = true;
    let mut skipped = 0;
    for (n, song) in songs.iter().enumerate() {
        let name = format!("{}.tsv", song.id);
        let wanted = only.is_empty() || only.iter().any(|o| song.id.contains(o.as_str()));
        if !wanted || out_accuracy.join(&name).exists() {
            skipped += 1;
            continue;
        }
        println!("{}", song.id);
        let clock = Clock::new();
        let (heard, offset) = folders.hear(song, &Linux::default(), &clock)?;
        let passes = heard.align(&texts[n], offset)?;
        let times = starts(song, &texts[n], &passes.vocals_ms);
        let (left_out, pieces) = heard.left_out();
        let chunks = clock.steps() - 2 * pieces;

        // Every text on what was heard once: this song's own, and the 11 others.
        let judgements = texts
            .iter()
            .map(|text| judged(&heard, text))
            .collect::<Result<Vec<_>>>()?;
        let own = judgements[n];
        let other = judgements[(n + 1) % songs.len()];

        let spike = std::fs::read_to_string(Path::new(accuracy).join(&name))?;
        let mut text = rows(&spike, "demucs").join("\n");
        write!(
            text,
            "\nT\tcore\t{:.1}\t{:.1}\t{left_out}\t{pieces}\nG\tcore\t{}\t{}\t{}\n",
            clock.at(chunks),
            clock.at(chunks + pieces) - clock.at(chunks),
            number(own.map(|j| j.0), 3),
            number(own.map(|j| j.1), 3),
            number(other.map(|j| j.0), 3),
        )?;
        for (line, at) in times.iter().enumerate() {
            writeln!(text, "R\tcore\t{line}\t{}", number(*at, 3))?;
        }

        let spike_pairs = std::fs::read_to_string(Path::new(wrong_texts).join(&name))?;
        let mut pairs = rows(&spike_pairs, "demucs").join("\n");
        pairs.push('\n');
        for (other, judgement) in songs.iter().zip(&judgements) {
            // Unrounded, so that the table compares them as the app does.
            let show = |value: Option<f64>| value.map_or_else(|| "-".to_owned(), |v| v.to_string());
            writeln!(
                pairs,
                "P\tcore\t{}\t{}\t{}",
                other.id,
                show(judgement.map(|j| j.0)),
                show(judgement.map(|j| j.1))
            )?;
        }

        faults += differences(
            "core and spike",
            &times,
            &spike_starts(&spike, "htd-skip40")?,
        );
        faults += usize::from(!check_is_as_today(song, &texts[n], &passes.vocals_ms));
        if first {
            faults += folders.reopening_changes(song, &texts[n])?;
            first = false;
        }
        write_whole(&out_wrong.join(&name), &pairs)?;
        write_whole(&out_accuracy.join(&name), &text)?;
    }
    if faults > 0 {
        return Err(format!("{faults} things are not as they must be").into());
    }
    if skipped > 0 {
        println!(
            "{skipped} songs were left out in this run: whether they are right, the run that heard them said"
        );
    }
    println!(
        "everything checked is as it must be; the limits are in table.py's and wrong_table.py's output"
    );
    Ok(())
}
