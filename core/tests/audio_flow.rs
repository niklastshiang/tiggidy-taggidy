//! Audio as it comes, mixed to one channel and brought to a rate (SPEC-audio, *Resampling*, "As a
//! flow"): the same samples as the whole song gives at once.

mod support;

use tiggidy_core::audio::flow::Flow;
use tiggidy_core::audio::{Pcm, resample, to_mono};

/// Something like music, as the decoder gives it.
fn music(seconds: usize, rate: u32, channels: u16) -> Pcm {
    Pcm {
        samples: support::music_like(seconds, rate, channels)
            .into_iter()
            .map(|sample| f32::from(sample) / 32_768.0)
            .collect(),
        rate,
        channels,
    }
}

/// What a flow to 16 kHz gives for `pcm` when it comes in pieces of `piece` samples.
fn flowed(pcm: &Pcm, piece: usize) -> Vec<f32> {
    let mut flow = Flow::new(pcm.rate, pcm.channels, 16_000).expect("a flow");
    let mut out = Vec::new();
    for samples in pcm.samples.chunks(piece) {
        flow.hear(samples, &mut |given| out.extend_from_slice(given))
            .expect("hears");
    }
    flow.finish(&mut |given| out.extend_from_slice(given))
        .expect("ends");
    out
}

#[test]
fn a_song_in_pieces_gives_the_samples_the_whole_song_gives() {
    let pcm = music(3, 44_100, 2);
    let whole = resample(to_mono(pcm.clone()), 16_000)
        .expect("resamples")
        .samples;
    assert_eq!(whole.len(), 48_000);
    // Pieces smaller and larger than the resampler's own, each of whole frames.
    assert_eq!(flowed(&pcm, 2 * 1234), whole);
    assert_eq!(flowed(&pcm, 2 * 30_001), whole);
}

#[test]
fn a_song_shorter_than_one_piece_of_the_resampler_gives_the_same_too() {
    let mut pcm = music(1, 48_000, 1);
    pcm.samples.truncate(1000);
    let whole = resample(pcm.clone(), 16_000).expect("resamples").samples;
    assert_eq!(whole.len(), 333);
    assert_eq!(flowed(&pcm, 300), whole);
}

#[test]
fn audio_at_the_wanted_rate_is_only_mixed() {
    let pcm = music(1, 16_000, 2);
    assert_eq!(flowed(&pcm, 2 * 999), to_mono(pcm).samples);
}

#[test]
fn nothing_heard_gives_nothing() {
    let silence = Pcm {
        samples: Vec::new(),
        rate: 44_100,
        channels: 2,
    };
    assert_eq!(flowed(&silence, 2), [] as [f32; 0]);
}

#[test]
fn it_counts_the_frames_it_heard() {
    let pcm = music(1, 44_100, 2);
    let mut flow = Flow::new(44_100, 2, 16_000).expect("a flow");
    flow.hear(&pcm.samples, &mut |_| {}).expect("hears");
    assert_eq!(flow.frames(), 44_100);
}

#[test]
fn a_zero_rate_or_no_channel_is_an_error_not_a_panic() {
    assert!(Flow::new(0, 2, 16_000).is_err());
    assert!(Flow::new(44_100, 0, 16_000).is_err());
    assert!(Flow::new(44_100, 2, 0).is_err());
}
