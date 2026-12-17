//! The count of identify-17: what the rule of SPEC-suggestions 3 would suggest over a library, run by
//! hand on the PC and never in a check (the tool is not shipped). It needs a folder (`TIGGIDY_LIBRARY_DIR`)
//! that holds `library.json` (a list of songs: file, title, artist, album, year, track, `duration_ms`);
//! without the variable the run test does nothing. The answers are asked for by
//! `scripts/fetch_library_answers.py` and kept in the folder, so that nothing is asked twice:
//!
//!     TIGGIDY_LIBRARY_DIR=<folder> cargo test --test identify_library -- --nocapture
//!     python3 scripts/fetch_library_answers.py <folder>
//!     TIGGIDY_LIBRARY_DIR=<folder> cargo test --test identify_library -- --nocapture
//!
//! The first run writes `queries.json`; the last writes `table.tsv` (one line per song and item
//! that would be suggested, with what the file says, what `MusicBrainz` says and why) and prints the
//! counts: how many songs, how many were recognised, how many get a suggestion by the rule and by
//! a loose first version of it (a difference of the plain values, nothing else). The folder is outside
//! the repository: it holds the names of a library.

use std::fmt::Write as _;
use std::path::{Path, PathBuf};

use serde_json::Value;
use tiggidy_core::identify::text::normalise;
use tiggidy_core::identify::{
    Choice, Differing, Identity, SongClues, differing, identify_by_text, search_query,
};

/// What a song of the library tells about itself, as the app's `SongClues` read it.
fn clues(song: &Value) -> SongClues {
    let text = |key: &str| song[key].as_str().map(str::to_owned);
    SongClues {
        title: text("title"),
        artist: text("artist"),
        album: text("album"),
        duration_ms: song["duration_ms"].as_u64().filter(|&ms| ms > 0),
        file_name: text("file").unwrap_or_default(),
    }
}

/// The search of every song, in the order of the library; `None` for a song with nothing to search by.
fn queries(library: &[Value]) -> Vec<Option<String>> {
    library
        .iter()
        .map(|song| search_query(&clues(song)))
        .collect()
}

/// What the file says of the three items.
fn said(song: &Value) -> (Option<String>, Option<u16>, Option<u32>) {
    (
        song["album"].as_str().map(str::to_owned),
        song["year"].as_u64().and_then(|n| u16::try_from(n).ok()),
        song["track"].as_u64().and_then(|n| u32::try_from(n).ok()),
    )
}

/// The first, loose version of the rule: the plain values differ, nothing else is asked.
fn loosely(song: &Value, identity: &Identity) -> Differing {
    let (album, year, track) = said(song);
    let Some(album) = album.filter(|album| !normalise(album).is_empty()) else {
        return Differing::default();
    };
    match &identity.release {
        None => Differing {
            album: identity
                .own_album
                .as_ref()
                .filter(|own| normalise(&own.title) != normalise(&album))
                .map(|own| own.title.clone()),
            ..Differing::default()
        },
        Some(release) => Differing {
            album: None,
            year: year
                .zip(release.year)
                .filter(|(a, b)| a != b)
                .map(|(_, b)| b),
            track_number: track
                .filter(|&n| n > 0)
                .zip(release.track_number)
                .filter(|(a, b)| a != b)
                .map(|(_, b)| b),
        },
    }
}

