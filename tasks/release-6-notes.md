<!-- Draft of the GitHub release notes, for the owner to read before the tag.
Title (settled by the owner, 2026-12-15): Release v6: Your FLAC was an MP3 in disguise
The first paragraph is the proposal of 2026-12-11 and waits for the owner; Taaada announces the title and
this paragraph, nothing else. The figures under "Tried" are those of the debug builds; the release APK's
install is added before the tag. -->

At the charger, Tiggidy Taggidy now looks past the label: it reads each song's spectrum and decodes it, and a "lossless" file that was once an MP3, or a file with damaged places, turns the quality light yellow or red with one line that says why. Covers found by the swipe now stay with the song, across restarts.

### New

- **Fake quality and damage:** while the phone charges, the app checks each song's audio. A FLAC or a
  high-bitrate file whose spectrum ends where an MP3's would is shown yellow or red, with a line such as
  "The spectrum ends at 16.5 kHz, typical of an MP3 at 128 kbps."; places that cannot be decoded are
  counted. The app only tells you; no file is changed, deleted or re-encoded. The check takes about a third
  of a second a song.
- **The covers found stay:** what the cover swipe found is kept with the song, also after a restart. Opened
  again, the song shows them at once, and a cover the file had before comes last as "Earlier in the file".
  "Delete undo data" removes them too.
- **A new icon.**
- After "Take back change" the song says which change was taken back.

### Mended

- The tests no longer leave their files in the shared temp folder, and the checks keep one Gradle daemon.

### Tried

On a Pixel 6 (GrapheneOS, Android 17), with debug builds installed over the owner's data: a FLAC made from
an MP3 at 128 kbit/s turned red with its line, a real FLAC stayed green, a damaged AAC file of the library
turned red; a FLAC at 32 kHz was not called a fake; a FLAC at 192 kHz that does not say its length and an
MP3 of one hour without a length were checked in 0.4 and 1.1 seconds. The check took a median of 319 ms a
song over 34 songs. Covers found were there again after the app was stopped, and nothing was written into
the file. Unplugged at 9 % battery, "Synchronise now" started no song. On a PC, over 600 real files of the owner's
library and 500 fakes made from it: 97 to 99.7 % of the fakes turned yellow or red (the spike's measurement),
and 1.01 % of the real lossy files turned red (the app's own check).

### Known

- After the update every song is checked once at the charger. With a large collection that takes some
  nights; a song says "not checked yet" until then.
- About 1 % of real lossy files read red though they are not fakes; the line names the frequency, not the
  source.
- Opus, ALAC and WAV files cannot be checked; a Vorbis file is checked for damage only.
- Damage in the last quarter of a song is not counted.
- A song for which the app failed, or whose change you took back, is not checked.
- The covers kept for a file that another program changed take room until Retry or "Delete undo data".
- A heard genre the app cannot write (an MP3 with two ID3v2 tags) leaves the whole song alone until the
  file changes.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
releases 1 to 5 (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).

<!-- Not part of the notes. A draft of the question for F-Droid's forum (read 2026-12-15; not posted):

Title: Prebuilt onnxruntime-android (Maven Central) in a Rust/UniFFI app: acceptable for a new app?

Hello, I am preparing "Tiggidy Taggidy", an Android app (GPL-3.0-or-later, Kotlin and Compose, with a Rust
core bound through UniFFI) that tags downloaded songs on the device. Before I open a merge request, I would
like to know whether the following build passes review.

The Rust core uses the `ort` crate with the `load-dynamic` feature and loads `libonnxruntime.so` at run
time. That library comes from the official `com.microsoft.onnxruntime:onnxruntime-android` AAR on Maven
Central (MIT) through a normal Gradle dependency. No binary is committed. The Rust core itself is built
from source with rustup and the NDK. I know that Paper Loop 2 and LatentJam ship the same AAR, and that
FPInk and Ente Photos compile ONNX Runtime from source.

1. Is the Maven Central AAR acceptable under the Inclusion Policy ("trusted Maven repositories … Maven
   Central")? Or do you prefer a from-source build for new apps, and if so, from which pinned source?
2. The app downloads ONNX model files at run time, after the user's consent and checked by SHA-256 (CC
   BY-NC 4.0, CC BY-NC-SA 4.0, and one with an unclear licence). Would you expect `NonFreeAssets` and
   `NonFreeNet`?
3. Our release APK is signed by us. Is a reproducibility attempt with the NDK and Rust worth it for a first
   submission, or should we start with F-Droid's own signing?

Source: https://github.com/niklastshiang/tiggidy-taggidy . Thank you.
-->
