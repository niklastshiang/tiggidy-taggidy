//! Choosing lyrics from LRCLIB's answers. The network part lives in Kotlin (`LrclibClient`); this
//! module only reads the two JSON bodies it gets back (SPEC-lyrics, *Lookup*).
//!
//! Records are read as loose JSON (`serde_json::Value`): a field that is missing or of the wrong
//! type is the same as absent, and a body that is not JSON counts as nothing.

use serde_json::Value;

use crate::tags::TimedLine;
use crate::tags::lrc::parse_lrc;

/// How far a search record's duration may be from the song's, in milliseconds (LRCLIB's own
/// tolerance for `/api/get`), inclusive.
const TOLERANCE_MS: f64 = 2000.0;

/// What cuts an artist tag into names (SPEC-lyrics-artist-fallback 2; a bracketed feature part
/// cuts too, see `feature_bracket`). Not "&", " x ", " and " or
/// "/": those are parts of real names.
const NAME_SEPARATORS: [&str; 5] = [",", ";", " feat. ", " ft. ", " featuring "];

/// Album artist values that name no artist, as compared by `folded`.
const VARIOUS_ARTISTS: [&str; 10] = [
    "various artists",
    "various",
    "va",
    "v.a.",
    "v/a",
    "verschiedene interpreten",
    "verschiedene künstler",
    "diverse",
    "diverse interpreten",
    "разные исполнители",
];

/// What LRCLIB has for a song.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Found {
    /// Synced lyrics that parse as LRC with at least one timed line.
    Synced {
        /// The lines, sorted by time.
        lines: Vec<TimedLine>,
    },
    /// Plain lyrics only.
    Plain {
        /// The text as LRCLIB has it.
        text: String,
    },
    /// The song has no lyrics (LRCLIB's `instrumental` flag).
    Instrumental,
    /// Nothing usable.
    NotFound,
}

/// What one record offers. The order is the preference order: synced, then plain, then
/// instrumental.
#[derive(Debug, Clone, PartialEq, Eq)]
enum Content {
    Synced(Vec<TimedLine>),
    Plain(String),
    Instrumental,
}

impl Content {
    fn rank(&self) -> u8 {
        match self {
            Self::Synced(_) => 0,
            Self::Plain(_) => 1,
            Self::Instrumental => 2,
        }
    }

    fn into_found(self) -> Found {
        match self {
            Self::Synced(lines) => Found::Synced { lines },
            Self::Plain(text) => Found::Plain { text },
            Self::Instrumental => Found::Instrumental,
        }
    }
}

/// Picks the lyrics from LRCLIB's `/api/get` body and, when that gives nothing, its `/api/search`
/// body. `None` stands for a request that was not made or did not answer 200.
///
/// - A `/api/get` record wins when usable: `instrumental` → `Instrumental`; synced text that
///   parses as LRC with a timed line → `Synced`; else non-blank `plainLyrics` → `Plain`. Synced
///   text that does not parse is treated as missing, never as plain text.
/// - Otherwise the search records within 2 s (inclusive) of `duration_ms` compete: synced before
///   plain, then the smallest duration difference, then LRCLIB's order. An instrumental one wins
///   only when no record of the answer has lyrics, whatever its length: LRCLIB marks some sung
///   songs as instrumental.
/// - Malformed JSON, a body of the wrong shape, a record without a duration (search) or without
///   usable content counts as nothing. Nothing at all → `NotFound`.
#[uniffi::export]
#[must_use]
pub fn choose_lrclib(
    get_body: Option<String>,
    search_body: Option<String>,
    duration_ms: u64,
) -> Found {
    get_body
        .and_then(|body| serde_json::from_str::<Value>(&body).ok())
        .and_then(|record| content(&record))
        .or_else(|| {
            search_body
                .and_then(|body| serde_json::from_str::<Value>(&body).ok())
                .and_then(|records| best_of_search(&records, duration_ms))
        })
        .map_or(Found::NotFound, Content::into_found)
}

