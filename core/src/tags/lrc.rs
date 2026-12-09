//! Reading and writing LRC text.

use super::TimedLine;
use std::fmt::Write;

/// The text of the one line that marks a song as instrumental.
const INSTRUMENTAL_TEXT: &str = "♪ Instrumental ♪";

/// The names the LRC format has for its header lines.
const HEADERS: [&str; 12] = [
    "ti", "ar", "al", "au", "lr", "by", "la", "re", "tool", "ve", "length", "offset",
];

/// Whether `name` is one of the header names the format knows, in any case.
pub(crate) fn is_header_name(name: &str) -> bool {
    HEADERS.iter().any(|h| h.eq_ignore_ascii_case(name))
}

/// The result of reading LRC text.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Lrc {
    /// The lines, sorted by time (offset applied).
    pub lines: Vec<TimedLine>,
    /// True when the only line is the timed line `♪ Instrumental ♪` at 0.
    pub instrumental: bool,
}

/// Reads LRC text. Returns `None` when no line carries a timestamp (plain lyrics).
///
/// Header tags are read and dropped; `offset` is applied (a positive offset makes the lyrics
/// appear sooner) and times are clamped to the range of `u32`. Untimed lines keep their place
/// after the line before them when the lines are sorted by time.
#[must_use]
pub fn parse_lrc(text: &str) -> Option<Lrc> {
    let mut lines = Vec::new();
    let mut offset_ms: i64 = 0;
    for raw in text.lines() {
        let line = raw.trim_start();
        if line.trim_end().is_empty() {
            continue;
        }
        let mut stamps = Vec::new();
        let mut rest = line;
        while let Some((ms, after)) = take_timestamp(rest) {
            stamps.push(ms);
            rest = after;
        }
        if stamps.is_empty() {
            let line = line.trim_end();
            match header(line) {
                Some((key, value)) if key.eq_ignore_ascii_case("offset") => {
                    offset_ms = value.trim().parse().unwrap_or(offset_ms);
                }
                Some(_) => {}
                None => lines.push(TimedLine {
                    start_ms: None,
                    text: line.to_owned(),
                }),
            }
            continue;
        }
        let body = rest.strip_prefix(' ').unwrap_or(rest);
        for ms in stamps {
            lines.push(TimedLine {
                start_ms: Some(ms),
                text: body.to_owned(),
            });
        }
    }
    if lines.iter().all(|l| l.start_ms.is_none()) {
        return None;
    }
    for line in &mut lines {
        line.start_ms = line.start_ms.map(|ms| apply_offset(ms, offset_ms));
    }
    let lines = sorted(&lines);
    let instrumental = matches!(
        lines.as_slice(),
        [TimedLine { start_ms: Some(0), text }] if text == INSTRUMENTAL_TEXT
    );
    Some(Lrc {
        lines,
        instrumental,
    })
}

/// Writes lines as LRC text: `[mm:ss.xx]text`, sorted by time, no header tags.
///
/// A line without a timestamp is written as plain text after the line before it.
#[must_use]
pub fn format_lrc(lines: &[TimedLine]) -> String {
    let mut out = String::new();
    for line in sorted(lines) {
        if let Some(ms) = line.start_ms {
            let _ = write!(
                out,
                "[{:02}:{:02}.{:02}]",
                ms / 60_000,
                ms / 1000 % 60,
                ms % 1000 / 10
            );
        }
        out.push_str(&line.text);
        out.push('\n');
    }
    out
}

/// `lines` as they are compared: as LRC, because a `SYLT` has milliseconds and the same lyrics as
/// text do not, and without the spaces around a line, one of which reading LRC takes away.
pub(super) fn as_compared(lines: &[TimedLine]) -> String {
    let trimmed: Vec<TimedLine> = lines
        .iter()
        .map(|line| TimedLine {
            start_ms: line.start_ms,
            text: line.text.trim().to_owned(),
        })
        .collect();
    format_lrc(&trimmed)
}

/// The LRC text that marks a song as instrumental.
#[must_use]
pub fn instrumental_lrc() -> String {
    format!("[00:00.00]{INSTRUMENTAL_TEXT}\n")
}

/// Sorts by time; an untimed line stays right after the line that precedes it.
fn sorted(lines: &[TimedLine]) -> Vec<TimedLine> {
    let mut groups: Vec<Vec<&TimedLine>> = Vec::new();
    for line in lines {
        match groups.last_mut() {
            Some(group) if line.start_ms.is_none() => group.push(line),
            _ => groups.push(vec![line]),
        }
    }
    groups.sort_by_key(|group| group[0].start_ms);
    groups.into_iter().flatten().cloned().collect()
}

