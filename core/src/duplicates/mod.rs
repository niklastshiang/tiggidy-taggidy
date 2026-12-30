//! Songs that are on the phone twice (SPEC-duplicates): the same sound, the same length and the same
//! version. The app shows them; what becomes of a file is the owner's tap.

pub mod sound;
pub mod version;

use std::collections::HashSet;

use crate::identify::text::{normalise, without_addition};
use crate::quality::Light;
use crate::tags::Codec;

pub use sound::sound_print;

/// How far the lengths of two files of one song may be apart, in milliseconds (rule 2).
pub const LENGTH_TOLERANCE_MS: u64 = 2_000;

/// What is known of a song's sound.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Sound {
    /// Nobody listened yet: the song is in no group.
    NotYet,
    /// It cannot be compared: a format the core does not decode, or nothing to hear.
    None,
    /// Its fingerprint ([`sound_print`]).
    Print { bytes: Vec<u8> },
}

/// A file as it is compared with the others.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DuplicateSong {
    /// What the caller knows the file by.
    pub id: String,
    pub title: Option<String>,
    pub artist: Option<String>,
    pub album: Option<String>,
    /// The file's name with its extension, without folders.
    pub file_name: String,
    pub duration_ms: u64,
    /// Whether the file is marked as explicit.
    pub explicit: bool,
    pub codec: Codec,
    pub bitrate_kbps: Option<u32>,
    /// The quality light the app shows for the file.
    pub light: Light,
    /// How many items of the owner's bar the file has.
    pub items: u32,
    pub sound: Sound,
}

/// Two files the owner keeps both of.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct KeptPair {
    pub a: String,
    pub b: String,
}

/// Files of one song, in the order they were given.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DuplicateGroup {
    pub ids: Vec<String>,
    /// The files name different albums: taking one away leaves a hole in an album (rule 6).
    pub other_albums: bool,
    /// Every two of them were compared by their sound; else by their names only (rule 5).
    pub sound_compared: bool,
    /// The file to keep, when one is better than every other (rule 7).
    pub recommended: Option<String>,
}

/// How two files were found to be the same song.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Same {
    BySound,
    ByName,
}

/// A song with what every comparison asks of it, worked out once.
struct Prepared<'a> {
    song: &'a DuplicateSong,
    version: version::Version,
    print: Option<Vec<u32>>,
    title: String,
    artist: String,
}

impl<'a> Prepared<'a> {
    fn of(song: &'a DuplicateSong) -> Self {
        Self {
            song,
            version: version::of(song),
            print: match &song.sound {
                Sound::Print { bytes } => sound::unpack(bytes),
                Sound::NotYet | Sound::None => None,
            },
            title: version::plain_title(song),
            artist: normalise(song.artist.as_deref().unwrap_or_default()),
        }
    }
}

/// The groups of files that are the same song (rules 1 to 7), leaving out the pairs the owner
/// [`kept`](KeptPair) both of. A file is in one group at most, and every two files of a group are
/// the same song.
#[uniffi::export]
#[must_use]
pub fn find_duplicates(songs: &[DuplicateSong], kept: &[KeptPair]) -> Vec<DuplicateGroup> {
    let kept: HashSet<(&str, &str)> = kept
        .iter()
        .flat_map(|pair| {
            [
                (pair.a.as_str(), pair.b.as_str()),
                (pair.b.as_str(), pair.a.as_str()),
            ]
        })
        .collect();
    let songs: Vec<Prepared> = songs.iter().map(Prepared::of).collect();
    let mut by_length: Vec<usize> = (0..songs.len()).collect();
    by_length.sort_by_key(|&at| (songs[at].song.duration_ms, at));
    let mut groups: Vec<(Vec<usize>, bool)> = Vec::new();
    let mut taken = vec![false; songs.len()];
    for (place, &first) in by_length.iter().enumerate() {
        if taken[first] {
            continue;
        }
        let mut members = vec![first];
        let mut by_sound = true;
        for &next in &by_length[place + 1..] {
            if songs[next].song.duration_ms - songs[first].song.duration_ms > LENGTH_TOLERANCE_MS {
                break;
            }
            if taken[next] {
                continue;
            }
            let found: Option<Vec<Same>> = members
                .iter()
                .map(|&member| {
                    let ids = (songs[member].song.id.as_str(), songs[next].song.id.as_str());
                    (!kept.contains(&ids))
                        .then(|| same_song(&songs[member], &songs[next]))
                        .flatten()
                })
                .collect();
            if let Some(found) = found {
                by_sound &= found.iter().all(|&same| same == Same::BySound);
                members.push(next);
            }
        }
        if members.len() > 1 {
            for &member in &members {
                taken[member] = true;
            }
            members.sort_unstable();
            groups.push((members, by_sound));
        }
    }
    groups.sort_unstable_by_key(|(members, _)| members[0]);
    groups
        .into_iter()
        .map(|(members, sound_compared)| {
            let members: Vec<&DuplicateSong> = members.iter().map(|&at| songs[at].song).collect();
            group(&members, sound_compared)
        })
        .collect()
}

