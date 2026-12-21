# Implementation Plan: release 8, the lyrics

Status: begun on 2026-12-21, the day release 7 went out. **No intent yet:** the owner decided the theme on 2026-12-17
("für Release 8 machen wir die Lyrics"); the interview (`interview-me`) comes first, its result goes to
`docs/intent/release-8.md`, then the specs and drawings, then the tasks of the theme. This file holds until then what
was built without the interview, because the owner had decided it before, and what the interview has to settle.

- **The branch `release-8`**, from main at 1bb18b2; the tag will be `v8`.

## Built before the interview (owner, 2026-12-21: "mach mit v8 weiter, so weit du kannst ohne mich")

Both were decided by the owner on 2026-12-19 and left for release 8. Each was built by a subagent, tests first, and
reviewed by a second one with a fresh context; no must-fix in either review. Neither was seen on a phone.

- [x] **app-shell-98** (commits b66fdf5, 4bdb46b; `SPEC-write-grants.md`, "R4"): a write request is sent without
      `MANAGE_MEDIA` only at the owner's own tap. One gate in `GrantTaker` (`atTheTap`, false by default); the job, the
      alignment loop and service, the indexer, "Look for suggestions" and the automatic sweep send nothing and their
      songs wait as in the no-window case; the song view's write, the lyrics clean-up, the undo and "Accept all" send.
      Tests: `GrantTakerTest`, `NoRequestWithoutManageMediaTest`, one in `AlignmentLoopTest` (the real loop) and one in
      `AcceptAllTest` (the real sweep), each seen red but two that hold behaviour the code already had (the author's
      report); the source-reading test is a tripwire for the wiring's flags only.
- [x] **lyrics-16** (commits 546e964, cd90513; `SPEC-lyrics-artist-fallback.md`, rule 9): after three runs in which a
      song's lookup ended "try later" only because a further LRCLIB request failed, the whole tag's result is kept
      (plain lyrics go to the alignment, nothing found becomes the remembered miss, instrumental is taken). The count
      is the column `pipeline.later_failures` (database version 18), under the file's stamp; a failure of the
      whole-tag request is never counted. Tests in `PipelineMemoryTest`, `PipelineTest`, `LrclibArtistFallbackTest`,
      `LyricsGuardKeepsWholeTest`, `QueueDatabaseUpgradeTest`; eight guards were not seen red (listed in the author's
      report: they hold behaviour that already held).
- [x] **Spike: Opus decoding** (commit e811790; `spikes/opus-decoding/RESULTS.md`; facts only, no product code): it can
      be done. libopus through `symphonia-adapter-libopus` is exact on the mono and stereo files and needs cmake;
      `opus-pure` is the best pure-Rust decoder tried (largest difference 4.7e-5); `opus-decoder`, the one SPEC-audio
      names, is not usable. Tried on 16 generated files only, no real music, no phone.

## The owner's answers of 2026-12-21, and what was built from them

Claude gave a recommendation for each of six open points of the work above; the owner answered "ja." to all of them.

- [x] **app-shell-99** (commit 801c060; `SPEC-write-grants.md`, "R4"; `SPEC-suggestions.md` 10 and 17): "Look for
      suggestions" is the owner's tap and may send the write request without `MANAGE_MEDIA`; "Accept all" sends none at
      its tap without the permission (no dialog after which nothing is written), and the run ends "no write access" as
      before. The diff was read by Claude, not by a second subagent (five files, two lines of product code changed).
- [x] **lyrics-17** (commit 9b196f9; `SPEC-lyrics-artist-fallback.md`, rule 9): at most one failing run is counted per
      day, the third counted day keeps the whole tag's result (before: the fourth run), and a new title or artist
      starts the count over (the owner's edit; an accepted name suggestion too, Claude's choice). A second column,
      `pipeline.later_day`, database version 19. Reviewed by a second subagent, no must-fix; the tests were seen red by
      mutations (the author's report lists four that were not).
- [x] **Opus is not built now** (commit 5d1799c, `SPEC-audio.md`): 3 of about 1800 songs, which get tags, cover and
      LRCLIB's lyrics today. If later: libopus through `symphonia-adapter-libopus` (needs cmake in the container and
      CI). `opus-decoder` is no longer named as the candidate.

Left open in `SPEC-lyrics-artist-fallback.md`, "Open questions": (c) a `trying` row with a count can stay after a kept
or declined lyrics suggestion; (d) an I/O error after the count was raised delays the keeping by a day.

## The app from its user's view (owner, 2026-12-21)

The owner asked for an analysis for this release: "ob aus Nutzersicht die Oberfläche und die Features gut
funktionieren, konsistent sind und was fehlen könnte oder so. und was logisch ist". A first round, by reading only
(code, both languages' strings, specs, some screenshots; nothing seen running), is `docs/user-view-release-8.md`:
findings on consistency, logic, what is missing, dead ends, what works well, and 14 steps to check on a phone.
Nothing in it is decided or built.

- [ ] The owner reads it and says which findings become work of release 8 (it belongs with the interview).
- [ ] The second round on a phone: the 14 steps of the document.

## What the interview has to settle (read from the files on 2026-12-21 by a subagent; nothing here is decided)

Facts the theme rests on:

- The app plays no audio and does not know another player's position (no player, no media session, no notification
  listener in the code or the manifest). Lyrics "running along" with the music would need one of them; the intent
  (`docs/intent/tiggidy-taggidy.md`, "progress as running lyrics") only names lines falling into place **while a song
  is aligned**, as an idea.
- Only line times exist. The alignment works over characters inside but keeps each line's start only; word times are
  out of scope in `SPEC-lyrics.md`, and nothing writes enhanced LRC.
- The song view's lyrics card: three lines folded, a time pill and the text, a timed and an untimed line look the
  same but for "—" in the pill (`shell/song/SongParts.kt`).
- Nothing was measured for "a text that is incomplete" since the owner's example of 2026-12-02 ("Trillionaire
  Club"); the length of the stretches without a line does not leave the core today.

Candidates, with who brought them:

- The synced lyrics in Material 3 Expressive style (owner, 2026-12-02); a drawing first.
- Noticing a text that is incomplete (owner, 2026-12-02); needs measuring on songs with known repeats before a rule.
- Asking LRCLIB again earlier after a remembered miss, or a "look again" by hand (owner, 2026-12-19); changes
  SPEC-pipeline decision 4.
- "x of y songs done" with a running bar (owner, 2026-12-21, "für nächstes Release"); near the draft `SPEC-status.md`.
- The rest of the suggestions, moved from release 7 (owner, 2026-12-18): the status card (`SPEC-status.md`) and the
  setup step for the bar (`SPEC-setup-bar.md`), both unconfirmed drafts. Open there: SPEC-status questions 3 (F3), 6,
  7 and 8; SPEC-setup-bar question 2 and the German lines. library-36 (the follow-ups F1, F2, F5; owner, "5. ja")
  waits for the spec's confirmation.
- ~~Opus decoding~~: not built now (owner, 2026-12-21, see above).
- Lyrics beside lyrics in another language (found 2026-12-11; whether it is a bug is not decided).
- Publishing aligned lyrics back to LRCLIB (an open owner question of `SPEC-lyrics.md`).
- Kept from release 7's reviews: R8 and Qa in `tasks/plan-release-7.md`.
