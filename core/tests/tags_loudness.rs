//! The loudness as `ReplayGain` (SPEC-more-tags 7 and 8): written into every format under the names
//! players read, only where no text stands, and nothing else changes.

mod support;

use std::io::Cursor;

use lofty::config::ParseOptions;
use lofty::flac::FlacFile;
use lofty::mp4::{AtomData, AtomIdent, Mp4File};
use lofty::mpeg::MpegFile;
use lofty::prelude::*;
use tiggidy_core::tags::{
    TagsError, TrackGain, bpm_is_open_in, read_song_details_from, track_gain_is_open_in,
    write_track_gain_to,
};

const GAIN: TrackGain = TrackGain {
    gain: -652,
    peak: 988_553,
};

fn gain(bytes: &[u8]) -> Option<i32> {
    read_song_details_from(&mut Cursor::new(bytes.to_vec()))
        .expect("reads")
        .track_gain
}

fn open(bytes: &[u8]) -> bool {
    track_gain_is_open_in(&mut Cursor::new(bytes.to_vec())).expect("reads")
}

fn write(bytes: &[u8]) -> Vec<u8> {
    let mut cursor = Cursor::new(bytes.to_vec());
    write_track_gain_to(&mut cursor, GAIN).expect("writes");
    cursor.into_inner()
}

/// The body of a `TXXX` frame in ISO-8859-1.
fn txxx(description: &str, value: &str) -> Vec<u8> {
    [&[0][..], description.as_bytes(), &[0], value.as_bytes()].concat()
}

fn freeform(name: &str, value: &str) -> Vec<u8> {
    support::ilst_item(
        *b"----",
        &[
            support::freeform_part(*b"mean", "com.apple.iTunes"),
            support::freeform_part(*b"name", name),
            support::data_box(0, 1, value.as_bytes()),
        ],
    )
}

/// Every format with a title, an album gain and the track gain `text` under the name `key`.
fn formats(key: &str, text: Option<&str>) -> Vec<(&'static str, Vec<u8>)> {
    let title = support::text_body("Title");
    let album = txxx("REPLAYGAIN_ALBUM_GAIN", "-7.00 dB");
    let own = text.map(|text| txxx(key, text));
    let mut frames: Vec<(&str, &[u8])> = vec![("TIT2", &title), ("TXXX", &album)];
    frames.extend(own.iter().map(|body| ("TXXX", body.as_slice())));

    let mut entries = vec![
        b"TITLE=Title".to_vec(),
        b"REPLAYGAIN_ALBUM_GAIN=-7.00 dB".to_vec(),
    ];
    entries.extend(text.map(|text| format!("{key}={text}").into_bytes()));
    let entries: Vec<&[u8]> = entries.iter().map(Vec::as_slice).collect();

    let mut atoms = vec![
        support::ilst_item(*b"\xa9nam", &[support::data_box(0, 1, b"Title")]),
        freeform("replaygain_album_gain", "-7.00 dB"),
    ];
    atoms.extend(text.map(|text| freeform(key, text)));
    vec![
        ("ID3v2.3", support::mp3_with_id3(3, &frames, 64)),
        ("ID3v2.4", support::mp3_with_id3(4, &frames, 64)),
        (
            "flac",
            support::flac_with_blocks(&[(4, &support::vorbis_comments(b"v", &entries))]),
        ),
        ("ogg vorbis", support::ogg_vorbis_with(&entries)),
        ("opus", support::opus_with(&entries)),
        ("speex", support::speex_with(&entries)),
        ("m4a", support::mp4_with_ilst(Some(&atoms))),
    ]
}

#[test]
fn every_format_gets_the_gain_and_keeps_its_other_fields() {
    let mut files = formats("", None);
    files.push(("mp3 without a tag", support::mp3()));
    files.push(("flac without a tag", support::flac()));
    files.push(("m4a without a tag", support::mp4()));
    files.push(("aac", support::aac()));
    for (name, bytes) in files {
        assert!(open(&bytes), "{name}");
        assert_eq!(gain(&bytes), None, "{name}");
        let written = write(&bytes);
        assert_eq!(gain(&written), Some(-652), "{name}");
        assert!(!open(&written), "{name}");
        // Without the zeros a text in UTF-16, as ID3v2.3 has it, counts like one in UTF-8.
        let count = |bytes: &[u8], text: &[u8]| {
            let bytes: Vec<u8> = bytes.iter().copied().filter(|byte| *byte != 0).collect();
            bytes
                .windows(text.len())
                .filter(|window| *window == text)
                .count()
        };
        let album = b"-7.00 dB";
        assert_eq!(count(&written, album), count(&bytes, album), "{name}");
        let twice = write(&written);
        assert_eq!(count(&twice, b"-6.52 dB"), 1, "{name}: a second write");
    }
}

