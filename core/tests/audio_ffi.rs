//! `probe_audio` called with real file descriptor numbers of generated files.

mod support;

use std::fs::File;
use std::os::fd::AsRawFd;
use std::path::PathBuf;

use tiggidy_core::audio::ffi::{AudioFfiError, probe_audio};

/// A unique temp file, removed on drop.
struct Temp(PathBuf);

impl Temp {
    fn new(name: &str, content: &[u8]) -> Self {
        let path =
            std::env::temp_dir().join(format!("tiggidy-audio-ffi-{}-{name}", std::process::id()));
        std::fs::write(&path, content).expect("writes the temp file");
        Self(path)
    }
}

impl Drop for Temp {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}

#[test]
fn a_flac_is_probed_through_its_descriptor() {
    let (bytes, _) = support::flac_sine(440.0, 2.0, 22_050, 1);
    let temp = Temp::new("sine.flac", &bytes);
    let file = File::open(&temp.0).expect("opens");
    let probe = probe_audio(file.as_raw_fd()).expect("probes");
    assert_eq!(probe.source_rate, 22_050);
    assert_eq!(probe.source_channels, 1);
    assert_eq!(probe.duration_ms, 2000);
    assert_eq!(probe.skipped_packets, 0);
    assert_eq!(probe.leading_offset_ms, 0);
    assert_eq!(probe.speech_samples, 32_000);
    assert!(probe.separation_samples.abs_diff(2 * 44_100 * 2) <= 2);
    assert!(probe.speech_ms < 60_000 && probe.separation_ms < 60_000);
}

#[test]
fn a_broken_file_is_unreadable() {
    let temp = Temp::new("junk.bin", b"not a song at all, just text");
    let file = File::open(&temp.0).expect("opens");
    assert!(matches!(
        probe_audio(file.as_raw_fd()),
        Err(AudioFfiError::Unreadable(_))
    ));
}

#[test]
fn a_bad_descriptor_is_an_io_error() {
    assert!(matches!(probe_audio(-1), Err(AudioFfiError::Io(_))));
}

#[test]
fn every_audio_error_has_a_variant() {
    use tiggidy_core::audio::AudioError;
    assert_eq!(
        AudioFfiError::from(AudioError::Unsupported("Opus".to_owned())),
        AudioFfiError::Unsupported("Opus".to_owned())
    );
    assert_eq!(
        AudioFfiError::from(AudioError::Unreadable("x".to_owned())),
        AudioFfiError::Unreadable("x".to_owned())
    );
    assert_eq!(AudioFfiError::from(AudioError::Empty), AudioFfiError::Empty);
    assert_eq!(
        AudioFfiError::Empty.to_string(),
        "no audio could be decoded"
    );
    assert!(AudioFfiError::Io("x".to_owned()).to_string().contains('x'));
    assert!(
        AudioFfiError::Unsupported("Opus".to_owned())
            .to_string()
            .contains("Opus")
    );
    assert!(
        AudioFfiError::Unreadable("bad".to_owned())
            .to_string()
            .contains("bad")
    );
}
