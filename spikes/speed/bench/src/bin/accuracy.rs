//! The lines' times with each way of getting the vocals, over the songs of the alignment spike.
//!
//! accuracy <libonnxruntime.so> <eval.tsv> <models dir> <out dir> [part of a song's id ...]
//!
//! `eval.tsv` is `../alignment-quality/export_eval.py`'s. The models: `htdemucs.onnx`, `mms.onnx`,
//! `htd_16k.onnx`. Variants of pass A: `demucs` (the core's own separation, as the app), `overlap10`
//! (htdemucs with 10 % overlap), `htd`. Each also with the pieces left out whose vocals are quieter
//! than x dB below the song's loudest piece (`-skip30`, `-skip40`, `-skip50`): their frames count
//! as blank. Pass B (the mix) is the same for all.
//!
//! Per song `<out>/<id>.tsv`, tab-separated:
//! `T variant seconds-separation seconds-pass-a pieces-left-out pieces`
//! `G variant agreement confidence agreement-with-another-song's-text` (`-`: it does not fit in)
//! `R variant line start_s|-`
//! A song whose file is there is left out, so a run that was stopped goes on.

use std::fmt::Write as _;
use std::fs::File;
use std::path::Path;
use std::time::Instant;

use ort::{session::Session, value::Tensor};
use speed_spike::{Result, Setup, environment, htd, open};
use tiggidy_core::audio::{Pcm, Target, decode, resample, to_mono};
use tiggidy_core::lyrics::align::{MIN_PIECE_SAMPLES, PIECE_SAMPLES, SPEECH_RATE, agreement_share};
use tiggidy_core::lyrics::ctc::{Emissions, NETWORK_LABELS, align_lines, frame_to_ms};
use tiggidy_core::lyrics::separate::{
    BINS, FRAMES, MAG_LEN, Network, NetworkOutput, SEGMENT, SPEC_LEN, SeparateError, Stft,
    WAVE_LEN, separate,
};
use tiggidy_core::lyrics::text::clean_lines;
use tiggidy_core::models::networks::Logits;

const SKIPS: [(&str, f32); 3] = [("-skip30", 30.0), ("-skip40", 40.0), ("-skip50", 50.0)];

struct Song {
    id: String,
    path: String,
    lines: Vec<String>,
}

fn songs(text: &str) -> Result<Vec<Song>> {
    let mut songs: Vec<Song> = Vec::new();
    for row in text.lines() {
        match row.splitn(5, '\t').collect::<Vec<_>>()[..] {
            ["S", id, path, _, _] => songs.push(Song {
                id: id.into(),
                path: path.into(),
                lines: Vec::new(),
            }),
            ["L", _, line] => songs
                .last_mut()
                .ok_or("a line before a song")?
                .lines
                .push(line.into()),
            _ => return Err(format!("cannot parse {row:?}").into()),
        }
    }
    Ok(songs)
}

/// htdemucs in this program's runtime, which is one per process: the core would open its own.
struct Demucs(Session);

impl Demucs {
    fn window(&mut self, mix: &[f32], mag: &[f32]) -> Result<NetworkOutput> {
        let mix = Tensor::from_array(([1_usize, 2, SEGMENT], mix.to_vec()))?;
        let mag = Tensor::from_array(([1_usize, 4, BINS, FRAMES], mag.to_vec()))?;
        let outputs = self.0.run(ort::inputs!["mix" => mix, "mag" => mag])?;
        let mut result = NetworkOutput {
            spec: Vec::new(),
            wave: Vec::new(),
        };
        // Told apart by their rank, as the core does.
        for (_, value) in &outputs {
            let (shape, data) = value.try_extract_tensor::<f32>()?;
            match shape.len() {
                5 => result.spec = data.to_vec(),
                _ => result.wave = data.to_vec(),
            }
        }
        Ok(result)
    }
}

impl Network for Demucs {
    fn run(
        &mut self,
        mix: &[f32],
        mag: &[f32],
    ) -> std::result::Result<NetworkOutput, SeparateError> {
        self.window(mix, mag)
            .map_err(|e| SeparateError::Output(e.to_string()))
    }
}

