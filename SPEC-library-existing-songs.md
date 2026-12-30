# Delta spec: library — existing songs as a setting, and what app-shell needs

Status: approved by the owner on 2026-12-02, with SPEC-app-shell. Built and checked on the Pixel 6 (2026-12-02 and 2026-12-03; `tasks/todo.md`).

Changes the shipped module `library` (`SPEC-library.md`). Reason: the app-shell interview
(`docs/intent/app-shell.md`, 2026-12-02): the songs already on the phone are worked on too, after
the new ones, behind a setting that is on by default; and `app-shell` keeps an index of every song
that the job has to keep current.

What does not change: the scope rules, the trigger and periodic runs, the plug-state rule, writing,
the setup's requirements. SPEC-library already queues the existing songs once as the backlog
(origin `BACKLOG`, new songs first, "The existing library once, then only new songs"); that stays.

## What changes

1. **The setting "Also work on existing songs"** (`SharedPreferences`, on by default). Off: the run
   hands no song of origin `BACKLOG` to `pipeline`; those songs stay queued, untouched, and the run
   ends when no new song is left. On again: they are handed over behind the new songs, as today.
   Changing it takes effect at the next run; no re-scan.
2. **The index hears about rows** (for SPEC-app-shell, "The index"): `library` takes a second
   listener next to `SongSink`, called by every run after the queue update with the in-scope rows
   that were new or changed (stamp) and the URIs that are gone; unplugged runs call it too (reading
   tags for the index is cheap and needs no charger). It is called before songs go to `pipeline`,
   and its failure is logged, never stops the run.
   ```kotlin
   fun interface RowListener { suspend fun rowsChanged(changed: List<Song>, gone: List<Uri>) }
   ```
3. **The first scan from the app:** `MediaIndex.refresh` can be called by `app-shell` while the app
   is open (the setup's last step), with the same rules as in the job; a run that starts meanwhile
   waits for it (one refresh at a time, a lock in the process). A run that is already at work does the
   app's update between two songs (`SPEC-work-offline.md` 9).
4. **The check interval** is set on `app-shell`'s settings screen; the debug screen's control goes.
   The values and the re-scheduling stay as in SPEC-library.

## Testing Strategy

- JVM tests (Robolectric): with the setting off, a run with new and backlog songs hands over only
  the new ones and ends; on again, the backlog follows; the default is on; the listener gets new,
  changed and gone rows, also unplugged, and a throwing listener does not stop the run; two
  refreshes at once run one after the other.
- Coverage: Kotlin lines ≥ 85 % (95 % when this was built; ADR 0010, 0011).

## Success Criteria

1. The tests above pass; `scripts/check.sh task` green.
2. On the emulator: with the setting off, a forced run works only on a new song; switched on, the
   next run takes an existing one.

## Boundaries

Unchanged from SPEC-library.
