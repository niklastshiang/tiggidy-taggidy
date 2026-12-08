//! Which recording a song is, and which release (SPEC-identify rules 2 to 5).

use std::collections::{BTreeMap, BTreeSet};

use super::answer::{FoundRelease, Heard, Recording};
use super::text::{artist_names, normalise};
use super::{Choice, Identity, OtherGroup, Release, SongClues, TOLERANCE_MS, Via, search_terms};

/// The choice among the recordings a text search found.
///
/// Every recording that passes rule 2 is kept; their releases are pooled and the release is
/// chosen by rule 3; the recording is the one that carries it. None passes: `Unsure` when one
/// would pass with the bracketed parts of both titles left out, else `NotFound`.
#[must_use]
pub fn choose(clues: &SongClues, recordings: &[Recording]) -> Choice {
    match passing(clues, recordings) {
        Passed::Some(passing) => matched(&passing, wanted_album(clues).as_deref(), Via::Text),
        Passed::Close => Choice::Unsure {
            reason: "a recording matches only without the version in brackets".to_owned(),
        },
        Passed::None => Choice::NotFound,
    }
}

/// The lowest `AcoustID` score that counts (decision 3).
pub const MIN_SCORE: f64 = 0.9;

/// The choice from what `AcoustID` heard and, when there was a text search, the recordings it
/// found (rules 4 and 5).
///
/// A recording heard counts with a score of at least [`MIN_SCORE`] and a length within 3 s of
/// the file's (both must be known). None counts: the text search alone decides. When the text
/// search finds recordings that pass rule 2, one of them must be among those heard (`Both`, the
/// release chosen among those), else `Unsure`; when it finds none, what was heard decides
/// (`Fingerprint`), title and artist not compared with the tags, by the title most files were
/// reported with.
#[must_use]
pub fn choose_heard(
    clues: &SongClues,
    heard: &[Heard],
    recordings: Option<&[Recording]>,
) -> Choice {
    let counted = counted(clues, heard);
    let text = recordings.map_or(Passed::None, |recordings| passing(clues, recordings));
    let album = wanted_album(clues);
    match (counted.is_empty(), text) {
        (true, _) => recordings.map_or(Choice::NotFound, |recordings| choose(clues, recordings)),
        (false, Passed::Some(passing)) => {
            let both: Vec<&Recording> = passing
                .into_iter()
                .filter(|recording| counted.iter().any(|heard| heard.id == recording.id))
                .collect();
            if both.is_empty() {
                Choice::Unsure {
                    reason: "the sound and the tags name different recordings".to_owned(),
                }
            } else {
                matched(&both, album.as_deref(), Via::Both)
            }
        }
        (false, _) => match most_reported(&counted) {
            Some(recordings) => matched(&recordings, album.as_deref(), Via::Fingerprint),
            None => Choice::Unsure {
                reason: "the sound is known under several titles or artists".to_owned(),
            },
        },
    }
}

/// Of the recordings heard, each once, those with the title most files were reported with and,
/// among them, by the artist most files were reported with (an artist's recordings added up);
/// `None` when two titles or two artists lead alike. `AcoustID` also links what a single file with
/// wrong tags was reported as.
fn most_reported<'a>(counted: &[&'a Recording]) -> Option<Vec<&'a Recording>> {
    let title = leading(
        counted,
        |recording| vec![normalise(&recording.title)],
        |_| false,
    )?;
    let titled: Vec<&Recording> = counted
        .iter()
        .copied()
        .filter(|recording| normalise(&recording.title) == title)
        .collect();
    // Artists who are always named together are one credit, not two that lead alike.
    let together = |both: &[String]| {
        titled.iter().all(|recording| {
            let names = artist_ids(recording);
            both.iter().all(|id| names.contains(id)) || !both.iter().any(|id| names.contains(id))
        })
    };
    let artist = leading(&titled, artist_ids, together)?;
    let mut kept: Vec<&Recording> = Vec::new();
    for recording in titled {
        if artist_ids(recording).contains(&artist) && !kept.iter().any(|k| k.id == recording.id) {
            kept.push(recording);
        }
    }
    Some(kept)
}

/// The ids of a recording's artists; its own id when it names none.
fn artist_ids(recording: &Recording) -> Vec<String> {
    if recording.artists.is_empty() {
        return vec![recording.id.clone()];
    }
    let ids: BTreeSet<&String> = recording.artists.iter().map(|artist| &artist.id).collect();
    ids.into_iter().cloned().collect()
}

/// The key most files were reported with, a recording's reports counting for each of its `keys`;
/// `None` when several lead alike, unless they are `one` all the same.
fn leading(
    recordings: &[&Recording],
    keys: impl Fn(&Recording) -> Vec<String>,
    one: impl Fn(&[String]) -> bool,
) -> Option<String> {
    let mut reports: BTreeMap<String, u64> = BTreeMap::new();
    for recording in recordings {
        for key in keys(recording) {
            *reports.entry(key).or_default() += u64::from(recording.sources);
        }
    }
    let most = reports.values().copied().max()?;
    let mut leading: Vec<String> = reports
        .into_iter()
        .filter_map(|(key, count)| (count == most).then_some(key))
        .collect();
    if leading.len() > 1 && !one(&leading) {
        return None;
    }
    leading.pop()
}

/// The recordings heard that count, in `AcoustID`'s order; one linked to two results twice.
fn counted<'a>(clues: &SongClues, heard: &'a [Heard]) -> Vec<&'a Recording> {
    let mut counted: Vec<&Recording> = Vec::new();
    for result in heard.iter().filter(|result| result.score >= MIN_SCORE) {
        for recording in &result.recordings {
            let fits = match (recording.length_ms, clues.duration_ms) {
                (Some(length), Some(duration)) => length.abs_diff(duration) <= TOLERANCE_MS,
                _ => false,
            };
            if fits {
                counted.push(recording);
            }
        }
    }
    counted
}

/// The album tag, normalised; `None` when it is empty.
fn wanted_album(clues: &SongClues) -> Option<String> {
    clues
        .album
        .as_deref()
        .map(normalise)
        .filter(|album| !album.is_empty())
}

/// What rule 2 leaves of a text search's recordings.
enum Passed<'a> {
    /// These pass.
    Some(Vec<&'a Recording>),
    /// None passes, but one would without the version in brackets.
    Close,
    /// None passes.
    None,
}

/// The recordings that pass rule 2.
fn passing<'a>(clues: &SongClues, recordings: &'a [Recording]) -> Passed<'a> {
    let Some((title, artist)) = search_terms(clues) else {
        return Passed::None;
    };
    let wanted = Wanted {
        artists: artist_names(&artist),
        album: wanted_album(clues),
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
        return if close { Passed::Close } else { Passed::None };
    }
    Passed::Some(passing)
}

/// The match among `passing` (not empty): the release by rule 3 and the recording that carries
/// it, or the first without a release.
fn matched(passing: &[&Recording], album: Option<&str>, via: Via) -> Choice {
    let (recording, release) = match pick_release(passing, album) {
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
            via,
            other_groups: other_groups(passing, release.map(|r| r.group_id.as_str())),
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
    if let Some(album) = album {
        // Another album's year, track number and cover are not the song's.
        return earliest(&|_, release| normalise(&release.title) == album);
    }
    earliest(&|recording, release| own(recording, release) && plain(release, "Album"))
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