/// The core's separation with another distance between the windows (the core's is fixed).
fn separate_every(stride: usize, pcm: &Pcm, network: &mut dyn Network) -> Result<Vec<f32>> {
    let frames = pcm.samples.len() / 2;
    let mut stft = Stft::new();
    let (mut out, mut sums) = (vec![0.0_f32; 2 * frames], vec![0.0_f32; frames]);
    let mut mag = vec![0.0; MAG_LEN];
    let mut time = vec![0.0; SEGMENT];
    for offset in (0..frames).step_by(stride) {
        let valid = SEGMENT.min(frames - offset);
        let mut mix = vec![0.0; 2 * SEGMENT];
        for (c, plane) in mix.chunks_mut(SEGMENT).enumerate() {
            for (i, slot) in plane[..valid].iter_mut().enumerate() {
                *slot = pcm.samples[2 * (offset + i) + c];
            }
            stft.analyse(plane, &mut mag, c);
        }
        let result = network.run(&mix, &mag).map_err(|e| e.to_string())?;
        assert_eq!((result.spec.len(), result.wave.len()), (SPEC_LEN, WAVE_LEN));
        let weight = |i: usize| (i + 1).min(SEGMENT - i) as f32;
        for c in 0..2 {
            stft.synthesise(&result.spec[3 * MAG_LEN..], c, &mut time);
            let wave = &result.wave[(6 + c) * SEGMENT..];
            for i in 0..valid {
                out[2 * (offset + i) + c] += weight(i) * (time[i] + wave[i]);
            }
        }
        for i in 0..valid {
            sums[offset + i] += weight(i);
        }
    }
    for (i, sample) in out.iter_mut().enumerate() {
        *sample /= sums[i / 2];
    }
    Ok(out)
}

fn speech(samples: Vec<f32>) -> Result<Vec<f32>> {
    let pcm = Pcm {
        samples,
        rate: 44_100,
        channels: 2,
    };
    Ok(resample(to_mono(pcm), SPEECH_RATE)
        .map_err(|e| e.to_string())?
        .samples)
}

/// One piece as the core gives it to MMS: zero mean, unit variance.
fn logits(mms: &mut Session, piece: &[f32]) -> Result<Logits> {
    let n = piece.len() as f32;
    let mean = piece.iter().sum::<f32>() / n;
    let variance = piece.iter().map(|x| (x - mean).powi(2)).sum::<f32>() / n;
    let scale = (variance + 1e-7).sqrt();
    let audio: Vec<f32> = piece.iter().map(|x| (x - mean) / scale).collect();
    let input = Tensor::from_array(([1_usize, audio.len()], audio))?;
    let outputs = mms.run(ort::inputs!["audio" => input])?;
    let (_, value) = outputs.iter().next().ok_or("no output")?;
    let (shape, data) = value.try_extract_tensor::<f32>()?;
    Ok(Logits {
        frames: usize::try_from(shape[1])?,
        labels: usize::try_from(shape[2])?,
        data: data.to_vec(),
    })
}

/// A pass over the song: each piece's scores and its level.
fn pass(mms: &mut Session, audio: &[f32]) -> Result<Vec<(Logits, f32)>> {
    audio
        .chunks(PIECE_SAMPLES)
        .filter(|piece| piece.len() >= MIN_PIECE_SAMPLES)
        .map(|piece| {
            let power = piece.iter().map(|x| x * x).sum::<f32>() / piece.len() as f32;
            Ok((logits(mms, piece)?, power.sqrt()))
        })
        .collect()
}

/// The scores of a piece nobody sings in: blank, for certain.
fn blank(frames: usize) -> Logits {
    let mut data = vec![0.0; frames * NETWORK_LABELS];
    data.iter_mut()
        .step_by(NETWORK_LABELS)
        .for_each(|score| *score = 30.0);
    Logits {
        frames,
        labels: NETWORK_LABELS,
        data,
    }
}

struct Heard {
    emissions: Emissions,
    frames: Vec<usize>,
    left_out: usize,
}

/// The pass's emissions, without the pieces more than `below` dB under the loudest one.
fn heard(pieces: &[(Logits, f32)], below: Option<f32>) -> Result<Heard> {
    let loudest = pieces.iter().map(|p| p.1).fold(0.0, f32::max);
    let floor = below.map_or(-1.0, |db| loudest * 10_f32.powf(-db / 20.0));
    let mut all = Heard {
        emissions: Emissions::default(),
        frames: Vec::new(),
        left_out: 0,
    };
    for (scores, level) in pieces {
        let next = if *level < floor {
            all.left_out += 1;
            Emissions::from_logits(&blank(scores.frames))
        } else {
            Emissions::from_logits(scores)
        }
        .map_err(|e| e.to_string())?;
        all.frames.push(next.frames());
        all.emissions.append(&next);
    }
    Ok(all)
}

/// Each line's start in ms, and the mean confidence; `None` when the text is too long.
fn starts(heard: &Heard, lines: &[&str]) -> Option<(Vec<Option<u64>>, f64)> {
    let aligned = align_lines(&heard.emissions, lines).ok()?;
    let sure: Vec<f64> = aligned.iter().flatten().map(|l| l.confidence).collect();
    let mean = sure.iter().sum::<f64>() / sure.len().max(1) as f64;
    let at = |l: &Option<_>| frame_to_ms(&heard.frames, l.as_ref().map(start)?);
    Some((aligned.iter().map(at).collect(), mean))
}

