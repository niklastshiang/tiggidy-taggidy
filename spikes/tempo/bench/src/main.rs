//! tempo-1: three ways to measure a song's tempo, over songs decoded as the app decodes them (the
//! core's `decode_source`, its mono mix and its resampler).
//!
//! Usage: `tempo-spike <libonnxruntime.so> <models dir> <threads> <methods> <parts> < paths`
//!
//! - methods, joined by commas: `taktus`, `stratum`, `small`, `large` (Beat This!)
//! - parts, joined by commas: `full`, or a number of seconds taken from the song's middle
//!
//! One line of JSON per song, method and part. A network's line has its beats in seconds: how a
//! tempo is made from them is compared in `judge.py`, not here. Songs are named by their line
//! number only, so that the output holds no title.

use std::error::Error;
use std::fs::File;
use std::io::{BufRead, stdin};
use std::path::Path;
use std::time::Instant;

use ort::{session::Session, value::Tensor};
use stratum_dsp::{AnalysisConfig, analyze_bpm};
use tiggidy_core::audio::{Pcm, decode_source};

use core_audio::{mix::to_mono, resample::resample};

mod core_audio;

type Res<T> = Result<T, Box<dyn Error>>;

const NET_RATE: u32 = 22_050;
const HOP: usize = 441;
const MELS: usize = 128;
/// The network's window, the frames dropped at each of its edges, and the step that leaves.
const CHUNK: usize = 1500;
const BORDER: usize = 6;
const STEP: usize = CHUNK - 2 * BORDER;

