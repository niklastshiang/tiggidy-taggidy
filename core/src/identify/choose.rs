//! Which recording a song is, and which release (SPEC-identify rules 2 to 5).

use std::collections::{BTreeMap, BTreeSet};

use super::answer::{FoundRelease, Heard, Recording};
use super::text::{artist_names, normalise, without_addition};
use super::{
    Choice, CoverRelease, Edition, Identity, OtherGroup, Release, SongClues, TOLERANCE_MS, Via,
    search_terms,
};

/// The choice among the recordings a text search found.
///
/// Every recording that passes rule 2 is kept; their releases are pooled and the release is
/// chosen by rule 3; the recording is the one that carries it. None passes: `Unsure` when one
/// would pass with the bracketed parts of both titles left out, else `NotFound`.
#[must_use]
pub fn choose(clues: &SongClues, recordings: &[Recording]) -> Choice {
    match passing(clues, recordings) {
        Passed::Some(passing) => matched(&passing, clues, Via::Text),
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
                matched(&both, clues, Via::Both)
            }
        }
        (false, _) => match most_reported(&counted) {
            Some(recordings) => matched(&recordings, clues, Via::Fingerprint),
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
fn matched(passing: &[&Recording], clues: &SongClues, via: Via) -> Choice {
    let pool = release_pool(passing);
    let (recording, release) = match pick_release(&pool, wanted_album(clues).as_deref()) {
        Some((recording, release)) => (recording, Some(release)),
        None => (passing[0], None),
    };
    Choice::Match {
        identity: Box::new(Identity {
            via,
            ..identity(passing, &pool, recording, release, clues.album.as_deref())
        }),
    }
}

/// What a song is when it is `recording`, on `release`, among the `passing` recordings and the
/// `pool` of their releases.
fn identity(
    passing: &[&Recording],
    pool: &[Carried],
    recording: &Recording,
    release: Option<&FoundRelease>,
    album: Option<&str>,
) -> Identity {
    // Without a release the album tag names none: the album the song would have without it.
    let editions = match release {
        Some(release) => editions(pool, release),
        None => Vec::new(),
    };
    let own_album = match release {
        Some(_) => None,
        None => own_release(pool).map(|(_, release)| release_of(release)),
    };
    Identity {
        recording_id: recording.id.clone(),
        title: recording.title.clone(),
        artist: recording.credit.clone(),
        release: release.map(release_of),
        via: Via::Text,
        other_groups: other_groups(passing, release.map(|r| r.group_id.as_str())),
        cover_releases: cover_releases(pool, release, album),
        own_album,
        editions,
        knows_discs: true,
    }
}

/// What a song is when the owner says it is `recording` (SPEC-assign 3): the release of rule 3
/// without an album tag, else the artist's earliest of any kind, else the earliest of all, because
/// the owner sees the album before it is written.
pub(super) fn chosen_by_owner(recording: &Recording) -> Identity {
    let passing = [recording];
    let pool = release_pool(&passing);
    let release = own_release(&pool)
        .or_else(|| earliest(&pool, own))
        .or_else(|| earliest(&pool, |_, _| true))
        .map(|(_, release)| release);
    identity(&passing, &pool, recording, release, None)
}

/// How many editions of an album the identity keeps.
const EDITIONS: usize = 20;

/// Every edition of the album `chosen` is of, each once: the official releases of the pool with its
/// title, by what they say of the song. None at all when there are more than [`EDITIONS`].
fn editions(pool: &[Carried], chosen: &FoundRelease) -> Vec<Edition> {
    let title = normalise(&chosen.title);
    let mut found: Vec<Edition> = Vec::new();
    for (_, release) in pool {
        let edition = Edition {
            year: release.year,
            track_number: release.position,
            later_disc: release.later_disc,
        };
        if normalise(&release.title) == title && !found.contains(&edition) {
            found.push(edition);
        }
    }
    // More than the bound: the file's own edition may be among those left out, so none is kept
    // and nothing is offered about the year or the track number (an empty list says "unknown").
    if found.len() > EDITIONS {
        found.clear();
    }
    found
}

/// The release as the identity keeps it.
fn release_of(release: &FoundRelease) -> Release {
    Release {
        id: release.id.clone(),
        group_id: release.group_id.clone(),
        title: release.title.clone(),
        year: release.year,
        track_number: release.position,
        album_artist: release.album_artist.clone(),
        disc_number: release.disc,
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

/// A release with the recording that carries it.
type Carried<'a> = (&'a Recording, &'a FoundRelease);

/// The releases of every passing recording, the official ones only when there are any.
fn release_pool<'a>(passing: &[&'a Recording]) -> Vec<Carried<'a>> {
    let mut pool: Vec<Carried> = passing
        .iter()
        .flat_map(|recording| {
            recording
                .releases
                .iter()
                .map(move |release| (*recording, release))
        })
        .collect();
    if pool.iter().any(|(_, release)| release.official) {
        pool.retain(|(_, release)| release.official);
    }
    pool
}

