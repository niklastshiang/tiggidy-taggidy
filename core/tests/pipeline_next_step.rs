//! `next_step` over the rules of SPEC-pipeline (pipeline-1), table-driven.

use tiggidy_core::lyrics::lrclib::Found;
use tiggidy_core::pipeline::{Memory, SongFacts, Step, next_step};
use tiggidy_core::tags::TimedLine;

const TODAY: i64 = 20_000;

fn lines() -> Vec<TimedLine> {
    vec![TimedLine {
        start_ms: Some(1_000),
        text: "la".to_owned(),
    }]
}

fn synced() -> Found {
    Found::Synced { lines: lines() }
}

fn plain(text: &str) -> Found {
    Found::Plain {
        text: text.to_owned(),
    }
}

/// A song that is not done, can be asked, has no text of its own and nothing remembered.
fn facts() -> SongFacts {
    SongFacts {
        done: false,
        own_plain: None,
        can_ask: true,
        lookup: None,
        memory: Memory::New,
        today: TODAY,
    }
}

fn align(text: &str) -> Step {
    Step::Align {
        text: text.to_owned(),
    }
}

fn other(text: &str) -> Found {
    Found::OtherVersion {
        text: text.to_owned(),
    }
}

fn nothing(days: Option<u32>) -> Step {
    Step::NothingFound {
        ask_again_in_days: days,
    }
}

fn is_skip(step: &Step) -> bool {
    matches!(step, Step::Skip { .. })
}

fn missed(misses: u32, days_ago: i64) -> Memory {
    Memory::NoLyrics {
        misses,
        last_day: TODAY - days_ago,
    }
}

#[test]
fn a_done_song_needs_nothing_whatever_else_is_known() {
    let cases = [
        facts(),
        SongFacts {
            lookup: Some(synced()),
            ..facts()
        },
        SongFacts {
            memory: Memory::Failed,
            ..facts()
        },
        SongFacts {
            memory: Memory::Waiting {
                text: "la".to_owned(),
            },
            ..facts()
        },
        SongFacts {
            memory: missed(3, 0),
            ..facts()
        },
    ];
    for case in cases {
        let f = SongFacts { done: true, ..case };
        assert_eq!(next_step(f.clone()), Step::AlreadyDone, "{f:?}");
    }
}

#[test]
fn a_new_song_with_a_query_is_looked_up_first_even_with_its_own_plain_text() {
    assert_eq!(next_step(facts()), Step::Lookup);
    let own = SongFacts {
        own_plain: Some("own words".to_owned()),
        ..facts()
    };
    assert_eq!(next_step(own), Step::Lookup);
}

#[test]
fn the_lrclib_answer_decides_in_the_order_of_the_spec() {
    let own = Some("own words".to_owned());
    // (LRCLIB's answer, the song's own plain text, expected step)
    let table = [
        (synced(), None, Step::Write { lines: lines() }),
        (synced(), own.clone(), Step::Write { lines: lines() }),
        (Found::Instrumental, None, Step::WriteInstrumental),
        (Found::Instrumental, own.clone(), Step::WriteInstrumental),
        (plain("theirs"), own.clone(), align("own words")),
        (plain("theirs"), None, align("theirs")),
        (Found::NotFound, own.clone(), align("own words")),
        (Found::NotFound, None, nothing(Some(7))),
        (plain("  \n "), None, nothing(Some(7))),
        (
            other("another version's"),
            None,
            Step::AlignOther {
                text: "another version's".to_owned(),
            },
        ),
        (other("another version's"), own.clone(), align("own words")),
        (other(" \n"), None, nothing(Some(7))),
        (plain("theirs"), Some(" \n".to_owned()), align("theirs")),
    ];
    for (answer, own_plain, expected) in table {
        let f = SongFacts {
            lookup: Some(answer),
            own_plain,
            ..facts()
        };
        assert_eq!(next_step(f.clone()), expected, "{f:?}");
    }
}

#[test]
fn without_a_query_the_own_text_is_aligned_or_nothing_is_found() {
    let no_query = SongFacts {
        can_ask: false,
        ..facts()
    };
    assert_eq!(next_step(no_query.clone()), nothing(Some(7)));
    let own = SongFacts {
        own_plain: Some("own words".to_owned()),
        ..no_query
    };
    assert_eq!(next_step(own), align("own words"));
}

#[test]
fn a_waiting_song_is_aligned_with_its_remembered_text_without_a_lookup() {
    let f = SongFacts {
        memory: Memory::Waiting {
            text: "kept".to_owned(),
        },
        ..facts()
    };
    assert_eq!(next_step(f), align("kept"));
}

#[test]
fn a_failed_song_is_left_alone() {
    let f = SongFacts {
        memory: Memory::Failed,
        lookup: Some(synced()),
        ..facts()
    };
    assert!(is_skip(&next_step(f)));
}

#[test]
fn nothing_found_is_asked_again_after_7_then_30_days_then_never() {
    // (misses so far, days since the last miss, expected step without an answer yet)
    let table: [(u32, i64, Option<Step>); 8] = [
        (1, 0, None),
        (1, 6, None),
        (1, 7, Some(Step::Lookup)),
        (2, 29, None),
        (2, 30, Some(Step::Lookup)),
        (2, 400, Some(Step::Lookup)),
        (3, 0, None),
        (3, 10_000, None),
    ];
    for (misses, days_ago, expected) in table {
        let f = SongFacts {
            memory: missed(misses, days_ago),
            ..facts()
        };
        let step = next_step(f.clone());
        match expected {
            Some(expected) => assert_eq!(step, expected, "{f:?}"),
            None => assert!(is_skip(&step), "{f:?} gave {step:?}"),
        }
    }
}

#[test]
fn each_new_miss_moves_the_clock_on() {
    // (misses so far, expected wait after this miss)
    for (misses, expected) in [(1, Some(30)), (2, None)] {
        let f = SongFacts {
            memory: missed(misses, 1_000),
            lookup: Some(Found::NotFound),
            ..facts()
        };
        assert_eq!(next_step(f), nothing(expected), "after {misses} misses");
    }
}

#[test]
fn a_remembered_miss_still_takes_a_better_answer_when_asked_again() {
    let f = SongFacts {
        memory: missed(1, 7),
        lookup: Some(synced()),
        ..facts()
    };
    assert_eq!(next_step(f), Step::Write { lines: lines() });
}

#[test]
fn a_miss_count_of_zero_counts_as_nothing_remembered() {
    let f = SongFacts {
        memory: missed(0, 0),
        ..facts()
    };
    assert_eq!(next_step(f), Step::Lookup);
}

#[test]
fn another_versions_text_waits_as_such_and_is_not_asked_for_again() {
    let f = SongFacts {
        memory: Memory::WaitingOther {
            text: "words".to_owned(),
            misses: 2,
        },
        ..facts()
    };
    assert_eq!(
        next_step(f),
        Step::AlignOther {
            text: "words".to_owned()
        }
    );
}
