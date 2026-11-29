# Spike proc-fd: can a descriptor be reopened through /proc/self/fd on media files?

Question (SPEC-tags.md, decision 1C): the Rust core receives a descriptor number from Kotlin
(`ParcelFileDescriptor.fd`; Kotlin keeps the descriptor open) and reopens the same file by the path
`/proc/self/fd/<n>` with a normal `open(2)`. Does that work on Android 17 / GrapheneOS for files
behind the media FUSE layer, for reading and for writing, in the foreground and from a background job?
A Kotlin `RandomAccessFile("/proc/self/fd/$n", mode)` does the same `open(2)`, so the spike needs no Rust.

## Probe

`runProbe(context, where)` runs for every audio row of `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI`
whose display name starts with `tiggidy-fd-`. Every step catches its own exception and logs it.

1. READ: `openFileDescriptor(uri, "r")`; `Os.readlink("/proc/self/fd/<n>")`; the first 4096 bytes through
   `FileInputStream(pfd.fileDescriptor).channel.read(buf, 0)` and through
   `RandomAccessFile("/proc/self/fd/<n>", "r")`; "same bytes" or the difference, or the reopen's exception.
2. REOPEN-RW-ON-R: on a fresh "r" descriptor, `RandomAccessFile("/proc/self/fd/<n>", "rw")` (expected: refused).
3. WRITE: send `MediaStore.createWriteRequest` with the background-start option as the main app does
   (`MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS`), then `openFileDescriptor(uri, "rw")` once a second for
   up to 10 s; the try that opened it, or "refused". With the "rw" descriptor: readlink, then
   `RandomAccessFile("/proc/self/fd/<n>", "rw")`: read byte 0, seek 0, write it back, close.
4. Every descriptor is closed in `finally`.

Each line gets a timestamp and `[foreground]` or `[job]`, goes to `files/procfd.log` and to logcat (tag `ProcFd`).

## Steps

1. Build, from the repo root: `toolbox run -c tiggidy bash -c 'source scripts/env.sh && ./gradlew -p spikes/proc-fd :app:assembleDebug'`.
   Install `spikes/proc-fd/app/build/outputs/apk/debug/app-debug.apk`.
2. Grant (package `ng.tshia.tiggidytaggidy.spike.procfd`):
   ```sh
   PKG=ng.tshia.tiggidytaggidy.spike.procfd
   adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
   adb shell pm grant $PKG android.permission.ACCESS_MEDIA_LOCATION
   adb shell appops set --uid $PKG MANAGE_MEDIA allow
   ```
3. Create two test files, one in `Download/` and one in `Music/TiggidyFd/`. Both must be audio rows:
   ```sh
   adb shell content insert --uri content://media/external_primary/downloads \
     --bind _display_name:s:tiggidy-fd-1.mp3 --bind relative_path:s:Download/ --bind mime_type:s:audio/mpeg
   adb shell content insert --uri content://media/external_primary/audio/media \
     --bind _display_name:s:tiggidy-fd-2.mp3 --bind relative_path:s:Music/TiggidyFd/ --bind mime_type:s:audio/mpeg
   ```
   Find each id (`adb shell content query --uri content://media/external_primary/downloads --projection _id:_display_name`,
   likewise for `.../audio/media`) and fill it with some bytes (a real mp3 is fine):
   ```sh
   adb shell content write --uri content://media/external_primary/downloads/<id> < file.mp3
   adb shell content write --uri content://media/external_primary/audio/media/<id> < file.mp3
   ```
4. Open the app, press "Run now".
5. Press "Run in 30 s from a job", then press Home and wait about a minute.
6. Read the log: `adb exec-out run-as ng.tshia.tiggidytaggidy.spike.procfd cat files/procfd.log`.

Record the outcome in `RESULTS.md`.