/// The artist names to ask LRCLIB with after the whole artist tag brought no synced lyrics
/// (SPEC-lyrics-artist-fallback 2): the album artist, then the first name of the artist tag.
#[uniffi::export]
#[must_use]
pub fn lrclib_extra_artists(artist: &str, album_artist: Option<String>) -> Vec<String> {
    let whole = folded(artist);
    let mut names: Vec<String> = Vec::new();
    for name in [album_artist, first_name(artist).map(str::to_owned)]
        .into_iter()
        .flatten()
    {
        let name = name.trim();
        let key = folded(name);
        if key.is_empty()
            || key == whole
            || VARIOUS_ARTISTS.contains(&key.as_str())
            || names.iter().any(|asked| folded(asked) == key)
        {
            continue;
        }
        names.push(name.to_owned());
    }
    names
}

/// How names are compared: white space folded to single spaces, lower case. Not
/// `identify::text::normalise`, which drops a featuring part, so "A feat. B" would equal "A".
fn folded(name: &str) -> String {
    name.split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .to_lowercase()
}

/// The text of `artist` before its first separator; `None` when there is none.
fn first_name(artist: &str) -> Option<&str> {
    // ASCII lower-casing keeps every byte offset, and every separator starts with an ASCII byte.
    let lower = artist.to_ascii_lowercase();
    let end = NAME_SEPARATORS
        .iter()
        .filter_map(|separator| lower.find(separator))
        .chain(feature_bracket(&lower))
        .min()?;
    Some(&artist[..end])
}

/// The offset of the first opening round or square bracket whose text, after optional spaces,
/// starts with feat., feat, ft., ft or featuring as a whole word (SPEC-lyrics-artist-fallback 2b).
/// `lower` is ASCII-lower-cased, so the offsets are those of the artist tag.
fn feature_bracket(lower: &str) -> Option<usize> {
    lower.char_indices().find_map(|(at, c)| {
        if c != '(' && c != '[' {
            return None;
        }
        let inside = lower[at + 1..].trim_start();
        let word_end = inside
            .find(|c: char| !c.is_alphanumeric())
            .unwrap_or(inside.len());
        matches!(&inside[..word_end], "feat" | "ft" | "featuring").then_some(at)
    })
}

/// The lyrics of a further request's `/api/search` body (SPEC-lyrics-artist-fallback 3): as
/// `choose_lrclib` with no `get` body, but only records whose `trackName` is `title` and whose
/// `artistName` is one of `artists` (the name asked, the whole artist tag) compete.
#[uniffi::export]
#[must_use]
pub fn choose_lrclib_further(
    search_body: &str,
    duration_ms: u64,
    title: &str,
    artists: &[String],
) -> Found {
    let title = folded(title);
    let artists: Vec<String> = artists.iter().map(|artist| folded(artist)).collect();
    let of_the_song = |record: &Value| {
        let text = |key: &str| record.get(key).and_then(Value::as_str).map(folded);
        text("trackName").is_some_and(|track| track == title)
            && text("artistName").is_some_and(|artist| artists.contains(&artist))
    };
    serde_json::from_str::<Value>(search_body)
        .ok()
        .and_then(|records| {
            let records = records.as_array()?;
            let kept: Vec<Value> = records.iter().filter(|r| of_the_song(r)).cloned().collect();
            best_of_search(&Value::Array(kept), duration_ms)
        })
        .map_or(Found::NotFound, Content::into_found)
}

/// What a lookup comes to when a further request (one artist name) answered `extra` and the
/// requests so far came to `have` (SPEC-lyrics-artist-fallback 4).
#[uniffi::export]
#[must_use]
pub fn merge_lrclib_extra(have: Found, extra: Found) -> Found {
    if preference(&extra) < preference(&have) {
        extra
    } else {
        have
    }
}

/// Lower is better: synced, plain, instrumental, nothing.
const fn preference(found: &Found) -> u8 {
    match found {
        Found::Synced { .. } => 0,
        Found::Plain { .. } => 1,
        Found::Instrumental => 2,
        Found::NotFound => 3,
    }
}

