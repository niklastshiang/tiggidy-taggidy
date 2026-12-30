//! Tags of a song: what it already has and the synchronised lyrics V1 writes.

mod bar;
pub(crate) use bar::genre_values;
mod basic;
mod bpm;
mod cover;
mod details;
mod explicit;
pub(crate) mod fd;
pub mod ffi;
mod genre_mood;
mod guard;
mod id3v1;
mod in_place;
mod loudness;
pub mod lrc;
mod names;
mod own_lyrics;
mod raw;
mod read;
mod write;

pub(crate) use bar::cover_ok;
pub use bar::{
    BarItem, BarResult, ItemCheck, ItemState, check_bar, fillable_items, is_top_category,
    top_categories,
};
pub use basic::{BasicTags, empty_basic_fields_of, replace_basic_tags_to, write_basic_tags_to};
pub use bpm::{bpm_is_open_in, write_bpm_to};
pub use cover::write_cover_to;
pub use details::{
    Codec, CoverInfo, FileFacts, SongDetails, read_cover_from, read_cover_to_replace_from,
    read_song_details_from,
};
pub use explicit::write_explicit_to;
pub use genre_mood::{write_genre_to, write_mood_to};
pub use in_place::{replace_synced_lyrics_to, write_plain_lyrics_to};
pub use loudness::{TrackGain, track_gain_is_open_in, write_track_gain_to};
pub use names::write_names_to;
pub use own_lyrics::{write_own_plain_lyrics_to, write_own_synced_lyrics_to};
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
