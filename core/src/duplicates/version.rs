//! Which version of a song a file is, by what its title, album and file name say (SPEC-duplicates
//! rule 3). A live take, a remix or a remaster is never the same as the song without that word.

use std::collections::BTreeSet;

use super::DuplicateSong;
use crate::identify::clean_names;
use crate::identify::text::{last_part, normalise, without_extension};

/// Words that name a version, each with the one they are compared as.
const WORDS: [(&str, &str); 52] = [
    ("live", "live"),
    ("unplugged", "acoustic"),
    ("acoustic", "acoustic"),
    ("akustik", "acoustic"),
    ("akustisch", "acoustic"),
    ("demo", "demo"),
    ("rehearsal", "demo"),
    ("instrumental", "instrumental"),
    ("instrumentals", "instrumental"),
    ("karaoke", "karaoke"),
    ("playback", "karaoke"),
    ("acapella", "a cappella"),
    ("acappella", "a cappella"),
    ("cappella", "a cappella"),
    ("remix", "remix"),
    ("remixed", "remix"),
    ("remixes", "remix"),
    ("rmx", "remix"),
    ("mix", "mix"),
    ("mixed", "mix"),
    ("bootleg", "bootleg"),
    ("mashup", "mashup"),
    ("rework", "rework"),
    ("reworked", "rework"),
    ("vip", "vip"),
    ("dub", "dub"),
    ("edit", "edit"),
    ("extended", "extended"),
    ("maxi", "extended"),
    ("radio", "radio"),
    ("club", "club"),
    ("sped", "sped up"),
    ("spedup", "sped up"),
    ("nightcore", "sped up"),
    ("slowed", "slowed"),
    ("reverb", "slowed"),
    ("8d", "8d"),
    ("remaster", "remaster"),
    ("remastered", "remaster"),
    ("remasterisé", "remaster"),
    ("version", "version"),
    ("session", "session"),
    ("sessions", "session"),
    ("take", "take"),
    ("alternate", "alternate"),
    ("alternative", "alternate"),
    ("reprise", "reprise"),
    ("orchestral", "orchestral"),
    ("symphonic", "orchestral"),
    ("piano", "piano"),
    ("cover", "cover"),
    ("clean", "clean"),
];

/// What a file says about the version it holds.
#[derive(Debug, PartialEq, Eq)]
pub(super) struct Version {
    /// The versions named in the title, the album or the file name, and the years beside a
    /// remaster.
    named: BTreeSet<String>,
    /// What stands behind the title ("(Radio Edit)", "- Berlin"); `None` without a title tag.
    title_ends: Option<BTreeSet<String>>,
}

pub(super) fn of(song: &DuplicateSong) -> Version {
    let title = cleaned(song);
    let name = without_extension(&song.file_name);
    let texts = [
        title.as_deref().unwrap_or_default(),
        song.album.as_deref().unwrap_or_default(),
        name,
    ];
    Version {
        named: texts.iter().flat_map(|text| named_in(text)).collect(),
        title_ends: title.map(|title| ends(&title).1),
    }
}

/// Whether two files are the same version: they name the same ones, and what stands behind their
/// titles is the same, when both have a title.
pub(super) fn same(a: &Version, b: &Version) -> bool {
    a.named == b.named
        && match (&a.title_ends, &b.title_ends) {
            (Some(x), Some(y)) => x == y,
            _ => true,
        }
}

/// The song's title as two files are compared by their names: empty without
/// a title tag. The version is no part of it.
pub(super) fn plain_title(song: &DuplicateSong) -> String {
    cleaned(song).map_or_else(String::new, |title| normalise(ends(&title).0))
}

/// The title tag without the junk of a download ("(Official Video)"); `None` when it is empty.
fn cleaned(song: &DuplicateSong) -> Option<String> {
    let title = song.title.as_deref().unwrap_or_default().trim();
    let artist = song.artist.as_deref().unwrap_or_default();
    (!title.is_empty()).then(|| clean_names(title, artist).title)
}

/// A title before its last parts, and those parts as they are compared; a featured artist is none.
fn ends(title: &str) -> (&str, BTreeSet<String>) {
    let mut parts = BTreeSet::new();
    let mut plain = title.trim();
    while let Some((before, last)) = last_part(plain) {
        if before.is_empty() {
            break;
        }
        let last = normalise(last);
        if !last.is_empty() {
            parts.insert(last);
        }
        plain = before;
    }
    (plain, parts)
}

/// The versions a text names. The years beside a remaster count, too: that of 2009 is not that of
/// 2023.
fn named_in(text: &str) -> BTreeSet<String> {
    let text = normalise(&text.replace('_', " "));
    let words: Vec<&str> = text.split(' ').collect();
    let mut found: BTreeSet<String> = words
        .iter()
        .filter_map(|word| WORDS.iter().find(|(name, _)| name == word))
        .map(|(_, version)| (*version).to_owned())
        .collect();
    if found.contains("remaster") {
        found.extend(
            words
                .iter()
                .filter(|word| word.len() == 4 && word.chars().all(|c| c.is_ascii_digit()))
                .map(|year| (*year).to_owned()),
        );
    }
    found
}
