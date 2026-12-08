//! genre-mood: how long the two genre models take for one song of 4 minutes, and the memory they need.
//! The input is made up (the time does not depend on it), so no music goes to the phone.
//!
//! Usage: `genre-mood-bench <libonnxruntime.so> <model.onnx> <threads> <small|large> <runs>`

use std::error::Error;
use std::fs::read_to_string;
use std::time::Instant;

use ort::{session::Session, value::Tensor};

fn main() -> Result<(), Box<dyn Error>> {
    let args: Vec<String> = std::env::args().collect();
    let [_, lib, model, threads, kind, runs] = args.as_slice() else {
        return Err("usage: genre-mood-bench <libonnxruntime.so> <model> <threads> <small|large> <runs>".into());
    };
    let env = ort::init_from(lib)?.build()?;
    let began = Instant::now();
    let mut net: Session = Session::builder(&env)?
        .with_intra_threads(threads.parse()?)
        .map_err(|e| e.to_string())?
        .commit_from_file(model)?;
    println!("load {:.2} s", began.elapsed().as_secs_f32());
    // 240 s at 62.5 rows a second: patches of 128 rows every 64, 16 at a time; or three windows of 30 s.
    let (shape, calls) = if kind == "small" { ([16, 128, 96], 15) } else { ([1, 1876, 96], 3) };
    let size: usize = shape.iter().product();
    let data: Vec<f32> = (0..size).map(|i| ((i * 7919) % 1000) as f32 / 400.0).collect();
    for run in 0..runs.parse::<usize>()? {
        let began = Instant::now();
        for _ in 0..calls {
            net.run(ort::inputs![Tensor::from_array((shape, data.clone()))?])?;
        }
        println!("run {run}: {:.2} s a song", began.elapsed().as_secs_f32());
    }
    let status = read_to_string("/proc/self/status")?;
    println!("{}", status.lines().find(|l| l.starts_with("VmHWM")).unwrap_or("no VmHWM"));
    Ok(())
}
