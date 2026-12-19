package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory

/**
 * The one count of songs that wait for the app to be opened (SPEC-write-grants, question K): what
 * the notification says, and what the status card will say. A song is counted once, whatever kinds
 * it is in. The kinds:
 *
 * 1. the queue state `WAITING_FOR_GRANT` (the job set it aside) and no grant now, in every mode;
 * 2. a song whose alignment, check or kept aligned result waits for a grant (the queue says DONE
 *    and `pipeline`'s memory holds its text or lines) and that has no grant now: only in the
 *    automatic mode, because the manual mode writes nothing by itself and needs no grant for it;
 * 3. a song whose repair waits (an open `writing` row of a write that did not end) and that has no
 *    grant now, in every mode: the repair needs the grant even in the manual mode.
 *
 * The grant is asked of the system each time ([hasGrant], never a request) for every kind, so a
 * song that has its grant by now is not counted (the pass will return it to the queue). A song the
 * media store no longer holds ([present]) is not counted in any kind.
 */
class SongsWaitingForTheApp(
    private val queue: SongQueue,
    private val memory: PipelineMemory,
    private val rows: SafetyRows,
    private val hasGrant: (List<Uri>) -> Set<Uri>,
    private val mode: () -> WriteMode,
    /** The URIs the media store still holds; null: it cannot tell, nothing is left out. */
    private val present: (List<Uri>) -> Set<Uri>? = { null },
) {
    /** How many songs wait for the app. */
    fun count(): Int = uris().size

    /** The songs that wait for the app (the set [count] counts). */
    fun uris(): Set<Uri> {
        // Every kind is asked for its grant, the queue state too: a taker may have taken the grants
        // and the app been left before the pass returned the songs to the queue (SPEC-write-grants,
        // "Review of the whole range", 2026-12-19). One check per candidate, off the main thread.
        val maybe = queue.waitingUris().toMutableSet()
        maybe += rows.writing().map { it.uri }
        if (mode() == WriteMode.AUTOMATIC) {
            maybe += memory.waiting().map { it.song.uri }
            maybe += memory.checks().map { it.song.uri }
            maybe += memory.aligned().map { it.song.uri }
        }
        if (maybe.isEmpty()) return emptySet()
        val waiting = maybe - hasGrant(maybe.toList())
        if (waiting.isEmpty()) return emptySet()
        // A song the media store no longer holds waits for nothing, whatever its rows say.
        val held = present(waiting.toList()) ?: return waiting
        return waiting.filter { it in held }.toSet()
    }
}
