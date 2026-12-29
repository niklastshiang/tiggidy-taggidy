//! SPEC-lyrics-speed rules 7 and 8, as a pure function (spike affinity, question 5).

use affinity_probe::choose::{Choice, Reason, choose, parse_frequency};

/// The Pixel 6's frequencies, as far as the rule cares: four slow, two middle, two fast cores.
fn pixel_6(cpu: usize) -> Option<u64> {
    [
        1_803_000, 1_803_000, 1_803_000, 1_803_000, 2_253_000, 2_253_000, 2_802_000, 2_802_000,
    ]
    .get(cpu)
    .copied()
}

#[test]
fn two_faster_of_six() {
    assert_eq!(
        choose(Some(&[0, 1, 2, 3, 4, 5]), pixel_6),
        Choice::Faster(vec![4, 5])
    );
}

#[test]
fn four_faster_of_eight() {
    assert_eq!(
        choose(Some(&[0, 1, 2, 3, 4, 5, 6, 7]), pixel_6),
        Choice::Faster(vec![4, 5, 6, 7])
    );
}

#[test]
fn all_equal_keeps_four_threads() {
    assert_eq!(
        choose(Some(&[0, 1, 2, 3]), pixel_6),
        Choice::Keep(Reason::AllEqual)
    );
}

#[test]
fn one_faster_core_keeps_four_threads() {
    assert_eq!(
        choose(Some(&[0, 1, 2, 3, 6]), pixel_6),
        Choice::Keep(Reason::FewerThanTwoFaster)
    );
}

#[test]
fn unreadable_frequency_keeps_four_threads() {
    let frequency = |cpu| if cpu == 2 { None } else { pixel_6(cpu) };
    assert_eq!(
        choose(Some(&[0, 1, 2, 3, 4, 5]), frequency),
        Choice::Keep(Reason::FrequencyUnread(2))
    );
}

#[test]
fn an_unreadable_frequency_of_a_forbidden_cpu_does_not_matter() {
    let frequency = |cpu| if cpu == 7 { None } else { pixel_6(cpu) };
    assert_eq!(
        choose(Some(&[0, 1, 4, 5]), frequency),
        Choice::Faster(vec![4, 5])
    );
}

#[test]
fn unreadable_allowed_set_keeps_four_threads() {
    assert_eq!(choose(None, pixel_6), Choice::Keep(Reason::AllowedUnread));
}

#[test]
fn an_empty_allowed_set_keeps_four_threads() {
    assert_eq!(
        choose(Some(&[]), pixel_6),
        Choice::Keep(Reason::AllowedUnread)
    );
}

#[test]
fn a_frequency_file_with_its_newline_is_read() {
    assert_eq!(parse_frequency("2802000\n"), Some(2_802_000));
}

#[test]
fn an_empty_or_garbled_frequency_file_is_unreadable() {
    for text in ["", "\n", "fast", "-1", "1.8"] {
        assert_eq!(parse_frequency(text), None, "{text:?}");
    }
}
