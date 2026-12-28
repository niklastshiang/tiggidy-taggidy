//! The fingerprint `AcoustID` is asked with (SPEC-identify rule 4, identify-9). Spike identify-1
//! (`spikes/chromaprint/RESULTS.md`) found `rusty-chromaprint` over this decoding to give the same
//! `AcoustID` answers as `fpcalc` for every one of 20 songs.

use std::io::{Read, Seek};

use rusty_chromaprint::{Configuration, FingerprintCompressor, Fingerprinter};

use super::IdentifyError;
use crate::audio::{Pcm, decode_head};
use crate::tags::fd::duplicate;

/// Seconds of the song's start that make its fingerprint, as `fpcalc`'s default.
pub const SECONDS: u32 = 120;

/// The raw fingerprint of the song's first [`SECONDS`], by Chromaprint's default algorithm.
///
/// # Errors
///
/// `Audio` when the song does not decode or is too short (under about 3 s) for a fingerprint:
/// `AcoustID` refuses an empty one.
pub fn raw_fingerprint<R: Read + Seek + Send + Sync + 'static>(
    reader: R,
    hint: Option<&str>,
) -> Result<Vec<u32>, IdentifyError> {
    let pcm = decode_head(reader, hint, SECONDS)
        .map_err(|error| IdentifyError::Audio(error.to_string()))?
        .pcm;
    fingerprint_of(&pcm)
}

/// The raw fingerprint of decoded sound.
///
/// # Errors
///
/// `Audio` when it is too short (under about 3 s) or of a shape Chromaprint does not take.
pub fn fingerprint_of(pcm: &Pcm) -> Result<Vec<u32>, IdentifyError> {
    // Chromaprint takes 16-bit samples, as `fpcalc` gets them from FFmpeg.
    let samples: Vec<i16> = pcm.samples.iter().map(|&s| to_i16(s)).collect();
    let config = Configuration::preset_test2();
    let mut printer = Fingerprinter::new(&config);
    printer
        .start(pcm.rate, u32::from(pcm.channels))
        .map_err(|error| IdentifyError::Audio(format!("{error:?}")))?;
    printer.consume(&samples);
    printer.finish();
    let raw = printer.fingerprint();
    if raw.is_empty() {
        return Err(IdentifyError::Audio("too short for a fingerprint".into()));
    }
    Ok(raw.to_vec())
}

/// A sample between -1.0 and 1.0 as 16 bits, the inverse of the decoder's division by 32768,
/// rounded to the nearest.
///
/// Without a cast (Clippy's truncation lints): a whole number between -32768 and 32767 plus
/// 1.5 * 2^23 is a float whose spacing is exactly 1, so the addition rounds it, and the low
/// 16 bits of its mantissa hold the number in two's complement.
fn to_i16(sample: f32) -> i16 {
    const ROUNDER: f32 = 12_582_912.0;
    let scaled = (sample * 32_768.0).clamp(-32_768.0, 32_767.0);
    let low = u16::try_from((scaled + ROUNDER).to_bits() & 0xFFFF).unwrap_or_default();
    i16::from_ne_bytes(low.to_ne_bytes())
}

/// A raw fingerprint compressed by Chromaprint's default algorithm and encoded in URL-safe
/// base64 without padding, as `fpcalc` prints it and `AcoustID` takes it.
#[must_use]
pub fn compress(raw: &[u32]) -> String {
    let config = Configuration::preset_test2();
    base64_url(&FingerprintCompressor::from(&config).compress(raw))
}

/// URL-safe base64 without padding.
fn base64_url(bytes: &[u8]) -> String {
    const ALPHABET: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    let mut out = String::with_capacity(bytes.len().div_ceil(3) * 4);
    for chunk in bytes.chunks(3) {
        let n = chunk
            .iter()
            .enumerate()
            .fold(0_u32, |n, (i, &b)| n | u32::from(b) << (16 - 8 * i));
        for i in 0..=chunk.len() {
            out.push(char::from(ALPHABET[(n >> (18 - 6 * i) & 63) as usize]));
        }
    }
    out
}

/// The fingerprint of the song open as `fd`, compressed as `AcoustID` takes it.
///
/// # Errors
///
/// `Audio` when the song does not decode or cannot be read.
#[uniffi::export]
pub fn fingerprint(fd: i32) -> Result<String, IdentifyError> {
    let file = duplicate(fd).map_err(|error| IdentifyError::Audio(error.to_string()))?;
    Ok(compress(&raw_fingerprint(file, None)?))
}

#[cfg(test)]
mod tests {
    use super::to_i16;

    /// The fingerprint is the same for a wave and its mirror image, so only this tells the sign.
    #[test]
    fn a_sample_is_its_16_bit_number_rounded_and_held_at_the_ends() {
        for number in [-32_768_i16, -12_345, -1, 0, 1, 12_345, 32_767] {
            assert_eq!(to_i16(f32::from(number) / 32_768.0), number);
        }
        assert_eq!(to_i16(1.0), 32_767);
        assert_eq!(to_i16(-1.5), -32_768);
        assert_eq!(to_i16(100.4 / 32_768.0), 100);
        assert_eq!(to_i16(-100.6 / 32_768.0), -101);
    }
}
