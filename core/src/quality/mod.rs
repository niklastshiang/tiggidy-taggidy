//! `quality` (SPEC-quality, SPEC-quality-check): one traffic light per song from the file's facts
//! against fixed thresholds, and from the check of its audio for damage and a spectrum that ends
//! too early for what the file claims.

pub mod check;
pub mod cutoff;

use crate::tags::{Codec, FileFacts};

/// How the song's file looks.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, uniffi::Enum)]
pub enum Light {
    Green,
    Yellow,
    Red,
}

/// Why a light is not green.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum Reason {
    LowBitrate {
        kbps: u32,
    },
    LowSampleRate {
        hz: u32,
    },
    LowBitDepth {
        bits: u8,
    },
    Unknown {
        what: String,
    },
    /// The spectrum ends at `hz`, as the spectrum of an MP3 at `like_kbps` kbit/s does.
    LowCutoff {
        hz: u32,
        like_kbps: u32,
    },
    /// `places` damaged packets that could not be decoded.
    Damaged {
        places: u32,
    },
    /// The file could not be decoded at all.
    Unreadable,
}

/// The state of the check of the audio for damage and a spectrum that ends too early.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum DeepCheck {
    NotChecked,
    /// The audio was listened to: where its spectrum ends (none when there is no estimate, or for
    /// a format whose edge is not measured), how many packets were damaged, and whether the file
    /// could not be decoded at all.
    Checked {
        cutoff_hz: Option<u32>,
        damaged: u32,
        unreadable: bool,
    },
}

/// The light, the reasons that lowered it, and the later check's state.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Verdict {
    pub light: Light,
    pub reasons: Vec<Reason>,
    pub deep_check: DeepCheck,
}

/// Bitrate thresholds of a lossy codec in kbit/s: green from `green`, yellow from `yellow`.
struct Bitrate {
    green: u32,
    yellow: u32,
}

/// The table of SPEC-quality (decision 1a).
const fn bitrate_thresholds(codec: Codec) -> Option<Bitrate> {
    match codec {
        Codec::Mp3 => Some(Bitrate {
            green: 220,
            yellow: 160,
        }),
        Codec::Aac | Codec::Vorbis => Some(Bitrate {
            green: 192,
            yellow: 128,
        }),
        Codec::Opus => Some(Bitrate {
            green: 128,
            yellow: 96,
        }),
        Codec::Flac | Codec::Alac | Codec::Other => None,
    }
}

/// Lossless files are green from this bit depth.
const LOSSLESS_MIN_BITS: u8 = 16;
/// No effect from this sample rate.
const FULL_RATE_HZ: u32 = 44_100;
/// At most yellow from this sample rate, red below.
const LOW_RATE_HZ: u32 = 32_000;

/// A spectrum that ends at or below this (Hz) is red: an MP3 at 128 kbit/s (decision 2).
const RED_CUTOFF_HZ: u32 = 17_250;
/// A spectrum that ends at or below this (Hz) is yellow: an MP3 at 192 kbit/s.
const YELLOW_CUTOFF_HZ: u32 = 19_000;
/// The MP3 bitrates the two cutoffs are typical of.
const RED_LIKE_KBPS: u32 = 128;
const YELLOW_LIKE_KBPS: u32 = 192;
/// A lossy file is held to its cutoff from these bitrates (kbit/s).
const MP3_CLAIM_KBPS: u32 = 256;
const AAC_CLAIM_KBPS: u32 = 192;
/// From this many damaged places the light is red, from one it is yellow (decision 3).
const RED_DAMAGE: u32 = 10;

/// A cutoff is an edge only when it lies below this share (percent) of the file's own upper limit,
/// half its sample rate: the estimate of a full-band file is about that limit (quality-6).
const EDGE_BELOW_PERCENT: u64 = 95;

/// Whether `hz` is an edge below the limit of a file sampled at `rate` (unknown: always).
fn is_an_edge(hz: u32, rate: Option<u32>) -> bool {
    // hz < 95 % of rate / 2, in whole numbers.
    rate.is_none_or(|rate| u64::from(hz) * 200 < u64::from(rate) * EDGE_BELOW_PERCENT)
}

/// Whether the file claims a quality its cutoff can disprove: lossless, or a high lossy bitrate.
fn claims_a_full_spectrum(facts: &FileFacts) -> bool {
    match (facts.codec, facts.audio_bitrate_kbps) {
        (Codec::Flac | Codec::Alac, _) => true,
        (Codec::Mp3, Some(kbps)) => kbps >= MP3_CLAIM_KBPS,
        (Codec::Aac, Some(kbps)) => kbps >= AAC_CLAIM_KBPS,
        _ => false,
    }
}

