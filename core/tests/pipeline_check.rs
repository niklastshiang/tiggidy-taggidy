//! `check_lyrics`: keep LRCLIB's synced lyrics or replace them with the alignment's starts
//! (SPEC-pipeline, "Checking LRCLIB's synced lyrics on the phone").

use proptest::prelude::*;
use tiggidy_core::lyrics::align::AlignedLine;
use tiggidy_core::pipeline::{CheckVerdict, check_lyrics};
use tiggidy_core::tags::TimedLine;

fn lrclib(starts: &[(Option<u32>, &str)]) -> Vec<TimedLine> {
    starts
        .iter()
        .map(|(start_ms, text)| TimedLine {
            start_ms: *start_ms,
            text: (*text).to_owned(),
        })
        .collect()
}

fn aligned(starts: &[(Option<u32>, &str)]) -> Vec<AlignedLine> {
    starts
        .iter()
        .map(|(start_ms, text)| AlignedLine {
            text: (*text).to_owned(),
            start_ms: *start_ms,
            confidence: 0.9,
        })
        .collect()
}

/// Three lines, the alignment `offset_ms` earlier than LRCLIB on each.
fn shifted(offset_ms: u32) -> (Vec<TimedLine>, Vec<AlignedLine>) {
    let theirs = [(10_000, "one"), (20_000, "two"), (30_000, "three")];
    (
        lrclib(&theirs.map(|(s, t)| (Some(s), t))),
        aligned(&theirs.map(|(s, t)| (Some(s - offset_ms), t))),
    )
}

#[test]
fn a_median_of_0_7_seconds_keeps_lrclibs_lyrics() {
    let (theirs, ours) = shifted(700);
    assert_eq!(check_lyrics(theirs, ours), CheckVerdict::Keep);
}

#[test]
fn a_median_of_2_9_seconds_replaces_them_with_the_alignments_starts() {
    let (theirs, ours) = shifted(2_900);
    assert_eq!(
        check_lyrics(theirs, ours),
        CheckVerdict::Replace {
            lines: lrclib(&[
                (Some(7_100), "one"),
                (Some(17_100), "two"),
                (Some(27_100), "three"),
            ])
        }
    );
}

#[test]
fn exactly_1_5_seconds_keeps() {
    let (theirs, ours) = shifted(1_500);
    assert_eq!(check_lyrics(theirs, ours), CheckVerdict::Keep);
}

#[test]
fn one_millisecond_above_1_5_seconds_replaces() {
    let (theirs, ours) = shifted(1_501);
    assert!(matches!(
        check_lyrics(theirs, ours),
        CheckVerdict::Replace { .. }
    ));
}

#[test]
fn the_median_is_not_the_mean() {
    // Differences 0.1, 0.2 and 40 s: the mean is far above 1.5 s, the median is 0.2 s.
    let theirs = lrclib(&[(Some(1_000), "a"), (Some(2_000), "b"), (Some(50_000), "c")]);
    let ours = aligned(&[(Some(900), "a"), (Some(1_800), "b"), (Some(10_000), "c")]);
    assert_eq!(check_lyrics(theirs, ours), CheckVerdict::Keep);
}

#[test]
fn an_even_count_takes_the_mean_of_the_two_middle_differences() {
    // Differences 1.0, 1.0, 2.1, 2.1 s: the middle two are 1.0 and 2.1, their mean 1.55 s.
    let theirs = lrclib(&[
        (Some(10_000), "a"),
        (Some(20_000), "b"),
        (Some(30_000), "c"),
        (Some(40_000), "d"),
    ]);
    let ours = aligned(&[
        (Some(9_000), "a"),
        (Some(19_000), "b"),
        (Some(27_900), "c"),
        (Some(37_900), "d"),
    ]);
    assert!(matches!(
        check_lyrics(theirs, ours),
        CheckVerdict::Replace { .. }
    ));
}

#[test]
fn lines_timed_in_only_one_of_the_two_are_ignored_and_keep_lrclibs_time() {
    // "b" has no time in the alignment, "c" none in LRCLIB's lyrics; only "a" and "d" count.
    let theirs = lrclib(&[
        (Some(10_000), "a"),
        (Some(20_000), "b"),
        (None, "c"),
        (Some(40_000), "d"),
    ]);
    let ours = aligned(&[
        (Some(5_000), "a"),
        (None, "b"),
        (Some(25_000), "c"),
        (Some(35_000), "d"),
    ]);
    assert_eq!(
        check_lyrics(theirs, ours),
        CheckVerdict::Replace {
            lines: lrclib(&[
                (Some(5_000), "a"),
                (Some(20_000), "b"),
                (Some(25_000), "c"),
                (Some(35_000), "d"),
            ])
        }
    );
}

