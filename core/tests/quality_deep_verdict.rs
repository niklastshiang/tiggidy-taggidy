//! `quality_verdict` with the check of the audio (SPEC-quality-check, rules 2 and 3, decisions 2
//! and 3) at every boundary.

use tiggidy_core::quality::{DeepCheck, Light, Reason, quality_verdict};
use tiggidy_core::tags::{Codec, FileFacts};

fn facts(codec: Codec, kbps: Option<u32>, bits: Option<u8>) -> FileFacts {
    FileFacts {
        codec,
        audio_bitrate_kbps: kbps,
        sample_rate_hz: Some(44_100),
        bit_depth: bits,
        channels: Some(2),
    }
}

fn flac() -> FileFacts {
    facts(Codec::Flac, Some(900), Some(16))
}

const fn checked(cutoff_hz: Option<u32>, damaged: u32, unreadable: bool) -> DeepCheck {
    DeepCheck::Checked {
        cutoff_hz,
        damaged,
        unreadable,
    }
}

const fn cutoff(hz: u32) -> DeepCheck {
    checked(Some(hz), 0, false)
}

#[test]
fn the_cutoff_of_a_flac_at_every_boundary() {
    let table = [
        (17_250, Light::Red, Some(128)),
        (17_251, Light::Yellow, Some(192)),
        (19_000, Light::Yellow, Some(192)),
        (19_001, Light::Green, None),
        (22_050, Light::Green, None),
    ];
    for (hz, light, like_kbps) in table {
        let verdict = quality_verdict(&flac(), cutoff(hz));
        assert_eq!(verdict.light, light, "{hz} Hz");
        let want: Vec<Reason> = like_kbps
            .map(|like_kbps| Reason::LowCutoff { hz, like_kbps })
            .into_iter()
            .collect();
        assert_eq!(verdict.reasons, want, "{hz} Hz");
        assert_eq!(verdict.deep_check, cutoff(hz));
    }
}

#[test]
fn no_estimate_leaves_the_light_as_before() {
    let verdict = quality_verdict(&flac(), checked(None, 0, false));
    assert_eq!(verdict.light, Light::Green);
    assert_eq!(verdict.reasons, Vec::<Reason>::new());
}

#[test]
fn the_cutoff_counts_for_a_lossy_file_from_256_kbps_mp3_and_192_kbps_aac() {
    for (codec, claimed) in [(Codec::Mp3, 256), (Codec::Aac, 192)] {
        let at = |kbps| quality_verdict(&facts(codec, Some(kbps), None), cutoff(16_000));
        assert_eq!(at(claimed).light, Light::Red, "{codec:?} {claimed}");
        assert_eq!(
            at(claimed).reasons,
            vec![Reason::LowCutoff {
                hz: 16_000,
                like_kbps: 128
            }]
        );
        // Below, the metadata's light stands and the cutoff is not looked at.
        let below = at(claimed - 1);
        assert!(
            below
                .reasons
                .iter()
                .all(|r| !matches!(r, Reason::LowCutoff { .. })),
            "{codec:?} {}",
            claimed - 1
        );
    }
    // One kbit/s below the claim the cutoff is not looked at: the light is the bitrate's alone.
    assert_eq!(
        quality_verdict(&facts(Codec::Mp3, Some(255), None), cutoff(16_000)).light,
        Light::Green
    );
    assert_eq!(
        quality_verdict(&facts(Codec::Aac, Some(191), None), cutoff(16_000)).light,
        Light::Yellow
    );
}

#[test]
fn files_that_do_not_claim_much_are_not_judged_by_their_cutoff() {
    for facts in [
        facts(Codec::Vorbis, Some(320), None),
        facts(Codec::Opus, Some(320), None),
        facts(Codec::Other, Some(320), Some(16)),
        facts(Codec::Mp3, None, None),
    ] {
        let verdict = quality_verdict(&facts, cutoff(12_000));
        assert!(
            verdict
                .reasons
                .iter()
                .all(|r| !matches!(r, Reason::LowCutoff { .. })),
            "{:?}",
            facts.codec
        );
    }
}

