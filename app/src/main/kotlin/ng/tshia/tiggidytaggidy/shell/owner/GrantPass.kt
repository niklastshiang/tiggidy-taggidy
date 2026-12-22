package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.work.WorkManager
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.appGrantTaker
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.setup.FirstScan

/**
 * The pass of SPEC-write-grants 1, run while a window of the app is visible: takes the write grant
 * of every in-scope song that has none ([songs], through [taker], the only code that sends a
 * request), then puts the songs that waited for a grant and now have it back in the queue
 * ([SongQueue.returnWaiting]) and asks for one run of the job ([startRun]) when any came back. It
 * asks for nothing while [mayAsk] says no (the permission to manage media is missing). Passes of
 * the whole process run one after the other (the files of writes that did not end, [repairing], are
 * taken grants for too, and their repair, [repair], runs after the grants are in: the repair itself
 * never requests, SPEC-write-grants, second slice): one that starts while another is going on waits
 * for its end and then finds little to do. A grant changes no file and no stamp, and a pass writes
 * nothing, so it can neither put a song back into the waiting state nor queue it again
 * (SPEC-write-grants, "Who can change what").
 */
class GrantPass(
    private val songs: () -> List<Uri>,
    private val taker: GrantTaker,
    private val queue: SongQueue,
    private val mayAsk: () -> Boolean = { true },
    /** The files that wait for the repair of a write that did not end (their copy is kept). */
    private val repairing: () -> List<Uri> = { emptyList() },
    /** The repair at start; asks the system for each grant, sends nothing. */
    private val repair: suspend () -> Unit = {},
    /** Called when a pass ends: the notification of waiting songs is made true (it only goes). */
    private val done: () -> Unit = {},
    /** How many songs still wait for the app, asked when a pass has ended. */
    private val stillWaiting: () -> Int = { 0 },
    /**
     * What the pass says about itself: null when it begins, the songs that still wait at its end.
     */
    private val report: (Int?) -> Unit = {},
    /** What this pass looked at is noted here, for the rule of the pass at a run's end. */
    private val looked: LookedAt = LookedAt(),
    /**
     * The songs whose stored result, check, text or suggestion waits for a grant that they lack now
     * (automatic mode only; SPEC-write-grants, "R5 and R6"): a grant taken for one of them asks for
     * a run, which the job's sweep and the step after the run (the service) follow.
     */
    private val runWaiting: () -> Collection<Uri> = { emptyList() },
    private val startRun: () -> Unit,
) {
    /**
     * Runs one pass; says how many waiting songs went back into the queue. It says that it begins
     * ([report] with null) and, when it ends, how many songs still wait for the app (also when it
     * ends in an error, or without asking); a pass that is cancelled reports nothing more, so
     * nothing is shown for it, but writes one log line ("cancelled before its end").
     */
    suspend fun run(): Int = lock.withLock {
        report(null)
        val counts =
            try {
                pass()
            } catch (e: CancellationException) {
                Log.i(TAG, "grant pass: cancelled before its end")
                throw e
            } catch (e: Exception) {
                reportEnd()
                throw e
            }
        val left = reportEnd()
        // Counts only, never a song's name, a path or a URI (SPEC-write-grants, "Rules" 7).
        Log.i(
            TAG,
            "grant pass: ${counts.asked} songs looked at, ${counts.granted} with a grant, " +
                "${counts.asked - counts.granted} without, " +
                "${counts.back} returned to the queue, $left still waiting for the app",
        )
        counts.back
    }

    /**
     * What a pass looked at ([asked], songs that had a grant included), what it got and what it put
     * back.
     */
    private class Counts(val asked: Int, val granted: Int, val back: Int)

    private fun reportEnd(): Int {
        val left =
            try {
                stillWaiting()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the songs that still wait for the app could not be counted: $e")
                0
            }
        report(left)
        return left
    }

    private suspend fun pass(): Counts {
        // Without the permission to manage media a request would show the system's own dialog.
        if (!mayAsk()) return Counts(0, 0, 0)
        val repairs = repairing()
        val all = (songs() + repairs).distinct()
        // What this pass looks at: a run's end starts another pass only for a song not among them.
        looked.replace(all)
        if (all.isEmpty()) return Counts(0, 0, 0)
        // Asked before the request: a song that had its grant already is no reason for a run.
        val lacking = runWaiting().toSet()
        val granted = taker.take(all)
        // A copy that waited for its grant goes back now, before any song returns to the queue
        // and before a run is asked for: no run may read or write a file that is half written.
        // Ended as a unit, also when the app leaves the front meanwhile (the next start settles
        // whatever is left); what goes wrong in it is logged and never keeps the songs back.
        if (repairs.isNotEmpty()) {
            try {
                withContext(NonCancellable) { repair() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the repair of the unfinished writes failed: $e", e)
            }
        }
        val back = queue.returnWaiting(queue.waitingUris().filter { it in granted })
        // The work that only waited for the grant starts by itself: the run is the job's own (its
        // sweep writes the stored suggestions, its step after the run starts the service under the
        // service's own conditions); a pass never starts a foreground service.
        if (back > 0 || lacking.any { it in granted }) startRun()
        done()
        return Counts(all.size, all.count { it in granted }, back)
    }

    private companion object {
        const val TAG = "TiggidyShell"
        val lock = Mutex()
    }
}

/**
 * The URIs the last pass of this process looked at (SPEC-write-grants, "R1 and R2 of the review of
 * 2026-12-19", R2): the one piece of memory that keeps the pass at a run's end from looping. In
 * memory only; a process that dies loses it, which costs at most one pass too many.
 */
class LookedAt {
    // Every read and write of the set goes through the lock of this object: a replace is never
    // undone by a takeNew that read the old set (found in the review of app-shell-95).
    private var uris: Set<Uri> = emptySet()

    /** A pass begins and looks at [looked]: they replace what the last pass looked at. */
    fun replace(looked: Collection<Uri>) {
        val fresh = looked.toSet()
        synchronized(this) { uris = fresh }
    }

    /** Of [waiting], the songs that the last pass did not look at; they count as looked at now. */
    fun takeNew(waiting: Collection<Uri>): Set<Uri> =
        synchronized(this) {
            val new = waiting.filterNot { it in uris }.toSet()
            uris = uris + new
            new
        }
}

/**
 * Starts a [pass] whenever the app becomes visible and stops it when it is no longer
 * (SPEC-write-grants 1): the activity's start and its return, and the first scan once it has found
 * the songs, and the end of a run that left songs waiting which the last pass did not look at
 * ([runEnded]). [open] says whether a window of the app is visible now; nothing starts otherwise.
 * What goes wrong in a pass is logged and never reaches the screen.
 */
class GrantWork(
    private val scope: CoroutineScope,
    private val open: () -> Boolean,
    private val looked: LookedAt = LookedAt(),
    private val pass: suspend () -> Unit,
) {
    /** A window of the app is visible: starts a pass; null when none is (nothing is started). */
    fun visible(): Job? {
        if (!open()) return null
        return scope.launch {
            try {
                pass()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the pass for write grants failed: $e", e)
            }
        }
    }

    /**
     * A run of the job or the service ended with songs that may wait for the grant. Starts a pass
     * only when a window is visible, [mayAsk] says yes, and one of the songs [waiting] says was not
     * looked at by the last pass; null when none is started (SPEC-write-grants, "R1 and R2 of the
     * review of 2026-12-19", R2).
     */
    fun runEnded(waiting: () -> Collection<Uri>, mayAsk: () -> Boolean): Job? {
        if (!open() || !mayAsk()) return null
        if (looked.takeNew(waiting()).isEmpty()) return null
        return visible()
    }

    /** The app left the front: the passes that go on are cancelled, a request sent stays sent. */
    fun stopped() {
        scope.coroutineContext[Job]?.cancelChildren()
        // A pass cancelled here is not one that ended (SPEC-status 2g).
        GrantPassOutcome.reset()
    }

    /**
     * Returns when every pass started so far has ended; for tests (CLAUDE.md, "Background work in
     * tests"). A pass that does not end within [timeoutMs] is a failure, not a hang.
     */
    fun idle(timeoutMs: Long = 20_000) {
        val children = scope.coroutineContext[Job]?.children?.toList().orEmpty()
        runBlocking { withTimeout(timeoutMs) { children.joinAll() } }
    }

    private companion object {
        const val TAG = "TiggidyShell"
    }
}

/**
 * This scan, and once it has read the songs (the end of the setup, the list's first scan) the
 * grants are taken: [visible] is [GrantWork.visible], which starts nothing while no window is
 * visible (SPEC-write-grants 1).
 */
fun FirstScan.thenTakeGrants(visible: () -> Unit): FirstScan {
    val scan = this
    return object : FirstScan by scan {
        override suspend fun run(): ScanResult =
            scan.run().also { if (it == ScanResult.DONE) visible() }
    }
}

/** The pass on the real queue, media store and scheduler. */
fun grantPass(context: Context, looked: LookedAt = LookedAt()): GrantPass {
    val app = context.applicationContext
    val queue = SongQueue(QueueDatabase.shared(app))
    return GrantPass(
        songs = { queue.all().map { it.uri } },
        taker = appGrantTaker(MediaStoreFiles(app)),
        queue = queue,
        mayAsk = { MediaStore.canManageMedia(app) },
        stillWaiting = { waitingForTheApp(app).count() },
        runWaiting = { waitingForTheApp(app).runWaiting() },
        report = {
            GrantPassOutcome.set(it)
            RunSignal.emit()
        },
        // The one run that waits for a charger and the network (KEEP: one waiting is left alone).
        startRun = { LibraryScheduler(WorkManager.getInstance(app)).enqueueWhenCharging() },
        repairing = { SafetyRows(QueueDatabase.shared(app)).writing().map { it.uri } },
        repair = { restoreInterruptedWrites(app) },
        done = { grantNoticeRefresh(app) },
        looked = looked,
    )
}

/**
 * What the last pass of this process left, for the card on the list (SPEC-write-grants, "Found on
 * the phone on 2026-12-18", rule 5): null while a pass goes on or when none has ended, else the
 * number of songs that still wait for the app.
 */
object GrantPassOutcome {
    @Volatile private var state: PassState = PassState.NoneYet

    /** A pass began (null) or ended with [songs] still waiting. */
    fun set(songs: Int?) {
        state = if (songs == null) PassState.Going else PassState.Ended(songs)
    }

    /** The app came to the front, or a pass was cancelled at the stop: none has ended since. */
    fun reset() {
        state = PassState.NoneYet
    }

    /** What the passes of this process say now (SPEC-status 2g). */
    fun state(): PassState = state

    /** The songs a pass that has ended could not unlock; 0 while one goes on or none has ended. */
    fun songsLeft(): Int = (state as? PassState.Ended)?.left ?: 0
}

/**
 * Where the passes of this process stand (SPEC-status 2g): none since the app came to the front,
 * one going, or the last one ended with [Ended.left] songs still waiting for the app.
 */
sealed interface PassState {
    data object NoneYet : PassState

    data object Going : PassState

    data class Ended(val left: Int) : PassState
}

/**
 * A run of the job or of the service ended: starts a pass when the app is visible and songs wait
 * that the last pass did not look at ([GrantWork.runEnded]). Blocking, off the main thread; what
 * goes wrong is logged. [mayAsk] says whether the app holds the permission to manage media.
 */
fun grantPassAtRunEnd(
    context: Context,
    mayAsk: () -> Boolean = { MediaStore.canManageMedia(context.applicationContext) },
) =
    guarded("the end of a run (pass)") {
        val app = context.applicationContext
        GrantWorks.of(app).runEnded({ waitingForTheApp(app).uris() }, mayAsk)
    }

/** The one [GrantWork] of the process, on the real pass. */
object GrantWorks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var work: GrantWork? = null

    /** The work of this process; [context] is only used to build the pass. */
    fun of(context: Context): GrantWork {
        val app = context.applicationContext
        return work
            ?: synchronized(this) {
                work
                    ?: LookedAt().let { looked ->
                        GrantWork(scope, { AppOpen.isOpen }, looked) {
                                grantPass(app, looked).run()
                            }
                            .also { work = it }
                    }
            }
    }

    /** Puts [replacement] in place of the real work (null: the real one again); for tests. */
    internal fun useForTest(replacement: GrantWork?) {
        work = replacement
    }

    /** Returns when every pass has ended; for tests (CLAUDE.md, "Background work in tests"). */
    fun idle() {
        work?.idle()
    }
}
