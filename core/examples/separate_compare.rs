//! Desktop check of `lyrics::separate` against Demucs' own code (not part of CI): decodes the
//! first seconds of a song, writes them as raw little-endian f32 (interleaved stereo, 44.1 kHz),
//! separates the vocals with the real `htdemucs.onnx` and writes them the same way. Compare with
//! `spikes/alignment-quality/separate_reference.py`.
//!
//! `separate_compare <song> <htdemucs.onnx> <input.f32> <vocals.f32> [seconds]`, with
//! `ORT_DYLIB_PATH` naming the host's `libonnxruntime.so` (`scripts/onnxruntime.sh`).

use std::error::Error;
use std::fs::File;
use std::path::Path;
use std::time::Instant;

use tiggidy_core::audio::{Target, decode};
use tiggidy_core::lyrics::separate::separate;
use tiggidy_core::models::networks::Demucs;
use tiggidy_core::models::{Settings, init_runtime};

fn write_raw(path: &str, samples: &[f32]) -> std::io::Result<()> {
    let bytes: Vec<u8> = samples.iter().flat_map(|s| s.to_le_bytes()).collect();
    std::fs::write(path, bytes)
}

fn main() -> Result<(), Box<dyn Error>> {
    let args: Vec<String> = std::env::args().collect();
    let [_, song, model, input, output, rest @ ..] = &args[..] else {
        return Err(
            "usage: separate_compare <song> <model> <input.f32> <vocals.f32> [seconds]".into(),
        );
    };
    let seconds: usize = rest.first().map_or(Ok(30), |s| s.parse())?;
    let hint = Path::new(song).extension().and_then(|e| e.to_str());
    let mut pcm = decode(File::open(song)?, hint, Target::Separation)?.pcm;
    pcm.samples.truncate(seconds * 44_100 * 2);
    write_raw(input, &pcm.samples)?;

    init_runtime(Path::new(&std::env::var("ORT_DYLIB_PATH")?))?;
    let mut network = Demucs::open(
        Path::new(model),
        Settings {
            threads: 0,
            lean_memory: true,
        },
    )?;
    let started = Instant::now();
    let vocals = separate(
        &pcm,
        &mut network,
        &|done, total| eprintln!("window {done}/{total}"),
        &|| false,
    )?;
    eprintln!("separated in {:.1} s", started.elapsed().as_secs_f64());
    write_raw(output, &vocals.samples)?;

    let energy = |x: &[f32]| x.iter().map(|v| f64::from(*v).powi(2)).sum::<f64>();
    eprintln!(
        "vocals energy / mix energy: {:.3}",
        energy(&vocals.samples) / energy(&pcm.samples)
    );
    Ok(())
}
