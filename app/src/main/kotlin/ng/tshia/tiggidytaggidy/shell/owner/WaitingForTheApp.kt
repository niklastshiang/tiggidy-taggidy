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
 *    grant now, in every mode: the repair needs the grant even in the manual mode;
 * 4. a stored suggestion that the automatic mode's sweep would write (it ended `Refused` for the
 *    missing grant, or has not been tried): in the automatic mode only, as kind 2;
 * 5. a text the owner pasted that waits for its times and whose song has no grant now, in every
 *    mode: the owner wants it written (SPEC-own-lyrics 5).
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
    /**
     * The songs whose stored suggestions the automatic mode's sweep would write (a kind it writes,
     * not a song that is left alone, at the stamp the index holds); asked in the automatic mode
     * only.
     */
    private val sweepable: () -> Collection<Uri> = { emptyList() },
    /** The songs whose pasted text waits for its times, whatever grant they have. */
    private val ownTexts: () -> Collection<Uri> = { emptyList() },
) {
    /**
     * The songs whose work only waits for a grant, whatever grant they have now: the memory's
     * texts, checks and kept results and the stored suggestions the sweep would write, and the
     * texts the owner pasted. Only these last ones in the manual mode: it writes nothing by itself,
     * so nothing else waits for a grant there and nothing else is started for it.
     */
    private fun runKinds(): Set<Uri> {
        val kinds = ownTexts().toMutableSet()
        if (mode() != WriteMode.AUTOMATIC) return kinds
        kinds += memory.waiting().map { it.song.uri }
        kinds += memory.checks().map { it.song.uri }
        kinds += memory.aligned().map { it.song.uri }
        kinds += sweepable()
        return kinds
    }

    /**
     * Of [runKinds], the songs without a grant now: what a pass that takes their grant starts a run
     * for (SPEC-write-grants, "R5 and R6").
     */
    fun runWaiting(): Set<Uri> {
        val kinds = runKinds()
        if (kinds.isEmpty()) return emptySet()
        return kinds - hasGrant(kinds.toList())
    }

    /** How many songs wait for the app. */
    fun count(): Int = uris().size

    /** The songs that wait for the app (the set [count] counts). */
    fun uris(): Set<Uri> {
        // Every kind is asked for its grant, the queue state too: a taker may have taken the grants
        // and the app been left before the pass returned the songs to the queue (SPEC-write-grants,
        // "Review of the whole range", 2026-12-19). One check per candidate, off the main thread.
        val maybe = queue.waitingUris().toMutableSet()
        maybe += rows.writing().map { it.uri }
        maybe += runKinds()
        if (maybe.isEmpty()) return emptySet()
        val waiting = maybe - hasGrant(maybe.toList())
        if (waiting.isEmpty()) return emptySet()
        // A song the media store no longer holds waits for nothing, whatever its rows say.
        val held = present(waiting.toList()) ?: return waiting
        return waiting.filter { it in held }.toSet()
    }
}
