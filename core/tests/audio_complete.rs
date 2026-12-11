//! `completeness` and `audio_completeness` on generated files: a song decoded to its end is whole
//! only when its audio is all there (SPEC-library, the settling of a write that did not end).

mod mpeg;
mod support;

use std::fs::File;
use std::io::Cursor;
use std::os::fd::AsRawFd;
use std::path::PathBuf;

use tiggidy_core::audio::ffi::{AudioFfiError, audio_completeness};
use tiggidy_core::audio::{Completeness, completeness};
use tiggidy_core::tags::{TimedLine, read_tags_from, write_synced_lyrics_to};

fn of(bytes: Vec<u8>) -> Completeness {
    completeness(Cursor::new(bytes))
}

/// Three seconds of a stereo sine: 33 frames of FLAC.
fn whole_flac() -> Vec<u8> {
    support::flac_sine(440.0, 3.0, 44_100, 2).0
}

/// The first `percent` of `bytes`, as a write that died while streaming the file leaves it.
fn cut(bytes: &[u8], percent: usize) -> Vec<u8> {
    bytes[..bytes.len() * percent / 100].to_vec()
}

fn duration_ms(bytes: Vec<u8>) -> u64 {
    read_tags_from(&mut Cursor::new(bytes))
        .expect("the tags read")
        .duration_ms
}

#[test]
fn a_whole_flac_is_complete() {
    assert_eq!(of(whole_flac()), Completeness::Complete);
}

#[test]
fn a_flac_cut_to_sixty_percent_is_not_complete_although_its_header_reads_as_whole() {
    let whole = whole_flac();
    let fragment = cut(&whole, 60);
    // What the check before this one compared: the fragment has the duration of the whole file.
    assert_eq!(duration_ms(fragment.clone()), duration_ms(whole));
    assert_eq!(of(fragment), Completeness::Incomplete);
}

#[test]
fn a_flac_cut_inside_its_last_frame_is_not_complete() {
    let whole = whole_flac();
    let fragment = whole[..whole.len() - 10].to_vec();
    assert_eq!(of(fragment), Completeness::Incomplete);
}

#[test]
fn a_flac_with_a_damaged_frame_is_not_complete() {
    let (bytes, _) = support::flac_sine_damaged(440.0, 3.0, 44_100, 2, 5);
    assert_eq!(of(bytes), Completeness::Incomplete);
}

#[test]
fn a_flac_that_claims_more_than_it_holds_is_not_complete() {
    assert_eq!(of(support::flac_claiming(800)), Completeness::Complete);
    assert_eq!(of(support::flac_claiming(80_000)), Completeness::Incomplete);
}

#[test]
fn a_flac_whose_frames_hold_more_than_its_header_claims_is_not_complete() {
    // Every frame decodes and the stream ends cleanly; only the claim tells that the frames are
    // not the ones the header announced (three seconds held, one claimed).
    let bytes = support::flac_sine_claiming(440.0, 3.0, 44_100, 2, 44_100);
    assert_eq!(of(bytes), Completeness::Incomplete);
}

#[test]
fn a_flac_frame_with_other_channels_than_the_stream_is_not_complete() {
    let bytes = support::flac_sine_stereo_with_a_mono_frame(440.0, 3.0, 44_100, 5);
    assert_eq!(of(bytes), Completeness::Incomplete);
}

#[test]
fn a_flac_whose_tag_grew_past_its_padding_is_still_complete() {
    // The write the settling has to tell apart from a fragment: lofty rewrites the whole file.
    let mut cursor = Cursor::new(whole_flac());
    let lines: Vec<TimedLine> = (0..200)
        .map(|i| TimedLine {
            start_ms: Some(i * 10),
            text: format!("line {i} of a song with a long text"),
        })
        .collect();
    write_synced_lyrics_to(&mut cursor, &lines).expect("writes");
    let written = cursor.into_inner();
    assert!(written.len() > whole_flac().len() + 4_000);
    assert_eq!(of(written.clone()), Completeness::Complete);
    assert_eq!(of(cut(&written, 60)), Completeness::Incomplete);
}

#[test]
fn a_file_whose_header_claims_no_length_cannot_be_judged_by_decoding() {
    // An MP3 without a Xing header and a raw AAC say nothing of their length; the settling then
    // compares their duration with the copy's, which `lofty` estimates from the size.
    assert_eq!(of(support::mp3()), Completeness::Unknown);
    assert_eq!(of(support::aac()), Completeness::Unknown);
}

#[test]
fn a_codec_without_a_decoder_cannot_be_judged_by_decoding() {
    assert_eq!(of(support::opus()), Completeness::Unknown);
}

#[test]
fn what_does_not_decode_is_not_complete() {
    assert_eq!(of(support::mp4()), Completeness::Incomplete);
    assert_eq!(
        of(b"not a song at all, just text".to_vec()),
        Completeness::Incomplete
    );
    assert_eq!(of(Vec::new()), Completeness::Incomplete);
}

#[test]
fn a_packet_the_decoder_does_not_support_makes_a_file_incomplete() {
    use support::Packet::{Unsupported, Whole};
    let kinds = [(1024, Whole), (1024, Unsupported), (1024, Whole)];
    assert_eq!(of(support::m4a_of_kinds(&kinds)), Completeness::Incomplete);
}

/// A unique temp file, removed on drop.
struct Temp(PathBuf);

impl Temp {
    fn new(name: &str, content: &[u8]) -> Self {
        let path = std::env::temp_dir().join(format!(
            "tiggidy-audio-complete-{}-{name}",
            std::process::id()
        ));
        std::fs::write(&path, content).expect("writes the temp file");
        Self(path)
    }
}

impl Drop for Temp {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}

#[test]
fn the_song_behind_a_descriptor_is_judged_from_its_start() {
    let whole = Temp::new("whole.flac", &whole_flac());
    let file = File::open(&whole.0).expect("opens");
    assert_eq!(
        audio_completeness(file.as_raw_fd()),
        Ok(Completeness::Complete)
    );
    let fragment = Temp::new("cut.flac", &cut(&whole_flac(), 60));
    let file = File::open(&fragment.0).expect("opens");
    assert_eq!(
        audio_completeness(file.as_raw_fd()),
        Ok(Completeness::Incomplete)
    );
    assert!(matches!(audio_completeness(-1), Err(AudioFfiError::Io(_))));
}

#[test]
fn an_mp3_with_a_frame_of_other_channels_is_not_complete() {
    // Without the frame in question the file claims nothing, so it cannot be told.
    assert_eq!(of(support::mp3()), Completeness::Unknown);
    assert_eq!(
        of(mpeg::mp3_stereo_with_a_mono_frame(20)),
        Completeness::Incomplete
    );
}

#[test]
fn a_format_without_a_decoder_cannot_be_told() {
    assert_eq!(of(mpeg::mp2()), Completeness::Unknown);
}
