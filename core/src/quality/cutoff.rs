//! The spectral cutoff estimator of Mornye, ported to this crate.
//!
//! This file is a port of the function `estimate_spectral_cutoff` (with its helpers
//! `window_slice`, `percentile_index`, `median_into` and `tail_percentiles_into`) from the
//! repository `mornyeapp/Mornye`, file `rust_backend/crates/core/src/native_audio_analysis.rs`,
//! read on 2026-12-11. The original is licensed under LGPL-3.0; this file stays under LGPL-3.0 as
//! a part of this GPL-3.0-or-later app (SPEC-quality-check, decision 1). The steps and constants
//! are the original's; the changes are listed under "Changes" below.
//!
//! Input: an 8-bit intensity image over a range of 120 dB (`(dB + 120) / 120 * 255`), row-major,
//! one row per frequency with index 0 at the top (the highest frequency), one column per time
//! frame, and the frequency in Hz of the image's top edge. Output: the cutoff in Hz, the maximum
//! frequency when the spectrum has no edge, or none when there is too little signal to say.
//!
//! Changes against the original:
//! - The cancellation callback (`check`) is gone; the estimator is a pure function of the image.
//! - The size limit (4 MiB of pixels) and an overflowing `width * height` give the error
//!   [`PlaneTooLarge`] instead of a `String`.
//! - `as` conversions between integers and floats, which this repository's clippy settings
//!   reject and may not be suppressed, go through [`count_f64`], [`whole`] and [`signed`]. They
//!   give the same values as `as` for everything an image can produce; a count above `u32::MAX`
//!   (only reachable with a maximum frequency near zero) is cut to `u32::MAX` instead of the
//!   exact value.
//! - The histogram loop walks the byte values with `zip` instead of an index cast; the first
//!   value whose cumulative count passes the target is the same.
//! - The one function of the original is split into steps (`column_profile`, `smoothed_profile`,
//!   `levels`, `sharp_edge`, `shallow_edge`, `full_band`) for clippy's length limit; the order of
//!   the steps and every comparison are kept.

/// The most pixels an image may have (the original's `MAX_SPECTRAL_BYTES`).
pub(super) const MAX_PIXELS: usize = 4 << 20;

/// The image has more pixels than the estimator accepts, or its size overflows.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PlaneTooLarge;

/// `n` as a float; counts above `u32::MAX` are cut to it.
fn count_f64(n: usize) -> f64 {
    f64::from(u32::try_from(n).unwrap_or(u32::MAX))
}

/// A float that holds a whole number (after `floor`, `ceil` or `round`) as an index, like
/// `as usize`: negative and NaN give 0, the fraction is dropped, above `u32::MAX` gives `u32::MAX`.
pub(super) fn whole(x: f64) -> usize {
    let cap = f64::from(u32::MAX);
    if x.is_nan() || x < 1.0 {
        return 0;
    }
    if x >= cap {
        return usize::try_from(u32::MAX).unwrap_or(usize::MAX);
    }
    let bits = x.to_bits();
    let exponent = (bits >> 52) & 0x7ff;
    let mantissa = (bits & ((1 << 52) - 1)) | (1 << 52);
    // 1 <= x < 2^32, so the exponent is 1023..=1054 and the shift is 21..=52.
    let shift = 52 - (exponent - 1023);
    usize::try_from(mantissa >> shift).unwrap_or(usize::MAX)
}

/// An index as a signed one.
fn signed(n: usize) -> isize {
    isize::try_from(n).unwrap_or(isize::MAX)
}

fn window_slice(values: &[f64], start: isize, end: isize) -> &[f64] {
    let begin = usize::try_from(start.max(0)).unwrap_or(0).min(values.len());
    let end = usize::try_from(end.max(0))
        .unwrap_or(0)
        .clamp(begin, values.len());
    &values[begin..end]
}

fn percentile_index(len: usize, fraction: f64) -> usize {
    whole((count_f64(len - 1) * fraction).round())
}

fn median_into(values: &[f64], start: isize, end: isize, scratch: &mut Vec<f64>) -> f64 {
    let slice = window_slice(values, start, end);
    if slice.is_empty() {
        return 0.0;
    }
    scratch.clear();
    scratch.extend_from_slice(slice);
    let idx = percentile_index(scratch.len(), 0.5);
    *scratch.select_nth_unstable_by(idx, f64::total_cmp).1
}

