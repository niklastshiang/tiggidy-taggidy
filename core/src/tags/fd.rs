//! The song file behind a descriptor Kotlin owns (SPEC-tags decision 1): Kotlin keeps the
//! descriptor open during the call and closes it; the core works on its own duplicate
//! (`tiggidy_fd`, CONSTRAINTS.md exception E1), from the start of the file.

use std::fs::File;
use std::io::Seek;

use super::TagsError;

/// The core's own handle on the file behind descriptor number `fd`, rewound to the start. It reads,
/// and writes when `fd` allows writing; the descriptor itself stays the caller's.
///
/// # Errors
///
/// `TagsError::Io` for a negative number, a number that is not open, or a descriptor that cannot
/// seek (a pipe, say).
pub(crate) fn duplicate(fd: i32) -> Result<File, TagsError> {
    let io = |e: std::io::Error| TagsError::Io(e.to_string());
    let mut file = tiggidy_fd::duplicate(fd).map_err(io)?;
    file.rewind().map_err(io)?;
    Ok(file)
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
            let _ = std::fs::remove_file(&self.0);
        }
    }

    #[test]
    fn reads_from_the_start_wherever_the_caller_left_the_offset() {
        let temp = Temp::new("ro", b"hello fd");
        let mut original = File::open(&temp.0).expect("opens");
        let mut skipped = [0; 6];
        original.read_exact(&mut skipped).expect("moves the offset");
        let mut again = duplicate(original.as_raw_fd()).expect("duplicates");
        let mut text = String::new();
        again.read_to_string(&mut text).expect("reads");
        assert_eq!(text, "hello fd");
    }

    #[test]
    fn writes_through_a_read_write_descriptor() {
        let temp = Temp::new("rw", b"abc");
        let original = std::fs::OpenOptions::new()
            .read(true)
            .write(true)
            .open(&temp.0)
            .expect("opens");
        let mut again = duplicate(original.as_raw_fd()).expect("duplicates");
        again.write_all(b"xyz").expect("writes");
        drop(again);
        assert_eq!(std::fs::read(&temp.0).expect("reads"), b"xyz");
    }

    #[test]
    fn writing_through_a_read_only_descriptor_fails() {
        let temp = Temp::new("denied", b"abc");
        let original = File::open(&temp.0).expect("opens");
        let mut again = duplicate(original.as_raw_fd()).expect("duplicates");
        assert!(again.write_all(b"xyz").is_err());
    }

    #[test]
    fn a_negative_number_fails() {
        assert!(matches!(duplicate(-1), Err(TagsError::Io(_))));
    }

    #[test]
    fn a_descriptor_that_cannot_seek_fails() {
        let (reader, _writer) = std::io::pipe().expect("makes a pipe");
        assert!(matches!(
            duplicate(reader.as_raw_fd()),
            Err(TagsError::Io(_))
        ));
    }
}
