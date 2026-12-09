//! Title and artist cleaned of what a download adds to them (SPEC-names rules 1 to 4).

use super::text::{artist_names, normalise};

/// A song's title and artist.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Names {
    pub title: String,
    pub artist: String,
}

/// Words that say what kind of upload it is: one of them makes a part junk.
const STRONG: [&str; 13] = [
    "video",
    "musikvideo",
    "videoclip",
    "audio",
    "lyric",
    "lyrics",
    "visualizer",
    "visualiser",
    "hd",
    "hq",
    "4k",
    "1080p",
    "720p",
];

/// Words that are junk only beside a strong one.
const WEAK: [&str; 9] = [
    "official",
    "offizielles",
    "music",
    "full",
    "with",
    "mit",
    "on",
    "screen",
    "clip",
];

/// Two words that are junk beside a strong one, as a whole only.
const WEAK_PAIRS: [(&str, &str); 2] = [("free", "download"), ("out", "now")];

/// What stands between a title and its last part (rule 1).
const BEFORE_LAST_PART: [&str; 2] = [" | ", " - "];

/// What stands between the artist and the title (rule 2).
const DASHES: [&str; 3] = [" - ", " – ", " — "];

/// `YouTube`'s name for a channel it made itself, behind the artist (rule 3).
const TOPIC: &str = " - Topic";

/// `title` and `artist` without the junk of SPEC-names 1 to 3: a part of the title that only says
/// what kind of upload it is, the artist at the front of the title, a last " - Topic" of the artist.
/// Neither becomes empty, nothing else of them is touched, and cleaning twice changes nothing more
/// (4): each rule is applied until none finds anything.
#[uniffi::export]
#[must_use]
pub fn clean_names(title: &str, artist: &str) -> Names {
    let mut artist = artist;
    while let Some(rest) = artist.strip_suffix(TOPIC).filter(|rest| !is_blank(rest)) {
        artist = rest.trim_end();
    }
    let mut title = title.to_owned();
    while let Some(shorter) = without_last_junk(&title)
        .or_else(|| without_bracketed_junk(&title))
        .or_else(|| without_artist(&title, artist))
    {
        title = shorter;
    }
    Names {
        title,
        artist: artist.to_owned(),
    }
}

fn is_blank(text: &str) -> bool {
    text.trim().is_empty()
}

/// Whether every word of `part` is a junk word and at least one a strong one.
fn is_junk(part: &str) -> bool {
    let lower = part.to_lowercase();
    let words: Vec<&str> = lower
        .split(|c: char| !c.is_alphanumeric())
        .filter(|word| !word.is_empty())
        .collect();
    let mut strong = false;
    let mut at = 0;
    while let Some(word) = words.get(at) {
        let pair = words
            .get(at + 1)
            .is_some_and(|next| WEAK_PAIRS.contains(&(*word, *next)));
        if pair {
            at += 2;
            continue;
        }
        if STRONG.contains(word) {
            strong = true;
        } else if !WEAK.contains(word) {
            return false;
        }
        at += 1;
    }
    strong
}

/// The title without its last part after " | " or " - ", when that part is junk and something is left.
fn without_last_junk(title: &str) -> Option<String> {
    let (at, separator) = BEFORE_LAST_PART
        .iter()
        .filter_map(|separator| title.rfind(separator).map(|at| (at, separator.len())))
        .max()?;
    let before = title[..at].trim();
    (is_junk(&title[at + separator..]) && !before.is_empty()).then(|| before.to_owned())
}

/// The parts of `title` in round or square brackets that stand in no other: where each begins and
/// where it ends, its brackets included. Brackets that do not close are no part.
fn bracketed(title: &str) -> Vec<(usize, usize)> {
    let mut parts = Vec::new();
    let mut depth = 0_usize;
    let mut start = 0;
    for (at, c) in title.char_indices() {
        match c {
            '(' | '[' => {
                if depth == 0 {
                    start = at;
                }
                depth += 1;
            }
            ')' | ']' if depth > 0 => {
                depth -= 1;
                if depth == 0 {
                    parts.push((start, at + c.len_utf8()));
                }
            }
            _ => {}
        }
    }
    parts
}

/// The title without its first bracketed part that is junk and leaves something, and without one
/// space beside it.
fn without_bracketed_junk(title: &str) -> Option<String> {
    bracketed(title).into_iter().find_map(|(start, end)| {
        if !is_junk(&title[start..end]) {
            return None;
        }
        let (before, after) = (&title[..start], &title[end..]);
        let (before, after) = match before.strip_suffix(' ') {
            Some(before) => (before, after),
            None => (before, after.strip_prefix(' ').unwrap_or(after)),
        };
        let rest = format!("{before}{after}");
        (!is_blank(&rest)).then(|| rest.trim().to_owned())
    })
}

/// The title without the artist at its front: the part before the first dash, when it is the artist
/// tag or its first name as `identify` compares them, and something is left.
fn without_artist(title: &str, artist: &str) -> Option<String> {
    let (at, dash) = DASHES
        .iter()
        .filter_map(|dash| title.find(dash).map(|at| (at, dash.len())))
        .min()?;
    let front = normalise(&title[..at]);
    let rest = title[at + dash..].trim();
    (!front.is_empty() && !rest.is_empty() && artist_names(artist).contains(&front))
        .then(|| rest.to_owned())
}
