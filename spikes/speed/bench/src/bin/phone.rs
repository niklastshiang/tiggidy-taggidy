//! How long one step of a network takes with the settings under test. The input is noise: the time
//! does not depend on what the audio contains. Which cores it may use is `taskset`'s business.
//!
//! phone <libonnxruntime.so> <model.onnx> <demucs|htd|mms> <threads> <block base> <runs>
//!
//! Prints one tab-separated row: model, threads, block, seconds to open, the median and the slowest
//! run without the first, the peak memory in MB, and the projection to a song of 4 minutes in s.

use std::path::Path;
use std::time::Instant;

use ort::value::Tensor;
use speed_spike::{Result, Setup, environment, htd, open};

fn noise(n: usize, seed: &mut u64) -> Vec<f32> {
    (0..n)
        .map(|_| {
            *seed = seed
                .wrapping_mul(6_364_136_223_846_793_005)
                .wrapping_add(1_442_695_040_888_963_407);
            ((*seed >> 40) as f32 / (1_u64 << 23) as f32 - 1.0) * 0.1
        })
        .collect()
}

fn peak_mb() -> u64 {
    std::fs::read_to_string("/proc/self/status")
        .unwrap_or_default()
        .lines()
        .find_map(|l| l.strip_prefix("VmHWM:"))
        .and_then(|l| l.split_whitespace().next()?.parse::<u64>().ok())
        .map_or(0, |kb| kb / 1024)
}

fn main() -> Result<()> {
    let args: Vec<String> = std::env::args().collect();
    let [_, library, model, what, threads, block, runs] = &args[..] else {
        return Err("usage: phone <lib> <model> <demucs|htd|mms> <threads> <block> <runs>".into());
    };
    // Steps in a song of 240 s: windows with 25 % overlap, chunks without, two passes of pieces.
    let steps = match what.as_str() {
        "demucs" => 42.0,
        "htd" => 31.0,
        "mms" => 48.0,
        _ => return Err(format!("unknown network {what}").into()),
    };
    let setup = Setup {
        threads: threads.parse()?,
        block: block.parse()?,
        lean: what != "mms",
    };
    let runs: usize = runs.parse()?;
    if runs < 2 {
        return Err("at least two runs, the first does not count".into());
    }
    let environment = environment(library)?;
    let started = Instant::now();
    let mut session = open(&environment, Path::new(model), setup)?;
    let opened = started.elapsed().as_secs_f64();
    let mut seed = 1;
    let mut times = Vec::new();
    for _ in 0..runs {
        times.push(match what.as_str() {
            "demucs" => {
                let mix = Tensor::from_array(([1_usize, 2, 343_980], noise(687_960, &mut seed)))?;
                let mag = noise(4 * 2048 * 336, &mut seed);
                let mag = Tensor::from_array(([1_usize, 4, 2048, 336], mag))?;
                let t = Instant::now();
                session.run(ort::inputs!["mix" => mix, "mag" => mag])?;
                t.elapsed()
            }
            "htd" => {
                let spec = noise(htd::VALUES, &mut seed);
                let t = Instant::now();
                htd::run(&mut session, spec)?;
                t.elapsed()
            }
            _ => {
                let audio = Tensor::from_array(([1_usize, 160_000], noise(160_000, &mut seed)))?;
                let t = Instant::now();
                session.run(ort::inputs!["audio" => audio])?;
                t.elapsed()
            }
        });
    }
    let mut kept: Vec<f64> = times[1..].iter().map(|t| t.as_secs_f64()).collect();
    kept.sort_by(f64::total_cmp);
    let (median, slowest) = (kept[kept.len() / 2], kept[kept.len() - 1]);
    println!(
        "{what}\t{threads}\t{block}\t{opened:.2}\t{median:.2}\t{slowest:.2}\t{}\t{:.0}",
        peak_mb(),
        median * steps
    );
    Ok(())
}
