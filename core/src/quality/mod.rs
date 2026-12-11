//! The V1 part of `quality` (SPEC-quality): one traffic light per song from the file's facts
//! against fixed thresholds. Damage and upscaled transcodes are the later part.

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
    LowBitrate { kbps: u32 },
    LowSampleRate { hz: u32 },
    LowBitDepth { bits: u8 },
    Unknown { what: String },
}

/// The state of the later check for damage and upscaled transcodes.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum DeepCheck {
    NotChecked,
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

/// The traffic light for a song's file (SPEC-quality, rules): the worst of the rules that apply.
#[must_use]
pub fn quality_verdict(facts: &FileFacts) -> Verdict {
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
    Verdict {
        light,
        reasons,
        deep_check: DeepCheck::NotChecked,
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

    use super::{FileFacts, Verdict};

    /// The traffic light for a song's file.
    #[uniffi::export]
    #[must_use]
    pub fn quality_verdict(facts: &FileFacts) -> Verdict {
        super::quality_verdict(facts)
    }

    /// Whether a verdict meets the bar's quality item.
    #[uniffi::export]
    #[must_use]
    pub fn quality_met(verdict: &Verdict) -> bool {
        super::quality_met(verdict)
    }
}
