//! Tags of a song: what it already has and the synchronised lyrics V1 writes.

pub(crate) mod fd;
pub mod ffi;
pub mod lrc;
mod read;
mod write;

pub use read::{LyricsState, SongTags, TagsError, lyrics_done, read_tags_from};
pub use write::write_synced_lyrics_to;

/// One line of lyrics with the time it starts.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TimedLine {
    /// Start in milliseconds; `None` for a line without a timestamp.
    pub start_ms: Option<u32>,
    /// The text of the line, without the timestamp.
    pub text: String,
}
