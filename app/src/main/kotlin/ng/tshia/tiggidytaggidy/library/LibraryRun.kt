package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.util.Log
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ng.tshia.tiggidytaggidy.pipeline.isBatteryLow

/** What one [LibraryRun] did. */
sealed interface RunOutcome {
    /** A permission that stops a run is missing ([Requirement.blocksRuns]); nothing was touched. */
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
    private val includeBacklog: () -> Boolean = { true },
    private val rows: RowListener = RowListener.NONE,
    private val batteryPercent: () -> Int = { 100 },
    private val takeBack: (Song) -> Unit = {},
    /** Called when a run starts that may hand songs over and is no continuation (SPEC-undo, 5). */
    private val newRun: () -> Unit = {},
    /** The songs `pipeline` has more to do on, done or not (SPEC-library, "A done song"). */
    private val moreToDo: () -> Collection<Uri> = { emptyList() },
    /**
     * Writes what waits, in the automatic mode, once the run may hand songs over (app-shell-76).
     */
    private val sweep: suspend (mayContinue: () -> Boolean) -> Unit = {},
    /**
     * Which of these URIs the app has a write grant for now: a look, never a request (SPEC-write-
     * grants, "R1 and R2 of the review of 2026-12-19").
     */
    private val hasGrant: (List<Uri>) -> Set<Uri> = { emptySet() },
    /** The songs the stretch has ended so far: where a continuation goes on (SPEC-status 2c). */
    private val stretchDone: () -> Int = { 0 },
    /** What the run can still take; a throw means the queue cannot be read (SPEC-status 2b). */
    private val handOverCount: (includeBacklog: Boolean) -> Int = queue::toHandOver,
    /**
     * Drops what the run learned about a song when the owner's tap put it back in the queue while
     * the run had it (review fix F3, SPEC-standings 15): the end of the song then leaves it queued.
     */
    private val restarted: (Uri) -> Unit = {},
    /**
     * The skipped songs that are not work for any run now: their remembered miss is not due, or the
     * file failed and waits for a change, and nothing else is to be done on them. They stay skipped
     * at the start of a run, so a run does not take them, count them in its y or end them again
     * (SPEC-pipeline decision 4, SPEC-status 2a).
     */
    private val notDue: () -> Collection<Uri> = { emptyList() },
    /**
     * The songs the pipeline leaves alone whatever else is due (the file failed, or the owner took
     * the write back, and only the damage check reads them): their tags, cover or names are no
     * [moreToDo], so such a song stays out of the queue, and out of x and y, until its file changes
     * or the owner asks again (SPEC-status 2a, review fix F15).
     */
    private val leftAlone: () -> Collection<Uri> = { emptyList() },
    /** Whether the run's lookups may use the network there is (SPEC-work-offline 2). */
    private val network: LookupNetwork = LookupNetwork.Open,
    /** The songs of [moreToDo], and others, with work that needs no lookup now. */
    private val workWithoutLookups: () -> Collection<Uri> = { emptyList() },
    /** Why the songs of a stretch are in it, for the card (SPEC-why-again 3). */
    private val reasons: (Waiting) -> Map<RunReason, Int> = { emptyMap() },
    /** The reasons the stretch has told so far: a continuation keeps them. */
    private val stretchReasons: () -> Map<RunReason, Int> = { emptyMap() },
) {
    /**
     * The [songs] a run can take, those of the queue that had been [ended] before it queued them
     * again, and those that are [due] for other work than their lyrics.
     */
    class Waiting(val songs: Set<Uri>, val ended: Set<Uri>, val due: Set<Uri>)

    /** What [queueWhatIsDue] found before it changed the queue. */
    private class Before(val ended: Set<Uri>, val due: Set<Uri>)

    /**
     * Runs once; runs of all instances in the process never overlap. A [manual] run, the owner's
     * "Synchronise now", hands songs over unplugged too, until the charge is [isBatteryLow] (read
     * only while unplugged, as the alignment does); an automatic run works only while plugged in. A
     * [continuation] is the follow-up of a run the work budget cut short: it goes on with the same
     * work, so skipped songs stay skipped (SPEC-library, "What it provides to `pipeline`") and done
     * songs done; any other run queues both again, the done ones that have [moreToDo].
     *
     * Three songs in a row with an I/O error, before any song of this run was finished, end the run
     * (SPEC-pipeline, "One song never stops the others"): that is taken for a fault of the system,
     * not of the songs, so the attempts of those three are handed to [takeBack], the three are set
     * aside, and the stop reason is [StopReason.SINK_NOT_READY]. The next run starts behind them;
     * its first finished song brings them back, and from then on an I/O error is the song's own
     * ("Those three are set aside").
     *
     * A song the sink is not ready for (no write access, no network at all) ends the run and is set
     * aside the same way, as long as no song of this run was finished: the system is taken to be
     * away. Once one was, such a song is skipped, and only [NOT_READY_IN_A_ROW] in a row end the
     * run. A service that does not answer is no reason for it (the sink skips or finishes the song
     * and the services' doors close, SPEC-pipeline "A service that does not answer"), so the songs
     * behind do not wait for it. Nor is a lookup that waits for a network: the song is worked on
     * without it and waits for the run that has one (SPEC-work-offline 3). [newRun] is called here
     * at the start of a run that is no continuation, so the doors are half open again (a probe
     * each); a continuation keeps them.
     */
    suspend fun run(manual: Boolean = false, continuation: Boolean = false): RunOutcome =
        lock.withLock {
            val plugged: () -> Boolean = {
                pluggedIn() || (manual && !isBatteryLow(batteryPercent()))
            }
            val state = permissions()
            if (!state.complete) return RunOutcome.PermissionMissing(state.blocking)
            // A continuation goes on where its stretch was; any other run begins one (SPEC-status
            // 2c).
            val tally = Tally(if (continuation) stretchDone() else 0)
            // The run is seen from here (SPEC-status 12); an automatic unplugged one hands nothing
            // over and has no notification. (A manual run that finds the charge too low ends the
            // same way a moment later: its notification is gone with the run, Claude's choice.)
            progress.looking(tally.ended, manual || pluggedIn())
            network.begin(manual)
            try {
                index.refresh().let { tell(it.songs, it.gone) }
                val before = if (continuation) null else queueWhatIsDue()
                queue.forgetOrphanedMemory()
                returnWaitingWithGrant()
                if (!plugged()) return RunOutcome.QueuedOnly
                if (!continuation) newRun()
                val work = budget()
                sweepWhatWaits { plugged() && work.mayStartAnotherSong() }
                if (before != null || stretchReasons().isEmpty()) sayWhy(before)
                report(tally)
                val stop = handOver(work, plugged, tally)
                RunOutcome.HandedOver(tally.done, stop)
            } finally {
                progress.clear()
            }
        }

    /**
     * Queues the songs with work this run can do. While a lookup may not be made, a song with
     * nothing else due is not read again and again: it waits for a network (SPEC-work-offline 3).
     */
    private fun queueWhatIsDue(): Before {
        val ended = queue.ended()
        // A song the job leaves alone has no other work either: only its damage check reads it
        // (SPEC-status 2a, review fix F15).
        val alone = leftAlone().toSet()
        val due = moreToDo().filterNot { it in alone }
        val asks = network.mayAsk()
        val more = if (asks) due else workWithoutLookups().filterNot { it in alone }
        queue.requeueSkipped(except = notDue().toSet() - more.toSet())
        queue.requeueDone(more)
        if (asks) {
            queue.returnFromNetwork()
        } else {
            queue.returnFromNetwork(only = more)
            queue.waitForNetwork(due - more.toSet())
        }
        queue.skipQueued(alone)
        return Before(ended, more.toSet())
    }

    /**
     * Tells [progress] why the songs are in this stretch. Without [before] (a continuation whose
     * process was killed in between) no song is known to have been ended. Reasons that cannot be
     * read are not told and stop nothing.
     */
    private fun sayWhy(before: Before?) {
        val why =
            try {
                val songs = queue.takeable(includeBacklog())
                if (songs.isEmpty()) {
                    emptyMap()
                } else {
                    val due = before?.due ?: moreToDo().toSet()
                    reasons(Waiting(songs, emptySet(), due))
                }
            } catch (e: Exception) {
                Log.w("TiggidyLibrary", "why the songs are queued could not be read: $e", e)
                emptyMap()
            }
        progress.because(why.filterValues { it < 0 })
    }

    /**
     * What the run has taken from the queue: [done] ended `DONE` in this run, [ended] ended `DONE`
     * or `SKIPPED` in this stretch ("x" of SPEC-status 2a, begun at the stretch's number);
     * [pendingIo] are songs skipped for an I/O error before any song was finished, which count only
     * when the system turns out to work (else they are set aside and leave the work).
     */
    private class Tally(var ended: Int) {
        var done = 0
        var pendingIo = 0
    }

    /**
     * Tells [progress] x and y: x is [Tally.ended], y is x plus what can still be taken. A queue
     * that cannot be read, or nothing at all to take, is no number ("never 0 of 0"): the run looks.
     */
    private fun report(tally: Tally) {
        val left =
            try {
                handOverCount(includeBacklog())
            } catch (e: Exception) {
                Log.w("TiggidyLibrary", "the songs left to hand over could not be counted: $e", e)
                null
            }
        val total = left?.let { tally.ended + it }
        if (total == null || total == 0) {
            progress.looking(tally.ended, handsOver = true)
        } else {
            progress.update(tally.ended, total)
        }
    }

    /**
     * Puts the songs that wait for a write grant and have it by now back in the queue, before the
     * first song is taken, so that this run handles them (SPEC-write-grants, "R1 and R2 of the
     * review of 2026-12-19"): a pass may have taken the grants and the app been left before the
     * pass could return the songs. A look ([hasGrant]) and never a request, one call for all of
     * them off the main thread; only rows still waiting change, in one transaction, as the pass's
     * own return does, so the two may run together. A look that fails is logged and costs this run
     * nothing else.
     */
    private fun returnWaitingWithGrant() {
        try {
            val waiting = queue.waitingUris()
            if (waiting.isEmpty()) return
            val back = queue.returnWaiting(hasGrant(waiting.toList()))
            if (back > 0) {
                Log.i(
                    "TiggidyLibrary",
                    "$back of ${waiting.size} waiting songs have a grant: queued",
                )
            }
        } catch (e: Exception) {
            Log.w("TiggidyLibrary", "the look at the grants of waiting songs failed: $e", e)
        }
    }

    /**
     * The automatic mode's write of what waits ([sweep]), under the run's own rules: only while the
     * run may hand songs over (charger or "Synchronise now" with a charge left) and the work budget
     * is not spent. Whatever goes wrong with it is logged and never stops the run.
     */
    private suspend fun sweepWhatWaits(mayContinue: () -> Boolean) {
        try {
            sweep(mayContinue)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyLibrary", "the sweep of waiting suggestions failed: $e", e)
        }
    }

    private suspend fun handOver(
        work: WorkBudget,
        plugged: () -> Boolean,
        tally: Tally,
    ): StopReason {
        val ioErrors = mutableListOf<Song>()
        var notReady = 0
        // A song of this run was finished: the system works, and an I/O error is a song's own.
        var systemWorks = false
        // The songs set aside were brought back because nothing else was queued: once per run.
        var triedAgain = false
        while (true) {
            if (!plugged()) return StopReason.UNPLUGGED
            if (!work.mayStartAnotherSong()) return StopReason.BUDGET
            lookForTheOpenApp(tally)
            val song = queue.next(1, includeBacklog()).firstOrNull()
            if (song == null) {
                if (triedAgain || systemWorks || queue.returnSetAside() == 0) {
                    return StopReason.EMPTY
                }
                triedAgain = true
                continue
            }
            // Read before the sink touches the song: a tap that comes after it must not be undone
            // by
            // the end of this turn (SPEC-standings 15).
            val seen = queue.requeues(song.uri)
            if (!exists(song.uri)) {
                // The file is gone: the song would stay queued for ever otherwise.
                queue.remove(song)
                tell(emptyList(), listOf(song.uri))
                report(tally)
                continue
            }
            val result = process(song)
            // A song that waits for a grant is neither a good nor a bad song for the streaks below.
            if (result != SinkResult.IO_ERROR && result != SinkResult.WAITS) {
                // The system works (or the run ends below): the I/O errors before were the songs'
                // own.
                tally.ended += tally.pendingIo
                tally.pendingIo = 0
                ioErrors.clear()
            }
            if (result != SinkResult.NOT_READY && result != SinkResult.WAITS) notReady = 0
            when (result) {
                SinkResult.WAITS -> queue.markWaiting(song)
                SinkResult.DONE -> {
                    // A song the owner put back meanwhile is work left, not an ended one.
                    if (queue.end(song, QueueState.DONE, seen, restarted)) {
                        tally.done++
                        tally.ended++
                    }
                    if (!systemWorks) {
                        systemWorks = true
                        queue.returnSetAside()
                    }
                }
                SinkResult.SKIPPED -> {
                    if (queue.end(song, QueueState.SKIPPED, seen, restarted)) tally.ended++
                }
                SinkResult.WAITS_FOR_NETWORK -> {
                    if (queue.end(song, QueueState.WAITING_FOR_NETWORK, seen, restarted)) {
                        tally.ended++
                    }
                }
                SinkResult.IO_ERROR -> {
                    ioErrors += song
                    if (!systemWorks && ioErrors.size >= IO_ERRORS_IN_A_ROW) {
                        Log.w("TiggidyLibrary", "$IO_ERRORS_IN_A_ROW I/O errors in a row, run ends")
                        ioErrors.forEach(takeBack)
                        queue.setAside(ioErrors)
                        return StopReason.SINK_NOT_READY
                    }
                    if (queue.end(song, QueueState.SKIPPED, seen, restarted)) {
                        if (systemWorks) tally.ended++ else tally.pendingIo++
                    }
                }
                SinkResult.NOT_READY -> {
                    notReady++
                    if (!systemWorks || notReady >= NOT_READY_IN_A_ROW) {
                        queue.setAside(listOf(song))
                        return StopReason.SINK_NOT_READY
                    }
                    if (queue.end(song, QueueState.SKIPPED, seen, restarted)) tally.ended++
                }
            }
            report(tally)
        }
    }

    /**
     * What the sink makes of [song]. A song that throws is skipped, never left first in the queue
     * (SPEC-pipeline, "One song never stops the others"); cancelling is not an error.
     */
    private suspend fun process(song: Song): SinkResult =
        try {
            sink.process(song)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyLibrary", "${song.displayName} threw, skipped: $e", e)
            SinkResult.SKIPPED
        }

    /**
     * Only the queue update, for `app-shell`'s first scan while the app is open
     * (SPEC-library-existing-songs, 3): the same rules and the same lock as [run], so a run that
     * starts meanwhile waits. A run that is at work does it between two songs, so that a new song
     * is listed without waiting for the run's end (SPEC-work-offline 9). Returns the songs it saw,
     * or null when a permission is missing.
     */
    suspend fun refresh(): List<Song>? {
        if (!permissions().complete) return null
        val look = CompletableDeferred<List<Song>>()
        looks += look
        return try {
            coroutineScope {
                val own = launch {
                    lock.withLock { if (!look.isCompleted) look.complete(refreshNow()) }
                }
                look.await().also { own.cancel() }
            }
        } finally {
            looks -= look
        }
    }

    private suspend fun refreshNow(): List<Song> =
        index.refresh().also { tell(it.songs, it.gone) }.songs

    /**
     * Does the update an open app waits for ([refresh]), between two songs of a run. One that fails
     * is logged and left to the app, which does it itself after the run.
     */
    private suspend fun lookForTheOpenApp(tally: Tally) {
        val asked = looks.toList()
        if (asked.isEmpty()) return
        try {
            val songs = refreshNow()
            asked.forEach { it.complete(songs) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyLibrary", "the update for the open app failed: $e", e)
        }
        looks.removeAll(asked)
        report(tally)
    }

    /** Tells the row listener; its failure is logged and never stops the run. */
    private suspend fun tell(changed: List<Song>, gone: List<Uri>) {
        if (changed.isEmpty() && gone.isEmpty()) return
        try {
            rows.rowsChanged(changed, gone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyLibrary", "row listener failed: $e")
        }
    }

    companion object {
        /** Songs in a row with an I/O error that end a run. */
        private const val IO_ERRORS_IN_A_ROW = 3

        /** Songs in a row the sink is not ready for that end a run in which one was finished. */
        private const val NOT_READY_IN_A_ROW = 3

        private val lock = Mutex()

        /** The updates an open app waits for while a run has the [lock]. */
        private val looks = CopyOnWriteArrayList<CompletableDeferred<List<Song>>>()

        /** Whether a run of the job, or work in its place, is going on in this process. */
        fun isRunning(): Boolean = lock.isLocked

        /**
         * Does [work] while no run of the job can: one that starts meanwhile waits for its end.
         * Null, and nothing done, when a run is at work (SPEC-lyrics-cleanup 15).
         */
        suspend fun <T : Any> inPlaceOfARun(work: suspend () -> T): T? {
            if (!lock.tryLock()) return null
            return try {
                work()
            } finally {
                lock.unlock()
            }
        }
    }
}
