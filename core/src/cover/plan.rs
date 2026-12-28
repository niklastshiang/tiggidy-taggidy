//! What happens to a song's cover (SPEC-cover rules 3 to 6 and 13), one step at a time: Kotlin
//! asks, does what the step says (compare, fetch), adds what it learned to the facts and asks
//! again, as for `next_step` in `pipeline`.

use super::{Picture, is_better, is_good, is_too_large, same_picture};

/// The release `identify` chose for the song.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ReleaseRef {
    /// Its release group's id: the archive's front of the group is the album's cover.
    pub group_id: String,
    /// The release's id, for its own front when the group has none.
    pub release_id: String,
}

/// A release other than the song's that its cover may come from (rule 4).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct StandIn {
    /// The release.
    pub release: ReleaseRef,
    /// It is the song's album under another name, so its cover is the song's.
    pub same_album: bool,
}

/// The cover of another song of the same album (rule 4).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AlbumCover {
    /// The song it is in (its URI).
    pub song: String,
    /// The SHA-256 of the picture's bytes, which tells whether two songs have the same one.
    pub sha256: String,
    /// Its size.
    pub picture: Picture,
    /// It came from a release that is not the album.
    pub stand_in: bool,
}

/// Another release group's front, for telling a wrong cover (rule 5).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct OtherCover {
    /// The release group's id.
    pub group_id: String,
    /// Its title.
    pub title: String,
    /// Its year.
    pub year: Option<u16>,
    /// The difference hash of its front.
    pub hash: u64,
}

/// What comparing the song's cover with the archive's found (rule 5).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Comparison {
    /// The hash of the chosen release group's front; `None` when the archive has none.
    pub right: Option<u64>,
    /// The other release groups' fronts.
    pub others: Vec<OtherCover>,
}

/// What fetching the release's cover from the archive gave.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Fetched {
    /// A picture, of this size.
    Picture {
        /// Its size.
        picture: Picture,
    },
    /// The archive has no front for the release or its group, nor for the stand-ins taken out.
    NoneThere,
}

/// Everything known about a song's cover so far.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CoverFacts {
    /// The cover in the file, `None` without one or when it does not decode.
    pub current: Option<Picture>,
    /// The difference hash of the cover in the file.
    pub current_hash: Option<u64>,
    /// The owner's cover step: the shorter side a good cover has.
    pub min_side: u32,
    /// The owner's limit: the longer side a cover may have; `None` while covers are not made
    /// smaller.
    pub max_side: Option<u32>,
    /// The owner chose this cover by the swipe (rule 13).
    pub kept_by_owner: bool,
    /// The release `identify` chose, `None` when it chose none.
    pub release: Option<ReleaseRef>,
    /// The others the cover may come from, without a release or when the archive has no front of
    /// it, the best first; one the archive has no front for is taken out.
    pub stand_ins: Vec<StandIn>,
    /// The covers of the album's other songs (rule 4).
    pub album: Vec<AlbumCover>,
    /// The comparison, once made.
    pub comparison: Option<Comparison>,
    /// The archive's cover, once fetched.
    pub fetched: Option<Fetched>,
}

/// The next thing to do with a song's cover.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum CoverStep {
    /// Leave it.
    Keep,
    /// Make the cover in the file smaller (rule 6).
    Shrink,
    /// Write the cover of another song of the album.
    TakeFromAlbum {
        /// That song.
        from: String,
    },
    /// Compare the cover with the archive's fronts, then ask again.
    Compare {
        /// The chosen release group.
        group_id: String,
    },
    /// Fetch the archive's cover, then ask again.
    Fetch {
        /// The chosen release group.
        group_id: String,
        /// The chosen release.
        release_id: String,
    },
    /// Write the cover just fetched.
    UseFetched,
    /// The cover is another release's: write the archive's cover of the right one.
    ReplaceWrong {
        /// The chosen release group.
        group_id: String,
        /// The chosen release.
        release_id: String,
        /// The release the cover is from, for the song view.
        was: String,
    },
    /// The cover is another release's, and the archive has none for the right one.
    WrongStays {
        /// The release the cover is from, for the song view.
        was: String,
    },
    /// Nothing better was found.
    NothingToDo {
        /// Why, for the log.
        reason: String,
    },
}

