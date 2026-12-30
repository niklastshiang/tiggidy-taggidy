//! Choosing lyrics from LRCLIB's answers. The network part lives in Kotlin (`LrclibClient`); this
//! module only reads the two JSON bodies it gets back (SPEC-lyrics, *Lookup*).
//!
//! Records are read as loose JSON (`serde_json::Value`): a field that is missing or of the wrong
//! type is the same as absent, and a body that is not JSON counts as nothing.

use serde_json::Value;

use crate::identify::text::{last_part, normalise};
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

/// The least agreement (`Aligned::agreement`) at which the text of another version is taken to be
/// what this recording sings (SPEC-lyrics-wider-search 5): stricter than `AGREEMENT_FLOOR`, for the
/// text was found under another length. The spike's songs with their own text have 0.59 to 1.0.
const OTHER_VERSION_FLOOR: f32 = 0.6;

/// Words that name how a recording was cut, not another recording (SPEC-lyrics-wider-search 2).
/// "remix", "live", "acoustic", "karaoke" and the like are left out on purpose: such a version can
/// be sung in another way.
const CUTS: [&str; 10] = [
    "edit",
    "extended",
    "radio",
    "original",
    "single",
    "album",
    "full",
    "remaster",
    "remastered",
    "remasterisé",
];

/// Words that stand beside one of `CUTS` and say nothing on their own.
const BESIDE_A_CUT: [&str; 4] = ["mix", "version", "length", "digital"];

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
    /// Only another version of the song, of another length, has lyrics: their text, never their
    /// times (SPEC-lyrics-wider-search 4).
    OtherVersion {
        /// The text, a line per line.
        text: String,
    },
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

/// Lower is better: synced, plain, instrumental, another version's text, nothing.
const fn preference(found: &Found) -> u8 {
    match found {
        Found::Synced { .. } => 0,
        Found::Plain { .. } => 1,
        Found::Instrumental => 2,
        Found::OtherVersion { .. } => 3,
        Found::NotFound => 4,
    }
}

/// The title to ask LRCLIB with when nothing was found under `title`: without the additions that
/// only say how the recording was cut ("(Radio Edit)", "- 2011 Remaster"), and without a featured
/// artist; `None` when it has none (SPEC-lyrics-wider-search 2).
#[uniffi::export]
#[must_use]
pub fn lrclib_bare_title(title: &str) -> Option<String> {
    let bare = without_cut(title);
    (normalise(bare) != normalise(title)).then(|| bare.to_owned())
}

/// The lyrics of another version of the song (SPEC-lyrics-wider-search 2 to 4), out of the
/// `/api/search` bodies a lookup got that came to nothing. A record counts when its title is
/// `title` but for additions such as "(Radio Edit)" and its artist is one of `artists` (the artist
/// tag and the names asked). One within 2 s of `duration_ms` is this recording under another
/// title and is taken as any other; of the rest the one nearest in length gives its text, without
/// times. Records without a length or without a sung text do not count.
#[uniffi::export]
#[must_use]
pub fn choose_lrclib_other_version(
    search_bodies: &[String],
    duration_ms: u64,
    title: &str,
    artists: &[String],
) -> Found {
    let title = normalise(without_cut(title));
    let artists: Vec<String> = artists.iter().map(|artist| normalise(artist)).collect();
    let of_the_song = |record: &Value| {
        let text = |key: &str| record.get(key).and_then(Value::as_str);
        text("trackName").is_some_and(|track| normalise(without_cut(track)) == title)
            && text("artistName").is_some_and(|artist| {
                let artist = normalise(artist);
                !artist.is_empty() && artists.contains(&artist)
            })
    };
    let records: Vec<Value> = search_bodies
        .iter()
        .filter_map(|body| serde_json::from_str::<Value>(body).ok())
        .filter_map(|records| records.as_array().cloned())
        .flatten()
        .filter(of_the_song)
        .collect();
    if title.is_empty() {
        return Found::NotFound;
    }
    let song_ms = f64::from(u32::try_from(duration_ms).unwrap_or(u32::MAX));
    let nearest = records
        .iter()
        .filter_map(|record| {
            let seconds = record.get("duration").and_then(Value::as_f64)?;
            let text = match content(record)? {
                Content::Synced(lines) => without_times(&lines)?,
                Content::Plain(text) => text,
                Content::Instrumental => return None,
            };
            Some(((seconds * 1000.0 - song_ms).abs(), text))
        })
        .min_by(|(a, _), (b, _)| a.total_cmp(b));
    match best_of_search(&Value::Array(records), duration_ms) {
        Some(found) if found != Content::Instrumental => found.into_found(),
        _ => nearest.map_or(Found::NotFound, |(_, text)| Found::OtherVersion { text }),
    }
}