/// Evaluates the 50th percentile first and only selects the 20th and 80th percentiles when the
/// caller needs the spread.
fn tail_percentiles_into(
    values: &[f64],
    start: isize,
    end: isize,
    scratch: &mut Vec<f64>,
    check_median: impl FnOnce(f64) -> bool,
) -> Option<(f64, f64, f64)> {
    let slice = window_slice(values, start, end);
    if slice.is_empty() {
        return check_median(0.0).then_some((0.0, 0.0, 0.0));
    }
    scratch.clear();
    scratch.extend_from_slice(slice);
    let len = scratch.len();
    let idx50 = percentile_index(len, 0.50);
    let p50 = *scratch.select_nth_unstable_by(idx50, f64::total_cmp).1;
    if !check_median(p50) {
        return None;
    }
    let idx20 = percentile_index(len, 0.20);
    let p20 = if idx20 == idx50 {
        p50
    } else {
        *scratch[..idx50]
            .select_nth_unstable_by(idx20, f64::total_cmp)
            .1
    };
    let idx80 = percentile_index(len, 0.80);
    let p80 = if idx80 == idx50 {
        p50
    } else {
        *scratch[idx50 + 1..]
            .select_nth_unstable_by(idx80 - idx50 - 1, f64::total_cmp)
            .1
    };
    Some((p20, p50, p80))
}

/// Per frequency (index 0 = lowest), the intensity that 90 % of the frames stay at or below.
fn column_profile(intensity: &[u8], width: usize, height: usize) -> Vec<f64> {
    let mut profile = vec![0.0; height];
    let target = whole((count_f64(width) * 0.90).floor());
    for y in 0..height {
        let mut histogram = [0_usize; 256];
        for x in 0..width {
            histogram[usize::from(intensity[y * width + x])] += 1;
        }
        let mut cumulative = 0;
        for (value, count) in (0_u8..=255).zip(histogram) {
            cumulative += count;
            if cumulative > target {
                profile[height - y - 1] = f64::from(value);
                break;
            }
        }
    }
    profile
}

/// The profile with its fine lines (a median over 250 Hz) taken out, then a moving average over
/// 50 Hz either side.
fn smoothed_profile(profile: &[f64], hz_per_row: f64, scratch: &mut Vec<f64>) -> Vec<f64> {
    let height = profile.len();
    // A radius larger than the image samples the entire same bounded window; cap it before
    // integer conversion, including tiny malformed frequencies.
    let line_radius = signed(whole(
        (250.0 / hz_per_row).ceil().max(1.0).min(count_f64(height)),
    ));
    let mut broadband = vec![0.0; height];
    for (index, value) in broadband.iter_mut().enumerate() {
        *value = median_into(
            profile,
            signed(index) - line_radius,
            signed(index) + line_radius + 1,
            scratch,
        );
    }
    let smoothing_radius = whole((50.0 / hz_per_row).ceil().max(1.0).min(count_f64(height)));
    let mut smoothed = vec![0.0; height];
    let (mut running, mut begin, mut end) = (0.0, 0_usize, 0_usize);
    for (index, value) in smoothed.iter_mut().enumerate() {
        let desired_begin = index.saturating_sub(smoothing_radius);
        let desired_end = (index.saturating_add(smoothing_radius)).min(height - 1);
        while end <= desired_end {
            running += broadband[end];
            end += 1;
        }
        while begin < desired_begin {
            running -= broadband[begin];
            begin += 1;
        }
        *value = running / count_f64(end - begin);
    }
    smoothed
}

/// The 10th and the 95th percentile of the smoothed profile between 5 % and 95 % of its height.
fn levels(smoothed: &[f64], scratch: &mut Vec<f64>) -> (f64, f64) {
    let height = count_f64(smoothed.len());
    let central_slice = window_slice(
        smoothed,
        signed(whole((height * 0.05).floor())),
        signed(whole((height * 0.95).ceil())),
    );
    if central_slice.is_empty() {
        return (0.0, 0.0);
    }
    scratch.clear();
    scratch.extend_from_slice(central_slice);
    let len = scratch.len();
    let idx_high = percentile_index(len, 0.95);
    let high = *scratch.select_nth_unstable_by(idx_high, f64::total_cmp).1;
    let idx_low = percentile_index(len, 0.10);
    let low = if idx_low == idx_high {
        high
    } else {
        *scratch[..idx_high]
            .select_nth_unstable_by(idx_low, f64::total_cmp)
            .1
    };
    (low, high)
}

