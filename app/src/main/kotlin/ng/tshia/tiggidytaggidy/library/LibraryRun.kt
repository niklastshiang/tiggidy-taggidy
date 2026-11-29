package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What one [LibraryRun] did. */
sealed interface RunOutcome {
    /** A permission is missing; nothing was touched. */
    data class PermissionMissing(val missing: List<Requirement>) : RunOutcome

    /** The queue was updated; the phone is not plugged in, so no song was handed over. */
    data object QueuedOnly : RunOutcome

    /** Songs were handed to the sink; [done] of them were finished before the run [stop]ped. */
    data class HandedOver(val done: Int, val stop: StopReason) : RunOutcome
}

/** Why the hand-over loop ended. */
enum class StopReason {
    /** No song is queued any more. */
    EMPTY,

    /** The work budget ran out; more songs may be queued. */
    BUDGET,

    /** The phone was unplugged. */
    UNPLUGGED,

    /** The sink is not ready for the song, which stays queued. */
    SINK_NOT_READY,
}

/** One pass of the background job: fill the queue, and when plugged in, hand songs over. */
class LibraryRun(
    private val index: MediaIndex,
    private val queue: SongQueue,
    private val sink: SongSink,
    private val exists: (Uri) -> Boolean,
    private val permissions: () -> PermissionState,
    private val pluggedIn: () -> Boolean,
    private val budget: () -> WorkBudget,
    private val progress: Progress,
) {
    /** Runs once; runs of all instances in the process never overlap. */
    suspend fun run(): RunOutcome = lock.withLock {
        val state = permissions()
        if (!state.complete) return RunOutcome.PermissionMissing(state.missing)
        index.refresh()
        queue.requeueSkipped()
        if (!pluggedIn()) return RunOutcome.QueuedOnly
        val work = budget()
        var done = 0
        try {
            val stop =
                handOver(work) {
                    done++
                    progress.update(done, queue.queuedCount())
                }
            RunOutcome.HandedOver(done, stop)
        } finally {
            progress.clear()
        }
    }

    private suspend fun handOver(work: WorkBudget, finished: () -> Unit): StopReason {
        while (true) {
            if (!pluggedIn()) return StopReason.UNPLUGGED
            if (!work.mayStartAnotherSong()) return StopReason.BUDGET
            val song = queue.next(1).firstOrNull() ?: return StopReason.EMPTY
            if (!exists(song.uri)) {
                // The file is gone: the song would stay queued for ever otherwise.
                queue.remove(song)
                continue
            }
            when (sink.process(song)) {
                SinkResult.DONE -> {
                    queue.markDone(song)
                    finished()
                }
                SinkResult.SKIPPED -> queue.markSkipped(song)
                SinkResult.NOT_READY -> return StopReason.SINK_NOT_READY
            }
        }
    }

    private companion object {
        val lock = Mutex()
    }
}