/// The lines of the table for one song: item, what the file says, what `MusicBrainz` says, why.
fn lines(song: &Value, identity: &Identity, differs: &Differing, loose: &Differing) -> Vec<String> {
    let name = song["file"].as_str().unwrap_or("?");
    let (album, year, track) = said(song);
    let years: Vec<String> = identity
        .editions
        .iter()
        .map(|e| e.year.map_or("-".to_owned(), |y| y.to_string()))
        .collect();
    let tracks: Vec<String> = identity
        .editions
        .iter()
        .map(|e| e.track_number.map_or("-".to_owned(), |n| n.to_string()))
        .collect();
    let on = identity.release.as_ref().map_or_else(
        || "no release".to_owned(),
        |r| format!("same album \"{}\"", r.title),
    );
    let mut out = Vec::new();
    let mut row = |item: &str, file: String, mb: String, why: String, kept: bool, loose: bool| {
        if kept || loose {
            let verdict = match (kept, loose) {
                (true, _) => "rule",
                (false, true) => "loose only",
                _ => "",
            };
            out.push(format!("{name}\t{item}\t{file}\t{mb}\t{why}\t{verdict}"));
        }
    };
    row(
        "album",
        album.clone().unwrap_or_default(),
        differs
            .album
            .clone()
            .or_else(|| loose.album.clone())
            .unwrap_or_default(),
        format!(
            "the tag names no release of the song; own album {:?}",
            identity.own_album.as_ref().map(|a| (&a.title, a.year))
        ),
        differs.album.is_some(),
        loose.album.is_some(),
    );
    row(
        "year",
        year.map_or(String::new(), |y| y.to_string()),
        differs
            .year
            .or(loose.year)
            .map_or(String::new(), |y| y.to_string()),
        format!("{on}; years of its editions {years:?}"),
        differs.year.is_some(),
        loose.year.is_some(),
    );
    row(
        "track",
        track.map_or(String::new(), |y| y.to_string()),
        differs
            .track_number
            .or(loose.track_number)
            .map_or(String::new(), |y| y.to_string()),
        format!(
            "{on}; positions of its editions {tracks:?}; other discs {}",
            identity.editions.iter().any(|e| e.later_disc)
        ),
        differs.track_number.is_some(),
        loose.track_number.is_some(),
    );
    out
}

fn folder() -> Option<PathBuf> {
    std::env::var_os("TIGGIDY_LIBRARY_DIR").map(PathBuf::from)
}

fn read_json(path: &Path) -> Value {
    let text = std::fs::read_to_string(path).unwrap_or_else(|e| panic!("{}: {e}", path.display()));
    serde_json::from_str(&text).unwrap_or_else(|e| panic!("{}: {e}", path.display()))
}

/// How many songs of each outcome, and the table.
#[derive(Debug, Default, PartialEq, Eq)]
struct Count {
    songs: usize,
    no_answer: usize,
    recognised: usize,
    with_rule: usize,
    with_loose: usize,
    table: Vec<String>,
    /// One line per song: how it came out, for judging what the rule leaves alone.
    overview: Vec<String>,
}

fn count(library: &[Value], answers: &dyn Fn(&str) -> Option<String>) -> Count {
    let mut count = Count {
        songs: library.len(),
        ..Count::default()
    };
    for song in library {
        let clues = clues(song);
        let name = song["file"].as_str().unwrap_or("?");
        let Some(query) = search_query(&clues) else {
            count.overview.push(format!("{name}\tnothing to search by"));
            continue;
        };
        let Some(body) = answers(&query) else {
            count.no_answer += 1;
            count.overview.push(format!("{name}\tno answer"));
            continue;
        };
        let identity = match identify_by_text(&clues, &body) {
            Ok(Choice::Match { identity }) => identity,
            other => {
                count.overview.push(format!(
                    "{name}\t{}",
                    other.map_or_else(|e| e.to_string(), |c| format!("{c:?}"))
                ));
                continue;
            }
        };
        count.overview.push(format!(
            "{name}\tfile album {:?} | release {:?} | own album {:?} | via {:?} | covers {:?}",
            song["album"].as_str().unwrap_or(""),
            identity
                .release
                .as_ref()
                .map(|r| (&r.title, r.year, r.track_number)),
            identity.own_album.as_ref().map(|a| (&a.title, a.year)),
            identity.via,
            identity
                .cover_releases
                .iter()
                .map(|c| (c.title.as_str(), c.same_album))
                .collect::<Vec<_>>()
        ));
        count.recognised += 1;
        let (album, year, track) = said(song);
        let rule = differing(album, year, track, &identity);
        let loose = loosely(song, &identity);
        count.with_rule += usize::from(rule != Differing::default());
        count.with_loose += usize::from(loose != Differing::default());
        count.table.extend(lines(song, &identity, &rule, &loose));
    }
    count
}