/// The median of the smoothed profile between two fractions of its height.
fn band_median(smoothed: &[f64], from: f64, to: f64, scratch: &mut Vec<f64>) -> f64 {
    let height = count_f64(smoothed.len());
    median_into(
        smoothed,
        signed(whole((height * from).floor())),
        signed(whole((height * to).floor())).max(1),
        scratch,
    )
}

/// The rows (one row is `hz_per_row` Hz) the search is laid out in.
struct Search {
    hz_per_row: f64,
    max_frequency: f64,
    edge_rows: usize,
    start: usize,
    end: usize,
    gap_rows: isize,
    support_rows: isize,
    span: f64,
    spread_limit: f64,
}

/// First pass: the steepest falls over `edge_rows`, the steepest first, each checked against the
/// level below, above and further below.
fn sharp_edge(smoothed: &[f64], search: &Search, scratch: &mut Vec<f64>) -> Option<f64> {
    let height = smoothed.len();
    let edge_rows = search.edge_rows;
    let fall = |index: usize| smoothed[index] - smoothed[index + edge_rows];
    let mut candidates: Vec<usize> = (search.start..search.end)
        .filter(|index| fall(*index) > 0.0)
        .collect();
    candidates.sort_by(|a, b| fall(*b).total_cmp(&fall(*a)));
    let minimum_drop = 6.0_f64.max(search.span * 0.18);
    for start in candidates {
        if fall(start) < minimum_drop * 0.60 {
            break;
        }
        let edge = signed(whole(
            (count_f64(start) + count_f64(edge_rows) / 2.0).round(),
        ));
        let below_end = edge - search.gap_rows;
        let below_start = (below_end - search.support_rows).max(0);
        let above_start = edge + search.gap_rows;
        let above_end = (above_start + search.support_rows).min(signed(height));
        if below_end > below_start && above_end > above_start {
            let below = median_into(smoothed, below_start, below_end, scratch);
            let above = median_into(smoothed, above_start, above_end, scratch);
            if below - above < minimum_drop {
                continue;
            }
            let Some((p20, tail_level, p80)) =
                tail_percentiles_into(smoothed, above_start, signed(height), scratch, |p50| {
                    below - p50 >= minimum_drop
                })
            else {
                continue;
            };
            if p80 - p20 > search.spread_limit {
                continue;
            }
            let base_start = (edge - signed(whole((3000.0 / search.hz_per_row).ceil()))).max(0);
            if median_into(smoothed, base_start, below_end, scratch) - tail_level >= minimum_drop {
                return Some(
                    ((edge_to_f64(edge) + 0.5) * search.hz_per_row)
                        .clamp(0.0, search.max_frequency),
                );
            }
        }
    }
    None
}

/// A non-negative row index as a float.
fn edge_to_f64(edge: isize) -> f64 {
    f64::from(u32::try_from(edge).unwrap_or(u32::MAX))
}

/// Second pass: from the top down, the first place where the level below stands clearly above the
/// level at the very top and the tail above it is flat.
fn shallow_edge(smoothed: &[f64], search: &Search, scratch: &mut Vec<f64>) -> Option<f64> {
    let height = signed(smoothed.len());
    let tail_reference = band_median(smoothed, 0.90, 0.98, scratch);
    let margin = 12.0_f64.max(search.span * 0.25);
    for edge in (search.start..search.end).rev() {
        let below_end = signed(edge) - search.gap_rows;
        let below_start = (below_end - search.support_rows).max(0);
        let above_start = signed(edge) + search.gap_rows;
        if below_end <= below_start || above_start >= height {
            continue;
        }
        let below = median_into(smoothed, below_start, below_end, scratch);
        if below < tail_reference + margin {
            continue;
        }
        let Some((p20, _, p80)) =
            tail_percentiles_into(smoothed, above_start, height, scratch, |p50| {
                below - p50 >= margin
            })
        else {
            continue;
        };
        if p80 - p20 <= search.spread_limit {
            let cutoff_index = count_f64(edge) - edge_to_f64(search.support_rows) / 2.0;
            return Some(
                ((cutoff_index + 0.5) * search.hz_per_row).clamp(0.0, search.max_frequency),
            );
        }
    }
    None
}

/// Last resort: no edge, but a spectrum that stays high up to the top counts as full band.
fn full_band(smoothed: &[f64], high_level: f64, search: &Search, scratch: &mut Vec<f64>) -> bool {
    let minimum_drop = 6.0_f64.max(search.span * 0.18);
    let base = band_median(smoothed, 0.05, 0.50, scratch);
    let top = band_median(smoothed, 0.90, 0.98, scratch);
    let lower_top = band_median(smoothed, 0.80, 0.90, scratch);
    base >= 24.0
        && top >= 24.0
        && (top >= high_level - minimum_drop || lower_top - top >= 1.0_f64.max(search.span * 0.05))
}

