//! The version is `<major>.<minor>` and the same everywhere it appears (CONSTRAINTS.md, "Version",
//! ADR 0014).

use std::fs;
use std::path::Path;

fn gradle_version() -> String {
    let path = Path::new(env!("CARGO_MANIFEST_DIR")).join("../gradle.properties");
    let text = fs::read_to_string(&path).expect("gradle.properties is readable");
    text.lines()
        .find_map(|l| l.strip_prefix("tiggidy.version="))
        .expect("gradle.properties has tiggidy.version")
        .trim()
        .to_owned()
}

#[test]
fn gradle_has_a_major_and_a_minor_number_without_leading_zeros() {
    let version = gradle_version();
    let parts: Vec<&str> = version.split('.').collect();
    assert_eq!(parts.len(), 2, "{version}");
    for part in parts {
        let number: u32 = part.parse().expect("a number");
        assert_eq!(number.to_string(), part, "{version}");
    }
}

#[test]
fn cargo_version_is_the_release_number_with_zero_patch() {
    let cargo = env!("CARGO_PKG_VERSION");
    assert_eq!(cargo, format!("{}.0", gradle_version()));
    assert_eq!(env!("CARGO_PKG_VERSION_PATCH"), "0");
    assert_eq!(env!("CARGO_PKG_VERSION_PRE"), "");
}

#[test]
fn core_version_matches_gradle() {
    assert_eq!(tiggidy_core::version(), gradle_version());
}
