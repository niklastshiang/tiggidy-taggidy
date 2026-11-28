//! The version is an integer and the same everywhere it appears (CONSTRAINTS.md, "Version").

use std::fs;
use std::path::Path;

fn gradle_version() -> u32 {
    let path = Path::new(env!("CARGO_MANIFEST_DIR")).join("../gradle.properties");
    let text = fs::read_to_string(&path).expect("gradle.properties is readable");
    let line = text
        .lines()
        .find_map(|l| l.strip_prefix("tiggidy.version="))
        .expect("gradle.properties has tiggidy.version");
    line.trim().parse().expect("tiggidy.version is an integer")
}

#[test]
fn cargo_version_is_the_release_number_with_zero_minor_and_patch() {
    assert_eq!(env!("CARGO_PKG_VERSION_MINOR"), "0");
    assert_eq!(env!("CARGO_PKG_VERSION_PATCH"), "0");
    assert_eq!(env!("CARGO_PKG_VERSION_PRE"), "");
}

#[test]
fn core_version_matches_gradle() {
    assert_eq!(tiggidy_core::version(), gradle_version());
}
