//! The core's mono mix and resampler, which it keeps private: the same source files, built here.

use tiggidy_core::audio::{AudioError, Pcm};

#[path = "../../../../core/src/audio/mix.rs"]
pub mod mix;
#[path = "../../../../core/src/audio/resample.rs"]
pub mod resample;