/// The lights and reasons of the check of the audio (SPEC-quality-check, rules 2 and 3).
fn deep_judgements(facts: &FileFacts, deep: DeepCheck) -> Vec<(Light, Reason)> {
    let DeepCheck::Checked {
        cutoff_hz,
        damaged,
        unreadable,
    } = deep
    else {
        return Vec::new();
    };
    let mut judged = Vec::new();
    if let Some(hz) = cutoff_hz
        .filter(|hz| claims_a_full_spectrum(facts) && is_an_edge(*hz, facts.sample_rate_hz))
    {
        if hz <= RED_CUTOFF_HZ {
            let like_kbps = RED_LIKE_KBPS;
            judged.push((Light::Red, Reason::LowCutoff { hz, like_kbps }));
        } else if hz <= YELLOW_CUTOFF_HZ {
            let like_kbps = YELLOW_LIKE_KBPS;
            judged.push((Light::Yellow, Reason::LowCutoff { hz, like_kbps }));
        }
    }
    if unreadable {
        judged.push((Light::Red, Reason::Unreadable));
    } else if damaged >= RED_DAMAGE {
        judged.push((Light::Red, Reason::Damaged { places: damaged }));
    } else if damaged > 0 {
        judged.push((Light::Yellow, Reason::Damaged { places: damaged }));
    }
    judged
}

/// The traffic light for a song's file (SPEC-quality, rules, and SPEC-quality-check, rule 3): the
/// worst of the rules that apply, with the reason of every rule that lowered it.
#[must_use]
pub fn quality_verdict(facts: &FileFacts, deep: DeepCheck) -> Verdict {
    let mut judged = Vec::new();
    match facts.codec {
        Codec::Flac | Codec::Alac => {
            if let Some(bits) = facts.bit_depth {
                judged.push(if bits >= LOSSLESS_MIN_BITS {
                    (Light::Green, None)
                } else {
                    (Light::Red, Some(Reason::LowBitDepth { bits }))
                });
            }
        }
        codec => {
            if let (Some(table), Some(kbps)) = (bitrate_thresholds(codec), facts.audio_bitrate_kbps)
            {
                judged.push(if kbps >= table.green {
                    (Light::Green, None)
                } else if kbps >= table.yellow {
                    (Light::Yellow, Some(Reason::LowBitrate { kbps }))
                } else {
                    (Light::Red, Some(Reason::LowBitrate { kbps }))
                });
            }
        }
    }
    if let Some(hz) = facts.sample_rate_hz {
        judged.push(if hz >= FULL_RATE_HZ {
            (Light::Green, None)
        } else if hz >= LOW_RATE_HZ {
            (Light::Yellow, Some(Reason::LowSampleRate { hz }))
        } else {
            (Light::Red, Some(Reason::LowSampleRate { hz }))
        });
    }

    let main_rule_applied = match facts.codec {
        Codec::Flac | Codec::Alac => facts.bit_depth.is_some(),
        Codec::Other => false,
        _ => facts.audio_bitrate_kbps.is_some(),
    };
    let mut reasons: Vec<Reason> = judged.iter().filter_map(|(_, r)| r.clone()).collect();
    let mut light = judged
        .iter()
        .map(|(light, _)| *light)
        .max()
        .unwrap_or(Light::Yellow);
    if !main_rule_applied {
        light = light.max(Light::Yellow);
        reasons.push(Reason::Unknown {
            what: unknown_fact(facts.codec).to_owned(),
        });
    }
    for (deep_light, reason) in deep_judgements(facts, deep) {
        light = light.max(deep_light);
        reasons.push(reason);
    }
    Verdict {
        light,
        reasons,
        deep_check: deep,
    }
}

/// What could not be judged when the codec's main rule had no fact.
const fn unknown_fact(codec: Codec) -> &'static str {
    match codec {
        Codec::Flac | Codec::Alac => "bit depth",
        Codec::Other => "codec",
        _ => "bitrate",
    }
}

/// Whether the light meets the bar's quality item (decision 2a): green or yellow.
#[must_use]
pub fn quality_met(verdict: &Verdict) -> bool {
    verdict.light != Light::Red
}

pub mod ffi {
    //! The functions Kotlin calls through `UniFFI`.

    use super::{DeepCheck, FileFacts, Verdict};

    /// The traffic light for a song's file and the check of its audio.
    #[uniffi::export]
    #[must_use]
    pub fn quality_verdict(facts: &FileFacts, deep: DeepCheck) -> Verdict {
        super::quality_verdict(facts, deep)
    }

    /// Whether a verdict meets the bar's quality item.
    #[uniffi::export]
    #[must_use]
    pub fn quality_met(verdict: &Verdict) -> bool {
        super::quality_met(verdict)
    }
}
