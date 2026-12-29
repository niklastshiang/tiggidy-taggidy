#!/usr/bin/env bash
# The probe's tests on the computer: the rule and the device code (cargo), then the app's binding
# (JUnit). Touches no phone. Enters the toolbox container `tiggidy` by itself.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
if [[ ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$here/test.sh" "$@"
fi
cd "$here/../.."
source scripts/env.sh
source scripts/onnxruntime.sh
provide_onnxruntime
(cd "$here/native" && cargo fmt --check && cargo clippy --all-targets --locked -- -D warnings && cargo test --locked && cargo build --locked)
# --rerun: the library JNA loads is not an input Gradle knows, so it would call the test up to date.
./gradlew -p spikes/affinity :app:testDebugUnitTest --rerun
