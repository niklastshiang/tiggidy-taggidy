//! The functions Kotlin calls through `UniFFI`: thin wrappers over the tags module that take a file
//! descriptor number (duplicated with `fd::duplicate`) or owned values.

use super::fd::duplicate;
use super::lrc::{self, Lrc};
use super::{
    BarItem, BarResult, BasicTags, LyricsState, SongDetails, SongTags, TagsError, TimedLine,
    TrackGain, bpm_is_open_in, empty_basic_fields_of, read_cover_from, read_cover_to_replace_from,
    read_song_details_from, read_tags_from, replace_basic_tags_to, replace_synced_lyrics_to,
    track_gain_is_open_in, write_basic_tags_to, write_bpm_to, write_cover_to, write_explicit_to,
    write_genre_to, write_mood_to, write_names_to, write_own_plain_lyrics_to,
    write_own_synced_lyrics_to, write_plain_lyrics_to, write_synced_lyrics_to, write_track_gain_to,
};

/// Reads everything the index keeps about the song behind descriptor `fd` (SPEC-tags-bar); the
/// caller keeps the descriptor.
///
/// # Errors
///
/// The errors of `duplicate` and `read_song_details_from`.
#[uniffi::export]
pub fn read_song_details(fd: i32) -> Result<SongDetails, TagsError> {
    read_song_details_from(&mut duplicate(fd)?)
}

/// The bytes of the song's chosen cover, `None` without a picture; the caller keeps `fd`.
///
/// # Errors
///
/// The errors of `duplicate` and `read_cover_from`.
#[uniffi::export]
pub fn read_cover(fd: i32) -> Result<Option<Vec<u8>>, TagsError> {
    read_cover_from(&mut duplicate(fd)?)
}

/// The bytes of the cover that `write_cover` would replace, `None` when it would add one; the
/// caller keeps `fd`.
///
/// # Errors
///
/// The errors of `duplicate` and `read_cover_to_replace_from`.
#[uniffi::export]
pub fn read_cover_to_replace(fd: i32) -> Result<Option<Vec<u8>>, TagsError> {
    read_cover_to_replace_from(&mut duplicate(fd)?)
}

/// The basic fields `write_basic_tags` would fill; the caller keeps `fd`.
///
/// # Errors
///
/// The errors of `duplicate` and `empty_basic_fields_of`.
#[uniffi::export]
pub fn empty_basic_fields(fd: i32) -> Result<Vec<BarItem>, TagsError> {
    empty_basic_fields_of(&mut duplicate(fd)?)
}

/// Checks the chosen `items` of the bar against a song's details; `cover_min_px` is the
/// shorter side a cover needs.
#[uniffi::export]
#[must_use]
pub fn check_bar(
    details: &SongDetails,
    quality_met: bool,
    items: &[BarItem],
    cover_min_px: u32,
) -> BarResult {
    super::check_bar(details, quality_met, items, cover_min_px)
}

/// The items this version of the app can fill in by itself.
#[uniffi::export]
#[must_use]
pub fn fillable_items() -> Vec<BarItem> {
    super::fillable_items()
}

/// Reads the tags of the song behind descriptor `fd`; the caller keeps the descriptor.
///
/// # Errors
///
/// The errors of `duplicate` and `read_tags_from`.
#[uniffi::export]
pub fn read_tags(fd: i32) -> Result<SongTags, TagsError> {
    read_tags_from(&mut duplicate(fd)?)
}

/// Writes `lines` as LRC text into the lyrics field of the song behind descriptor `fd` (`USLT`,
/// `LYRICS` or `©lyr`, whatever the format has) and, for an MP3, those with a start as a `SYLT`
/// frame as well. The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_synced_lyrics_to`.
#[uniffi::export]
pub fn write_synced_lyrics(fd: i32, lines: &[TimedLine]) -> Result<(), TagsError> {
    write_synced_lyrics_to(&mut duplicate(fd)?, lines)
}

/// Replaces the plain lyrics of the song behind descriptor `fd` by `text`, where they stand
/// (SPEC-lyrics-cleanup 13). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_plain_lyrics_to`.
#[uniffi::export]
pub fn write_plain_lyrics(fd: i32, text: &str) -> Result<(), TagsError> {
    write_plain_lyrics_to(&mut duplicate(fd)?, text)
}

/// Gives the song behind descriptor `fd` the owner's `lines` as its only lyrics (SPEC-own-lyrics
/// 10). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_own_synced_lyrics_to`.
#[uniffi::export]
pub fn write_own_synced_lyrics(fd: i32, lines: &[TimedLine]) -> Result<(), TagsError> {
    write_own_synced_lyrics_to(&mut duplicate(fd)?, lines)
}

/// Gives the song behind descriptor `fd` the owner's `text`, without times, as its only lyrics
/// (SPEC-own-lyrics 10). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_own_plain_lyrics_to`.
#[uniffi::export]
pub fn write_own_plain_lyrics(fd: i32, text: &str) -> Result<(), TagsError> {
    write_own_plain_lyrics_to(&mut duplicate(fd)?, text)
}

/// Replaces the synced lyrics of the song behind descriptor `fd` by `lines`, where they stand
/// (SPEC-lyrics-cleanup 13). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `replace_synced_lyrics_to`.
#[uniffi::export]
pub fn replace_synced_lyrics(fd: i32, lines: &[TimedLine]) -> Result<(), TagsError> {
    replace_synced_lyrics_to(&mut duplicate(fd)?, lines)
}

