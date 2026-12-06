//! Which recording a song is, and which release (SPEC-identify rules 2 and 3).

use super::answer::{FoundRelease, Recording};
use super::text::{artist_names, normalise};
use super::{Choice, Identity, OtherGroup, Release, SongClues, TOLERANCE_MS, Via, search_terms};

/// The choice among the recordings a text search found.
///
/// Every recording that passes rule 2 is kept; their releases are pooled and the release is
/// chosen by rule 3; the recording is the one that carries it. None passes: `Unsure` when one
/// would pass with the bracketed parts of both titles left out, else `NotFound`.
#[must_use]
pub fn choose(clues: &SongClues, recordings: &[Recording]) -> Choice {
    let Some((title, artist)) = search_terms(clues) else {
        return Choice::NotFound;
    };
    let wanted = Wanted {
        artists: artist_names(&artist),
        album: clues
            .album
            .as_deref()
            .map(normalise)
            .filter(|album| !album.is_empty()),
        duration_ms: clues.duration_ms,
    };
    let title = normalise(&title);
    let passing: Vec<&Recording> = recordings
        .iter()
        .filter(|recording| normalise(&recording.title) == title && wanted.fits(recording))
        .collect();
    if passing.is_empty() {
        let loose = normalise(&without_brackets(&clues_title(clues, &title)));
        let close = recordings.iter().any(|recording| {
            normalise(&without_brackets(&recording.title)) == loose && wanted.fits(recording)
        });
        return if close {
            Choice::Unsure {
                reason: "a recording matches only without the version in brackets".to_owned(),
            }
        } else {
            Choice::NotFound
        };
    }
    let (recording, release) = match pick_release(&passing, wanted.album.as_deref()) {
        Some((recording, release)) => (recording, Some(release)),
        None => (passing[0], None),
    };
    Choice::Match {
        identity: Identity {
            recording_id: recording.id.clone(),
            title: recording.title.clone(),
            artist: recording.credit.clone(),
            release: release.map(|release| Release {
                id: release.id.clone(),
                group_id: release.group_id.clone(),
                title: release.title.clone(),
                year: release.year,
                track_number: release.position,
            }),
            via: Via::Text,
            other_groups: other_groups(&passing, release.map(|r| r.group_id.as_str())),
        },
    }
}

/// The title the song was searched by, as the clues give it (for the bracket comparison).
fn clues_title(clues: &SongClues, normalised: &str) -> String {
    search_terms(clues).map_or_else(|| normalised.to_owned(), |(title, _)| title)
}

struct Wanted {
    artists: Vec<String>,
    album: Option<String>,
    duration_ms: Option<u64>,
}

impl Wanted {
    /// Rule 2 apart from the title: the artist, and the length (or, without one, the album).
    fn fits(&self, recording: &Recording) -> bool {
        let credited: Vec<String> = recording
            .artists
            .iter()
            .map(|artist| normalise(&artist.name))
            .chain(std::iter::once(normalise(&recording.credit)))
            .collect();
        if !self.artists.iter().any(|name| credited.contains(name)) {
            return false;
        }
        match (recording.length_ms, self.duration_ms) {
            (Some(length), Some(duration)) => length.abs_diff(duration) <= TOLERANCE_MS,
            (Some(_), None) => true,
            (None, _) => self.album.as_deref().is_some_and(|album| {
                recording
                    .releases
                    .iter()
                    .any(|release| normalise(&release.title) == album)
            }),
        }
    }
}

/// Rule 3 over the releases of every passing recording.
fn pick_release<'a>(
    passing: &[&'a Recording],
    album: Option<&str>,
) -> Option<(&'a Recording, &'a FoundRelease)> {
    let pool: Vec<(&Recording, &FoundRelease)> = passing
        .iter()
        .flat_map(|recording| {
            recording
                .releases
                .iter()
                .map(move |release| (*recording, release))
        })
        .collect();
    let any_official = pool.iter().any(|(_, release)| release.official);
    let pool: Vec<(usize, &Recording, &FoundRelease)> = pool
        .into_iter()
        .filter(|(_, release)| release.official || !any_official)
        .enumerate()
        .map(|(order, (recording, release))| (order, recording, release))
        .collect();
    let earliest = |keep: &dyn Fn(&Recording, &FoundRelease) -> bool| {
        pool.iter()
            .filter(|(_, recording, release)| keep(recording, release))
            .min_by_key(|(order, _, release)| (date_key(release), *order))
            .map(|(_, recording, release)| (*recording, *release))
    };
    let plain = |release: &FoundRelease, kind: &str| {
        release.primary_type.as_deref() == Some(kind) && release.secondary_types.is_empty()
    };
    album
        .and_then(|album| earliest(&|_, release| normalise(&release.title) == album))
        .or_else(|| {
            earliest(&|recording, release| own(recording, release) && plain(release, "Album"))
        })
        .or_else(|| earliest(&|recording, release| own(recording, release) && plain(release, "EP")))
        .or_else(|| {
            earliest(&|recording, release| own(recording, release) && plain(release, "Single"))
        })
}

/// How many other release groups are listed for the cover comparison.
const OTHER_GROUPS: usize = 5;

/// The release groups of the passing recordings other than `chosen`, each once, compilations
/// first, then in `MusicBrainz`'s order; at most [`OTHER_GROUPS`].
fn other_groups(passing: &[&Recording], chosen: Option<&str>) -> Vec<OtherGroup> {
    let mut groups: Vec<OtherGroup> = Vec::new();
    for recording in passing {
        for release in &recording.releases {
            if Some(release.group_id.as_str()) == chosen
                || release.group_id.is_empty()
                || groups.iter().any(|group| group.id == release.group_id)
            {
                continue;
            }
            groups.push(OtherGroup {
                id: release.group_id.clone(),
                title: release.title.clone(),
                year: release.year,
                compilation: release.secondary_types.iter().any(|t| t == "Compilation")
                    || !own(recording, release),
            });
        }
    }
    groups.sort_by_key(|group| !group.compilation);
    groups.truncate(OTHER_GROUPS);
    groups
}

/// A release credited to (one of) the recording's artists.
fn own(recording: &Recording, release: &FoundRelease) -> bool {
    recording
        .artists
        .iter()
        .any(|artist| release.artist_ids.contains(&artist.id))
}

/// Earliest first: by year (none last), then a fuller date before a year or month alone.
fn date_key(release: &FoundRelease) -> (u16, String) {
    let date = release.date.as_deref().unwrap_or("");
    let padded = match date.len() {
        4 => format!("{date}-99-99"),
        7 => format!("{date}-99"),
        _ => date.to_owned(),
    };
    (release.year.unwrap_or(u16::MAX), padded)
}

/// The text with every `(…)` and `[…]` group left out.
fn without_brackets(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut depth = 0_u32;
    for c in text.chars() {
        match c {
            '(' | '[' => depth += 1,
            ')' | ']' => depth = depth.saturating_sub(1),
            _ if depth == 0 => out.push(c),
            _ => {}
        }
    }
    out
}
