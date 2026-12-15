#!/usr/bin/env bash
# Provides the host's ONNX Runtime for the Rust tests (SPEC-models, ADR 0003). Sourced by
# scripts/check.sh; sets ORT_DYLIB_PATH to a libonnxruntime.so that `ort` (load-dynamic) loads.
#
# Source: the official `com.microsoft.onnxruntime:onnxruntime` 1.31.1 jar on Maven Central. Its
# `linux-x64` entry is the library of the same release as the Android AAR. (The GitHub release
# asset `onnxruntime-linux-x64-1.31.1.tgz` named in the plan answered 404 on 2026-11-29, as did the
# whole repository microsoft/onnxruntime, so Maven Central is the source.) Maven Central publishes
# a SHA-1 next to the jar (no SHA-256); it matched the pinned jar on 2026-11-29.
# No silent fallback: a failed download or hash stops the script. A download is tried again for
# about two minutes, on any error, HTTP 429 and 5xx included: Maven Central answered 429 four times
# within 7 seconds to `--retry 3` in CI (run 48860603969, 2026-12-11), and the next run passed.
ORT_VERSION=1.31.1
ORT_JAR_SHA256=854b4fae9b5202371eb8cd978d2e872eafb75664ef2db2f3c91f2b095b518b62
ORT_URL=https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime/$ORT_VERSION/onnxruntime-$ORT_VERSION.jar

provide_onnxruntime() {
  local cache="${TIGGIDY_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/tiggidy-taggidy}/onnxruntime/$ORT_VERSION"
  local lib="$cache/libonnxruntime.so"
  if [[ ! -f "$lib" ]]; then
    local tmp
    tmp=$(mktemp -d)
    echo "check.sh: downloading ONNX Runtime $ORT_VERSION for the host tests" >&2
    if ! curl -sSfL --retry 8 --retry-delay 15 --retry-all-errors --retry-max-time 150 -o "$tmp/ort.jar" "$ORT_URL"; then
      echo "check.sh: could not download $ORT_URL" >&2
      rm -rf "$tmp"
      return 1
    fi
    local got
    got=$(sha256sum "$tmp/ort.jar" | cut -d' ' -f1)
    if [[ "$got" != "$ORT_JAR_SHA256" ]]; then
      echo "check.sh: SHA-256 of the ONNX Runtime download is $got, expected $ORT_JAR_SHA256" >&2
      rm -rf "$tmp"
      return 1
    fi
    # The jar is a zip; python3 is needed by the checks anyway.
    if ! python3 -I - "$tmp/ort.jar" "$tmp/libonnxruntime.so" <<'PY'
import sys, zipfile
jar, out = sys.argv[1:3]
with zipfile.ZipFile(jar) as z, open(out, "wb") as f:
    f.write(z.read("ai/onnxruntime/native/linux-x64/libonnxruntime.so"))
PY
    then
      echo "check.sh: the ONNX Runtime jar has no linux-x64 library" >&2
      rm -rf "$tmp"
      return 1
    fi
    mkdir -p "$cache"
    mv "$tmp/libonnxruntime.so" "$lib"
    rm -rf "$tmp"
  fi
  export ORT_DYLIB_PATH="$lib"
}
