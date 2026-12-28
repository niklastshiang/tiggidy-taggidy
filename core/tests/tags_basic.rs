//! Writing the basic tags (SPEC-identify rule 6 and its `tags` delta, task tags-14): only empty
//! fields are filled, in every format, and nothing else of the file changes.

mod support;

use std::io::Cursor;

use lofty::config::ParseOptions;
use lofty::flac::FlacFile;
use lofty::mp4::{AtomIdent, Mp4File};
use lofty::mpeg::MpegFile;
use lofty::prelude::*;
use tiggidy_core::tags::{
    BarItem, BasicTags, ItemState, SongDetails, TagsError, check_bar, empty_basic_fields_of,
    read_song_details_from, write_basic_tags_to,
};

fn all() -> BasicTags {
    BasicTags {
        title: Some("Bohemian Rhapsody".to_owned()),
        artist: Some("Queen".to_owned()),
        album: Some("A Night at the Opera".to_owned()),
        year: Some(1975),
        track_number: Some(11),
        album_artist: Some("Queen and Friends".to_owned()),
        disc_number: Some(2),
    }
}

fn write(bytes: Vec<u8>, tags: &BasicTags) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes);
    write_basic_tags_to(&mut cursor, tags).expect("writes");
    cursor.into_inner()
}

fn details(bytes: &[u8]) -> SongDetails {
    read_song_details_from(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn basic(details: &SongDetails) -> BasicTags {
    BasicTags {
        title: details.tags.title.clone(),
        artist: details.tags.artist.clone(),
        album: details.tags.album.clone(),
        year: details.year,
        track_number: details.track_number,
        album_artist: details.album_artist.clone(),
        disc_number: details.disc_number,
    }
}

fn v23_with(frames: &[(&str, &[u8])]) -> Vec<u8> {
    support::mp3_with_id3(3, frames, 64)
}

#[test]
fn every_format_gets_the_seven_fields() {
    let enc = support::text_body("encoder");
    let builders: [(&str, Vec<u8>); 8] = [
        ("mp3 without a tag", support::mp3()),
        ("mp3 with ID3v2.3", v23_with(&[("TENC", &enc)])),
        ("flac", support::flac()),
        ("ogg vorbis", support::ogg_vorbis()),
        ("opus", support::opus()),
        ("speex", support::speex()),
        ("m4a", support::mp4()),
        ("aac", support::aac()),
    ];
    for (name, bytes) in builders {
        let written = write(bytes, &all());
        assert_eq!(basic(&details(&written)), all(), "{name}");
    }
}

#[test]
fn an_id3v23_tag_stays_v23_and_keeps_its_frames() {
    let enc = support::text_body("encoder");
    let written = write(v23_with(&[("TENC", &enc)]), &all());
    assert_eq!(&written[..4], b"ID3\x03");
    let file = MpegFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.id3v2().expect("a tag");
    assert!(
        tag.get_text(&lofty::id3::v2::FrameId::Valid("TENC".into()))
            .is_some()
    );
}

#[test]
fn a_filled_field_keeps_its_value() {
    let title = support::text_body("Mine");
    let year = support::text_body("1980");
    let mp3 = v23_with(&[("TIT2", &title), ("TYER", &year)]);
    let flac = support::flac_with_blocks(&[(
        4,
        &support::vorbis_comments(b"v", &[b"TITLE=Mine", b"DATE=1980"]),
    )]);
    let mp4 = support::mp4_with_ilst(Some(&[
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Mine")]),
        support::ilst_item(*b"\xa9day", &[support::data_box(0, 1, b"1980")]),
    ]));
    for (name, bytes) in [("mp3", mp3), ("flac", flac), ("m4a", mp4)] {
        let written = basic(&details(&write(bytes, &all())));
        assert_eq!(written.title.as_deref(), Some("Mine"), "{name}");
        assert_eq!(written.year, Some(1980), "{name}");
        assert_eq!(
            written.album.as_deref(),
            Some("A Night at the Opera"),
            "{name}"
        );
    }
}

#[test]
fn a_blank_field_is_filled() {
    let flac = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", &[b"TITLE= "]))]);
    let written = details(&write(flac, &all()));
    assert_eq!(written.tags.title.as_deref(), Some("Bohemian Rhapsody"));
}

/// The track number's own text after the write, for an MP3 and a FLAC that had `before`.
fn track_texts(before: &str) -> [(&'static str, Option<String>); 2] {
    // As it stands in the file: lofty otherwise splits "7/12" into a number and a total.
    let options = ParseOptions::new().implicit_conversions(false);
    let mp3 = write(v23_with(&[("TRCK", &support::text_body(before))]), &all());
    let mp3 = MpegFile::read_from(&mut Cursor::new(mp3), options).expect("reads");
    let comment = format!("TRACKNUMBER={before}");
    let comments = support::vorbis_comments(b"v", &[comment.as_bytes()]);
    let flac = write(support::flac_with_blocks(&[(4, &comments)]), &all());
    let flac = FlacFile::read_from(&mut Cursor::new(flac), options).expect("reads");
    [
        (
            "mp3",
            mp3.id3v2()
                .and_then(|tag| tag.get_text(&lofty::id3::v2::FrameId::Valid("TRCK".into())))
                .map(str::to_owned),
        ),
        (
            "flac",
            flac.vorbis_comments()
                .and_then(|tag| tag.get("TRACKNUMBER"))
                .map(str::to_owned),
        ),
    ]
}

#[test]
fn a_track_number_that_is_there_keeps_its_value() {
    // "A1" is a record's side and track: no number, but not empty either.
    for before in ["7", "7/12", "A1"] {
        for (name, after) in track_texts(before) {
            assert_eq!(after.as_deref(), Some(before), "{name}");
        }
    }
}

#[test]
fn a_track_number_of_zero_or_blank_is_filled() {
    for before in ["0", "00", " "] {
        for (name, after) in track_texts(before) {
            assert_eq!(after.as_deref(), Some("11"), "{name}, {before:?}");
        }
    }
    // An MP3 keeps the total that stands in the same field.
    let [(_, mp3), _] = track_texts("0/12");
    assert_eq!(mp3.as_deref(), Some("11/12"));
}

#[test]
fn the_vorbis_keys_are_the_usual_ones() {
    let written = write(support::flac(), &all());
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.vorbis_comments().expect("comments");
    for (key, value) in [
        ("TITLE", "Bohemian Rhapsody"),
        ("ARTIST", "Queen"),
        ("ALBUM", "A Night at the Opera"),
        ("DATE", "1975"),
        ("TRACKNUMBER", "11"),
        ("ALBUMARTIST", "Queen and Friends"),
        ("DISCNUMBER", "2"),
    ] {
        assert_eq!(tag.get(key), Some(value), "{key}");
    }
}

#[test]
fn a_vorbis_year_field_counts_as_a_year() {
    let flac = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", &[b"YEAR=1980"]))]);
    let written = write(flac, &all());
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.vorbis_comments().expect("comments");
    assert_eq!(tag.get("DATE"), None);
    assert_eq!(tag.get("YEAR"), Some("1980"));
}

/// identify-20 review: a `YEAR` of 0 is replaced where it stands; a new `DATE` beside it would
/// leave a year of 0 for every player that reads `YEAR` (found over copies of real FLACs).
#[test]
fn a_vorbis_year_of_zero_is_replaced_under_its_own_key() {
    for (keys, expect) in [
        (
            vec!["YEAR=0000"],
            vec![("YEAR", Some("1975")), ("DATE", None)],
        ),
        (vec!["DATE=0"], vec![("DATE", Some("1975")), ("YEAR", None)]),
        (
            vec!["DATE=0000-00-00", "YEAR=0"],
            vec![("DATE", Some("1975")), ("YEAR", Some("1975"))],
        ),
    ] {
        let lines: Vec<&[u8]> = keys.iter().map(|key| key.as_bytes()).collect();
        let flac = support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", &lines))]);
        let written = write(flac, &all());
        let file =
            FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
        let tag = file.vorbis_comments().expect("comments");
        for (key, value) in expect {
            assert_eq!(tag.get(key), value, "{keys:?}: {key}");
        }
    }
}

#[test]
fn an_mp4_track_total_stays_when_the_number_is_filled() {
    let mp4 = support::mp4_with_ilst(Some(&[support::ilst_item(
        *b"trkn",
        &[support::data_box(0, 0, &[0, 0, 0, 0, 0, 12, 0, 0])],
    )]));
    let written = write(mp4, &all());
    let file = Mp4File::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let ilst = file.ilst().expect("ilst");
    assert_eq!(ilst.track(), Some(11));
    assert_eq!(ilst.track_total(), Some(12));
    assert_eq!(
        ilst.get(&AtomIdent::Fourcc(*b"\xa9nam"))
            .map(|atom| atom.data().count()),
        Some(1)
    );
}

#[test]
fn other_fields_stay() {
    let flac = support::flac_with_blocks(&[(
        4,
        &support::vorbis_comments(b"v", &[b"FOO=bar", b"COMMENT=keep"]),
    )]);
    let written = write(flac, &all());
    let file = FlacFile::read_from(&mut Cursor::new(written), ParseOptions::new()).expect("reads");
    let tag = file.vorbis_comments().expect("comments");
    assert_eq!(tag.get("FOO"), Some("bar"));
    assert_eq!(tag.get("COMMENT"), Some("keep"));
}

#[test]
fn only_the_given_fields_are_written() {
    let only_year = BasicTags {
        year: Some(1975),
        ..BasicTags::default()
    };
    let written = basic(&details(&write(support::flac(), &only_year)));
    assert_eq!(written, only_year);
}

#[test]
fn nothing_to_write_leaves_the_file_as_it_is() {
    for bytes in [support::mp3(), support::flac(), support::mp4()] {
        assert_eq!(write(bytes.clone(), &BasicTags::default()), bytes);
    }
}

#[test]
fn a_file_that_is_not_a_song_is_an_error() {
    let mut cursor = Cursor::new(b"not a song at all".to_vec());
    assert!(write_basic_tags_to(&mut cursor, &all()).is_err());
}

fn empty(bytes: &[u8]) -> Vec<BarItem> {
    empty_basic_fields_of(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

/// Every format with one field that holds `value`: a track number or a date.
fn with_field(track: bool, value: &str) -> Vec<(String, Vec<u8>)> {
    let text = support::text_body(value);
    let band = support::text_body("Band");
    let comment = format!("{}={value}", if track { "TRACKNUMBER" } else { "DATE" });
    let comments = support::vorbis_comments(b"v", &[comment.as_bytes()]);
    let mut files = vec![
        (
            "flac".to_owned(),
            support::flac_with_blocks(&[(4, &comments)]),
        ),
        ("opus".to_owned(), support::opus_with(&[comment.as_bytes()])),
    ];
    let frames: &[(u8, &str)] = if track {
        &[(3, "TRCK"), (4, "TRCK")]
    } else {
        &[(3, "TYER"), (4, "TDRC")]
    };
    for (version, id) in frames {
        files.push((
            format!("ID3v2.{version} {id}"),
            support::mp3_with_id3(*version, &[("TPE1", &band), (id, &text)], 64),
        ));
    }
    if !track {
        let day = support::ilst_item(*b"\xa9day", &[support::data_box(0, 1, value.as_bytes())]);
        files.push(("m4a".to_owned(), support::mp4_with_ilst(Some(&[day]))));
    }
    files
}

/// Review of release 3, finding 3: such a field reads as no number or no year, but the write
/// leaves it alone, so it must not be asked for (the check after the write would miss it).
#[test]
fn a_value_that_cannot_be_read_is_not_empty_and_stays() {
    for (track, value) in [
        (true, "A1"),
        (false, "02.05.1999"),
        (false, "99"),
        (false, "unknown"),
    ] {
        let item = if track {
            BarItem::TrackNumber
        } else {
            BarItem::Year
        };
        for (name, bytes) in with_field(track, value) {
            assert!(!empty(&bytes).contains(&item), "{name}, {value}");
            if name == "ID3v2.3 TYER" && value.len() != 4 {
                // lofty drops this frame while reading; the guard then refuses any write
                // (SPEC-tags, "A frame lofty cannot parse"). The year is not written over.
                let mut file = Cursor::new(bytes.clone());
                let refused = write_basic_tags_to(&mut file, &all());
                assert!(matches!(refused, Err(TagsError::Unsupported(_))), "{value}");
                assert_eq!(file.into_inner(), bytes, "{value}: the file was touched");
                continue;
            }
            let written = details(&write(bytes, &all()));
            assert_eq!(written.tags.title, all().title, "{name}, {value}");
            let read = if track {
                written.track_number
            } else {
                written.year.map(u32::from)
            };
            let given = if track { Some(11) } else { Some(1975) };
            assert_ne!(
                read, given,
                "{name}, {value}: the file's value was replaced"
            );
        }
    }
}

/// What is named empty is what the write fills, in every format.
#[test]
fn the_empty_fields_are_the_ones_a_write_fills() {
    let fields = [
        BarItem::Title,
        BarItem::Artist,
        BarItem::Album,
        BarItem::Year,
        BarItem::TrackNumber,
        BarItem::AlbumArtist,
        BarItem::DiscNumber,
    ];
    for bytes in [
        support::mp3(),
        support::flac(),
        support::ogg_vorbis(),
        support::opus(),
        support::speex(),
        support::mp4(),
        support::aac(),
    ] {
        assert_eq!(empty(&bytes), fields);
        assert_eq!(empty(&write(bytes, &all())), []);
    }
}

#[test]
fn an_empty_year_frame_of_v23_is_filled_and_one_of_v24_left_alone() {
    let blank = support::text_body("");
    let band = support::text_body("Band");
    let v23 = support::mp3_with_id3(3, &[("TPE1", &band), ("TYER", &blank)], 64);
    assert!(empty(&v23).contains(&BarItem::Year));
    assert_eq!(details(&write(v23, &all())).year, Some(1975));
    let v24 = support::mp3_with_id3(4, &[("TPE1", &band), ("TDRC", &blank)], 64);
    assert!(!empty(&v24).contains(&BarItem::Year));
}

/// identify-20 (owner, 2026-12-18, "3. ja"): a year of 0 ("0", "0000", "0000-00-00") is no year,
/// as a track number of 0 is none: the reader says none, the bar misses it, the write fills it.
#[test]
fn a_year_of_zero_is_no_year_and_a_track_of_zero_is_none() {
    for value in ["0", "0000", "0000-00-00"] {
        for (name, bytes) in with_field(false, value) {
            assert!(
                empty(&bytes).contains(&BarItem::Year),
                "{name} {value}: asked to fill"
            );
            let read = details(&bytes);
            assert_eq!(read.year, None, "{name} {value}: read as no year");
            let bar = check_bar(&read, true, &[BarItem::Year], 1000);
            assert_eq!(
                bar.items[0].state,
                ItemState::Missing,
                "{name} {value}: the bar misses it"
            );
            let written = write(bytes, &all());
            assert_eq!(
                details(&written).year,
                Some(1975),
                "{name} {value}: replaced"
            );
            assert!(!empty(&written).contains(&BarItem::Year), "{name} {value}");
        }
    }
    for (name, bytes) in with_field(true, "0") {
        assert!(
            empty(&bytes).contains(&BarItem::TrackNumber),
            "{name}: filled"
        );
        let bar = check_bar(&details(&bytes), true, &[BarItem::TrackNumber], 1000);
        assert_eq!(
            bar.items[0].state,
            ItemState::Missing,
            "{name}: the bar misses it"
        );
    }
}

/// A FLAC with these comments.
fn flac_with(comments: &[&[u8]]) -> Vec<u8> {
    support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", comments))])
}

/// An MP3 whose `TXXX` frame `name` says `value`.
fn mp3_with_txxx(name: &str, value: &str) -> Vec<u8> {
    let body = [&[0][..], name.as_bytes(), &[0], value.as_bytes()].concat();
    v23_with(&[("TXXX", &body)])
}

/// SPEC-more-tags 4: a value under another program's spelling is a value, and is read as one.
#[test]
fn an_album_artist_under_another_spelling_stays() {
    for (name, bytes) in [
        ("ALBUM ARTIST", flac_with(&[b"ALBUM ARTIST=Mine"])),
        ("TXXX:ALBUMARTIST", mp3_with_txxx("ALBUMARTIST", "Mine")),
        ("TXXX:ALBUM ARTIST", mp3_with_txxx("Album Artist", "Mine")),
        ("TPE2", v23_with(&[("TPE2", &support::text_body("Mine"))])),
        (
            "aART",
            support::mp4_with_ilst(Some(&[support::ilst_item(
                *b"aART",
                &[support::data_box(0, 1, b"Mine")],
            )])),
        ),
    ] {
        assert!(!empty(&bytes).contains(&BarItem::AlbumArtist), "{name}");
        let written = details(&write(bytes, &all()));
        assert_eq!(written.album_artist.as_deref(), Some("Mine"), "{name}");
        assert_eq!(written.disc_number, Some(2), "{name}");
    }
}

#[test]
fn a_disc_number_stays_under_every_spelling_and_a_total_stays_beside_a_new_one() {
    let disk = |number: u8, total: u8| {
        support::mp4_with_ilst(Some(&[support::ilst_item(
            *b"disk",
            &[support::data_box(0, 0, &[0, 0, 0, number, 0, total])],
        )]))
    };
    let tpos = |text: &str| v23_with(&[("TPOS", &support::text_body(text))]);
    for (name, bytes) in [
        ("TPOS", tpos("1/3")),
        ("DISCNUMBER", flac_with(&[b"DISCNUMBER=1"])),
        ("disk", disk(1, 3)),
    ] {
        assert!(!empty(&bytes).contains(&BarItem::DiscNumber), "{name}");
        assert_eq!(
            details(&write(bytes, &all())).disc_number,
            Some(1),
            "{name}"
        );
    }
    // `lofty` has no place for `DISC`: it reads as none, but a second number beside it helps nobody.
    let other = flac_with(&[b"DISC=1"]);
    assert!(!empty(&other).contains(&BarItem::DiscNumber));
    assert_eq!(details(&write(other, &all())).disc_number, None);
    for (name, bytes) in [("TPOS", tpos("0/3")), ("disk", disk(0, 3))] {
        assert!(empty(&bytes).contains(&BarItem::DiscNumber), "{name}");
        let written = write(bytes, &all());
        assert_eq!(details(&written).disc_number, Some(2), "{name}");
        let total = if name == "disk" {
            Mp4File::read_from(&mut Cursor::new(written), ParseOptions::new())
                .expect("reads")
                .ilst()
                .and_then(lofty::mp4::Ilst::disk_total)
        } else {
            MpegFile::read_from(&mut Cursor::new(written), ParseOptions::new())
                .expect("reads")
                .id3v2()
                .and_then(Accessor::disk_total)
        };
        assert_eq!(total, Some(3), "{name}");
    }
}
