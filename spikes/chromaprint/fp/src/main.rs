//! identify-1: the fingerprint of a song's first 120 s, decoded as the app decodes it (the core's
//! `decode_source`, Symphonia) and computed by `rusty-chromaprint` with Chromaprint's default
//! algorithm (TEST2, as `fpcalc`). Prints one line: `duration_s<TAB>compressed<TAB>raw,raw,...`,
//! or `error<TAB>reason`.

use std::fs::File;
use std::path::Path;

use rusty_chromaprint::{Configuration, FingerprintCompressor, Fingerprinter};
use tiggidy_core::audio::decode_source;

const SECONDS: usize = 120;

fn main() {
    let path = std::env::args().nth(1).expect("a file");
    match fingerprint(Path::new(&path)) {
        Ok((duration, compressed, raw)) => {
            let raw: Vec<String> = raw.iter().map(u32::to_string).collect();
            println!("{duration}\t{compressed}\t{}", raw.join(","));
        }
        Err(reason) => println!("error\t{reason}"),
    }
}

fn fingerprint(path: &Path) -> Result<(u64, String, Vec<u32>), String> {
    let hint = path.extension().and_then(|e| e.to_str()).map(str::to_lowercase);
    let file = File::open(path).map_err(|e| e.to_string())?;
    let source = decode_source(file, hint.as_deref()).map_err(|e| format!("{e:?}"))?;
    let pcm = source.pcm;
    let channels = usize::from(pcm.channels);
    let frames = pcm.samples.len() / channels.max(1);
    let duration = (frames as u64) / u64::from(pcm.rate);
    let take = (SECONDS * pcm.rate as usize * channels).min(pcm.samples.len());
    let samples: Vec<i16> = pcm.samples[..take]
        .iter()
        .map(|s| (s.clamp(-1.0, 1.0) * f32::from(i16::MAX)) as i16)
        .collect();
    let config = Configuration::preset_test2();
    let mut printer = Fingerprinter::new(&config);
    printer.start(pcm.rate, u32::from(pcm.channels)).map_err(|e| format!("{e:?}"))?;
    printer.consume(&samples);
    printer.finish();
    let raw = printer.fingerprint().to_vec();
    let compressed = FingerprintCompressor::from(&config).compress(&raw);
    Ok((duration, base64_url(&compressed), raw))
}

/// URL-safe base64 without padding, as `fpcalc` prints it.
fn base64_url(bytes: &[u8]) -> String {
    const ALPHABET: &[u8; 64] =
        b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    let mut out = String::new();
    for chunk in bytes.chunks(3) {
        let n = chunk.iter().enumerate().fold(0u32, |n, (i, b)| n | u32::from(*b) << (16 - 8 * i));
        for i in 0..=chunk.len() {
            out.push(ALPHABET[(n >> (18 - 6 * i) & 63) as usize] as char);
        }
    }
    out
}
