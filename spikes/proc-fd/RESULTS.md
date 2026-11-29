# Spike tags-1: reopening `/proc/self/fd/<n>` behind the media FUSE layer

Run on 2026-11-29 on the owner's Pixel 6 (oriole), Android 17 (SDK 37), GrapheneOS build
2026111801, with the throwaway app in this folder. Test files: `Download/tiggidy-fd-1.mp3` and
`Music/TiggidyFd/tiggidy-fd-2.mp3`, 64 KiB each, created through the media index by adb. The app
held `READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION` and `MANAGE_MEDIA`.

## Answers (SPEC-tags, decision 1C)

| Question | Foreground (14:03) | Background job (14:05, app force-stopped before, job after 61 s) |
|---|---|---|
| (a) reopen a read-only media descriptor by `/proc/self/fd/<n>`, mode "r" | same 4096 bytes, both files | same 4096 bytes, both files |
| reopen "rw" on a read-only descriptor before any write request | `EACCES` (correctly refused) | `EACCES` |
| (b) after `createWriteRequest` (sent with `MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS`, no dialog), reopen the "rw" descriptor by path, mode "rw", read byte 0 and write it back | ok, both files (rw descriptor on try 2) | ok, both files (try 2 and 1) |
| (c) all of it from a background job | — | yes |
| (d) `readlink /proc/self/fd/<n>` | `/mnt/user/0/emulated/0/<relative path><name>` | the same |

Both files were byte-identical afterwards. A Kotlin `RandomAccessFile` on the path does the same
`open(2)` as Rust's `std::fs::OpenOptions`.

## What follows

Decision 1C holds: Rust reopens `/proc/self/fd/<n>` with `OpenOptions` (read, or read and
write once `library` holds the write grant); Kotlin keeps and closes the descriptor; the core
needs no `unsafe`. The write permission is checked on the reopen, so Rust can only write what
the app was granted.

Logs: `procfd.log` of each run, kept out of git (in the session's scratchpad). Clean-up: the app
uninstalled, the test files removed and the media index rescanned on 2026-11-29.

## How to repeat

See `README.md`.
