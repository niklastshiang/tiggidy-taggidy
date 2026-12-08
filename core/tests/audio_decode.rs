//! `decode_source` on generated files: what really decodes and what only fails the right way.

mod mpeg;
mod support;

use std::io::Cursor;

use tiggidy_core::audio::{AudioError, Pcm, Source, decode_source};

fn decode(bytes: Vec<u8>, hint: Option<&str>) -> Result<Source, AudioError> {
    decode_source(Cursor::new(bytes), hint)
}

/// The samples a 16-bit file holds, as the decoder returns them.
fn as_f32(samples: &[i16]) -> Vec<f32> {
    samples.iter().map(|&s| f32::from(s) / 32768.0).collect()
}

fn assert_flac_sine(channels: u16) {
    let (bytes, expected) = support::flac_sine(440.0, 0.5, 44_100, channels);
    let source = decode(bytes, Some("flac")).expect("decodes");
    assert_eq!(source.pcm.rate, 44_100);
    assert_eq!(source.pcm.channels, channels);
    assert_eq!(source.pcm.samples, as_f32(&expected));
    assert_eq!(source.skipped_packets, 0);
    assert_eq!(source.leading_offset_ms, 0);
}

#[test]
fn a_mono_flac_sine_decodes_bit_exact() {
    assert_flac_sine(1);
}

#[test]
fn a_stereo_flac_sine_decodes_bit_exact() {
    assert_flac_sine(2);
}

#[test]
fn a_flac_without_a_hint_decodes_too() {
    let (bytes, expected) = support::flac_sine(1000.0, 0.2, 48_000, 2);
    let source = decode(bytes, None).expect("decodes");
    assert_eq!(source.pcm.rate, 48_000);
    assert_eq!(source.pcm.samples, as_f32(&expected));
}

#[test]
fn a_frame_with_other_channels_than_the_stream_is_skipped_and_filled_with_silence() {
    // Frame 2 of a stereo stream is mono: its samples would shift every channel after it, so it
    // is replaced by stereo silence of its length, as a damaged frame is.
    let mono = 2;
    let bytes = support::flac_sine_stereo_with_a_mono_frame(440.0, 0.5, 44_100, mono);
    let (_, expected) = support::flac_sine(440.0, 0.5, 44_100, 2);
    let source = decode(bytes, Some("flac")).expect("decodes");
    assert_eq!(source.skipped_packets, 1);
    assert_eq!(source.pcm.samples.len(), expected.len());
    let span = mono * support::FLAC_BLOCK * 2..(mono + 1) * support::FLAC_BLOCK * 2;
    assert!(source.pcm.samples[span.clone()].iter().all(|&s| s == 0.0));
    let after = as_f32(&expected[span.end..]);
    assert_eq!(&source.pcm.samples[span.end..], after.as_slice());
}

#[test]
fn a_damaged_flac_frame_is_skipped_and_filled_with_silence() {
    let damaged = 2;
    let (bytes, expected) = support::flac_sine_damaged(440.0, 0.5, 44_100, 2, damaged);
    let source = decode(bytes, Some("flac")).expect("decodes");
    let mut want = as_f32(&expected);
    let span = damaged * support::FLAC_BLOCK * 2..(damaged + 1) * support::FLAC_BLOCK * 2;
    want[span].fill(0.0);
    assert_eq!(source.skipped_packets, 1);
    assert_eq!(source.pcm.samples.len(), want.len());
    assert_eq!(source.pcm.samples, want);
}

#[test]
fn the_holes_of_a_file_are_filled_with_at_most_sixty_seconds_of_silence_in_total() {
    // 8 kHz, mono: a frame of 4096 samples is 0.512 s. Every second frame is damaged, so every
    // one of them leaves a hole of one frame; 118 holes are 60.4 s, more than the sixty seconds.
    let damaged: Vec<usize> = (1..=118).map(|n| n * 2 - 1).collect();
    let (bytes, expected) = support::flac_sine_damaged_frames(440.0, 125.0, 8000, 1, &damaged);
    let source = decode(bytes, Some("flac")).expect("decodes");
    let missing = expected.len() - source.pcm.samples.len();
    assert!(missing > 0, "the last hole did not fit and was not filled");
    assert!(
        missing <= support::FLAC_BLOCK,
        "only the one hole that did not fit is missing: {missing}"
    );
}

