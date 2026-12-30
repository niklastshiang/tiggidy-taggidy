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

/// The release number of this build, `<major>.<minor>`, the same as the app's `versionName`
/// (ADR 0014). Cargo keeps it as the first two parts of the package version.
#[uniffi::export]
#[must_use]
pub fn version() -> String {
    concat!(
        env!("CARGO_PKG_VERSION_MAJOR"),
        ".",
        env!("CARGO_PKG_VERSION_MINOR")
    )
    .to_owned()
}
