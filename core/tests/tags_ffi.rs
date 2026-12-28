//! The functions exported to Kotlin, called with real file descriptor numbers of generated files.

mod support;

use std::fs::{File, OpenOptions};
use std::os::fd::AsRawFd;
use std::path::PathBuf;

use tiggidy_core::tags::ffi::{
    bpm_is_open, check_bar, fillable_items, format_lrc, instrumental_lrc, lyrics_done, parse_lrc,
    read_cover, read_song_details, read_tags, replace_basic_tags, replace_synced_lyrics,
    track_gain_is_open, write_basic_tags, write_bpm, write_cover, write_explicit, write_genre,
    write_mood, write_names, write_plain_lyrics, write_synced_lyrics, write_track_gain,
};
use tiggidy_core::tags::{
    BarItem, BasicTags, Codec, ItemState, LyricsState, TagsError, TimedLine, TrackGain,
};

/// A unique temp file, removed on drop.
struct Temp(PathBuf);

impl Temp {
    fn new(name: &str, content: &[u8]) -> Self {
        let path = std::env::temp_dir().join(format!("tiggidy-ffi-{}-{name}", std::process::id()));
        std::fs::write(&path, content).expect("writes the temp file");
        Self(path)
    }
}

impl Drop for Temp {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}

fn line(ms: u32, text: &str) -> TimedLine {
    TimedLine {
        start_ms: Some(ms),
        text: text.to_owned(),
    }
}

#[test]
fn read_tags_reads_through_a_descriptor_number() {
    let temp = Temp::new("read.mp3", &support::mp3());
    let file = File::open(&temp.0).expect("opens");
    let tags = read_tags(file.as_raw_fd()).expect("reads");
    assert_eq!(tags.title, None);
    assert!(tags.duration_ms > 0);
    assert_eq!(tags.lyrics.synced, None);
}

#[test]
fn write_synced_lyrics_then_read_tags_round_trips() {
    let temp = Temp::new("write.mp3", &support::mp3());
    let lines = vec![line(1000, "one"), line(2500, "two")];
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    write_synced_lyrics(rw.as_raw_fd(), &lines).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let tags = read_tags(ro.as_raw_fd()).expect("reads");
    assert_eq!(tags.lyrics.synced, Some(lines));
}

#[test]
fn nothing_to_write_leaves_the_file_alone() {
    let bytes = support::mp3();
    let temp = Temp::new("denied.mp3", &bytes);
    let ro = File::open(&temp.0).expect("opens");
    let result = write_synced_lyrics(ro.as_raw_fd(), &[]);
    assert_eq!(result, Err(TagsError::NothingToWrite));
    assert_eq!(std::fs::read(&temp.0).expect("reads"), bytes);
}

#[test]
fn bad_descriptors_are_io_errors() {
    assert!(matches!(read_tags(-1), Err(TagsError::Io(_))));
    assert!(matches!(
        write_synced_lyrics(-1, &[line(0, "x")]),
        Err(TagsError::Io(_))
    ));
}

#[test]
fn an_unreadable_file_is_reported() {
    let temp = Temp::new("junk.mp3", b"not a song at all");
    let file = File::open(&temp.0).expect("opens");
    assert!(read_tags(file.as_raw_fd()).is_err());
}

#[test]
fn lrc_wrappers_agree_with_each_other() {
    let text = format_lrc(&[line(1500, "hello")]);
    let lrc = parse_lrc(&text).expect("parses");
    assert_eq!(lrc.lines, vec![line(1500, "hello")]);
    assert!(!lrc.instrumental);
    assert!(parse_lrc(&instrumental_lrc()).expect("parses").instrumental);
    assert_eq!(parse_lrc("just words"), None);
}

#[test]
fn lyrics_done_checks_state_and_the_lrc_next_to_it() {
    let none = LyricsState {
        synced: None,
        plain: None,
        instrumental: false,
    };
    assert!(!lyrics_done(&none, None));
    assert!(lyrics_done(&none, Some("[00:01.00]hi".to_owned())));
}

