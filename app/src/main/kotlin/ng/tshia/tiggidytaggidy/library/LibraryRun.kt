package ng.tshia.tiggidytaggidy.library

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What one [LibraryRun] did. */
sealed interface RunOutcome {
    /** A permission is missing; nothing was touched. */
    data class PermissionMissing(val missing: List<Requirement>) : RunOutcome

    /** The queue was updated; the phone is not plugged in, so no song was handed over. */
    data object QueuedOnly : RunOutcome

    /** Songs were handed to the sink; [done] of them were finished. */
    data class HandedOver(val done: Int) : RunOutcome
}

/** One pass of the background job: fill the queue, and when plugged in, hand songs over. */
class LibraryRun(
    private val index: MediaIndex,
    private val queue: SongQueue,
    private val sink: SongSink,
    private val permissions: () -> PermissionState,
    private val pluggedIn: () -> Boolean,
) {
    /** Runs once; runs of all instances in the process never overlap. */
    suspend fun run(): RunOutcome = lock.withLock {
        val state = permissions()
        if (!state.complete) return RunOutcome.PermissionMissing(state.missing)
        index.refresh()
        if (!pluggedIn()) return RunOutcome.QueuedOnly
        var done = 0
        for (song in queue.next(BATCH)) {
            if (!sink.process(song)) break
            queue.markDone(song)
            done++
        }
        RunOutcome.HandedOver(done)
    }

    companion object {
        /** Songs taken from the queue per run. */
        const val BATCH = 50
        private val lock = Mutex()
    }
}
