#!/usr/bin/env bash
# android-sizes.sh: builds the bench for the Android targets with one engine at a time and prints the
# stripped binary's size (a baseline with no engine: Symphonia's Ogg demuxer only). Run in the toolbox
# container after: source scripts/env.sh. The libopus build needs cmake, which the container lacks: a
# virtualenv with the PyPI "cmake" wheel in work/venv (python3 -m venv work/venv; work/venv/bin/pip install cmake)
# is put in front of PATH. Usage: android-sizes.sh [ENGINE...]
set -euo pipefail
cd "$(dirname "$0")"
PATH=$PWD/work/venv/bin:$PATH
cd bench
engines=("$@")
[ ${#engines[@]} -gt 0 ] || engines=(none libopus opus-decoder opus-pure rusty-opus opuscule opus-rs)
bin=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$bin/aarch64-linux-android36-clang
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER=$bin/armv7a-linux-androideabi36-clang
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER=$bin/x86_64-linux-android36-clang
for target in aarch64-linux-android armv7-linux-androideabi x86_64-linux-android; do
  for engine in "${engines[@]}"; do
    if [ "$engine" = none ]; then feat=""; else feat="--features $engine"; fi
    cargo build --release --no-default-features $feat --target "$target" 2>&1 | grep -E "^error" -A6 || true
    echo "$target $engine $(stat -c %s "target/$target/release/opus-spike")"
  done
done