#[test]
fn every_format_is_read_and_written_through_a_descriptor() {
    let files = [
        ("mp3", support::mp3()),
        ("flac", support::flac()),
        ("ogg", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("m4a", support::mp4()),
        ("aac", support::aac()),
    ];
    for (extension, bytes) in files {
        let temp = Temp::new(&format!("format.{extension}"), &bytes);
        let rw = OpenOptions::new()
            .read(true)
            .write(true)
            .open(&temp.0)
            .expect("opens");
        let tags = read_tags(rw.as_raw_fd()).expect("reads");
        // The AAC stream has no header to say how long it is, so its duration is an estimate.
        assert!(tags.duration_ms > 0, "{extension}");
        if extension != "aac" {
            assert!(
                tags.duration_ms.abs_diff(support::SECONDS * 1000) < 100,
                "{extension}: {}",
                tags.duration_ms
            );
        }
        // Changed: every format is written now (SPEC-tags decision 4, commit b69a1a1); it used to
        // assert `Unsupported` and unchanged bytes for all but the MP3.
        assert_eq!(
            write_synced_lyrics(rw.as_raw_fd(), &[line(0, "x")]),
            Ok(()),
            "{extension}"
        );
        let after = read_tags(rw.as_raw_fd()).expect("reads again");
        assert_eq!(after.lyrics.synced, Some(vec![line(0, "x")]), "{extension}");
        assert!(
            after.duration_ms.abs_diff(tags.duration_ms) < 100,
            "{extension}"
        );
    }
}

#[test]
fn song_details_and_the_cover_are_read_through_a_descriptor() {
    let temp = Temp::new("details.flac", &support::flac());
    let file = File::open(&temp.0).expect("opens");
    let details = read_song_details(file.as_raw_fd()).expect("reads");
    assert_eq!(details.file.codec, Codec::Flac);
    assert_eq!(details.cover, None);
    assert_eq!(read_cover(file.as_raw_fd()), Ok(None));
    assert!(matches!(read_song_details(-1), Err(TagsError::Io(_))));
    assert!(matches!(read_cover(-1), Err(TagsError::Io(_))));
}

#[test]
fn the_bar_wrappers_answer_like_the_module() {
    let temp = Temp::new("bar.mp3", &support::mp3());
    let file = File::open(&temp.0).expect("opens");
    let details = read_song_details(file.as_raw_fd()).expect("reads");
    let result = check_bar(&details, true, &[BarItem::Title, BarItem::Quality], 600);
    assert!(!result.meets);
    assert_eq!(result.items[0].state, ItemState::Missing);
    assert_eq!(result.items[1].state, ItemState::Met);
    assert_eq!(
        fillable_items(),
        vec![
            BarItem::Title,
            BarItem::Artist,
            BarItem::Album,
            BarItem::AlbumArtist,
            BarItem::Year,
            BarItem::TrackNumber,
            BarItem::DiscNumber,
            BarItem::Cover,
            BarItem::Bpm,
            BarItem::Loudness,
            BarItem::Subgenre,
            BarItem::Mood,
            BarItem::SyncedLyrics,
        ]
    );
}

#[test]
fn write_basic_tags_then_read_song_details_round_trips() {
    let temp = Temp::new("basic.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let tags = BasicTags {
        album: Some("Album".to_owned()),
        year: Some(1999),
        ..BasicTags::default()
    };
    write_basic_tags(rw.as_raw_fd(), &tags).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let details = read_song_details(ro.as_raw_fd()).expect("reads");
    assert_eq!(details.tags.album.as_deref(), Some("Album"));
    assert_eq!(details.year, Some(1999));
    assert!(matches!(write_basic_tags(-1, &tags), Err(TagsError::Io(_))));
}

#[test]
fn replace_basic_tags_puts_the_values_in_place_of_the_ones_there() {
    let temp = Temp::new("replace.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let tags = BasicTags {
        album: Some("Album".to_owned()),
        year: Some(1999),
        track_number: Some(3),
        ..BasicTags::default()
    };
    write_basic_tags(rw.as_raw_fd(), &tags).expect("fills");
    let other = BasicTags {
        album: Some("Other".to_owned()),
        year: Some(2005),
        track_number: Some(4),
        ..BasicTags::default()
    };
    // Filling leaves what is there; replacing does not.
    write_basic_tags(rw.as_raw_fd(), &other).expect("leaves");
    replace_basic_tags(rw.as_raw_fd(), &other).expect("replaces");
    let ro = File::open(&temp.0).expect("opens");
    let details = read_song_details(ro.as_raw_fd()).expect("reads");
    assert_eq!(details.tags.album.as_deref(), Some("Other"));
    assert_eq!((details.year, details.track_number), (Some(2005), Some(4)));
    assert!(matches!(
        replace_basic_tags(-1, &other),
        Err(TagsError::Io(_))
    ));
}

#[test]
fn write_cover_then_read_cover_round_trips() {
    let temp = Temp::new("cover.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let png = vec![
        0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, b'I', b'H', b'D', b'R', 0, 0,
        2, 0, 0, 0, 2, 0, 8, 2, 0, 0, 0,
    ];
    write_cover(rw.as_raw_fd(), png.clone()).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    assert_eq!(read_cover(ro.as_raw_fd()), Ok(Some(png.clone())));
    assert!(matches!(write_cover(-1, png), Err(TagsError::Io(_))));
}

#[test]
fn write_explicit_then_read_song_details_round_trips() {
    let temp = Temp::new("explicit.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let explicit = || {
        let ro = File::open(&temp.0).expect("opens");
        read_song_details(ro.as_raw_fd()).expect("reads").explicit
    };
    write_explicit(rw.as_raw_fd(), true).expect("writes");
    assert!(explicit());
    write_explicit(rw.as_raw_fd(), false).expect("writes");
    assert!(!explicit());
    assert!(matches!(write_explicit(-1, true), Err(TagsError::Io(_))));
}

#[test]
fn write_bpm_then_read_song_details_round_trips() {
    let temp = Temp::new("bpm.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    assert_eq!(bpm_is_open(rw.as_raw_fd()), Ok(true));
    write_bpm(rw.as_raw_fd(), 98).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let details = read_song_details(ro.as_raw_fd()).expect("reads");
    assert_eq!(details.bpm, Some(98));
    assert_eq!(bpm_is_open(ro.as_raw_fd()), Ok(false));
    assert!(matches!(write_bpm(-1, 98), Err(TagsError::Io(_))));
    assert!(matches!(bpm_is_open(-1), Err(TagsError::Io(_))));
}

#[test]
fn write_track_gain_then_read_song_details_round_trips() {
    let temp = Temp::new("gain.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let gain = TrackGain {
        gain: -652,
        peak: 988_553,
    };
    assert_eq!(track_gain_is_open(rw.as_raw_fd()), Ok(true));
    write_track_gain(rw.as_raw_fd(), gain).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let details = read_song_details(ro.as_raw_fd()).expect("reads");
    assert_eq!(details.track_gain, Some(-652));
    assert_eq!(track_gain_is_open(ro.as_raw_fd()), Ok(false));
    assert!(matches!(write_track_gain(-1, gain), Err(TagsError::Io(_))));
    assert!(matches!(track_gain_is_open(-1), Err(TagsError::Io(_))));
}

#[test]
fn write_genre_and_write_mood_then_read_song_details_round_trip() {
    let temp = Temp::new("genre-mood.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let names = |values: &[&str]| values.iter().map(|v| (*v).to_owned()).collect::<Vec<_>>();
    write_genre(rw.as_raw_fd(), &names(&["Electronic", "Hardstyle"])).expect("writes");
    write_mood(rw.as_raw_fd(), &names(&["Energetic", "Dark"])).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let details = read_song_details(ro.as_raw_fd()).expect("reads");
    assert_eq!(details.genre.as_deref(), Some("Electronic; Hardstyle"));
    assert_eq!(details.mood.as_deref(), Some("Energetic; Dark"));
    assert_eq!(
        write_genre(rw.as_raw_fd(), &[]),
        Err(TagsError::NothingToWrite)
    );
    assert!(matches!(
        write_genre(-1, &names(&["A"])),
        Err(TagsError::Io(_))
    ));
    assert!(matches!(
        write_mood(-1, &names(&["A"])),
        Err(TagsError::Io(_))
    ));
}

#[test]
fn write_plain_lyrics_then_read_tags_round_trips() {
    let comments = support::vorbis_comments(b"vendor", &[b"UNSYNCEDLYRICS=one\nMixed by X"]);
    let temp = Temp::new("plain.flac", &support::flac_with_blocks(&[(4, &comments)]));
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    write_plain_lyrics(rw.as_raw_fd(), "one").expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let tags = read_tags(ro.as_raw_fd()).expect("reads");
    assert_eq!(tags.lyrics.plain.as_deref(), Some("one"));
    assert!(matches!(
        write_plain_lyrics(-1, "one"),
        Err(TagsError::Io(_))
    ));
}

#[test]
fn replace_synced_lyrics_then_read_tags_round_trips() {
    let lrc = b"UNSYNCEDLYRICS=[00:01.00]one
[00:02.00]Mixed by X";
    let comments = support::vorbis_comments(b"vendor", &[lrc]);
    let temp = Temp::new("synced.flac", &support::flac_with_blocks(&[(4, &comments)]));
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    let line = TimedLine {
        start_ms: Some(1000),
        text: "one".to_owned(),
    };
    let lines = std::slice::from_ref(&line);
    replace_synced_lyrics(rw.as_raw_fd(), lines).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let tags = read_tags(ro.as_raw_fd()).expect("reads");
    assert_eq!(tags.lyrics.synced.as_deref(), Some(lines));
    assert!(matches!(
        replace_synced_lyrics(-1, lines),
        Err(TagsError::Io(_))
    ));
}

#[test]
fn write_names_writes_through_a_descriptor_number() {
    let temp = Temp::new("names.flac", &support::flac());
    let rw = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&temp.0)
        .expect("opens");
    write_names(rw.as_raw_fd(), Some("Song".to_owned()), None).expect("writes");
    let ro = File::open(&temp.0).expect("opens");
    let tags = read_tags(ro.as_raw_fd()).expect("reads");
    assert_eq!((tags.title.as_deref(), tags.artist), (Some("Song"), None));
    assert_eq!(
        write_names(rw.as_raw_fd(), None, None),
        Err(TagsError::NothingToWrite)
    );
}
