#!/usr/bin/env bash
# Writes gradle/verification-metadata.xml anew: the SHA-256 of every file Gradle downloads for the
# checks, both APKs and the emulator's tests (CONSTRAINTS.md, "Checksums"). Run it after a change in
# gradle/libs.versions.toml, then read the diff: only what the update names may have changed. The
# sums are those of the files as they are downloaded now; a file that differs later stops the build.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
if [[ -z "${CI:-}" && ! -e /run/.containerenv ]] && command -v toolbox >/dev/null; then
  exec toolbox run -c tiggidy "$PWD/scripts/gradle_checksums.sh" "$@"
fi
source scripts/env.sh
source scripts/onnxruntime.sh
provide_onnxruntime

metadata=gradle/verification-metadata.xml
cat > "$metadata" <<'XML'
<?xml version="1.0" encoding="UTF-8"?>
<verification-metadata xmlns="https://schema.gradle.org/dependency-verification" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:schemaLocation="https://schema.gradle.org/dependency-verification https://schema.gradle.org/dependency-verification/dependency-verification-1.3.xsd">
   <configuration>
      <verify-metadata>true</verify-metadata>
      <verify-signatures>false</verify-signatures>
      <trusted-artifacts>
         <trust file=".*-javadoc[.]jar" regex="true"/>
         <trust file=".*-sources[.]jar" regex="true"/>
         <trust group="gradle" name="gradle"/>
      </trusted-artifacts>
   </configuration>
   <components/>
</verification-metadata>
XML

# One test is enough: it resolves what all of them need. The build cache is off, so that every task
# asks for its files.
write=(./gradlew --quiet --no-build-cache --write-verification-metadata sha256)
"${write[@]}" spotlessCheck :app:lintDebug :app:assembleDebug :app:assembleRelease \
  :app:runtimeLibraries :app:testDebugUnitTest --tests '*VersionTest' :app:koverXmlReportDebug
"${write[@]}" -Ptiggidy.emulator=only :app:assembleDebug :emulator-tests:assembleDebug

# aapt2 is a program for the system that builds: Gradle has seen only this one's.
python3 - "$metadata" <<'PY'
import hashlib
import re
import sys
import urllib.request

path = sys.argv[1]
text = open(path, encoding="utf-8").read()
component = re.search(
    r'<component group="com\.android\.tools\.build" name="aapt2" version="([^"]+)">.*?</component>', text, re.DOTALL
)
version = component[1]
artifacts = ""
for system in ("linux", "osx", "windows"):
    name = f"aapt2-{version}-{system}.jar"
    if name in component[0]:
        continue
    url = f"https://dl.google.com/android/maven2/com/android/tools/build/aapt2/{version}/{name}"
    with urllib.request.urlopen(url, timeout=60) as reply:
        digest = hashlib.sha256(reply.read()).hexdigest()
    artifacts += (
        f'         <artifact name="{name}">\n'
        f'            <sha256 value="{digest}" origin="scripts/gradle_checksums.sh"/>\n'
        "         </artifact>\n"
    )
whole = component[0].replace("      </component>", artifacts + "      </component>")
open(path, "w", encoding="utf-8").write(text.replace(component[0], whole))
PY
