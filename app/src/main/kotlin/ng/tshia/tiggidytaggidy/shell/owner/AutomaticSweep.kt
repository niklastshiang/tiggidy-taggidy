package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches

/** What one [AutomaticSweep] did: songs [written], and songs that [kept] their suggestions. */
data class SweepResult(val written: Int, val kept: Int)

/**
 * The automatic mode's own write of what waits (SPEC-suggestions 4 and 7, app-shell-76): the fills
 * and mends that are stored as suggestions (they came while the mode was manual, or between the
 * count of the question and the switch, or an "Accept all" run did not reach or could not write
 * them) are written at the start of a run of the job, from the stored values: no new lookup, no
 * second alignment. It is [AcceptSuggestions.accept] for every song with the plan of
 * [askAcceptAll], so every check of a write is there: the claim of the song, the stamp, the guard's
 * copy and check, one undo step (of the job's run, so "Take back the last run" takes it back), the
 * safety row, the noes, the memories and the index. A difference is never written.
 *
 * - **The mode is asked at the write itself** ([mode], again inside the write's claim through
 *   `allowed`): a switch to manual stops the sweep at that song. In the manual mode it does nothing
 *   at all.
 * - **Never beside "Accept all"**: while a run of it is unfinished ([acceptAllAtWork]) the sweep
 *   writes nothing; the songs wait for a later run.
 * - **A song that is [leftAlone]** (taken back by the owner, or failed) is not written.
 * - **A song that fails** keeps its suggestions and does not stop the sweep; each song is tried
 *   once per sweep, and a song held by another write is [SweepResult.kept] for the next run.
 * - **No loop**: the write moves the suggestions it took away and triggers no run; a sweep that
 *   finds nothing waiting does nothing.
 */
class AutomaticSweep(
    private val mode: () -> WriteMode,
    private val suggestions: Suggestions,
    private val accepting: AcceptSuggestions,
    /** The song of a URI; null when the queue does not know it (gone). */
    private val songOf: (Uri) -> Song?,
    /** The stamp the index holds; null when the song has no row (out of scope, gone). */
    private val stampOf: (Uri) -> FileStamp?,
    /** Whether the song is left alone at this stamp (failed, or taken back by the owner). */
    private val leftAlone: (Uri, FileStamp) -> Boolean,
    /** Whether a run of "Accept all" has begun and not ended. */
    private val acceptAllAtWork: () -> Boolean,
    /** Whether the app may write into the music files at all. */
    private val permitted: () -> Boolean,
    /** The cover switches: a cover row they do not want is not written (review fix F6). */
    private val switches: () -> CoverSwitches = { CoverSwitches(fill = true, improve = true) },
) {
    private fun mayWrite() = mode() == WriteMode.AUTOMATIC && !acceptAllAtWork()

    /**
     * Writes what waits, song by song, while [mayStartAnother] says the run may go on (the job's
     * charger, battery and work budget).
     */
    suspend fun sweep(mayStartAnother: () -> Boolean = { true }): SweepResult {
        if (!mayWrite() || !permitted()) return SweepResult(0, 0)
        var written = 0
        var kept = 0
        for (planned in askAcceptAll(suggestions, switches()).songs) {
            if (!mayStartAnother() || !mayWrite()) break
            val uri = planned.uri
            val song = songOf(uri) ?: continue
            val stamp = stampOf(uri) ?: continue
            if (leftAlone(uri, stamp)) continue
            val wanted = switches()
            val rows =
                suggestions
                    .of(uri, stamp)
                    .filter { it.kind != SuggestionKind.DIFFERS }
                    .filter { it.item != SuggestionItem.COVER || wanted.wants(it.kind) }
            if (rows.isEmpty()) continue
            val keys =
                rows.mapNotNull { row -> accepting.keyOf(row)?.let { row.item to it } }.toMap()
            val saw = Saw(keys, keys.keys, withoutDiffers = true)
            val result =
                try {
                    accepting.accept(song, stamp, saw, allowed = ::mayWrite)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "the write of $uri ended with an error: $e", e)
                    kept++
                    continue
                }
            when (result) {
                is Accepted.Written,
                is Accepted.LrcOnly -> written++
                // Somebody else took it, or nothing of it waits any more: nothing is kept.
                Accepted.NothingWaiting,
                Accepted.NothingTicked,
                Accepted.CardChanged -> Unit
                Accepted.Refused -> {
                    kept++
                    // A single refusal is the song's; without the general permission no song goes.
                    if (!permitted()) break
                }
                else -> kept++
            }
        }
        return SweepResult(written, kept)
    }

    private companion object {
        const val TAG = "TiggidySweep"
    }
}
