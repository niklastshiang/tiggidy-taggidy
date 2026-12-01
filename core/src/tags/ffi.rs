//! The functions Kotlin calls through `UniFFI`: thin wrappers over the tags module that take a file
//! descriptor number (duplicated with `fd::duplicate`) or owned values.

use super::fd::duplicate;
use super::lrc::{self, Lrc};
use super::{LyricsState, SongTags, TagsError, TimedLine, read_tags_from, write_synced_lyrics_to};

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
/// `LYRICS` or `©lyr`, whatever the format has) and, for an MP3, as a `SYLT` frame as well. The
/// descriptor must allow writing; the caller keeps it.
///
/// # Errors
///
/// The errors of `duplicate` and `write_synced_lyrics_to`.
#[uniffi::export]
pub fn write_synced_lyrics(fd: i32, lines: &[TimedLine]) -> Result<(), TagsError> {
    write_synced_lyrics_to(&mut duplicate(fd)?, lines)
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
