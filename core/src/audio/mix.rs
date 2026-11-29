//! Channel conversion between the layouts a song comes in and the ones a model wants (SPEC-audio).

use super::Pcm;

/// Mixes every frame down to one channel by the average of its channels.
///
/// Takes the audio by value so nothing is copied: a mono input is returned as it is (same
/// buffer), and more channels are averaged in place, the mono frame written into the front of the
/// same buffer, which is then truncated. The rate is kept. An incomplete last frame (a sample
/// count that is not a multiple of the channel count) is dropped. An empty input gives an empty
/// mono result; so does `channels == 0`, which a decoder never produces.
#[must_use]
pub fn to_mono(mut pcm: Pcm) -> Pcm {
    match pcm.channels {
        0 => pcm.samples.clear(),
        1 => {}
        n => {
            let width = usize::from(n);
            let count = f32::from(n);
            let frames = pcm.samples.len() / width;
            for frame in 0..frames {
                // The write index never passes the start of the frame just read.
                let start = frame * width;
                pcm.samples[frame] = pcm.samples[start..start + width].iter().sum::<f32>() / count;
            }
            pcm.samples.truncate(frames);
        }
    }
    pcm.channels = 1;
    pcm
}

/// Brings the audio to two channels.
///
/// Takes the audio by value: stereo is returned as it is (same buffer, an incomplete last frame
/// cut off), mono is duplicated to left and right. More than two channels (a 5.1 file, say) are
/// first mixed to mono by [`to_mono`] and then duplicated, so such a file does not fail. An
/// incomplete last frame is dropped. An empty input gives an empty stereo result; so does
/// `channels == 0`, which a decoder never produces.
#[must_use]
pub fn to_stereo(mut pcm: Pcm) -> Pcm {
    if pcm.channels == 2 {
        let even = pcm.samples.len() / 2 * 2;
        pcm.samples.truncate(even);
        return pcm;
    }
    let mono = if pcm.channels == 0 {
        Pcm {
            samples: Vec::new(),
            ..pcm
        }
    } else {
        to_mono(pcm)
    };
    let samples = mono
        .samples
        .iter()
        .flat_map(|&sample| [sample, sample])
        .collect();
    Pcm {
        samples,
        rate: mono.rate,
        channels: 2,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn pcm(samples: &[f32], channels: u16) -> Pcm {
        Pcm {
            samples: samples.to_vec(),
            rate: 44_100,
            channels,
        }
    }

    #[test]
    fn stereo_to_mono_averages_each_frame() {
        let mono = to_mono(pcm(&[0.5, -0.5, 1.0, 0.0], 2));
        assert_eq!(mono, pcm(&[0.0, 0.5], 1));
    }

    #[test]
    fn three_channels_to_mono_average_all_three() {
        let mono = to_mono(pcm(&[0.3, 0.6, 0.9, -1.0, 0.0, 1.0], 3));
        assert_eq!(mono.channels, 1);
        assert_eq!(mono.samples.len(), 2);
        assert!((mono.samples[0] - 0.6).abs() < 1e-6);
        assert!(mono.samples[1].abs() < 1e-6);
    }

    #[test]
    fn mono_to_mono_is_unchanged() {
        let source = pcm(&[0.1, -0.2, 0.3], 1);
        assert_eq!(to_mono(source.clone()), source);
    }

    #[test]
    fn mono_to_stereo_duplicates_each_sample() {
        let stereo = to_stereo(pcm(&[0.1, -0.2], 1));
        assert_eq!(stereo, pcm(&[0.1, 0.1, -0.2, -0.2], 2));
    }

    #[test]
    fn stereo_to_stereo_is_unchanged() {
        let source = pcm(&[0.1, -0.2, 0.3, 0.4], 2);
        assert_eq!(to_stereo(source.clone()), source);
    }

    #[test]
    fn six_channels_to_stereo_mix_to_mono_then_duplicate() {
        let stereo = to_stereo(pcm(
            &[0.6, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0],
            6,
        ));
        assert_eq!(stereo.channels, 2);
        assert_eq!(stereo.rate, 44_100);
        assert_eq!(stereo.samples.len(), 4);
        assert!((stereo.samples[0] - 0.1).abs() < 1e-6);
        assert_eq!(stereo.samples[0], stereo.samples[1]);
        assert!((stereo.samples[2] - 1.0).abs() < 1e-6);
        assert_eq!(stereo.samples[2], stereo.samples[3]);
    }

    #[test]
    fn an_incomplete_last_frame_is_dropped() {
        assert_eq!(to_mono(pcm(&[0.5, -0.5, 1.0], 2)), pcm(&[0.0], 1));
        assert_eq!(to_stereo(pcm(&[0.5, -0.5, 1.0], 2)), pcm(&[0.5, -0.5], 2));
        assert_eq!(to_stereo(pcm(&[1.0, 2.0, 3.0, 4.0], 3)).samples, [2.0, 2.0]);
    }

    #[test]
    fn empty_input_keeps_the_rate_and_gets_the_target_channels() {
        let mut empty = pcm(&[], 6);
        empty.rate = 48_000;
        let mono = to_mono(empty.clone());
        assert_eq!(
            (mono.samples.len(), mono.rate, mono.channels),
            (0, 48_000, 1)
        );
        let stereo = to_stereo(empty);
        assert_eq!(
            (stereo.samples.len(), stereo.rate, stereo.channels),
            (0, 48_000, 2)
        );
    }

    #[test]
    fn zero_channels_give_empty_output_without_panicking() {
        let broken = pcm(&[0.1, 0.2], 0);
        assert_eq!(to_mono(broken.clone()), pcm(&[], 1));
        assert_eq!(to_stereo(broken), pcm(&[], 2));
    }

    #[test]
    fn mono_to_mono_and_stereo_to_stereo_reuse_the_buffer() {
        let mono = pcm(&[0.1, -0.2, 0.3], 1);
        let at = mono.samples.as_ptr();
        assert_eq!(to_mono(mono).samples.as_ptr(), at);
        let stereo = pcm(&[0.1, -0.2, 0.3, 0.4], 2);
        let at = stereo.samples.as_ptr();
        assert_eq!(to_stereo(stereo).samples.as_ptr(), at);
    }

    #[test]
    fn stereo_to_mono_averages_in_place() {
        let stereo = pcm(&[0.5, -0.5, 1.0, 0.0, 0.25, 0.75, 9.0], 2);
        let at = stereo.samples.as_ptr();
        let mono = to_mono(stereo);
        assert_eq!(mono.samples.as_ptr(), at);
        assert_eq!(mono, pcm(&[0.0, 0.5, 0.5], 1));
    }
}
