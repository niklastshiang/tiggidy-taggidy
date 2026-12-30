//! The pure decision of `pipeline` for one song (SPEC-pipeline, *Rules*). Kotlin gathers the facts
//! (tags, the `.lrc` next to the song, the LRCLIB answer, the memory) and carries out the step.

mod check;

pub use check::{CheckVerdict, check_lyrics};

use crate::lyrics::lrclib::Found;
use crate::tags::TimedLine;

/// What the memory holds for a song, for the file as it is now (a changed file starts as `New`).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Memory {
    /// Nothing is remembered.
    New,
    /// Nothing was found `misses` times, the last time on `last_day` (days since 1970-01-01).
    NoLyrics {
        /// How many times nothing was found.
        misses: u32,
        /// The day of the last miss, in days since 1970-01-01.
        last_day: i64,
    },
    /// The song waits for the alignment of this text.
    Waiting {
        /// The plain text to align.
        text: String,
    },
    /// The song waits for the alignment of another version's text (SPEC-lyrics-wider-search 4).
    WaitingOther {
        /// The plain text to align.
        text: String,
        /// How many times nothing was found before, so that a text that does not fit counts on.
        misses: u32,
    },
    /// The file could not be read; it is left alone until it changes.
    Failed,
}

/// What is known about one song when deciding.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SongFacts {
    /// The lyrics part of the bar is met (`tags`' `lyrics_done`).
    pub done: bool,
    /// Plain lyrics the song already carries.
    pub own_plain: Option<String>,
    /// Title and artist are known, so LRCLIB can be asked.
    pub can_ask: bool,
    /// LRCLIB's answer in this run, if it was asked.
    pub lookup: Option<Found>,
    /// What the memory holds for this song.
    pub memory: Memory,
    /// Today, in days since 1970-01-01.
    pub today: i64,
}

/// What to do next with a song.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Step {
    /// The song already has what the bar asks for; nothing to do.
    AlreadyDone,
    /// Ask LRCLIB, then decide again with its answer.
    Lookup,
    /// Write these synced lines (tags and `.lrc`).
    Write {
        /// The lines to write.
        lines: Vec<TimedLine>,
    },
    /// Write the instrumental marker.
    WriteInstrumental,
    /// Align this plain text with the song (in the foreground service; the job marks it waiting).
    Align {
        /// The text to align.
        text: String,
    },
    /// Align this text of another version of the song, which must fit better (`other_version_fits`).
    AlignOther {
        /// The text to align.
        text: String,
    },
    /// Nothing was found: remember one more miss. `ask_again_in_days` is when to ask again, or
    /// `None` for never.
    NothingFound {
        /// Days until LRCLIB is asked again; `None`: not any more.
        ask_again_in_days: Option<u32>,
    },
    /// Leave the song alone for now; the memory stays as it is.
    Skip {
        /// Why, for the log.
        reason: String,
    },
}

/// Decides the next step for one song (SPEC-pipeline, *Rules*).
#[uniffi::export]
#[must_use]
pub fn next_step(facts: SongFacts) -> Step {
    if facts.done {
        return Step::AlreadyDone;
    }
    match facts.memory {
        Memory::Failed => return skip("the file could not be read; waiting for it to change"),
        Memory::Waiting { text } => return Step::Align { text },
        Memory::WaitingOther { text, .. } => return Step::AlignOther { text },
        Memory::NoLyrics { misses, last_day } => match wait_after(misses) {
            None => return skip("nothing found three times; not asked any more"),
            Some(days) if facts.today < last_day + i64::from(days) => {
                return skip(&format!(
                    "nothing found; asked again from day {}",
                    last_day + i64::from(days)
                ));
            }
            Some(_) => {}
        },
        Memory::New => {}
    }
    let misses = match facts.memory {
        Memory::NoLyrics { misses, .. } => misses,
        _ => 0,
    };
    if facts.lookup.is_none() && facts.can_ask {
        return Step::Lookup;
    }
    match facts.lookup {
        Some(Found::Synced { lines }) => return Step::Write { lines },
        Some(Found::Instrumental) => return Step::WriteInstrumental,
        _ => {}
    }
    if let Some(text) = facts.own_plain.filter(|t| has_text(t)) {
        return Step::Align { text };
    }
    match facts.lookup {
        Some(Found::Plain { text }) if has_text(&text) => return Step::Align { text },
        Some(Found::OtherVersion { text }) if has_text(&text) => return Step::AlignOther { text },
        _ => {}
    }
    Step::NothingFound {
        ask_again_in_days: wait_after(misses + 1),
    }
}

/// Days to wait after `misses` misses before asking LRCLIB again, or `None` when it is not asked
/// any more (decision 4): after the first miss 7 days, after the second 30, after the third never.
pub(crate) fn wait_after(misses: u32) -> Option<u32> {
    match misses {
        0 => Some(0),
        1 => Some(7),
        2 => Some(30),
        _ => None,
    }
}

fn has_text(text: &str) -> bool {
    !text.trim().is_empty()
}

fn skip(reason: &str) -> Step {
    Step::Skip {
        reason: reason.to_owned(),
    }
}
