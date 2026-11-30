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

## Second run: the x86_64 emulator, stock Android 17 (2026-11-30)

Run on the Windows laptop's emulator (Google Play image, API 37, no GrapheneOS), same app and
grants (`READ_MEDIA_AUDIO`, `ACCESS_MEDIA_LOCATION`, `MANAGE_MEDIA`), foreground only. Files:
`Download/tiggidy-fd-1.mp3` pushed by adb (owner `com.android.shell`) and
`Music/TiggidyFd/tiggidy-fd-2.mp3` created and filled through the media index (owner NULL), both
`is_pending=0`.

| Step | Both files |
|---|---|
| `readlink /proc/self/fd/<n>` | `/storage/emulated/0/<relative path><name>` (the phone: `/mnt/user/0/emulated/0/…`) |
| read through the descriptor itself | 4096 bytes |
| reopen `/proc/self/fd/<n>`, "r" | **`EACCES`** |
| reopen "rw" on the "r" descriptor | `EACCES` |
| after the write request: "rw" descriptor on try 2; reopen "rw" | **`EACCES`** |

So decision 1C (Rust reopens the descriptor by path) holds on GrapheneOS but not on this stock
Android 17: there every `read_tags`, `write_synced_lyrics` and `align_lyrics` fails with
"Permission denied (os error 13)", which the first emulator check of `pipeline` ran into. The
descriptor Kotlin holds works. Options are in `tasks/todo.md` (pipeline, emulator checkpoint);
the owner decides.