/// Writes the given basic tags into the song behind descriptor `fd`, each only where the song
/// has no value (SPEC-identify rule 6). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_basic_tags_to`.
#[uniffi::export]
pub fn write_basic_tags(fd: i32, tags: &BasicTags) -> Result<(), TagsError> {
    write_basic_tags_to(&mut duplicate(fd)?, tags)
}

/// Writes the album, year and track number given in place of the ones the song behind descriptor
/// `fd` has (SPEC-suggestions 8). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `replace_basic_tags_to`.
#[uniffi::export]
pub fn replace_basic_tags(fd: i32, tags: &BasicTags) -> Result<(), TagsError> {
    replace_basic_tags_to(&mut duplicate(fd)?, tags)
}

/// Writes `title` and `artist` in place of the ones the song behind descriptor `fd` has
/// (SPEC-names rule 12); `None` leaves a field as it is. The descriptor must allow writing; the
/// caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_names_to`.
// UniFFI cannot lift `Option<&str>`, so the parameters are owned.
#[uniffi::export]
pub fn write_names(
    fd: i32,
    title: Option<String>,
    artist: Option<String>,
) -> Result<(), TagsError> {
    let [title, artist] = [title, artist];
    write_names_to(&mut duplicate(fd)?, title.as_deref(), artist.as_deref())
}

/// Writes `cover` (JPEG or PNG) as the chosen picture of the song behind descriptor `fd`
/// (SPEC-cover rule 7). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_cover_to`.
#[uniffi::export]
pub fn write_cover(fd: i32, cover: Vec<u8>) -> Result<(), TagsError> {
    write_cover_to(&mut duplicate(fd)?, cover)
}

/// Sets (`on`) or removes the "explicit" mark of the song behind descriptor `fd` (SPEC-explicit 6).
/// The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_explicit_to`.
#[uniffi::export]
pub fn write_explicit(fd: i32, on: bool) -> Result<(), TagsError> {
    write_explicit_to(&mut duplicate(fd)?, on)
}

/// Whether the job may fill the tempo of the song behind descriptor `fd`: it has none, 0 or a
/// range.
///
/// # Errors
///
/// The errors of `duplicate` and `bpm_is_open_in`.
#[uniffi::export]
pub fn bpm_is_open(fd: i32) -> Result<bool, TagsError> {
    bpm_is_open_in(&mut duplicate(fd)?)
}

/// Writes the tempo of the song behind descriptor `fd`, in place of the one it has (SPEC-tempo).
/// The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_bpm_to`.
#[uniffi::export]
pub fn write_bpm(fd: i32, bpm: u32) -> Result<(), TagsError> {
    write_bpm_to(&mut duplicate(fd)?, bpm)
}

/// Whether the job may fill the loudness of the song behind descriptor `fd`: its track gain is empty.
///
/// # Errors
///
/// The errors of `duplicate` and `track_gain_is_open_in`.
#[uniffi::export]
pub fn track_gain_is_open(fd: i32) -> Result<bool, TagsError> {
    track_gain_is_open_in(&mut duplicate(fd)?)
}

/// Writes the track gain and peak of the song behind descriptor `fd` (SPEC-more-tags 7). The
/// descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_track_gain_to`.
#[uniffi::export]
pub fn write_track_gain(fd: i32, gain: TrackGain) -> Result<(), TagsError> {
    write_track_gain_to(&mut duplicate(fd)?, gain)
}

/// Writes `genres` as one value, joined by "; ", in place of the genre the song behind descriptor
/// `fd` has (SPEC-genre-mood 7). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_genre_to`.
#[uniffi::export]
pub fn write_genre(fd: i32, genres: &[String]) -> Result<(), TagsError> {
    write_genre_to(&mut duplicate(fd)?, genres)
}

/// Writes `moods` as one value, joined by "; ", in place of the mood the song behind descriptor
/// `fd` has (SPEC-genre-mood 7). The descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_mood_to`.
#[uniffi::export]
pub fn write_mood(fd: i32, moods: &[String]) -> Result<(), TagsError> {
    write_mood_to(&mut duplicate(fd)?, moods)
}

/// LRC text for `lines`.
#[uniffi::export]
#[must_use]
pub fn format_lrc(lines: &[TimedLine]) -> String {
    lrc::format_lrc(lines)
}

/// Reads LRC text; `None` when no line carries a timestamp.
#[uniffi::export]
#[must_use]
pub fn parse_lrc(text: &str) -> Option<Lrc> {
    lrc::parse_lrc(text)
}

/// The LRC text that marks a song as instrumental.
#[uniffi::export]
#[must_use]
pub fn instrumental_lrc() -> String {
    lrc::instrumental_lrc()
}

/// Whether the lyrics part of the owner's bar is met.
// UniFFI cannot lift `Option<&str>`, so the parameter is an owned `Option<String>`.
#[uniffi::export]
#[must_use]
pub fn lyrics_done(lyrics: &LyricsState, lrc_next_to_it: Option<String>) -> bool {
    match lrc_next_to_it {
        Some(text) => super::lyrics_done(lyrics, Some(&text)),
        None => super::lyrics_done(lyrics, None),
    }
}