/// Whether the text of another version is what this recording sings: `agreement` is what
/// `align_lyrics` gave for it (SPEC-lyrics-wider-search 5).
#[uniffi::export]
#[must_use]
pub fn other_version_fits(agreement: f32) -> bool {
    agreement >= OTHER_VERSION_FLOOR
}

/// The words of synced lines, a line each; `None` when none has any.
fn without_times(lines: &[TimedLine]) -> Option<String> {
    let text = lines
        .iter()
        .map(|line| line.text.trim())
        .collect::<Vec<_>>()
        .join("\n");
    (!text.trim().is_empty()).then_some(text)
}

/// A title before the last parts that only say how the recording was cut, or who is featured.
fn without_cut(title: &str) -> &str {
    let mut plain = title.trim();
    while let Some((before, last)) = last_part(plain) {
        if before.is_empty() || !is_cut(&normalise(last)) {
            break;
        }
        plain = before;
    }
    plain
}

/// Whether a title's last part, as `normalise` gives it, says how the recording was cut: at least
/// one word of `CUTS` and beside it only `BESIDE_A_CUT` and years. A featuring part is empty there.
fn is_cut(part: &str) -> bool {
    let mut words = part.split(' ').filter(|word| !word.is_empty()).peekable();
    if words.peek().is_none() {
        return true;
    }
    let mut cut = false;
    for word in words {
        if CUTS.contains(&word) {
            cut = true;
        } else if !BESIDE_A_CUT.contains(&word) && !is_year(word) {
            return false;
        }
    }
    cut
}