fn apply_offset(ms: u32, offset_ms: i64) -> u32 {
    let shifted = i64::from(ms).saturating_sub(offset_ms);
    u32::try_from(shifted.max(0)).unwrap_or(u32::MAX)
}

/// Reads `[key:value]` that makes up a whole line, with an alphabetic key. Programs have keys of
/// their own ("[id: …]", "[encoding:…]"), in small letters; one the format does not know that begins
/// with a capital is a section name ("[Chorus: …]") and no header.
fn header(line: &str) -> Option<(&str, &str)> {
    let (key, value) = line.strip_prefix('[')?.strip_suffix(']')?.split_once(':')?;
    let small = key.starts_with(|c: char| c.is_ascii_lowercase());
    let is_key = key.bytes().all(|b| b.is_ascii_alphabetic());
    (is_key && (small || is_header_name(key))).then_some((key, value))
}

/// Reads one `[mm:ss]`, `[mm:ss.x]`, `[mm:ss.xx]` or `[mm:ss.xxx]` at the start of `text`.
fn take_timestamp(text: &str) -> Option<(u32, &str)> {
    let (inner, rest) = text.strip_prefix('[')?.split_once(']')?;
    let (minutes, seconds) = inner.split_once(':')?;
    let (seconds, fraction) = match seconds.split_once('.') {
        Some((seconds, fraction)) => (seconds, Some(fraction)),
        None => (seconds, None),
    };
    if seconds.len() != 2 {
        return None;
    }
    let minutes = digits(minutes)?;
    let seconds = digits(seconds)?;
    let fraction_ms = match fraction {
        None => 0,
        Some(f) => {
            let scale = match f.len() {
                1 => 100,
                2 => 10,
                3 => 1,
                _ => return None,
            };
            digits(f)? * scale
        }
    };
    let ms = minutes.checked_mul(60_000)? + seconds * 1000 + fraction_ms;
    Some((u32::try_from(ms).ok()?, rest))
}

