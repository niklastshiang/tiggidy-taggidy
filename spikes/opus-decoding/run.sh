#!/usr/bin/env bash
# run.sh: decodes work/*.opus with libopus (ffmpeg, on the host) as the reference and with each pure-Rust
# candidate, and compares. Run make-files.sh first. The bench builds in the toolbox container.
#   toolbox run -c tiggidy bash -c 'source scripts/env.sh; cargo build --release --manifest-path spikes/opus-decoding/bench/Cargo.toml'
#   spikes/opus-decoding/run.sh [ENGINES...]       (on the host: needs ffmpeg with libopus)
set -euo pipefail
cd "$(dirname "$0")"
engines=("$@")
[ ${#engines[@]} -gt 0 ] || engines=(opus-decoder opus-pure rusty-opus opuscule opus-rs)
bin=bench/target/release/opus-spike
for f in work/*.opus; do
  ref=${f%.opus}.ref.f32
  [ -f "$ref" ] || ffmpeg -hide_banner -loglevel error -y -request_sample_fmt flt -c:a libopus -i "$f" -f f32le -c:a pcm_f32le "$ref"
  echo "== $f  (reference: $(( $(stat -c %s "$ref") / 4 )) values)"
  for e in "${engines[@]}"; do
    timeout 300 "$bin" decode "$e" "$f" "$ref" || echo "$e $f: FAILED (exit $?)"
  done
done