fn is_year(word: &str) -> bool {
    word.len() == 4 && word.bytes().all(|b| b.is_ascii_digit())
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

    fn other(bodies: &[&str], title: &str) -> Found {
        let bodies: Vec<String> = bodies.iter().map(|body| (*body).to_owned()).collect();
        let artists = ["Duo, Guest".to_owned(), "Duo".to_owned()];
        choose_lrclib_other_version(&bodies, 180_000, title, &artists)
    }

    fn other_text(text: &str) -> Found {
        Found::OtherVersion {
            text: text.to_owned(),
        }
    }

    fn record(track: &str, artist: &str, seconds: f64, lyrics: &str) -> String {
        format!(
            r#"{{"trackName":"{track}","artistName":"{artist}","duration":{seconds},{lyrics}}}"#
        )
    }

    #[test]
    fn a_bare_title_drops_only_what_says_how_the_song_was_cut() {
        for title in [
            "Song (Radio Edit)",
            "Song [Extended Mix]",
            "Song - Original Mix",
            "Song (feat. Guest) [Extended]",
            "Song - 2011 Remaster",
            "Song (Remastered 2011) - Single Version",
            "Song (Full Length Version)",
        ] {
            assert_eq!(lrclib_bare_title(title), Some("Song".to_owned()), "{title}");
        }
        for title in [
            "Song",
            "Song (Live)",
            "Song (Somebody Remix)",
            "Song (Somebody Extended Remix)",
            "Song (Acoustic Version)",
            "Song (Version)",
            "Song (1999)",
            "Song - Part Two",
            "(Radio Edit)",
        ] {
            assert_eq!(lrclib_bare_title(title), None, "{title}");
        }
        // A featured artist alone is no other name for LRCLIB's search: it is not asked again.
        assert_eq!(lrclib_bare_title("Song (feat. Guest)"), None);
    }

    #[test]
    fn another_version_gives_its_text_and_never_its_times() {
        let body = format!(
            "[{}]",
            record(
                "Song (Extended Mix)",
                "Duo",
                320.0,
                r#""syncedLyrics":"[00:01.00] one\n[00:02.00] two""#,
            )
        );
        assert_eq!(other(&[&body], "Song (Radio Edit)"), other_text("one\ntwo"));
        assert_eq!(other(&[&body], "Song"), other_text("one\ntwo"));
    }

    #[test]
    fn the_nearest_length_wins_over_all_answers() {
        let far = format!(
            "[{}]",
            record("Song", "Duo", 300.0, r#""plainLyrics":"far""#)
        );
        let near = format!(
            "[{}]",
            record("Song", "Duo, Guest", 200.0, r#""plainLyrics":"near""#)
        );
        assert_eq!(other(&[&far, &near], "Song"), other_text("near"));
        assert_eq!(other(&[&near, &far], "Song"), other_text("near"));
        assert_eq!(other(&["not json", "{}", &far], "Song"), other_text("far"));
    }

    #[test]
    fn a_record_of_this_length_is_the_recording_itself() {
        let body = format!(
            "[{},{}]",
            record("Song", "Duo", 185.0, r#""plainLyrics":"other""#),
            record("Song", "Duo", 181.0, r#""syncedLyrics":"[00:01.00] own""#)
        );
        assert_eq!(
            other(&[&body], "Song (Radio Edit)"),
            synced(&[(1000, "own")])
        );
    }

    #[test]
    fn another_song_another_artist_or_another_take_does_not_count() {
        let lyrics = r#""plainLyrics":"words""#;
        for (track, artist) in [
            ("Other", "Duo"),
            ("Song", "Somebody"),
            ("Song", ""),
            ("Song (Live)", "Duo"),
            ("Song (Somebody Remix)", "Duo"),
            ("Song (Karaoke Version)", "Duo"),
        ] {
            let body = format!("[{}]", record(track, artist, 300.0, lyrics));
            assert_eq!(other(&[&body], "Song"), Found::NotFound, "{track} {artist}");
        }
        // A live take asks for a live take.
        let live = format!("[{}]", record("Song (Live)", "Duo", 300.0, lyrics));
        assert_eq!(other(&[&live], "Song (Live)"), other_text("words"));
    }

    #[test]
    fn instrumental_or_empty_records_of_other_lengths_give_nothing() {
        for lyrics in [
            r#""instrumental":true"#,
            r#""plainLyrics":"  ""#,
            r#""syncedLyrics":"[00:01.00] ""#,
        ] {
            let body = format!("[{}]", record("Song", "Duo", 300.0, lyrics));
            assert_eq!(other(&[&body], "Song"), Found::NotFound, "{lyrics}");
        }
        let no_length = r#"[{"trackName":"Song","artistName":"Duo","plainLyrics":"words"}]"#;
        assert_eq!(other(&[no_length], "Song"), Found::NotFound);
        assert_eq!(other(&[], "Song"), Found::NotFound);
        // Names of signs alone say nothing when they are compared.
        let signs = format!(
            "[{}]",
            record("???", "Duo", 300.0, r#""plainLyrics":"words""#)
        );
        assert_eq!(other(&[&signs], "!!!"), Found::NotFound);
        let by_signs = format!(
            "[{}]",
            record("Song", "???", 300.0, r#""plainLyrics":"words""#)
        );
        assert_eq!(
            choose_lrclib_other_version(&[by_signs], 180_000, "Song", &["!!!".to_owned()]),
            Found::NotFound
        );
        // The instrumental of this length does not hide the sung version.
        let both = format!(
            "[{},{}]",
            record("Song", "Duo", 180.0, r#""instrumental":true"#),
            record("Song", "Duo", 300.0, r#""plainLyrics":"words""#)
        );
        assert_eq!(other(&[&both], "Song"), other_text("words"));
    }

    #[test]
    fn another_version_must_fit_better_than_the_songs_own_text() {
        assert!(!other_version_fits(0.59));
        assert!(other_version_fits(0.6));
        assert!(!other_version_fits(f32::NAN));
        assert!(!other_version_fits(crate::lyrics::align::AGREEMENT_FLOOR));
    }

    #[test]
    fn another_versions_text_is_the_last_before_nothing() {
        let text = other_text("words");
        assert_eq!(
            merge_lrclib_extra(Found::NotFound, text.clone()),
            text.clone()
        );
        assert_eq!(
            merge_lrclib_extra(text, Found::Instrumental),
            Found::Instrumental
        );
    }
}