#[test]
fn a_damaged_packet_is_filled_with_silence_only_as_far_as_a_hole_would_be() {
    // Review of release 4: the packet's length is what the file says, so a few bytes could ask for
    // gigabytes of silence.
    let whole = [(1024, true); 10];
    let samples = |damaged: &[(u32, bool)]| {
        let packets = [&whole[..], damaged, &whole].concat();
        let source = decode(support::m4a_of_packets(&packets), Some("m4a")).expect("decodes");
        let damaged = u32::try_from(damaged.len()).expect("few");
        assert_eq!(source.skipped_packets, damaged);
        source.pcm.samples.len()
    };
    let minute = 60 * 44_100;
    assert_eq!(samples(&[(1024, false)]), 21 * 1024);
    assert_eq!(samples(&[(minute, false)]), 20 * 1024 + 60 * 44_100);
    assert_eq!(samples(&[(minute + 1, false)]), 20 * 1024);
    // All of them together, not each.
    assert_eq!(
        samples(&[(minute - 1024, false), (1024, false), (1024, false)]),
        20 * 1024 + 60 * 44_100
    );
}

#[test]
fn silent_mp3_decodes() {
    let source = decode(support::mp3(), Some("mp3")).expect("decodes");
    assert_eq!(source.pcm.rate, 44_100);
    assert_eq!(source.pcm.channels, 2);
    assert!(source.pcm.samples.iter().all(|s| s.abs() < 1e-3));
    // The silent frames carry no Xing/LAME header, so there is no encoder delay or padding to
    // trim: all 39 frames of 1152 samples per channel come out.
    assert_eq!(source.pcm.samples.len(), 39 * 1152 * 2);
    assert_eq!(source.skipped_packets, 0);
    assert_eq!(source.leading_offset_ms, 0);
}

#[test]
fn an_mp3_frame_with_other_channels_is_skipped_and_filled_with_silence() {
    // Symphonia's decoder refuses such a frame by itself (0.6.1), before the core's own check.
    let source = decode(mpeg::mp3_stereo_with_a_mono_frame(20), Some("mp3")).expect("decodes");
    assert_eq!(source.pcm.channels, 2);
    assert_eq!(source.skipped_packets, 1);
    assert_eq!(source.pcm.samples.len(), 39 * 1152 * 2);
}

#[test]
fn a_format_without_a_decoder_is_unsupported_not_unreadable() {
    assert!(matches!(
        decode(mpeg::mp2(), None),
        Err(AudioError::Unsupported(_))
    ));
}

#[test]
fn silent_adts_aac_reports_its_priming() {
    let source = decode(support::aac(), Some("aac")).expect("decodes");
    assert_eq!(source.pcm.rate, 44_100);
    assert_eq!(source.pcm.channels, 1);
    // ADTS says nothing about the encoder delay, so the AAC-LC standard 2112 samples (47.9 ms).
    // AAC is not trimmed: all 44 frames of 1024 samples come out.
    assert_eq!(source.leading_offset_ms, 48);
    assert_eq!(source.pcm.samples.len(), 44 * 1024);
    assert!(source.pcm.samples.iter().all(|s| s.abs() < 1e-3));
    assert_eq!(source.skipped_packets, 0);
}

#[test]
fn an_mp4_without_audio_packets_is_empty() {
    // The track and its AAC decoder are fine, but the sample tables are empty: no packet at all.
    assert_eq!(
        decode(support::mp4(), Some("m4a")).unwrap_err(),
        AudioError::Empty
    );
}

#[test]
fn the_stub_ogg_vorbis_is_unreadable() {
    // The container opens, but the Vorbis decoder cannot be built from the stub setup header.
    assert!(matches!(
        decode(support::ogg_vorbis(), Some("ogg")),
        Err(AudioError::Unreadable(_))
    ));
}

#[test]
fn opus_is_unsupported() {
    assert_eq!(
        decode(support::opus(), Some("opus")).unwrap_err(),
        AudioError::Unsupported("Opus".to_owned())
    );
}

#[test]
fn random_bytes_are_unreadable() {
    let junk: Vec<u8> = (0..4000_u32).map(|i| (i * 7919 % 251) as u8).collect();
    assert!(matches!(decode(junk, None), Err(AudioError::Unreadable(_))));
}

#[test]
fn empty_input_is_unreadable() {
    assert!(matches!(
        decode(Vec::new(), None),
        Err(AudioError::Unreadable(_))
    ));
}

#[test]
fn pcm_is_comparable() {
    let pcm = Pcm {
        samples: vec![0.0],
        rate: 1,
        channels: 1,
    };
    assert_eq!(pcm.clone(), pcm);
}