fn start(line: &tiggidy_core::lyrics::ctc::LineAlignment) -> usize {
    line.start_frame
}

fn agreement(a: &Heard, b: &Heard, lines: &[&str]) -> Option<f32> {
    let (a, b) = (starts(a, lines)?.0, starts(b, lines)?.0);
    agreement_share(a.into_iter().zip(b))
}

fn main() -> Result<()> {
    let args: Vec<String> = std::env::args().collect();
    let [_, library, eval, models, out, only @ ..] = &args[..] else {
        return Err("usage: accuracy <lib> <eval.tsv> <models> <out> [song ...]".into());
    };
    let models = Path::new(models);
    std::fs::create_dir_all(out)?;
    let songs = songs(&std::fs::read_to_string(eval)?)?;
    let environment = environment(library)?;
    let threads = std::thread::available_parallelism()?.get();
    let setup = |lean| Setup {
        threads,
        block: 0,
        lean,
    };
    for (n, song) in songs.iter().enumerate() {
        let file = Path::new(out).join(format!("{}.tsv", song.id));
        if file.exists() || !(only.is_empty() || only.iter().any(|o| song.id.contains(o.as_str())))
        {
            continue;
        }
        eprintln!("{}", song.id);
        let hint = Path::new(&song.path).extension().and_then(|e| e.to_str());
        let source = decode(File::open(&song.path)?, hint, Target::Separation)?;
        let offset = u64::from(source.leading_offset_ms);
        let mix = source.pcm;

        let mut vocals: Vec<(&str, Vec<f32>, f64)> = Vec::new();
        {
            let session = open(&environment, &models.join("htdemucs.onnx"), setup(true))?;
            let mut demucs = Demucs(session);
            let t = Instant::now();
            let voice = separate(&mix, &mut demucs, &|_, _| (), &|| false)?;
            vocals.push(("demucs", voice.samples, t.elapsed().as_secs_f64()));
            let t = Instant::now();
            let voice = separate_every(SEGMENT / 10 * 9, &mix, &mut demucs)?;
            vocals.push(("overlap10", voice, t.elapsed().as_secs_f64()));
        }
        {
            let mut session = open(&environment, &models.join("htd_16k.onnx"), setup(true))?;
            let t = Instant::now();
            let voice = htd::separate(&mut session, &mix.samples)?;
            vocals.push(("htd", voice, t.elapsed().as_secs_f64()));
        }

        let cleaned = clean_lines(&song.lines.join("\n")).map_err(|e| e.to_string())?;
        let lines: Vec<&str> = cleaned.iter().map(|l| l.normalised.as_str()).collect();
        let other = &songs[(n + 1) % songs.len()];
        let other = clean_lines(&other.lines.join("\n")).map_err(|e| e.to_string())?;
        let other: Vec<&str> = other.iter().map(|l| l.normalised.as_str()).collect();

        let mut mms = open(&environment, &models.join("mms.onnx"), setup(false))?;
        let b = heard(&pass(&mut mms, &speech(mix.samples)?)?, None)?;
        let mut text = String::new();
        for (name, voice, separation) in vocals {
            let voice = speech(voice)?;
            let t = Instant::now();
            let pieces = pass(&mut mms, &voice)?;
            let seconds = t.elapsed().as_secs_f64();
            for (suffix, below) in [("", None)]
                .into_iter()
                .chain(SKIPS.map(|(suffix, db)| (suffix, Some(db))))
            {
                let a = heard(&pieces, below)?;
                let (times, sure) = starts(&a, &lines).ok_or("the text does not fit in")?;
                let share = |lines: &[&str]| {
                    agreement(&a, &b, lines).map_or("-".into(), |share| format!("{share:.3}"))
                };
                writeln!(
                    text,
                    "T\t{name}{suffix}\t{separation:.1}\t{seconds:.1}\t{}\t{}",
                    a.left_out,
                    pieces.len()
                )?;
                writeln!(
                    text,
                    "G\t{name}{suffix}\t{}\t{sure:.3}\t{}",
                    share(&lines),
                    share(&other)
                )?;
                // Every reference line, found again by its text, in order (cleaning may drop some).
                let mut next = 0;
                for (i, line) in song.lines.iter().enumerate() {
                    let found = cleaned[next..].iter().position(|l| l.text == line.trim());
                    let at = found.and_then(|p| {
                        next += p + 1;
                        times[next - 1]
                    });
                    let at = at.map_or("-".into(), |ms| {
                        format!("{:.3}", ms.saturating_sub(offset) as f64 / 1000.0)
                    });
                    writeln!(text, "R\t{name}{suffix}\t{i}\t{at}")?;
                }
            }
        }
        // Complete or not there at all: a stopped run must not leave half a song.
        let part = file.with_extension("part");
        std::fs::write(&part, text)?;
        std::fs::rename(part, file)?;
    }
    Ok(())
}
