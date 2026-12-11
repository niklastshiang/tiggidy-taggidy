//! `quality_verdict` at every boundary of SPEC-quality's table (decision 1a).

use tiggidy_core::quality::{DeepCheck, Light, Reason, Verdict, quality_met, quality_verdict};
use tiggidy_core::tags::{Codec, FileFacts};

fn facts(codec: Codec, kbps: Option<u32>, hz: Option<u32>, bits: Option<u8>) -> FileFacts {
    FileFacts {
        codec,
        audio_bitrate_kbps: kbps,
        sample_rate_hz: hz,
        bit_depth: bits,
        channels: Some(2),
    }
}

fn light(codec: Codec, kbps: u32) -> Light {
    quality_verdict(
        &facts(codec, Some(kbps), Some(44_100), None),
        DeepCheck::NotChecked,
    )
    .light
}

#[test]
fn lossy_bitrates_at_every_boundary() {
    let table = [
        (Codec::Mp3, 220, 160),
        (Codec::Aac, 192, 128),
        (Codec::Vorbis, 192, 128),
        (Codec::Opus, 128, 96),
    ];
    for (codec, green, yellow) in table {
        assert_eq!(light(codec, green), Light::Green, "{codec:?}");
        assert_eq!(light(codec, green - 1), Light::Yellow, "{codec:?}");
        assert_eq!(light(codec, yellow), Light::Yellow, "{codec:?}");
        assert_eq!(light(codec, yellow - 1), Light::Red, "{codec:?}");
    }
}

#[test]
fn a_low_bitrate_says_so() {
    let verdict = quality_verdict(
        &facts(Codec::Mp3, Some(128), Some(44_100), None),
        DeepCheck::NotChecked,
    );
    assert_eq!(
        verdict,
        Verdict {
            light: Light::Red,
            reasons: vec![Reason::LowBitrate { kbps: 128 }],
            deep_check: DeepCheck::NotChecked,
        }
    );
}

#[test]
fn lossless_by_bit_depth() {
    for codec in [Codec::Flac, Codec::Alac] {
        let at = |bits| {
            quality_verdict(
                &facts(codec, Some(900), Some(44_100), Some(bits)),
                DeepCheck::NotChecked,
            )
        };
        assert_eq!(at(16).light, Light::Green, "{codec:?}");
        assert_eq!(at(24).light, Light::Green, "{codec:?}");
        let low = at(15);
        assert_eq!(low.light, Light::Red, "{codec:?}");
        assert_eq!(low.reasons, vec![Reason::LowBitDepth { bits: 15 }]);
    }
}

#[test]
fn sample_rate_at_every_boundary() {
    let at = |hz| {
        quality_verdict(
            &facts(Codec::Mp3, Some(320), Some(hz), None),
            DeepCheck::NotChecked,
        )
    };
    assert_eq!(at(48_000).light, Light::Green);
    assert_eq!(at(44_100).light, Light::Green);
    assert_eq!(at(44_099).light, Light::Yellow);
    assert_eq!(at(32_000).light, Light::Yellow);
    let low = at(31_999);
    assert_eq!(low.light, Light::Red);
    assert_eq!(low.reasons, vec![Reason::LowSampleRate { hz: 31_999 }]);
}

#[test]
fn the_worst_rule_wins_and_every_lowering_rule_gives_its_reason() {
    let verdict = quality_verdict(
        &facts(Codec::Opus, Some(100), Some(22_050), None),
        DeepCheck::NotChecked,
    );
    assert_eq!(verdict.light, Light::Red);
    assert_eq!(
        verdict.reasons,
        vec![
            Reason::LowBitrate { kbps: 100 },
            Reason::LowSampleRate { hz: 22_050 }
        ]
    );
}

#[test]
fn a_missing_main_fact_is_never_green() {
    let lossy = quality_verdict(
        &facts(Codec::Mp3, None, Some(44_100), None),
        DeepCheck::NotChecked,
    );
    assert_eq!(lossy.light, Light::Yellow);
    assert_eq!(
        lossy.reasons,
        vec![Reason::Unknown {
            what: "bitrate".into()
        }]
    );
    let lossless = quality_verdict(&facts(Codec::Flac, None, None, None), DeepCheck::NotChecked);
    assert_eq!(lossless.light, Light::Yellow);
    assert_eq!(
        lossless.reasons,
        vec![Reason::Unknown {
            what: "bit depth".into()
        }]
    );
    let other = quality_verdict(
        &facts(Codec::Other, Some(320), Some(44_100), Some(16)),
        DeepCheck::NotChecked,
    );
    assert_eq!(other.light, Light::Yellow);
    assert_eq!(
        other.reasons,
        vec![Reason::Unknown {
            what: "codec".into()
        }]
    );
    // A missing main fact does not hide a red sample rate.
    let red = quality_verdict(
        &facts(Codec::Aac, None, Some(16_000), None),
        DeepCheck::NotChecked,
    );
    assert_eq!(red.light, Light::Red);
}

#[test]
fn mono_is_not_judged() {
    let mut mono = facts(Codec::Mp3, Some(320), Some(44_100), None);
    mono.channels = Some(1);
    assert_eq!(
        quality_verdict(&mono, DeepCheck::NotChecked).light,
        Light::Green
    );
}

#[test]
fn green_and_yellow_meet_the_bar_red_does_not() {
    let met = |light| {
        quality_met(&Verdict {
            light,
            reasons: vec![],
            deep_check: DeepCheck::NotChecked,
        })
    };
    assert!(met(Light::Green));
    assert!(met(Light::Yellow));
    assert!(!met(Light::Red));
}

#[test]
fn a_lossless_file_is_judged_by_its_bit_depth_not_its_bitrate() {
    for codec in [Codec::Flac, Codec::Alac] {
        let by_depth = quality_verdict(
            &facts(codec, None, Some(44_100), Some(16)),
            DeepCheck::NotChecked,
        );
        assert_eq!(by_depth.light, Light::Green, "{codec:?}");
        assert!(by_depth.reasons.is_empty(), "{codec:?}");
        let by_rate = quality_verdict(
            &facts(codec, Some(900), Some(44_100), None),
            DeepCheck::NotChecked,
        );
        assert_eq!(by_rate.light, Light::Yellow, "{codec:?}");
        assert_eq!(
            by_rate.reasons,
            vec![Reason::Unknown {
                what: "bit depth".into()
            }]
        );
    }
}

#[test]
fn the_functions_for_kotlin_agree_with_the_core() {
    use tiggidy_core::quality::ffi;
    let green = ffi::quality_verdict(
        &facts(Codec::Mp3, Some(320), Some(44_100), None),
        DeepCheck::NotChecked,
    );
    assert_eq!(green.light, Light::Green);
    assert!(ffi::quality_met(&green));
    let red = ffi::quality_verdict(
        &facts(Codec::Mp3, Some(64), Some(44_100), None),
        DeepCheck::NotChecked,
    );
    assert_eq!(red.light, Light::Red);
    assert!(!ffi::quality_met(&red));
}