#[test]
fn a_gain_that_is_there_is_read_in_every_spelling_and_is_not_open() {
    for key in [
        "REPLAYGAIN_TRACK_GAIN",
        "replaygain_track_gain",
        "Replaygain_Track_Gain",
    ] {
        for (name, bytes) in formats(key, Some("+3.10 dB")) {
            assert_eq!(gain(&bytes), Some(310), "{name}, {key}");
            assert!(!open(&bytes), "{name}, {key}");
        }
    }
}

/// A text that is no gain is somebody's value: the bar misses the loudness, the app leaves it.
#[test]
fn a_text_that_is_no_gain_is_no_loudness_and_not_open() {
    for (name, bytes) in formats("REPLAYGAIN_TRACK_GAIN", Some("loud")) {
        assert_eq!(gain(&bytes), None, "{name}");
        assert!(!open(&bytes), "{name}");
    }
    for (name, bytes) in formats("REPLAYGAIN_TRACK_GAIN", Some(" ")) {
        assert!(open(&bytes), "{name}");
        assert_eq!(gain(&write(&bytes)), Some(-652), "{name}");
    }
}

#[test]
fn the_names_and_texts_are_the_ones_players_read() {
    let options = ParseOptions::new();
    let mp3 = MpegFile::read_from(&mut Cursor::new(write(&support::mp3())), options).expect("mp3");
    let tag = mp3.id3v2().expect("a tag");
    assert_eq!(tag.get_user_text("REPLAYGAIN_TRACK_GAIN"), Some("-6.52 dB"));
    assert_eq!(tag.get_user_text("REPLAYGAIN_TRACK_PEAK"), Some("0.988553"));
    let flac =
        FlacFile::read_from(&mut Cursor::new(write(&support::flac())), options).expect("flac");
    let comments = flac.vorbis_comments().expect("comments");
    assert_eq!(comments.get("REPLAYGAIN_TRACK_GAIN"), Some("-6.52 dB"));
    assert_eq!(comments.get("REPLAYGAIN_TRACK_PEAK"), Some("0.988553"));
    let m4a = Mp4File::read_from(&mut Cursor::new(write(&support::mp4())), options).expect("m4a");
    let atom = m4a
        .ilst()
        .and_then(|ilst| {
            ilst.get(&AtomIdent::Freeform {
                mean: "com.apple.iTunes".into(),
                name: "replaygain_track_gain".into(),
            })
        })
        .expect("the atom");
    assert_eq!(
        atom.data().next(),
        Some(&AtomData::UTF8("-6.52 dB".to_owned()))
    );
}

/// RFC 7845: an Opus file's own field counts 1/256 dB for -23 LUFS.
#[test]
fn the_opus_field_counts_as_a_value() {
    let opus = support::opus_with(&[b"R128_TRACK_GAIN=-2560"]);
    assert_eq!(gain(&opus), Some(-500));
    assert!(!open(&opus));
    // In another format nobody reads that field.
    let comments = support::vorbis_comments(b"v", &[b"R128_TRACK_GAIN=-2560"]);
    let flac = support::flac_with_blocks(&[(4, &comments)]);
    assert_eq!(gain(&flac), None);
    assert!(open(&flac));
}

#[test]
fn a_gain_nobody_can_mean_and_a_file_that_is_no_song_are_refused() {
    let before = support::flac();
    let mut cursor = Cursor::new(before.clone());
    let much = TrackGain {
        gain: 10_001,
        peak: 0,
    };
    assert!(matches!(
        write_track_gain_to(&mut cursor, much),
        Err(TagsError::Unsupported(_))
    ));
    assert_eq!(cursor.into_inner(), before);
    let mut text = Cursor::new(b"not a song at all".to_vec());
    assert!(write_track_gain_to(&mut text, GAIN).is_err());
}

#[test]
fn a_tag_the_write_would_refuse_is_said_before_anything_is_measured() {
    let title = support::text_body("Title");
    for version in [3, 4] {
        let mut bytes = support::mp3_with_id3(version, &[("TIT2", &title)], 64);
        // Unsynchronisation: the write cannot check such a tag and refuses it.
        bytes[5] = 0x80;
        let mut file = Cursor::new(bytes.clone());
        assert!(matches!(
            write_track_gain_to(&mut file, GAIN),
            Err(TagsError::Unsupported(_))
        ));
        assert_eq!(file.into_inner(), bytes);
        assert!(matches!(
            track_gain_is_open_in(&mut Cursor::new(bytes.clone())),
            Err(TagsError::Unsupported(_))
        ));
        assert!(matches!(
            bpm_is_open_in(&mut Cursor::new(bytes)),
            Err(TagsError::Unsupported(_))
        ));
    }
}
