//! The album, year and track number `MusicBrainz` knows otherwise than the file (SPEC-suggestions 3).
//!
//! A difference is offered only where the answer `identify` kept gives no edition that agrees with
//! the file: the file's album names none of the releases the answer lists for the song (and is no
//! edition of the one the song has), or, on the very album the file names, no edition the answer
//! lists has the file's year or track number. That is as sure as the answer: it holds official
//! releases of recordings of a fitting length only, so an album the owner tagged on purpose (a
//! bootleg, a mixtape, an own compilation) is also "an album the answer does not list". Mere
//! spelling, an addition such as "(Deluxe)", a reissue's year, another edition's track number and
//! a number that may count on from another disc are no difference. The owner decides each one.

use super::text::{normalise, without_addition};
use super::{Edition, Identity};

/// What a recognised song's album, year and track number should be, where the file says another.
#[derive(Debug, Clone, Default, PartialEq, Eq, uniffi::Record)]
pub struct Differing {
    /// The album, when the file's names none of the song's releases.
    pub album: Option<String>,
    /// The year of the album the file names, when the file says another.
    pub year: Option<u16>,
    /// The track number on the album the file names, when the file says another.
    pub track_number: Option<u32>,
}

/// What differs between what the file says (`album`, `year`, `track_number`) and what `identity`
/// holds. Nothing for a value the file does not have (that is a gap, which fills), and year and track
/// number only on the same album.
#[uniffi::export]
#[must_use]
pub fn differing(
    album: Option<String>,
    year: Option<u16>,
    track_number: Option<u32>,
    identity: &Identity,
) -> Differing {
    let Some(album) = album.filter(|album| !normalise(album).is_empty()) else {
        return Differing::default();
    };
    match &identity.release {
        None => Differing {
            album: other_album(&album, identity),
            ..Differing::default()
        },
        Some(release) if normalise(&release.title) == normalise(&album) => Differing {
            album: None,
            // A year of 0 is no year (the reader says none for it); a fill, not a difference.
            year: year
                .filter(|&said| said > 0)
                .zip(release.year)
                .filter(|&(said, _)| !on_an_edition(&identity.editions, |e| e.year == Some(said)))
                .map(|(_, is)| is),
            track_number: track_number
                .filter(|&said| said > 0)
                .zip(release.track_number)
                .filter(|&(said, _)| {
                    !on_an_edition(&identity.editions, |e| {
                        e.track_number == Some(said) || e.later_disc
                    })
                })
                .map(|(_, is)| is),
        },
        Some(_) => Differing::default(),
    }
}

/// Whether `holds` of one of `editions`; with none (an identity kept before release 7) it does,
/// so that nothing is offered that the editions have not been asked.
fn on_an_edition(editions: &[Edition], holds: impl Fn(&Edition) -> bool) -> bool {
    editions.is_empty() || editions.iter().any(holds)
}

/// The album the song would have, when it is another than the file's: not the same but for spelling
/// or an addition ("(Deluxe)", "- Single"), and not an album the song is known on under such a name.
fn other_album(album: &str, identity: &Identity) -> Option<String> {
    let own = identity.own_album.as_ref()?;
    let name = |text: &str| normalise(without_addition(text));
    let known = identity
        .cover_releases
        .iter()
        .any(|release| release.same_album);
    (!known && name(&own.title) != name(album)).then(|| own.title.clone())
}
