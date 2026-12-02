//! The decision of the phone check of LRCLIB's synced lyrics (SPEC-pipeline, "Checking LRCLIB's
//! synced lyrics on the phone"): keep them, or replace their starts with the alignment's.

use crate::lyrics::align::AlignedLine;
use crate::lyrics::text::is_section_label;
use crate::tags::TimedLine;

/// The median difference, in milliseconds, above which the alignment's starts replace LRCLIB's.
/// Exactly this much keeps them.
const REPLACE_ABOVE_MS: u64 = 1_500;

/// What the check decided.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum CheckVerdict {
    /// LRCLIB's lyrics stay as they are.
    Keep,
    /// Write these lines instead: LRCLIB's text in its order, with the alignment's starts.
    Replace {
        /// The lines to write.
        lines: Vec<TimedLine>,
    },
}

/// Compares LRCLIB's synced lines with the alignment of their text.
///
/// The alignment drops empty lines and lines wholly in square brackets, so the lines of `lrclib`
/// that remain pair up with `aligned` in order. Over the pairs that have a time in both, the
/// median of the absolute difference between the two starts (the mean of the two middle ones for
/// an even number) decides: above 1.5 s the alignment's starts are written, otherwise LRCLIB's
/// stay. A line the alignment gave no time, or did not align, keeps LRCLIB's time, held between
/// its neighbours' new starts so the lines stay in order. Lines that do not pair up (the
/// alignment has another number of lines) or no common timed line: `Keep`.
#[uniffi::export]
#[must_use]
pub fn check_lyrics(lrclib: Vec<TimedLine>, aligned: Vec<AlignedLine>) -> CheckVerdict {
    let alignable = |line: &&TimedLine| {
        let text = line.text.trim();
        !text.is_empty() && !is_section_label(text)
    };
    if lrclib.iter().filter(alignable).count() != aligned.len() {
        return CheckVerdict::Keep;
    }
    let mut ours = aligned.into_iter();
    let fresh: Vec<Option<u32>> = lrclib
        .iter()
        .map(|line| {
            if alignable(&line) {
                ours.next().and_then(|a| a.start_ms)
            } else {
                None
            }
        })
        .collect();
    let mut differences: Vec<u64> = lrclib
        .iter()
        .zip(&fresh)
        .filter_map(|(theirs, ours)| Some(theirs.start_ms?.abs_diff((*ours)?).into()))
        .collect();
    if differences.is_empty() {
        return CheckVerdict::Keep;
    }
    differences.sort_unstable();
    let middle = differences.len() / 2;
    // Twice the median, to stay in whole milliseconds.
    let doubled = if differences.len() % 2 == 1 {
        differences[middle] * 2
    } else {
        differences[middle - 1] + differences[middle]
    };
    if doubled <= REPLACE_ABOVE_MS * 2 {
        return CheckVerdict::Keep;
    }
    CheckVerdict::Replace {
        lines: replacement(lrclib, &fresh),
    }
}

/// LRCLIB's lines with the alignment's starts; the others keep LRCLIB's, capped by the next new
/// start and raised to the one before.
fn replacement(lrclib: Vec<TimedLine>, fresh: &[Option<u32>]) -> Vec<TimedLine> {
    let mut next_fresh: Option<u32> = None;
    let mut capped: Vec<Option<u32>> = lrclib
        .iter()
        .zip(fresh)
        .rev()
        .map(|(line, new)| match (new, line.start_ms) {
            (Some(start), _) => {
                next_fresh = Some(*start);
                Some(*start)
            }
            (None, Some(old)) => Some(next_fresh.map_or(old, |next| old.min(next))),
            (None, None) => None,
        })
        .collect();
    capped.reverse();
    let mut previous = 0;
    lrclib
        .into_iter()
        .zip(fresh)
        .zip(capped)
        .map(|((line, new), start)| {
            let start = match (new, start) {
                (None, Some(kept)) => Some(kept.max(previous)),
                (_, start) => start,
            };
            previous = start.unwrap_or(previous);
            TimedLine {
                start_ms: start,
                text: line.text,
            }
        })
        .collect()
}