fn main() -> Res<()> {
    let args: Vec<String> = std::env::args().collect();
    let [_, lib, dir, threads, methods, parts] = args.as_slice() else {
        return Err("usage: tempo-spike <libonnxruntime.so> <models> <threads> <methods> <parts>".into());
    };
    let env = ort::init_from(lib)?.build()?;
    let open = |name: &str| -> Res<Session> {
        let mut builder = Session::builder(&env)?
            .with_intra_threads(threads.parse()?)
            .map_err(|e| e.to_string())?;
        Ok(builder.commit_from_file(Path::new(dir).join(name))?)
    };
    let methods: Vec<&str> = methods.split(',').collect();
    let mut mel = None;
    let mut nets = Vec::new();
    for (method, file) in [("small", "beat_this_small.onnx"), ("large", "beat_this_large.onnx")] {
        if methods.contains(&method) {
            nets.push((method, open(file)?));
        }
    }
    if !nets.is_empty() {
        mel = Some(open("mel_spectrogram.onnx")?);
    }
    for (n, path) in stdin().lock().lines().enumerate() {
        let path = path?;
        let hint = Path::new(&path).extension().and_then(|e| e.to_str()).map(str::to_lowercase);
        let start = Instant::now();
        let song = match decode_source(File::open(&path)?, hint.as_deref()) {
            Ok(source) => to_mono(source.pcm),
            Err(e) => {
                println!(r#"{{"song":{n},"error":"{}"}}"#, format!("{e:?}").replace('"', "'"));
                continue;
            }
        };
        let decode = start.elapsed().as_secs_f64();
        let length = song.samples.len() as f64 / f64::from(song.rate);
        for part in parts.split(',') {
            let pcm = middle(&song, part)?;
            let head = format!(r#""song":{n},"part":"{part}","length":{length:.2},"decode":{decode:.3}"#);
            if methods.contains(&"taktus") {
                let start = Instant::now();
                let mut ear = taktus::Ear::new(pcm.rate);
                let onsets: Vec<f32> = pcm.samples.iter().filter_map(|s| ear.hear(*s)).collect();
                let beat = taktus::tempo_of(&onsets);
                let (bpm, sure) = beat.map_or((0.0, 0.0), |b| (b.bpm(), b.sure));
                line(&head, "taktus", start, &format!(r#""bpm":{bpm:.3},"sure":{sure:.3}"#));
            }
            if methods.contains(&"stratum") {
                let start = Instant::now();
                let result = analyze_bpm(&pcm.samples, pcm.rate, &AnalysisConfig::default());
                let (bpm, sure) = result.map_or((0.0, 0.0), |r| (r.bpm, r.bpm_confidence));
                line(&head, "stratum", start, &format!(r#""bpm":{bpm:.3},"sure":{sure:.3}"#));
            }
            let Some(mel) = mel.as_mut() else { continue };
            let start = Instant::now();
            let slow = resample(pcm, NET_RATE).map_err(|e| format!("{e:?}"))?;
            let spectrogram = spectrogram(mel, &slow.samples)?;
            let front = start.elapsed().as_secs_f64();
            for (method, net) in &mut nets {
                let start = Instant::now();
                let beats = beats(net, &spectrogram)?;
                let beats: Vec<String> = beats.iter().map(|b| format!("{b:.3}")).collect();
                line(&head, method, start, &format!(r#""front":{front:.3},"beats":[{}]"#, beats.join(",")));
            }
        }
    }
    Ok(())
}

fn line(head: &str, method: &str, start: Instant, rest: &str) {
    let took = start.elapsed().as_secs_f64();
    println!(r#"{{{head},"method":"{method}","took":{took:.3},"peak_mb":{:.0},{rest}}}"#, peak_mb());
}

/// The whole song, or `part` seconds from its middle.
fn middle(song: &Pcm, part: &str) -> Res<Pcm> {
    if part == "full" {
        return Ok(song.clone());
    }
    let want = (part.parse::<f64>()? * f64::from(song.rate)) as usize;
    let from = song.samples.len().saturating_sub(want) / 2;
    let to = (from + want).min(song.samples.len());
    Ok(Pcm { samples: song.samples[from..to].to_vec(), rate: song.rate, channels: 1 })
}

/// The log-mel frames, 50 a second, computed 30 s at a time with a second of sound on each side
/// (the graph pads the edges of what it is given).
fn spectrogram(mel: &mut Session, samples: &[f32]) -> Res<Vec<f32>> {
    const OWN: usize = 1500;
    const SIDE: usize = 50;
    let total = 1 + samples.len() / HOP;
    let mut frames = Vec::with_capacity(total * MELS);
    let mut first = 0;
    while first < total {
        let last = (first + OWN).min(total);
        let from = first.saturating_sub(SIDE);
        let end = if last + SIDE >= total { samples.len() } else { (last + SIDE) * HOP };
        let piece = samples[from * HOP..end].to_vec();
        let input = Tensor::from_array(([1, piece.len()], piece))?;
        let out = mel.run(ort::inputs!["audio_pcm" => input])?;
        let (_, data) = out["mel_spectrogram"].try_extract_tensor::<f32>()?;
        frames.extend_from_slice(&data[(first - from) * MELS..(last - from) * MELS]);
        first = last;
    }
    Ok(frames)
}

/// The beats in seconds: the network over windows of 30 s as its authors run it (the edges of a
/// window dropped, the last one moved back to the song's end), then the peaks over 0.
fn beats(net: &mut Session, frames: &[f32]) -> Res<Vec<f64>> {
    let total = frames.len() / MELS;
    let border = BORDER as isize;
    let mut starts = Vec::new();
    let mut at = -border;
    while at < total as isize - border {
        starts.push(at);
        at += STEP as isize;
    }
    if total > STEP && let Some(last) = starts.last_mut() {
        *last = total as isize - (CHUNK - BORDER) as isize;
    }
    let mut logits = vec![f32::MIN; total];
    for &start in starts.iter().rev() {
        let end = (start + CHUNK as isize).min(total as isize + border);
        let mut window = vec![0.0; (end - start) as usize * MELS];
        for t in start.max(0)..end.min(total as isize) {
            let (to, from) = ((t - start) as usize * MELS, t as usize * MELS);
            window[to..to + MELS].copy_from_slice(&frames[from..from + MELS]);
        }
        let input = Tensor::from_array(([1, (end - start) as usize, MELS], window))?;
        let out = net.run(ort::inputs!["spectrogram" => input])?;
        let name = if out.contains_key("beat") { "beat" } else { "beat_logits" };
        let (_, data) = out[name].try_extract_tensor::<f32>()?;
        for i in BORDER..data.len() - BORDER {
            let t = start + i as isize;
            if (0..total as isize).contains(&t) {
                logits[t as usize] = data[i];
            }
        }
    }
    let mut peaks: Vec<(f64, f64)> = Vec::new();
    for i in 0..total {
        let around = &logits[i.saturating_sub(3)..(i + 4).min(total)];
        if logits[i] <= 0.0 || around.iter().any(|v| *v > logits[i]) {
            continue;
        }
        let i = i as f64;
        match peaks.last_mut() {
            Some((mean, n)) if i - *mean <= 1.0 => {
                *n += 1.0;
                *mean += (i - *mean) / *n;
            }
            _ => peaks.push((i, 1.0)),
        }
    }
    Ok(peaks.into_iter().map(|(frame, _)| frame / 50.0).collect())
}

/// The most memory this process has held, in MB.
fn peak_mb() -> f64 {
    let status = std::fs::read_to_string("/proc/self/status").unwrap_or_default();
    let line = status.lines().find_map(|l| l.strip_prefix("VmHWM:"));
    line.and_then(|l| l.split_whitespace().next()?.parse::<f64>().ok()).map_or(0.0, |kb| kb / 1024.0)
}