/// A non-empty run of ASCII digits as a number; `None` when it is not one or does not fit.
fn digits(text: &str) -> Option<u64> {
    if text.is_empty() || !text.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    text.parse().ok()
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    #[test]
    fn a_header_has_an_alphabetic_key_and_digits_are_digits() {
        assert_eq!(header("[ti:Title]"), Some(("ti", "Title")));
        assert_eq!(header("[:x]"), None);
        assert_eq!(header("[a1:x]"), None);
        assert_eq!(header("[00:01]"), None);
        assert_eq!(digits("42"), Some(42));
        assert_eq!(digits(""), None);
        assert_eq!(digits("+5"), None);
        assert_eq!(digits("4x"), None);
        assert_eq!(digits("99999999999999999999999"), None);
    }

    fn timed(ms: u32, text: &str) -> TimedLine {
        TimedLine {
            start_ms: Some(ms),
            text: text.to_owned(),
        }
    }

    fn untimed(text: &str) -> TimedLine {
        TimedLine {
            start_ms: None,
            text: text.to_owned(),
        }
    }

    fn lines(text: &str) -> Vec<TimedLine> {
        parse_lrc(text).expect("is LRC").lines
    }

    #[test]
    fn parses_hundredths() {
        assert_eq!(lines("[01:02.34]Hello"), vec![timed(62_340, "Hello")]);
    }

    #[test]
    fn parses_milliseconds() {
        assert_eq!(lines("[01:02.345]Hello"), vec![timed(62_345, "Hello")]);
    }

    #[test]
    fn parses_whole_seconds() {
        assert_eq!(lines("[01:02]Hello"), vec![timed(62_000, "Hello")]);
    }

    #[test]
    fn parses_tenths() {
        assert_eq!(lines("[00:01.5]Hi"), vec![timed(1_500, "Hi")]);
    }

    #[test]
    fn minutes_may_exceed_59_and_have_three_digits() {
        assert_eq!(lines("[75:00.00]a"), vec![timed(4_500_000, "a")]);
        assert_eq!(lines("[100:00.00]a"), vec![timed(6_000_000, "a")]);
    }

    #[test]
    fn huge_minutes_are_not_a_timestamp() {
        assert_eq!(parse_lrc("[99999999999999999999:00.00]a"), None);
        assert_eq!(parse_lrc("[99999999:00.00]a"), None);
    }

    #[test]
    fn malformed_stamps_are_text() {
        for bad in [
            "[1:2:3]a",
            "[ab:00.00]a",
            "[00:1]a",
            "[00:00.]a",
            "[00:00.1234]a",
            "[00:0x]a",
        ] {
            assert_eq!(parse_lrc(bad), None, "{bad}");
        }
        assert_eq!(
            lines("[00:01.00]x\n[00:1]a"),
            vec![timed(1_000, "x"), untimed("[00:1]a")]
        );
    }

    #[test]
    fn several_timestamps_give_one_line_each() {
        assert_eq!(
            lines("[00:20.00][00:10.00]Chorus"),
            vec![timed(10_000, "Chorus"), timed(20_000, "Chorus")]
        );
    }

    #[test]
    fn strips_only_one_leading_space() {
        assert_eq!(lines("[00:01.00]  two"), vec![timed(1_000, " two")]);
        assert_eq!(lines("[00:01.00]none"), vec![timed(1_000, "none")]);
        assert_eq!(lines("[00:01.00] a b "), vec![timed(1_000, "a b ")]);
    }

    #[test]
    fn empty_text_after_a_timestamp_is_kept() {
        assert_eq!(
            lines("[00:01.00]\n[00:02.00]x"),
            vec![timed(1_000, ""), timed(2_000, "x")]
        );
    }

    #[test]
    fn headers_are_not_lines() {
        let text =
            "[ar:Artist]\n[ti:Title]\n[al:Album]\n[by:Me]\n[length:03:20]\n[re:x]\n[00:01.00]a";
        assert_eq!(lines(text), vec![timed(1_000, "a")]);
    }

    #[test]
    fn a_section_name_with_the_singer_is_a_line_and_no_header() {
        let text =
            "[id: $02000000]\n[AR:Artist]\n[Intro: B]\n[00:01.00]a\n[Chorus: B]\n[00:02.00]b";
        let untimed = |text: &str| TimedLine {
            start_ms: None,
            text: text.to_owned(),
        };
        assert_eq!(
            lines(text),
            vec![
                untimed("[Intro: B]"),
                timed(1_000, "a"),
                untimed("[Chorus: B]"),
                timed(2_000, "b"),
            ]
        );
    }

    #[test]
    fn positive_offset_makes_lyrics_appear_sooner() {
        assert_eq!(lines("[offset:+500]\n[00:01.00]a"), vec![timed(500, "a")]);
        assert_eq!(lines("[offset:500]\n[00:01.00]a"), vec![timed(500, "a")]);
        assert_eq!(lines("[Offset:500]\n[00:01.00]a"), vec![timed(500, "a")]);
    }

    #[test]
    fn negative_offset_makes_lyrics_appear_later() {
        assert_eq!(lines("[offset:-500]\n[00:01.00]a"), vec![timed(1_500, "a")]);
    }

    #[test]
    fn offset_after_the_lines_still_applies() {
        assert_eq!(lines("[00:01.00]a\n[offset:200]"), vec![timed(800, "a")]);
    }

    #[test]
    fn offset_clamps_at_zero() {
        assert_eq!(
            lines("[offset:5000]\n[00:01.00]a\n[00:09.00]b"),
            vec![timed(0, "a"), timed(4_000, "b")]
        );
    }

    #[test]
    fn negative_offset_saturates_at_the_largest_time() {
        assert_eq!(
            lines("[offset:-1000]\n[71582:47.295]a"),
            vec![timed(u32::MAX, "a")]
        );
    }

    #[test]
    fn invalid_offset_is_ignored() {
        assert_eq!(lines("[offset:abc]\n[00:01.00]a"), vec![timed(1_000, "a")]);
        assert_eq!(lines("[offset:]\n[00:01.00]a"), vec![timed(1_000, "a")]);
    }

    #[test]
    fn lines_are_sorted_by_time_stably() {
        assert_eq!(
            lines("[00:05.00]b\n[00:01.00]a\n[00:05.00]c"),
            vec![timed(1_000, "a"), timed(5_000, "b"), timed(5_000, "c")]
        );
    }

    #[test]
    fn untimed_line_follows_the_line_before_it() {
        assert_eq!(
            lines("[00:05.00]b\nstray\n[00:01.00]a"),
            vec![timed(1_000, "a"), timed(5_000, "b"), untimed("stray")]
        );
    }

    #[test]
    fn untimed_line_before_any_timed_line_stays_first() {
        assert_eq!(
            lines("intro\n[00:01.00]a"),
            vec![untimed("intro"), timed(1_000, "a")]
        );
    }

    #[test]
    fn untimed_text_is_not_trimmed_beyond_the_ends() {
        assert_eq!(
            lines("[00:01.00]a\n  stray words  "),
            vec![timed(1_000, "a"), untimed("stray words")]
        );
    }

    #[test]
    fn blank_lines_and_carriage_returns_are_dropped() {
        assert_eq!(
            lines("\r\n[00:01.00]a\r\n   \r\n\r\n[00:02.00]b\r\n"),
            vec![timed(1_000, "a"), timed(2_000, "b")]
        );
    }

    #[test]
    fn plain_lyrics_are_not_lrc() {
        assert_eq!(parse_lrc("just words\nmore words"), None);
        assert_eq!(parse_lrc(""), None);
        assert_eq!(parse_lrc("[ar:Artist]\n[ti:Title]"), None);
        assert_eq!(parse_lrc("[Chorus]\nla la"), None);
    }

    #[test]
    fn unicode_text_survives() {
        assert_eq!(
            lines("[00:01.00] Ünïcödé 日本語 ♪\n[00:02.00]😀"),
            vec![timed(1_000, "Ünïcödé 日本語 ♪"), timed(2_000, "😀")]
        );
    }

    #[test]
    fn unicode_directly_after_bracket_does_not_panic() {
        assert_eq!(parse_lrc("[é:00]x\n[日本:語]"), None);
    }

    #[test]
    fn instrumental_is_recognised() {
        let parsed = parse_lrc("[00:00.00]♪ Instrumental ♪\n").expect("is LRC");
        assert!(parsed.instrumental);
        assert_eq!(parsed.lines, vec![timed(0, "♪ Instrumental ♪")]);
        assert!(parse_lrc(&instrumental_lrc()).expect("is LRC").instrumental);
    }

    #[test]
    fn instrumental_needs_to_be_the_only_line_at_zero() {
        assert!(
            !parse_lrc("[00:01.00]♪ Instrumental ♪")
                .expect("is LRC")
                .instrumental
        );
        assert!(
            !parse_lrc("[00:00.00]♪ Instrumental ♪\n[00:05.00]x")
                .expect("is LRC")
                .instrumental
        );
        assert!(
            !parse_lrc("[00:00.00]Instrumental")
                .expect("is LRC")
                .instrumental
        );
        assert!(!parse_lrc("[00:00.00]hello").expect("is LRC").instrumental);
        assert!(
            !parse_lrc("[00:00.00]♪ Instrumental ♪\nnote")
                .expect("is LRC")
                .instrumental
        );
    }

    #[test]
    fn instrumental_text_is_exact() {
        assert_eq!(instrumental_lrc(), "[00:00.00]♪ Instrumental ♪\n");
    }

    #[test]
    fn formats_two_digit_hundredths() {
        assert_eq!(
            format_lrc(&[timed(62_345, "Hello"), timed(0, "")]),
            "[00:00.00]\n[01:02.34]Hello\n"
        );
    }

    #[test]
    fn formats_large_minutes() {
        assert_eq!(format_lrc(&[timed(6_000_000, "a")]), "[100:00.00]a\n");
        assert_eq!(format_lrc(&[timed(4_500_999, "a")]), "[75:00.99]a\n");
    }

    #[test]
    fn formats_untimed_lines_in_position() {
        assert_eq!(
            format_lrc(&[
                timed(5_000, "b"),
                untimed("stray"),
                timed(1_000, "a"),
                untimed("x")
            ]),
            "[00:01.00]a\nx\n[00:05.00]b\nstray\n"
        );
    }

    #[test]
    fn formats_nothing_as_empty() {
        assert_eq!(format_lrc(&[]), "");
    }

    fn text_strategy() -> impl Strategy<Value = String> {
        "([a-zA-Z0-9äöü♪日][a-zA-Z0-9 äöü♪日,.!?'-]{0,30})?"
    }

    proptest! {
        #[test]
        fn round_trip(items in proptest::collection::vec((0u32..=u32::MAX / 10, text_strategy()), 1..20)) {
            let input: Vec<TimedLine> =
                items.iter().map(|(cs, t)| timed(cs * 10, t)).collect();
            let mut expected = input.clone();
            expected.sort_by_key(|l| l.start_ms);
            let parsed = parse_lrc(&format_lrc(&input)).expect("is LRC");
            prop_assert_eq!(parsed.lines, expected);
        }
    }
}
