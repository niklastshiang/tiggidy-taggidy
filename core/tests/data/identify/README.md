# Saved answers for identify and cover

Fetched on 2026-12-06 by `scripts/fetch_identify_fixtures.py`, as the services
answered then; `cases.json` names each case, its clues and the query asked. `404` means the
archive had no listing for that release.

## `fpcalc_probe.json`

`fpcalc` 1.5.1's fingerprint of a built song, for `tests/identify_fingerprint.rs`. The song is
`support::music_like(30, 44_100, 2)` as a FLAC (`support::flac_of`), 30 s of changing notes, no
recording of anyone. `flac_fnv1a64` is the FNV-1a hash of that file; when the builder changes,
`the_probe_is_the_file_fpcalc_was_given` fails and writes the new file to the temp folder
(`tiggidy-fpcalc-probe.flac`). Make the fingerprint again in the toolbox, where `fpcalc` is
(Fedora's `chromaprint-tools`): `fpcalc -raw -plain <file>` gives `raw`, `fpcalc -plain <file>`
`compressed`. Made on 2026-12-06.
