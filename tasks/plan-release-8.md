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

## For the owner, from this work (not decided)

1. app-shell-98: "Look for suggestions" is the owner's tap, but was classed as "by itself" (it runs the job's
   pipeline): without `MANAGE_MEDIA` it writes nothing and waits. Claude's choice.
2. app-shell-98: "Accept all" without `MANAGE_MEDIA` shows the system's dialog at the tap and then ends with "no write
   access" all the same. Should the tap send nothing there?
3. lyrics-16: "after three runs" is built as: three failing runs are counted, the fourth keeps the result. Or the third?
4. lyrics-16: a run is one lookup, and runs start at every download, so an LRCLIB outage over a few downloads can
   reach the bound within minutes; plain lyrics then go to the alignment although a later lookup might have found
   the synced record. Claude's proposal: count at most one failing run per day (the row has `last_day`).
5. lyrics-16: the count stays when the owner changes the title or the artist in the song view, although the next
   lookup asks with other names. Reset it there?
6. Opus: the five questions at the end of `spikes/opus-decoding/RESULTS.md` (wanted at all for 3 of about 1800 songs;
   a C build or pure Rust; cmake in the container; when; the owner's three files for a check).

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
- Opus decoding (Claude's proposal, not confirmed; the spike above).
- Lyrics beside lyrics in another language (found 2026-12-11; whether it is a bug is not decided).
- Publishing aligned lyrics back to LRCLIB (an open owner question of `SPEC-lyrics.md`).
- Kept from release 7's reviews: R8 and Qa in `tasks/plan-release-7.md`.
