//! `forced_align` against torchaudio's `forced_align` + `merge_tokens` on random emissions
//! (fixture made by `spikes/alignment-quality/make_ctc_fixture.py`).

use tiggidy_core::lyrics::ctc::{Emissions, forced_align};

const FIXTURE: &str = include_str!("fixtures/ctc_forced_align.txt");

struct Case {
    name: String,
    tokens: Vec<usize>,
    emissions: Emissions,
    spans: Vec<(usize, usize, f64)>,
}

fn numbers<T: std::str::FromStr>(line: &str, key: &str) -> Vec<T>
where
    T::Err: std::fmt::Debug,
{
    let rest = line
        .strip_prefix(key)
        .expect("a line with the expected key");
    rest.split_whitespace()
        .map(|w| w.parse().expect("a number"))
        .collect()
}

fn parse(text: &str) -> Vec<Case> {
    let mut lines = text.lines();
    let mut cases = Vec::new();
    while let Some(head) = lines.next() {
        let name = head
            .strip_prefix("case ")
            .expect("a case header")
            .to_owned();
        let tokens = numbers(lines.next().unwrap(), "tokens ");
        let frames: Vec<usize> = numbers(lines.next().unwrap(), "frames ");
        let mut data = Vec::new();
        for _ in 0..frames[0] {
            data.extend(numbers::<f32>(lines.next().unwrap(), ""));
        }
        let count: Vec<usize> = numbers(lines.next().unwrap(), "spans ");
        let spans = (0..count[0])
            .map(|_| {
                let row = lines.next().unwrap();
                let mut words = row.split_whitespace();
                let start = words.next().unwrap().parse().unwrap();
                let end = words.next().unwrap().parse().unwrap();
                let score = words.next().unwrap().parse().unwrap();
                (start, end, score)
            })
            .collect();
        assert_eq!(lines.next(), Some("end"));
        cases.push(Case {
            name,
            tokens,
            emissions: Emissions::from_rows(data).unwrap(),
            spans,
        });
    }
    cases
}

#[test]
fn spans_and_scores_equal_torchaudio() {
    let cases = parse(FIXTURE);
    assert_eq!(cases.len(), 3);
    for case in cases {
        let got = forced_align(&case.emissions, &case.tokens).unwrap();
        assert_eq!(got.len(), case.spans.len(), "{}", case.name);
        for (i, (span, &(start, end, score))) in got.iter().zip(&case.spans).enumerate() {
            assert_eq!(
                (span.start, span.end),
                (start, end),
                "{}: token {i}",
                case.name
            );
            assert!(
                (span.score - score).abs() < 1e-4,
                "{}: token {i}: {} vs {score}",
                case.name,
                span.score
            );
        }
    }
}
