//! The test-file builders in `tests/support` produce files that `lofty` reads (format and
//! duration) and writes tags into.

mod support;

use std::io::Cursor;
use std::time::Duration;

use lofty::config::WriteOptions;
use lofty::file::{FileType, TaggedFile, TaggedFileExt};
use lofty::prelude::*;
use lofty::probe::Probe;
use lofty::tag::Tag;

/// Reads a file from memory, guessing its type from the content.
fn read(bytes: Vec<u8>) -> Result<TaggedFile, lofty::error::FileParseError> {
    Probe::new(Cursor::new(bytes)).guess_file_type()?.read()
}

struct Case {
    name: &'static str,
    build: fn() -> Vec<u8>,
    file_type: FileType,
    /// Whether the format stores its length (ADTS and MP3 estimate it from the size).
    exact_length: bool,
}

const CASES: [Case; 6] = [
    Case {
        name: "mp3",
        build: support::mp3,
        file_type: FileType::Mpeg,
        exact_length: false,
    },
    Case {
        name: "flac",
        build: support::flac,
        file_type: FileType::Flac,
        exact_length: true,
    },
    Case {
        name: "ogg_vorbis",
        build: support::ogg_vorbis,
        file_type: FileType::Vorbis,
        exact_length: true,
    },
    Case {
        name: "opus",
        build: support::opus,
        file_type: FileType::Opus,
        exact_length: true,
    },
    Case {
        name: "mp4",
        build: support::mp4,
        file_type: FileType::Mp4,
        exact_length: true,
    },
    Case {
        name: "aac",
        build: support::aac,
        file_type: FileType::Aac,
        exact_length: false,
    },
];

#[test]
fn every_builder_makes_a_file_lofty_reads_with_a_duration() {
    for case in CASES {
        let file = read((case.build)())
            .unwrap_or_else(|e| panic!("{}: lofty cannot read it: {e}", case.name));
        assert_eq!(file.file_type(), case.file_type, "{}", case.name);
        let duration = file.properties().duration();
        assert!(duration > Duration::ZERO, "{}: no duration", case.name);
        let intended = Duration::from_secs(support::SECONDS);
        let slack = if case.exact_length {
            Duration::from_millis(50)
        } else {
            Duration::from_millis(150)
        };
        assert!(
            duration.abs_diff(intended) <= slack,
            "{}: {duration:?} is not about {intended:?}",
            case.name
        );
    }
}

#[test]
fn every_builder_makes_an_untagged_file() {
    for case in CASES {
        let file = read((case.build)()).expect("readable");
        // Ogg formats always carry an (empty) comment block, so "untagged" means "no fields".
        assert!(
            file.primary_tag().is_none_or(TagExt::is_empty),
            "{} starts untagged",
            case.name
        );
    }
}

#[test]
fn every_built_file_accepts_a_title_and_returns_it() {
    for case in CASES {
        let mut cursor = Cursor::new((case.build)());
        let file = read(cursor.get_ref().clone()).expect("readable");
        let mut tag = Tag::new(file.file_type().primary_tag_type());
        tag.set_title(String::from("Title"));
        tag.save_to(&mut cursor, WriteOptions::default())
            .unwrap_or_else(|e| panic!("{}: lofty cannot write it: {e}", case.name));

        let bytes = cursor.into_inner();
        let again = read(bytes).expect("readable after writing");
        assert_eq!(again.file_type(), case.file_type, "{}", case.name);
        let title = again
            .primary_tag()
            .and_then(|t| t.title().map(String::from));
        assert_eq!(title.as_deref(), Some("Title"), "{}", case.name);
    }
}
