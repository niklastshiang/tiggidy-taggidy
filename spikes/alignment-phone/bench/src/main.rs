//! Spike: how long do vocal separation (htdemucs) and the CTC aligner (MMS) take on a phone?
//!
//! Measuring probe only, not product code. The input is noise: the time of these networks does
//! not depend on what the audio contains. The accuracy of the alignment is measured elsewhere.
//!
//! Usage: bench <libonnxruntime.so> <models dir> <demucs|mms> <threads> <cpu|cpu-lean|xnnpack|nnapi> <runs> [mms chunk seconds]

use std::{error::Error, num::NonZeroUsize, time::Instant};

use ort::{ep, session::Session, value::Tensor};

const SONG_SECONDS: f64 = 240.0;
const DEMUCS_SAMPLES: usize = 343_980; // 7.8 s at 44.1 kHz, fixed by the model
const DEMUCS_OVERLAP: f64 = 0.25; // Demucs' default overlap between windows

/// Small deterministic noise generator, so that no dependency is needed.
struct Noise(u64);
impl Noise {
    fn fill(&mut self, n: usize, scale: f32, absolute: bool) -> Vec<f32> {
        (0..n)
            .map(|_| {
                self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
                let v = ((self.0 >> 40) as f32 / (1u64 << 24) as f32) * 2.0 - 1.0;
                if absolute { v.abs() * scale } else { v * scale }
            })
            .collect()
    }
}

/// Peak and current resident memory of this process in MB, from /proc.
fn memory_mb() -> (f64, f64) {
    let status = std::fs::read_to_string("/proc/self/status").unwrap_or_default();
    let field = |name: &str| {
        status
            .lines()
            .find(|l| l.starts_with(name))
            .and_then(|l| l.split_whitespace().nth(1))
            .and_then(|kb| kb.parse::<f64>().ok())
            .map_or(0.0, |kb| kb / 1024.0)
    };
    (field("VmHWM:"), field("VmRSS:"))
}

fn main() -> Result<(), Box<dyn Error>> {
    let a: Vec<String> = std::env::args().collect();
    if a.len() < 7 {
        return Err("usage: bench <libonnxruntime.so> <models dir> <demucs|mms> <threads> <cpu|cpu-lean|xnnpack|nnapi> <runs> [mms chunk seconds]".into());
    }
    let (lib, dir, what, provider) = (&a[1], &a[2], a[3].as_str(), a[5].as_str());
    let threads: usize = a[4].parse()?;
    let runs: usize = a[6].parse()?;
    let chunk_seconds: usize = a.get(7).map_or(Ok(10), |s| s.parse())?;

    let env = ort::init_from(lib)?.build()?;
    let mut builder = Session::builder(&env)?.with_intra_threads(threads).map_err(|e| e.to_string())?;
    builder = match provider {
        "cpu" => builder,
        // No memory arena and no memory pattern: slower allocation, but memory is given back.
        "cpu-lean" => builder
            .with_memory_pattern(false)
            .map_err(|e| e.to_string())?
            .with_execution_providers([ep::CPU::default().with_arena_allocator(false).build().error_on_failure()])
            .map_err(|e| e.to_string())?,
        "xnnpack" => builder
            .with_execution_providers([ep::XNNPACK::default()
                .with_intra_op_num_threads(NonZeroUsize::new(threads).ok_or("threads must be > 0")?)
                .build()
                .error_on_failure()])
            .map_err(|e| e.to_string())?,
        "nnapi" => builder
            .with_execution_providers([ep::NNAPI::default().build().error_on_failure()])
            .map_err(|e| e.to_string())?,
        other => return Err(format!("unknown provider {other}").into()),
    };

    let file = format!("{dir}/{}.onnx", if what == "demucs" { "htdemucs" } else { "mms" });
    let t = Instant::now();
    let mut session = builder.commit_from_file(&file)?;
    println!("{what} threads={threads} provider={provider} load={:.1}s", t.elapsed().as_secs_f64());

    let mut noise = Noise(1);
    let mut times = Vec::new();
    for run in 0..runs {
        let t = Instant::now();
        match what {
            "demucs" => {
                let mix = Tensor::from_array(([1usize, 2, DEMUCS_SAMPLES], noise.fill(2 * DEMUCS_SAMPLES, 0.1, false)))?;
                let mag = Tensor::from_array(([1usize, 4, 2048, 336], noise.fill(4 * 2048 * 336, 1.0, true)))?;
                let t = Instant::now();
                let out = session.run(ort::inputs!["mix" => mix, "mag" => mag])?;
                let (shape, _) = out["wave"].try_extract_tensor::<f32>()?;
                times.push(t.elapsed().as_secs_f64());
                if run == 0 {
                    println!("  output wave {shape:?}");
                }
            }
            "mms" => {
                let n = 16_000 * chunk_seconds;
                let audio = Tensor::from_array(([1usize, n], noise.fill(n, 0.1, false)))?;
                let t = Instant::now();
                let out = session.run(ort::inputs!["audio" => audio])?;
                let (shape, _) = out["logits"].try_extract_tensor::<f32>()?;
                times.push(t.elapsed().as_secs_f64());
                if run == 0 {
                    println!("  output logits {shape:?}");
                }
            }
            other => return Err(format!("unknown model {other}").into()),
        }
        let (peak, now) = memory_mb();
        println!(
            "  run {run}: {:.2}s (with input creation {:.2}s), memory now {now:.0} MB, peak {peak:.0} MB",
            times[run],
            t.elapsed().as_secs_f64()
        );
    }

    let fastest = times.iter().cloned().fold(f64::INFINITY, f64::min);
    let last = *times.last().ok_or("no runs")?;
    let per_song = |seconds_per_run: f64| match what {
        "demucs" => seconds_per_run * (SONG_SECONDS / (DEMUCS_SAMPLES as f64 / 44_100.0 * (1.0 - DEMUCS_OVERLAP))).ceil(),
        _ => seconds_per_run * SONG_SECONDS / chunk_seconds as f64,
    };
    println!(
        "  4-minute song: {:.0}s at the fastest run, {:.0}s at the last run (heat)",
        per_song(fastest),
        per_song(last)
    );
    Ok(())
}