fn best_of_search(records: &Value, duration_ms: u64) -> Option<Content> {
    let song_ms = f64::from(u32::try_from(duration_ms).unwrap_or(u32::MAX));
    let mut best: Option<(u8, f64, Content)> = None;
    for record in records.as_array()? {
        let Some(seconds) = record.get("duration").and_then(Value::as_f64) else {
            continue;
        };
        let diff = (seconds * 1000.0 - song_ms).abs();
        if diff > TOLERANCE_MS {
            continue;
        }
        let Some(found) = content(record) else {
            continue;
        };
        let better = best.as_ref().is_none_or(|(rank, best_diff, _)| {
            (found.rank(), diff).partial_cmp(&(*rank, *best_diff)) == Some(std::cmp::Ordering::Less)
        });
        if better {
            best = Some((found.rank(), diff, found));
        }
    }
    let sung = || {
        records.as_array().is_some_and(|records| {
            records
                .iter()
                .filter_map(content)
                .any(|found| found != Content::Instrumental)
        })
    };
    best.map(|(_, _, found)| found)
        .filter(|found| *found != Content::Instrumental || !sung())
}

fn content(record: &Value) -> Option<Content> {
    if record.get("instrumental").and_then(Value::as_bool) == Some(true) {
        return Some(Content::Instrumental);
    }
    let text = |key: &str| record.get(key).and_then(Value::as_str);
    if let Some(lrc) = text("syncedLyrics").and_then(parse_lrc) {
        return Some(Content::Synced(lrc.lines));
    }
    text("plainLyrics")
        .filter(|plain| !plain.trim().is_empty())
        .map(|plain| Content::Plain(plain.to_owned()))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn synced(lines: &[(u32, &str)]) -> Found {
        Found::Synced {
            lines: lines
                .iter()
                .map(|&(ms, text)| TimedLine {
                    start_ms: Some(ms),
                    text: text.to_owned(),
                })
                .collect(),
        }
    }

    fn plain(text: &str) -> Found {
        Found::Plain {
            text: text.to_owned(),
        }
    }

    fn choose(get: Option<&str>, search: Option<&str>) -> Found {
        choose_lrclib(get.map(str::to_owned), search.map(str::to_owned), 180_000)
    }

    const GET_SYNCED: &str = r#"{"id":1,"trackName":"A","artistName":"B","albumName":"C",
        "duration":180.4,"instrumental":false,"plainLyrics":"one\ntwo",
        "syncedLyrics":"[00:01.50] one\n[00:03.00] two"}"#;

    #[test]
    fn get_record_with_synced_lyrics() {
        assert_eq!(
            choose(Some(GET_SYNCED), None),
            synced(&[(1500, "one"), (3000, "two")])
        );
    }

    #[test]
    fn get_record_with_plain_lyrics_only() {
        let body =
            r#"{"duration":180,"instrumental":false,"plainLyrics":"one\ntwo","syncedLyrics":null}"#;
        assert_eq!(choose(Some(body), None), plain("one\ntwo"));
    }

    #[test]
    fn instrumental_get_record() {
        let body = r#"{"duration":180,"instrumental":true,"plainLyrics":null,"syncedLyrics":null}"#;
        assert_eq!(choose(Some(body), None), Found::Instrumental);
    }

    #[test]
    fn get_record_wins_over_search() {
        let search = r#"[{"duration":180,"plainLyrics":"other","syncedLyrics":"[00:01.00] x"}]"#;
        assert_eq!(
            choose(Some(GET_SYNCED), Some(search)),
            synced(&[(1500, "one"), (3000, "two")])
        );
    }

    #[test]
    fn synced_text_that_is_not_lrc_is_ignored_for_plain() {
        let body = r#"{"duration":180,"syncedLyrics":"just words","plainLyrics":"plain words"}"#;
        assert_eq!(choose(Some(body), None), plain("plain words"));
        let only = r#"{"duration":180,"syncedLyrics":"just words","plainLyrics":"  "}"#;
        assert_eq!(choose(Some(only), None), Found::NotFound);
    }

    #[test]
    fn search_applies_the_duration_filter_inclusively() {
        let search = r#"[
            {"duration":183.0,"syncedLyrics":"[00:01.00] far"},
            {"duration":182.0,"plainLyrics":"edge"},
            {"duration":177.9,"plainLyrics":"too far"}]"#;
        assert_eq!(choose(None, Some(search)), plain("edge"));
        let outside = r#"[{"duration":182.01,"plainLyrics":"no"},{"plainLyrics":"no duration"}]"#;
        assert_eq!(choose(None, Some(outside)), Found::NotFound);
    }

    #[test]
    fn search_prefers_synced_then_nearest_then_order() {
        let search = r#"[
            {"duration":180.0,"plainLyrics":"exact plain"},
            {"duration":181.5,"syncedLyrics":"[00:01.00] far synced"},
            {"duration":179.0,"syncedLyrics":"[00:02.00] near synced"},
            {"duration":181.0,"syncedLyrics":"[00:03.00] same distance, later"}]"#;
        assert_eq!(choose(None, Some(search)), synced(&[(2000, "near synced")]));
        let ties = r#"[
            {"duration":179.0,"syncedLyrics":"[00:01.00] first"},
            {"duration":181.0,"syncedLyrics":"[00:02.00] second"}]"#;
        assert_eq!(choose(None, Some(ties)), synced(&[(1000, "first")]));
    }

    #[test]
    fn search_ranks_instrumental_last() {
        let search = r#"[
            {"duration":180.0,"instrumental":true},
            {"duration":181.0,"plainLyrics":"words"}]"#;
        assert_eq!(choose(None, Some(search)), plain("words"));
        let only =
            r#"[{"duration":181.0,"instrumental":true},{"duration":180.5,"instrumental":true}]"#;
        assert_eq!(choose(None, Some(only)), Found::Instrumental);
    }

    #[test]
    fn an_instrumental_record_does_not_count_next_to_lyrics_of_another_length() {
        for lyrics in [
            r#""plainLyrics":"words""#,
            r#""syncedLyrics":"[00:01.00] x""#,
        ] {
            for length in [r#""duration":240.0,"#, ""] {
                let search =
                    format!(r#"[{{"duration":180.0,"instrumental":true}},{{{length}{lyrics}}}]"#);
                assert_eq!(choose(None, Some(&search)), Found::NotFound, "{search}");
            }
        }
        // A record without usable lyrics says nothing.
        let search =
            r#"[{"duration":180.0,"instrumental":true},{"duration":240.0,"plainLyrics":" "}]"#;
        assert_eq!(choose(None, Some(search)), Found::Instrumental);
    }

    #[test]
    fn a_get_body_without_use_falls_through_to_search() {
        let get = r#"{"message":"Failed to find specified track","name":"TrackNotFound","statusCode":404}"#;
        let search = r#"[{"duration":180,"plainLyrics":"words"}]"#;
        assert_eq!(choose(Some(get), Some(search)), plain("words"));
    }

    #[test]
    fn nothing_usable_is_not_found() {
        assert_eq!(choose(None, None), Found::NotFound);
        assert_eq!(choose(None, Some("[]")), Found::NotFound);
        assert_eq!(choose(Some("not json"), Some("<html>")), Found::NotFound);
        assert_eq!(choose(Some("[1]"), Some("{}")), Found::NotFound);
        assert_eq!(
            choose(Some("{}"), Some("[1,{\"duration\":\"x\"}]")),
            Found::NotFound
        );
    }

    #[test]
    fn an_enormous_duration_is_clamped_not_wrapped() {
        let search = r#"[{"duration":0.5,"plainLyrics":"words"}]"#;
        assert_eq!(
            choose_lrclib(None, Some(search.to_owned()), u64::MAX),
            Found::NotFound
        );
    }
}