/// The next step for a song's cover.
#[uniffi::export]
#[must_use]
pub fn plan(facts: &CoverFacts) -> CoverStep {
    if facts.kept_by_owner {
        return CoverStep::Keep;
    }
    if let Some(step) = wrong_cover(facts) {
        return step;
    }
    let current = facts.current;
    if let Some(current) = current
        && is_good(&current, facts.min_side)
    {
        return if is_too_large(&current, facts.max_side) {
            CoverStep::Shrink
        } else {
            CoverStep::Keep
        };
    }
    let better = |new: &Picture| current.is_none_or(|old| is_better(new, &old));
    if let Some(album) = album_cover(facts).filter(|album| better(&album.picture)) {
        return CoverStep::TakeFromAlbum {
            from: album.song.clone(),
        };
    }
    let next = match &facts.fetched {
        Some(Fetched::Picture { picture }) if better(picture) => return CoverStep::UseFetched,
        Some(Fetched::Picture { .. }) => None,
        Some(Fetched::NoneThere) => stand_in(facts),
        None => facts.release.as_ref().or_else(|| stand_in(facts)),
    };
    if let Some(release) = next {
        return CoverStep::Fetch {
            group_id: release.group_id.clone(),
            release_id: release.release_id.clone(),
        };
    }
    if current.is_some_and(|current| is_too_large(&current, facts.max_side)) {
        return CoverStep::Shrink;
    }
    CoverStep::NothingToDo {
        reason: "no better cover found".to_owned(),
    }
}

/// Rule 5: a recognised song's cover compared with the archive's fronts. `None` when it is not
/// wrong (or there is nothing to compare).
fn wrong_cover(facts: &CoverFacts) -> Option<CoverStep> {
    let release = facts.release.as_ref()?;
    facts.current?;
    let mine = facts.current_hash?;
    let Some(comparison) = &facts.comparison else {
        return Some(CoverStep::Compare {
            group_id: release.group_id.clone(),
        });
    };
    if comparison
        .right
        .is_some_and(|right| same_picture(mine, right))
    {
        return None;
    }
    let other = comparison
        .others
        .iter()
        .find(|other| same_picture(mine, other.hash))?;
    let was = match other.year {
        Some(year) => format!("{} ({year})", other.title),
        None => other.title.clone(),
    };
    Some(if comparison.right.is_some() {
        CoverStep::ReplaceWrong {
            group_id: release.group_id.clone(),
            release_id: release.release_id.clone(),
            was,
        }
    } else {
        CoverStep::WrongStays { was }
    })
}

/// Rule 4: the release that stands in for the song's. A cover that is there may be the right one,
/// so it gives way to the same album's only.
fn stand_in(facts: &CoverFacts) -> Option<&ReleaseRef> {
    facts
        .stand_ins
        .iter()
        .find(|stand_in| stand_in.same_album || facts.current.is_none())
        .map(|stand_in| &stand_in.release)
}

/// Rule 4: the good cover the album's other songs agree on, `None` when they have none or
/// different ones. Their stand-ins count only when no song has a good cover of the album's own, and
/// only for a song without a cover.
fn album_cover(facts: &CoverFacts) -> Option<&AlbumCover> {
    let (stand_ins, own): (Vec<_>, Vec<_>) = facts
        .album
        .iter()
        .filter(|album| is_good(&album.picture, facts.min_side))
        .partition(|album| album.stand_in);
    let good = if own.is_empty() && facts.current.is_none() {
        stand_ins
    } else {
        own
    };
    let first = *good.first()?;
    good.iter()
        .all(|album| album.sha256 == first.sha256)
        .then_some(first)
}
