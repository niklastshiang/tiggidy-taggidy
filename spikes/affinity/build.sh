#!/usr/bin/env bash
# Builds the probe's debug APK (arm64, signed with the debug key). Touches no phone.
# Enters the toolbox container `tiggidy` by itself (CLAUDE.md, *Toolchain*).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [[ ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$here/build.sh" "$@"
fi
cd "$here/../.."
source scripts/env.sh
target=aarch64-linux-android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/${target}36-clang"
(cd "$here/native" && cargo build --release --locked --target $target)
mkdir -p "$here/work/jniLibs/arm64-v8a"
cp "$here/native/target/$target/release/libaffinity_probe.so" "$here/work/jniLibs/arm64-v8a/"
./gradlew --quiet -p spikes/affinity :app:assembleDebug
echo "$here/app/build/outputs/apk/debug/app-debug.apk"