#[test]
fn no_line_timed_in_both_keeps() {
    let theirs = lrclib(&[(Some(10_000), "a"), (None, "b")]);
    let ours = aligned(&[(None, "a"), (Some(20_000), "b")]);
    assert_eq!(check_lyrics(theirs, ours), CheckVerdict::Keep);
}

#[test]
fn no_lines_at_all_keeps() {
    assert_eq!(check_lyrics(Vec::new(), Vec::new()), CheckVerdict::Keep);
}

#[test]
fn blank_and_section_lines_are_not_aligned_and_keep_a_time_between_their_neighbours() {
    // The alignment drops the empty line and "[Chorus]"; the others pair up in order. LRCLIB's
    // times for the two (12 s and 15 s) would fall after "two" (aligned to 8 s), so they are held
    // to it.
    let theirs = lrclib(&[
        (Some(10_000), "one"),
        (Some(12_000), ""),
        (Some(15_000), "[Chorus]"),
        (Some(20_000), "two"),
    ]);
    let ours = aligned(&[(Some(4_000), "one"), (Some(8_000), "two")]);
    assert_eq!(
        check_lyrics(theirs, ours),
        CheckVerdict::Replace {
            lines: lrclib(&[
                (Some(4_000), "one"),
                (Some(8_000), ""),
                (Some(8_000), "[Chorus]"),
                (Some(8_000), "two"),
            ])
        }
    );
}

#[test]
fn a_replacement_never_lets_a_start_fall_behind_the_line_before() {
    // "b" has no alignment time and LRCLIB's 12 s lies before "a"'s new 15 s.
    let theirs = lrclib(&[
        (Some(30_000), "a"),
        (Some(12_000), "b"),
        (Some(40_000), "c"),
    ]);
    let ours = aligned(&[(Some(15_000), "a"), (None, "b"), (Some(25_000), "c")]);
    assert_eq!(
        check_lyrics(theirs, ours),
        CheckVerdict::Replace {
            lines: lrclib(&[
                (Some(15_000), "a"),
                (Some(15_000), "b"),
                (Some(25_000), "c")
            ])
        }
    );
}

#[test]
fn an_alignment_that_does_not_pair_with_the_lines_keeps() {
    let theirs = lrclib(&[(Some(10_000), "a"), (Some(20_000), "b")]);
    let ours = aligned(&[(Some(1_000), "a")]);
    assert_eq!(check_lyrics(theirs, ours), CheckVerdict::Keep);
}

proptest! {
    /// Whatever the differences and their order: the verdict is "replace" exactly when the median
    /// (the mean of the two middle ones for an even count) is above 1.5 s, and then every line
    /// takes the alignment's start.
    #[test]
    fn the_median_decides(
        differences in proptest::collection::vec((0_u32..4_000, any::<bool>()), 1..9),
    ) {
        let texts: Vec<String> = (0..differences.len()).map(|i| format!("line {i}")).collect();
        let mut theirs = Vec::new();
        let mut ours = Vec::new();
        for (i, (d, later)) in differences.iter().enumerate() {
            let start = 100_000 + 10_000 * u32::try_from(i).unwrap();
            theirs.push((Some(start), texts[i].as_str()));
            ours.push((Some(if *later { start + d } else { start - d }), texts[i].as_str()));
        }
        let lrclib_lines = lrclib(&theirs);
        let aligned_lines = aligned(&ours);

        let mut sorted: Vec<u32> = differences.iter().map(|(d, _)| *d).collect();
        sorted.sort_unstable();
        let m = sorted.len() / 2;
        let doubled = if sorted.len() % 2 == 1 { 2 * sorted[m] } else { sorted[m - 1] + sorted[m] };

        match check_lyrics(lrclib_lines, aligned_lines.clone()) {
            CheckVerdict::Keep => prop_assert!(doubled <= 3_000, "doubled median {doubled}"),
            CheckVerdict::Replace { lines } => {
                prop_assert!(doubled > 3_000, "doubled median {doubled}");
                let starts: Vec<Option<u32>> = lines.iter().map(|l| l.start_ms).collect();
                let expected: Vec<Option<u32>> = aligned_lines.iter().map(|l| l.start_ms).collect();
                prop_assert_eq!(starts, expected);
            }
        }
    }
}
