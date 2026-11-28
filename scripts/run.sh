#!/usr/bin/env bash
# Runs the real program: builds the debug APK, installs it on the phone connected over USB
# (adb) and starts it. Enters the toolbox container `tiggidy` by itself (CLAUDE.md, *Toolchain*).
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
if [[ ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$PWD/scripts/run.sh" "$@"
fi
source scripts/env.sh
./gradlew --quiet :app:installDebug
adb shell am start -n ng.tshia.tiggidytaggidy/.MainActivity
