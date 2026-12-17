# Saved answers for identify and cover

Fetched on 2026-12-06 by `scripts/fetch_identify_fixtures.py`, as the services
answered then; `cases.json` names each case, its clues and the query asked. `404` means the
archive had no listing for that release. The cases with an album tag were fetched again on
2026-12-08, when the album became an optional clause of the search (cover-5), and
`blinding_lights_single` added.

## `fpcalc_probe.json`

`fpcalc` 1.5.1's fingerprint of a built song, for `tests/identify_fingerprint.rs`. The song is
`support::music_like(30, 44_100, 2)` as a FLAC (`support::flac_of`), 30 s of changing notes, no
recording of anyone. `flac_fnv1a64` is the FNV-1a hash of that file; when the builder changes,
`the_probe_is_the_file_fpcalc_was_given` fails and writes the new file to the temp folder
(`tiggidy-fpcalc-probe.flac`). Make the fingerprint again in the toolbox, where `fpcalc` is
(Fedora's `chromaprint-tools`): `fpcalc -raw -plain <file>` gives `raw`, `fpcalc -plain <file>`
`compressed`. Made on 2026-12-06.

## `acoustid_*.json`

AcoustID lookups, fetched on 2026-12-06 by `scripts/fetch_identify_fixtures.py --acoustid` with
the application key: for a MusicBrainz recording of the saved searches, its first AcoustID track
(`track/list_by_mbid`), looked up by its track id with `meta=recordings releasegroups releases
tracks`, the answer a fingerprint gets when AcoustID knows it (score 1.0). Stored without the
fields the app never reads (country, release events, counts, the tracks' titles and credits);
`acoustid_full_get_lucky.json` is one answer whole. Ghostbusters' track links four recordings of
226, 238, 245 and 246 s.

## `suggest_*.json`

MusicBrainz's answers to the one more search of SPEC-names 7 (`suggestion_query`), fetched on
2026-12-09 by `scripts/fetch_identify_fixtures.py --suggest`: a title with two letters the wrong
way round, a title and an artist swapped, and a name nobody has. `suggest_cases.json` names the
tags and the query of each; `tests/identify_suggest.rs` compares that query with the core's. Of
each answer the first five recordings are kept, stored like the searches above.

## `mb_search_differs_*.json`

MusicBrainz's answers for two free-licensed songs (Josh Woodward, CC BY), fetched on 2026-12-17 by
`scripts/fetch_identify_fixtures.py --differs`, for the album, year and track number that differ
(identify-17, SPEC-suggestions 3): "Gravity", whose album "Dirty Wings" has editions of 2007 and
2011, and "Let It In", which is on its album "Ashes" and on a sampler. `differs_cases.json` names
the clues and the query of each; `tests/identify_differs.rs` asks the rule with other tags over
the same answers. Stored like the searches above.
