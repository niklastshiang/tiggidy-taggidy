# Spike: alignment models on the phone

Measured on 2026-11-28. This answers the timing half of the main question in
`docs/evaluation.md`. The accuracy half is a separate spike.

## Answer

**The phone carries the accurate chain.** A 4-minute song takes about 2.5 minutes on a cool
phone and about 3.5 minutes on a warm one, with vocal separation and alignment together. That
is under the 5 minutes the evaluation set as the limit for "phone".

Memory is the real constraint, not time: vocal separation needs 2.2 to 4.4 GB.

## Setup

- **Phone:** Pixel 9 Pro XL, Tensor G4, 16 GB memory, Android 17, on USB power, 63–67 % charge.
- **Models:** the 8-bit ONNX files from PotLyrics (`htdemucs.onnx`, 85 MB; `mms.onnx`, 356 MB),
  checksums verified against its manifest. Probe only: MMS is CC BY-NC 4.0.
- **Runtime:** ONNX Runtime 1.31.1 from the official Android package on Maven Central, loaded
  at run time by the Rust crate `ort` 2.0.0-rc.15.
- **Program:** `bench/`, a Rust binary built with cargo-ndk and NDK r30, run through
  `adb shell` from `/data/local/tmp/tiggidy`.
- **Input:** noise. The time of these networks does not depend on what the audio contains.
- **Projection to a song:** 41 windows of 7.8 s for separation (Demucs' default overlap of
  25 %), 24 pieces of 10 s for alignment.

Not timed: decoding the file, the spectrogram before and after separation, resampling to
16 kHz, and the alignment search itself. All are small next to the two networks *(estimate)*.

## Results

### Vocal separation (htdemucs), per 7.8 s window

| Setting | Seconds per window | 4-minute song | Peak memory |
|---|---|---|---|
| CPU, 4 threads | 2.6–2.7 | about 110 s | 4.4 GB |
| CPU, 4 threads, lean memory | 3.8 | about 160 s | 2.2 GB |
| CPU, 8 threads | 4.5–4.9 | about 195 s | 4.4 GB |
| CPU, 2 threads | 4.5–5.0 | about 190 s | 4.4 GB |
| XNNPACK, 4 threads | 4.0–4.1 | about 170 s | 6.1 GB |
| NNAPI | 39–41 | about 27 min | 3.2 GB |

"Lean memory" switches off ONNX Runtime's memory arena and memory pattern. Between windows
the process then holds only 0.2 GB.

### Alignment (MMS), per 10 s piece

| Setting | Seconds per piece | 4-minute song | Peak memory |
|---|---|---|---|
| CPU, 4 threads | 1.3 | about 31 s | 0.8 GB |
| CPU, 4 threads, lean memory | 1.9–2.0 | about 46 s | 0.6 GB |
| CPU, 8 threads | 2.9–3.2 | about 70 s | 0.8 GB |
| XNNPACK, 4 threads | 1.3 | about 30 s | 0.8 GB |
| NNAPI | 1.5 | about 37 s | 0.8 GB |
| CPU, 4 threads, 30 s pieces | 5.3–5.6 | about 42 s | 1.6 GB |

### A whole song in one go, on a warm phone

Battery at 33 °C before the run, after about ten minutes of earlier measurements.

- Separation, 41 windows in a row: 2.8 s per window at first, 3.0 s at window 20, 4.1 s at
  window 30, 5.0 s at window 40.
- Alignment, 24 pieces directly afterwards: 1.9 s per piece.
- **Both together, with loading: 203 s.**
- Battery afterwards at 35 °C, skin temperature 39 °C, thermal status 1 (light).

### The same models on the PC, for comparison

Ryzen AI 5 340, Python with ONNX Runtime 1.32.0, 8 threads: separation about 75 s, alignment
about 20 s per song. The phone is slower by a factor of about 1.5 while cool.

## What follows

1. **Plain CPU with 4 threads is the best setting.** Eight threads are slower, because the
   phone's four small cores hold the others back. The accelerators bring nothing: XNNPACK is
   slower for separation, and NNAPI is unusable for it.
2. **Heat matters for several songs in a row.** The phone slows down by almost half within
   one song once it is warm. A queue of new songs should pause between songs. This fits the
   plan to work while charging.
3. **Memory decides which phones can run it.** 4.4 GB for separation is too much for a phone
   with 8 GB. The lean setting halves it for 45 % more time. Android 17's memory limits for
   apps were not tested: a program started through `adb shell` is not an app. Measure again
   inside a real app.
4. **Separation is three quarters of the time and nearly all of the memory.** If the accuracy
   spike shows that alignment works well enough without it, a song takes about half a minute
   and under 1 GB.
5. **Rust works for this.** The `ort` crate drives the official Android library without
   changes; the binary is 0.9 MB plus 34 MB for ONNX Runtime.

## Limits of this measurement

- One phone, and a flagship. A mid-range phone was not measured.
- Synthetic input, and a projection from windows to songs, not a full pipeline.
- Not run as an app, so without Android's limits on memory and background work.
- A lighter separation model was not tried.

## How to repeat it

```sh
toolbox run -c tiggidy bash -c 'export PATH=$HOME/.cargo/bin:$PATH \
  ANDROID_NDK_HOME=$HOME/Android/ndk/30.0.16248370; \
  cd bench && cargo ndk -t arm64-v8a build --release'
# push bench, libonnxruntime.so and both models to /data/local/tmp/tiggidy, then:
adb shell /data/local/tmp/tiggidy/bench /data/local/tmp/tiggidy/libonnxruntime.so \
  /data/local/tmp/tiggidy demucs 4 cpu 10
```

Arguments: library, model folder, `demucs` or `mms`, threads, `cpu`, `cpu-lean`, `xnnpack` or
`nnapi`, number of runs, and for `mms` the piece length in seconds.