/// The earliest release of `pool` that `keep` takes, the first of several alike.
fn earliest<'a>(
    pool: &[Carried<'a>],
    keep: impl Fn(&Recording, &FoundRelease) -> bool,
) -> Option<Carried<'a>> {
    pool.iter()
        .filter(|(recording, release)| keep(recording, release))
        .min_by_key(|(_, release)| date_key(release))
        .copied()
}

/// Rule 3: the release the album tag names, or without a tag the artist's own.
fn pick_release<'a>(pool: &[Carried<'a>], album: Option<&str>) -> Option<Carried<'a>> {
    match album {
        // Another album's year and track number are not the song's.
        Some(album) => earliest(pool, |_, release| normalise(&release.title) == album),
        None => own_release(pool),
    }
}

/// The artist's earliest plain album, else EP, else single.
fn own_release<'a>(pool: &[Carried<'a>]) -> Option<Carried<'a>> {
    ["Album", "EP", "Single"].iter().find_map(|kind| {
        earliest(pool, |recording, release| {
            own(recording, release)
                && release.primary_type.as_deref() == Some(kind)
                && release.secondary_types.is_empty()
        })
    })
}

/// Rule 3, "Cover releases": where the cover comes from without a release or when the archive has
/// none of the `chosen` one, the best first, each release group once.
fn cover_releases(
    pool: &[Carried],
    chosen: Option<&FoundRelease>,
    album: Option<&str>,
) -> Vec<CoverRelease> {
    let chosen_group = chosen.map(|release| release.group_id.as_str());
    let pool: Vec<Carried> = pool
        .iter()
        .filter(|(_, release)| {
            !release.group_id.is_empty() && Some(release.group_id.as_str()) != chosen_group
        })
        .copied()
        .collect();
    let name = |album: &str| normalise(without_addition(album));
    let same = chosen
        .map(|release| release.title.as_str())
        .or(album)
        .map(name)
        .filter(|album| !album.is_empty())
        .and_then(|album| earliest(&pool, |_, release| name(&release.title) == album));
    let any = earliest(&pool, own).or_else(|| earliest(&pool, |_, _| true));
    let mut found: Vec<CoverRelease> = Vec::new();
    for (release, same_album) in [(same, true), (own_release(&pool), false), (any, false)] {
        let Some((recording, release)) = release else {
            continue;
        };
        if found.iter().all(|f| f.group_id != release.group_id) {
            found.push(CoverRelease {
                id: release.id.clone(),
                group_id: release.group_id.clone(),
                title: release.title.clone(),
                year: release.year,
                same_album,
                compilation: compilation(recording, release),
            });
        }
    }
    found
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
                compilation: compilation(recording, release),
            });
        }
    }
    groups.sort_by_key(|group| !group.compilation);
    groups.truncate(OTHER_GROUPS);
    groups
}

/// A compilation by its type, or by a credit to someone else.
fn compilation(recording: &Recording, release: &FoundRelease) -> bool {
    release.secondary_types.iter().any(|t| t == "Compilation") || !own(recording, release)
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
