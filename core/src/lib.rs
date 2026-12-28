//! The Rust core of Tiggidy Taggidy. The Android interface (Kotlin) calls it through `UniFFI`.

pub mod audio;
pub mod cover;
pub mod duplicates;
pub mod genre_mood;
pub mod identify;
pub mod loudness;
pub mod lyrics;
pub mod models;
pub mod pipeline;
pub mod quality;
pub mod tags;
pub mod tempo;

uniffi::setup_scaffolding!();

/// The release number of this build: an integer, the same as the app's `versionName`
/// (principle *Release numbering*). Cargo keeps it as the major part of the package version.
///
/// # Panics
///
/// Never in practice: Cargo only accepts a package version whose major part is a number.
#[uniffi::export]
#[must_use]
pub fn version() -> u32 {
    env!("CARGO_PKG_VERSION_MAJOR")
        .parse()
        .expect("Cargo's major version is a number")
}