#[test]
fn a_song_is_searched_as_the_app_searches_it() {
    let library: Vec<Value> = serde_json::from_str(
        r#"[{"file":"a.mp3","title":"Invented Song","artist":"Nobody","album":"Made Up","duration_ms":200000},
            {"file":"b.mp3","title":null,"artist":null,"album":null,"duration_ms":0}]"#,
    )
    .expect("json");
    let queries = queries(&library);
    let first = queries[0].as_deref().expect("a query");
    assert!(first.contains("+recording:\"Invented Song\""));
    assert!(first.contains("+dur:[197000 TO 203000]"));
    assert!(first.contains("release:\"Made Up\""));
    // No title and artist, and a file name without a dash: nothing to search by.
    assert_eq!(queries[1], None);
}

#[test]
fn the_count_tells_the_rule_from_the_loose_one() {
    let song = |year: u32| serde_json::json!({"file":"a.mp3","title":"Song","artist":"Band","album":"LP","year":year,"track":2,"duration_ms":200_000});
    let body = r#"{"recordings":[{"id":"r","title":"Song","length":200000,
        "artist-credit":[{"artist":{"id":"a"},"name":"Band"}],
        "releases":[
          {"id":"x","title":"LP","date":"2001","status":"Official","release-group":{"id":"g","primary-type":"Album"},"media":[{"track-offset":1}]},
          {"id":"y","title":"LP","date":"2011","status":"Official","release-group":{"id":"h","primary-type":"Album"},"media":[{"track-offset":1}]}]}]}"#;
    // 2011 is the year of a reissue of the album: only the loose rule offers 2001 for it.
    let library = [song(2011), song(1999)];
    let answers = |_: &str| Some(body.to_owned());
    let counted = count(&library, &answers);
    assert_eq!(
        (
            counted.songs,
            counted.recognised,
            counted.with_rule,
            counted.with_loose
        ),
        (2, 2, 1, 2)
    );
    assert_eq!(counted.table.len(), 2);
    assert!(
        counted
            .table
            .iter()
            .any(|line| line.ends_with("loose only"))
    );
    assert_eq!(count(&library, &|_| None).no_answer, 2);
}

#[test]
fn the_library_run() {
    let Some(folder) = folder() else {
        return;
    };
    let library: Vec<Value> = read_json(&folder.join("library.json"))
        .as_array()
        .expect("library.json is a list")
        .clone();
    let asked: Vec<Value> = queries(&library)
        .into_iter()
        .map(|query| query.map_or(Value::Null, Value::String))
        .collect();
    std::fs::write(
        folder.join("queries.json"),
        serde_json::to_string_pretty(&asked).expect("json"),
    )
    .expect("write queries.json");
    let index = std::fs::read_to_string(folder.join("answers.json")).map_or(Value::Null, |text| {
        serde_json::from_str(&text).expect("answers.json")
    });
    let answers = |query: &str| {
        let file = index.get(query)?.as_str()?;
        std::fs::read_to_string(folder.join("answers").join(file)).ok()
    };
    let counted = count(&library, &answers);
    let mut table = String::from("file\titem\tfile says\tMusicBrainz says\twhy\tby\n");
    for line in &counted.table {
        writeln!(table, "{line}").expect("string");
    }
    std::fs::write(folder.join("table.tsv"), table).expect("write table.tsv");
    std::fs::write(folder.join("songs.tsv"), counted.overview.join("\n")).expect("write songs.tsv");
    println!(
        "{} songs, {} searches, {} answers missing, {} recognised; with a suggestion: {} by the rule, {} by the loose version",
        counted.songs,
        asked.iter().filter(|q| !q.is_null()).count(),
        counted.no_answer,
        counted.recognised,
        counted.with_rule,
        counted.with_loose
    );
}