fn group(members: &[&DuplicateSong], sound_compared: bool) -> DuplicateGroup {
    let albums: HashSet<String> = members
        .iter()
        .filter_map(|song| song.album.as_deref())
        .map(|album| normalise(without_addition(album)))
        .filter(|album| !album.is_empty())
        .collect();
    let other_albums = albums.len() > 1;
    let recommended = (sound_compared && !other_albums)
        .then(|| best(members))
        .flatten()
        .map(|song| song.id.clone());
    DuplicateGroup {
        ids: members.iter().map(|song| song.id.clone()).collect(),
        other_albums,
        sound_compared,
        recommended,
    }
}

/// Whether two files are the same song, and how that was found (rules 1 to 5).
fn same_song(a: &Prepared, b: &Prepared) -> Option<Same> {
    if a.song.duration_ms.abs_diff(b.song.duration_ms) > LENGTH_TOLERANCE_MS
        || a.song.explicit != b.song.explicit
        || !version::same(&a.version, &b.version)
    {
        return None;
    }
    if let (Some(x), Some(y)) = (&a.print, &b.print) {
        return sound::same(x, y).then_some(Same::BySound);
    }
    // One of them was not listened to yet: its sound will tell.
    if a.song.sound == Sound::NotYet || b.song.sound == Sound::NotYet {
        return None;
    }
    let named = !a.title.is_empty() && !a.artist.is_empty();
    (named && a.title == b.title && a.artist == b.artist).then_some(Same::ByName)
}

/// The file that is better than every other one (rule 7): `None` when two are as good.
fn best<'a>(members: &[&'a DuplicateSong]) -> Option<&'a DuplicateSong> {
    members
        .iter()
        .find(|song| {
            members
                .iter()
                .all(|other| other.id == song.id || is_better(song, other))
        })
        .copied()
}

/// Whether `a` is to be kept rather than `b`: the better light, lossless before lossy, of one codec the
/// bitrate that is clearly higher, and only then the file that has more of the bar's items.
fn is_better(a: &DuplicateSong, b: &DuplicateSong) -> bool {
    let light = |song: &DuplicateSong| match song.light {
        Light::Green => 2,
        Light::Yellow => 1,
        Light::Red => 0,
    };
    let lossless = |song: &DuplicateSong| matches!(song.codec, Codec::Flac | Codec::Alac);
    let order = light(a)
        .cmp(&light(b))
        .then(lossless(a).cmp(&lossless(b)))
        .then_with(|| match (a.bitrate_kbps, b.bitrate_kbps) {
            // A lossless file's bitrate says how well it was packed, not how good it is.
            (Some(x), Some(y))
                if a.codec == b.codec && !lossless(a) && x.abs_diff(y) * 10 > x.max(y) =>
            {
                x.cmp(&y)
            }
            _ => std::cmp::Ordering::Equal,
        })
        .then(a.items.cmp(&b.items));
    order.is_gt()
}