#[test]
fn damage_at_every_boundary() {
    let table = [
        (0, Light::Green, None),
        (1, Light::Yellow, Some(Reason::Damaged { places: 1 })),
        (9, Light::Yellow, Some(Reason::Damaged { places: 9 })),
        (10, Light::Red, Some(Reason::Damaged { places: 10 })),
        (500, Light::Red, Some(Reason::Damaged { places: 500 })),
    ];
    for (damaged, light, reason) in table {
        let verdict = quality_verdict(&flac(), checked(None, damaged, false));
        assert_eq!(verdict.light, light, "{damaged}");
        assert_eq!(verdict.reasons, reason.into_iter().collect::<Vec<_>>());
    }
}

#[test]
fn an_unreadable_file_is_red() {
    let verdict = quality_verdict(&flac(), checked(None, 0, true));
    assert_eq!(verdict.light, Light::Red);
    assert_eq!(verdict.reasons, vec![Reason::Unreadable]);
    // Damage counted before it does not add a second line.
    let more = quality_verdict(&flac(), checked(None, 4, true));
    assert_eq!(more.reasons, vec![Reason::Unreadable]);
}

#[test]
fn the_worst_of_all_rules_and_every_lowering_rule_adds_its_reason() {
    // 15 bit (red), a cutoff at 18 kHz (yellow), 3 damaged places (yellow).
    let verdict = quality_verdict(
        &facts(Codec::Flac, Some(900), Some(15)),
        checked(Some(18_000), 3, false),
    );
    assert_eq!(verdict.light, Light::Red);
    assert_eq!(
        verdict.reasons,
        vec![
            Reason::LowBitDepth { bits: 15 },
            Reason::LowCutoff {
                hz: 18_000,
                like_kbps: 192
            },
            Reason::Damaged { places: 3 },
        ]
    );
    // Metadata yellow, deep red.
    let verdict = quality_verdict(
        &facts(Codec::Mp3, Some(300), None),
        checked(Some(16_000), 0, false),
    );
    assert_eq!(verdict.light, Light::Red);
    // Metadata red stays red when the check is clean.
    let verdict = quality_verdict(
        &facts(Codec::Flac, Some(900), Some(15)),
        checked(Some(22_000), 0, false),
    );
    assert_eq!(verdict.light, Light::Red);
}

#[test]
fn not_checked_is_what_it_was() {
    let verdict = quality_verdict(&flac(), DeepCheck::NotChecked);
    assert_eq!(verdict.light, Light::Green);
    assert_eq!(verdict.reasons, Vec::<Reason>::new());
    assert_eq!(verdict.deep_check, DeepCheck::NotChecked);
}

fn flac_at(rate: u32) -> FileFacts {
    FileFacts {
        sample_rate_hz: Some(rate),
        ..flac()
    }
}

fn low_cutoff(verdict: &tiggidy_core::quality::Verdict) -> bool {
    verdict
        .reasons
        .iter()
        .any(|reason| matches!(reason, Reason::LowCutoff { .. }))
}

#[test]
fn a_full_band_file_of_a_low_sample_rate_is_not_read_as_an_mp3_edge() {
    // The estimate of a full-band file is about its Nyquist frequency: 16 kHz at 32 kHz.
    for (rate, edge) in [(32_000, 16_000), (22_050, 11_025), (32_000, 15_200)] {
        let verdict = quality_verdict(&flac_at(rate), cutoff(edge));
        assert!(!low_cutoff(&verdict), "{rate} Hz, edge {edge}: {verdict:?}");
    }
}

#[test]
fn the_cutoff_is_judged_below_95_percent_of_the_nyquist_frequency() {
    // 95 % of 16,000 Hz is 15,200 Hz: below it is an edge, from it is the file's full band.
    assert_eq!(
        quality_verdict(&flac_at(32_000), cutoff(15_199)).light,
        Light::Red
    );
    assert!(!low_cutoff(&quality_verdict(
        &flac_at(32_000),
        cutoff(15_200)
    )));
}

#[test]
fn an_edge_at_16_khz_of_a_44_1_khz_file_is_still_red() {
    let verdict = quality_verdict(&flac_at(44_100), cutoff(16_000));
    assert_eq!(verdict.light, Light::Red);
    assert!(low_cutoff(&verdict));
}

#[test]
fn without_a_sample_rate_the_cutoff_is_judged_as_before() {
    let facts = FileFacts {
        sample_rate_hz: None,
        ..flac()
    };
    assert_eq!(quality_verdict(&facts, cutoff(16_000)).light, Light::Red);
}
