//! The project's one `unsafe` call (CONSTRAINTS.md, exception E1; SPEC-tags decision 1).
//!
//! Kotlin opens a song through Android's media store and hands the core the number of the
//! descriptor (`ParcelFileDescriptor.fd`), which it keeps open for the whole call and closes
//! afterwards. Stock Android refuses to reopen such a descriptor by `/proc/self/fd/<n>`, so the core
//! borrows the number for the call and takes its own duplicate, which it owns and closes.

use std::fs::File;
use std::io;
use std::os::fd::{BorrowedFd, RawFd};

/// A new descriptor for the file behind `fd` (`dup`, close-on-exec), owned by the returned
/// `File`. It shares the file offset and the access mode (read, or read and write) with `fd`.
///
/// The caller must keep `fd` open until this function returns; it stays the caller's.
///
/// # Errors
///
/// `InvalidInput` for a negative number; the error of `dup` otherwise (`EBADF` when `fd` is not
/// open, `EMFILE` when the process has no descriptor left).
pub fn duplicate(fd: RawFd) -> io::Result<File> {
    if fd < 0 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            format!("invalid file descriptor {fd}"),
        ));
    }
    // SAFETY: `fd` is not negative, and the caller keeps it open until this function returns
    // (Kotlin holds the `ParcelFileDescriptor` across the call, SPEC-tags). The borrow ends with
    // this function; only the duplicate, which `try_clone_to_owned` makes, leaves it.
    let borrowed = unsafe { BorrowedFd::borrow_raw(fd) };
    Ok(File::from(borrowed.try_clone_to_owned()?))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Read, Seek, SeekFrom, Write};
    use std::os::fd::AsRawFd;
    use std::path::PathBuf;

    /// A unique temp file with `content`, removed on drop.
    struct Temp(PathBuf);

    impl Temp {
        fn new(name: &str, content: &[u8]) -> Self {
            let path = std::env::temp_dir()
                .join(format!("tiggidy-fd-crate-{}-{name}", std::process::id()));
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
    fn the_duplicate_reads_the_same_file_through_a_new_descriptor() {
        let temp = Temp::new("read", b"hello fd");
        let original = File::open(&temp.0).expect("opens");
        let mut copy = duplicate(original.as_raw_fd()).expect("duplicates");
        assert_ne!(copy.as_raw_fd(), original.as_raw_fd());
        let mut text = String::new();
        copy.read_to_string(&mut text).expect("reads");
        assert_eq!(text, "hello fd");
    }

    #[test]
    fn the_original_stays_open_after_the_duplicate_is_closed() {
        let temp = Temp::new("stays", b"abcdef");
        let mut original = File::open(&temp.0).expect("opens");
        let mut copy = duplicate(original.as_raw_fd()).expect("duplicates");
        let mut head = [0; 3];
        copy.read_exact(&mut head).expect("reads");
        drop(copy);
        // The offset is shared: the original goes on where the duplicate stopped.
        let mut rest = String::new();
        original
            .read_to_string(&mut rest)
            .expect("reads after the close");
        assert_eq!((&head, rest.as_str()), (b"abc", "def"));
    }

    #[test]
    fn a_read_write_descriptor_gives_a_writable_duplicate() {
        let temp = Temp::new("rw", b"abc");
        let original = std::fs::OpenOptions::new()
            .read(true)
            .write(true)
            .open(&temp.0)
            .expect("opens");
        let mut copy = duplicate(original.as_raw_fd()).expect("duplicates");
        copy.seek(SeekFrom::Start(0)).expect("seeks");
        copy.write_all(b"xyz").expect("writes");
        drop(copy);
        assert_eq!(std::fs::read(&temp.0).expect("reads"), b"xyz");
    }

    #[test]
    fn a_read_only_descriptor_gives_a_read_only_duplicate() {
        let temp = Temp::new("ro", b"abc");
        let original = File::open(&temp.0).expect("opens");
        let mut copy = duplicate(original.as_raw_fd()).expect("duplicates");
        assert!(copy.write_all(b"xyz").is_err());
        assert_eq!(std::fs::read(&temp.0).expect("reads"), b"abc");
    }

    #[test]
    fn a_negative_number_fails_without_touching_any_descriptor() {
        let error = duplicate(-1).expect_err("refused");
        assert_eq!(error.kind(), io::ErrorKind::InvalidInput);
    }

    #[test]
    fn descriptor_zero_is_a_number_like_any_other() {
        // Whether the test process has a standard input open or not, zero is not "negative".
        if let Err(error) = duplicate(0) {
            assert_ne!(error.kind(), io::ErrorKind::InvalidInput);
        }
    }
}
