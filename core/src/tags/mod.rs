//! Tags of a song: what it already has and the synchronised lyrics V1 writes.

pub mod lrc;

/// One line of lyrics with the time it starts.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TimedLine {
    /// Start in milliseconds; `None` for a line without a timestamp.
    pub start_ms: Option<u32>,
    /// The text of the line, without the timestamp.
    pub text: String,
}