/// The frequency in Hz where the spectrum in `intensity` ends.
///
/// `intensity` holds `width * height` bytes, row by row, row 0 being the highest frequency;
/// `max_frequency` is the frequency of the top edge of row 0.
///
/// # Errors
/// [`PlaneTooLarge`] when `width * height` overflows or exceeds 4 Mi pixels.
///
/// Returns `Ok(None)` when the input is empty, shorter than `width * height`, has no finite
/// positive `max_frequency`, or carries too little signal; `Ok(Some(max_frequency))` when the
/// spectrum reaches the top.
pub fn estimate_spectral_cutoff(
    intensity: &[u8],
    width: usize,
    height: usize,
    max_frequency: f64,
) -> Result<Option<f64>, PlaneTooLarge> {
    let pixels = width.checked_mul(height).ok_or(PlaneTooLarge)?;
    if pixels > MAX_PIXELS {
        return Err(PlaneTooLarge);
    }
    if width == 0
        || height == 0
        || !max_frequency.is_finite()
        || max_frequency <= 0.0
        || intensity.len() < pixels
    {
        return Ok(None);
    }
    let profile = column_profile(intensity, width, height);
    let hz_per_row = max_frequency / count_f64(height);
    let mut scratch = Vec::with_capacity(height);
    let smoothed = smoothed_profile(&profile, hz_per_row, &mut scratch);
    let (low_level, high_level) = levels(&smoothed, &mut scratch);
    let span = high_level - low_level;
    if high_level < 24.0 {
        return Ok(None);
    }
    if span < 1.0 {
        return Ok(Some(max_frequency));
    }
    let edge_rows = whole((200.0 / hz_per_row).ceil().max(2.0));
    let guard_rows = edge_rows.max(whole((500.0 / hz_per_row).ceil()));
    let min_hz = 1000.0_f64.max(4000.0_f64.min(max_frequency * 0.20));
    let search = Search {
        hz_per_row,
        max_frequency,
        edge_rows,
        start: edge_rows.max(whole((min_hz / hz_per_row).floor())),
        end: height.saturating_sub(edge_rows).saturating_sub(guard_rows),
        gap_rows: signed(whole((100.0 / hz_per_row).ceil().max(1.0))),
        support_rows: signed(whole((1200.0 / hz_per_row).ceil().max(3.0))),
        span,
        spread_limit: 4.0_f64.max(span * 0.06),
    };
    if let Some(found) = sharp_edge(&smoothed, &search, &mut scratch) {
        return Ok(Some(found));
    }
    if let Some(found) = shallow_edge(&smoothed, &search, &mut scratch) {
        return Ok(Some(found));
    }
    Ok(full_band(&smoothed, high_level, &search, &mut scratch).then_some(max_frequency))
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Mornye's `spectral_silence_full_band_and_invalid_inputs`, one test per assertion.
    #[test]
    fn silence_has_no_estimate() {
        assert_eq!(
            estimate_spectral_cutoff(&vec![0; 320_000], 400, 800, 24_000.0),
            Ok(None)
        );
    }

    #[test]
    fn a_flat_full_band_reaches_the_top() {
        assert_eq!(
            estimate_spectral_cutoff(&vec![80; 320_000], 400, 800, 24_000.0),
            Ok(Some(24_000.0))
        );
    }

    #[test]
    fn a_maximum_frequency_that_is_not_a_number_gives_none() {
        assert_eq!(estimate_spectral_cutoff(&[], 400, 800, f64::NAN), Ok(None));
    }

    #[test]
    fn an_overflowing_size_is_an_error() {
        assert_eq!(
            estimate_spectral_cutoff(&[], usize::MAX, 2, 24_000.0),
            Err(PlaneTooLarge)
        );
    }

    #[test]
    fn other_invalid_inputs_give_none_or_an_error() {
        let flat = vec![80; 100 * 100];
        for (width, height, max_frequency, len) in [
            (0, 100, 22_050.0, 0),
            (100, 0, 22_050.0, 0),
            (100, 100, 0.0, 10_000),
            (100, 100, -1.0, 10_000),
            (100, 100, f64::INFINITY, 10_000),
            (100, 100, 22_050.0, 9_999),
        ] {
            assert_eq!(
                estimate_spectral_cutoff(&flat[..len], width, height, max_frequency),
                Ok(None),
                "{width}x{height} at {max_frequency}, {len} bytes"
            );
        }
        assert_eq!(
            estimate_spectral_cutoff(&[], 4096, 1025, 22_050.0),
            Err(PlaneTooLarge)
        );
    }

    const HEIGHT: usize = 1024;
    const WIDTH: usize = 200;
    const MAX_HZ: f64 = 22_050.0;
    const SIGNAL: u8 = 150;
    const DARK: u8 = 20;

    /// An image whose rows are `SIGNAL` below `edge_hz` and `DARK` above, in the format of the
    /// spike: 1024 rows of 21.5 Hz, row 0 at the top.
    fn edge_image(edge_hz: f64) -> Vec<u8> {
        level_image(|hz| if hz < edge_hz { SIGNAL } else { DARK })
    }

    fn level_image(level_at: impl Fn(f64) -> u8) -> Vec<u8> {
        let mut image = Vec::with_capacity(WIDTH * HEIGHT);
        for y in 0..HEIGHT {
            let bin = HEIGHT - 1 - y;
            let hz = (count_f64(bin) + 0.5) * MAX_HZ / count_f64(HEIGHT);
            image.extend(std::iter::repeat_n(level_at(hz), WIDTH));
        }
        image
    }

    fn estimate(image: &[u8]) -> Option<f64> {
        estimate_spectral_cutoff(image, WIDTH, HEIGHT, MAX_HZ).expect("fits")
    }

    /// The tolerance: the estimator puts a sharp edge in the middle of a 200 Hz window (10 rows)
    /// after a 250 Hz median and a 50 Hz average have blurred it, so a step is found within 200 Hz;
    /// the spike saw real roll-offs end 0.2 to 0.7 kHz after Lame's nominal lowpass.
    const TOLERANCE_HZ: f64 = 200.0;

    #[test]
    fn an_edge_at_16_khz_is_found() {
        let found = estimate(&edge_image(16_000.0)).expect("an edge");
        assert!((found - 16_000.0).abs() <= TOLERANCE_HZ, "{found}");
    }

    #[test]
    fn an_edge_at_19_khz_is_found() {
        let found = estimate(&edge_image(19_000.0)).expect("an edge");
        assert!((found - 19_000.0).abs() <= TOLERANCE_HZ, "{found}");
    }

    #[test]
    fn an_edge_at_22_khz_is_found() {
        let found = estimate(&edge_image(22_000.0)).expect("an edge");
        assert!((found - 22_000.0).abs() <= TOLERANCE_HZ, "{found}");
    }

    #[test]
    fn a_gentle_roll_off_is_found_by_the_second_pass() {
        // 90 down to 30 over 6 kHz: no steep step, but a clear shoulder at the end.
        let image = level_image(|hz| {
            if hz < 15_000.0 {
                SIGNAL
            } else if hz < 21_000.0 {
                SIGNAL - u8::try_from(whole((hz - 15_000.0) / 50.0)).expect("small")
            } else {
                SIGNAL - 120
            }
        });
        let found = estimate(&image).expect("an edge");
        assert!(found > 15_000.0 && found < 21_000.0, "{found}");
    }

    #[test]
    fn a_dark_tail_without_signal_gives_none() {
        assert_eq!(estimate(&level_image(|_| DARK)), None);
    }

    #[test]
    fn a_smooth_fall_of_the_whole_spectrum_reads_as_full_band() {
        // The original's last rule: no edge, but the top is still above the floor.
        let image = level_image(|hz| {
            let fall = whole(hz / MAX_HZ * 100.0);
            u8::try_from(150 - fall).expect("small")
        });
        assert_eq!(estimate(&image), Some(MAX_HZ));
    }

    #[test]
    fn whole_matches_as() {
        for (x, expected) in [
            (0.0, 0),
            (1.0, 1),
            (2.0, 2),
            (3.0, 3),
            (1023.0, 1023),
            (1024.0, 1024),
            (4_194_304.0, 4_194_304),
            (4_294_967_294.0, 4_294_967_294),
            (2.9, 2),
        ] {
            assert_eq!(whole(x), expected, "{x}");
        }
        assert_eq!(whole(-5.0), 0);
        assert_eq!(whole(f64::NAN), 0);
        assert_eq!(whole(0.4), 0);
        assert_eq!(whole(1e30), 4_294_967_295);
    }
}
