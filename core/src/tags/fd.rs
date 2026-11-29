//! Reopening a file descriptor Kotlin owns (SPEC-tags decision 1C): Kotlin keeps the descriptor and
//! closes it, Rust opens its own handle on `/proc/self/fd/<n>`.

use std::fs::{File, OpenOptions};

use super::TagsError;

/// Opens a new handle on the file behind descriptor number `fd`, read-only or read and write.
///
/// The descriptor itself stays open and belongs to the caller.
///
/// # Errors
///
/// `TagsError::Io` for a negative number, a number that is not open, or a file the descriptor's
/// mode does not allow opening that way.
pub(crate) fn reopen(fd: i32, write: bool) -> Result<File, TagsError> {
    if fd < 0 {
        return Err(TagsError::Io(format!("invalid file descriptor {fd}")));
    }
    OpenOptions::new()
        .read(true)
        .write(write)
        .open(format!("/proc/self/fd/{fd}"))
        .map_err(|e| TagsError::Io(e.to_string()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Read, Write};
    use std::os::fd::AsRawFd;
    use std::path::PathBuf;

    /// A unique temp file with `content`, removed on drop.
    struct Temp(PathBuf);

    impl Temp {
        fn new(name: &str, content: &[u8]) -> Self {
            let path =
                std::env::temp_dir().join(format!("tiggidy-fd-{}-{name}", std::process::id()));
            std::fs::write(&path, content).expect("writes the temp file");
            Self(path)
        }
    }

    impl Drop for Temp {
        fn drop(&mut self) {
            let _ = std::fs::set_permissions(
                &self.0,
                std::os::unix::fs::PermissionsExt::from_mode(0o644),
            );
            let _ = std::fs::remove_file(&self.0);
        }
    }

    #[test]
    fn reopens_read_only_and_reads_the_same_bytes() {
        let temp = Temp::new("ro", b"hello fd");
        let original = File::open(&temp.0).expect("opens");
        let mut again = reopen(original.as_raw_fd(), false).expect("reopens");
        let mut text = String::new();
        again.read_to_string(&mut text).expect("reads");
        assert_eq!(text, "hello fd");
    }

    #[test]
    fn reopens_read_write_and_writes() {
        let temp = Temp::new("rw", b"abc");
        let original = OpenOptions::new()
            .read(true)
            .write(true)
            .open(&temp.0)
            .expect("opens");
        let mut again = reopen(original.as_raw_fd(), true).expect("reopens");
        again.write_all(b"xyz").expect("writes");
        drop(again);
        assert_eq!(std::fs::read(&temp.0).expect("reads"), b"xyz");
    }

    #[test]
    fn read_write_on_a_read_only_file_fails() {
        let temp = Temp::new("denied", b"abc");
        std::fs::set_permissions(&temp.0, std::os::unix::fs::PermissionsExt::from_mode(0o444))
            .expect("chmod");
        let original = File::open(&temp.0).expect("opens");
        // Running as root would ignore the mode bits; the descriptor is read-only either way.
        let result = reopen(original.as_raw_fd(), true);
        if !is_root() {
            assert!(matches!(result, Err(TagsError::Io(_))));
        }
    }

    fn is_root() -> bool {
        std::fs::read_to_string("/proc/self/status")
            .is_ok_and(|s| s.lines().any(|l| l.starts_with("Uid:\t0\t")))
    }

    #[test]
    fn a_negative_number_fails() {
        assert!(matches!(reopen(-1, false), Err(TagsError::Io(_))));
    }

    #[test]
    fn a_number_that_is_not_open_fails() {
        // A closed descriptor's number can be reused at once by a test running in parallel, so the
        // test uses a number far above any open-file limit instead.
        assert!(matches!(reopen(i32::MAX, false), Err(TagsError::Io(_))));
    }
}
