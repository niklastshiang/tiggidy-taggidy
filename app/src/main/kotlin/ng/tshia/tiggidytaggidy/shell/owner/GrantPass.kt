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
        if (all.isEmpty()) return Counts(0, 0, 0)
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
        if (back > 0) startRun()
        done()
        return Counts(all.size, all.count { it in granted }, back)
    }

    private companion object {
        const val TAG = "TiggidyShell"
        val lock = Mutex()
    }
}

/**
 * Starts a [pass] whenever the app becomes visible and stops it when it is no longer
 * (SPEC-write-grants 1): the activity's start and its return, and the first scan once it has found
 * the songs. [open] says whether a window of the app is visible now; nothing starts otherwise. What
 * goes wrong in a pass is logged and never reaches the screen.
 */
class GrantWork(
    private val scope: CoroutineScope,
    private val open: () -> Boolean,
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

    /** The app left the front: the passes that go on are cancelled, a request sent stays sent. */
    fun stopped() {
        scope.coroutineContext[Job]?.cancelChildren()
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
fun grantPass(context: Context): GrantPass {
    val app = context.applicationContext
    val queue = SongQueue(QueueDatabase.shared(app))
    return GrantPass(
        songs = { queue.all().map { it.uri } },
        taker = appGrantTaker(MediaStoreFiles(app)),
        queue = queue,
        mayAsk = { MediaStore.canManageMedia(app) },
        stillWaiting = { waitingForTheApp(app).count() },
        report = {
            GrantPassOutcome.set(it)
            RunSignal.emit()
        },
        // The one run that waits for a charger and the network (KEEP: one waiting is left alone).
        startRun = { LibraryScheduler(WorkManager.getInstance(app)).enqueueWhenCharging() },
        repairing = { SafetyRows(QueueDatabase.shared(app)).writing().map { it.uri } },
        repair = { restoreInterruptedWrites(app) },
        done = { grantNoticeRefresh(app) },
    )
}

/**
 * What the last pass of this process left, for the card on the list (SPEC-write-grants, "Found on
 * the phone on 2026-12-18", rule 5): null while a pass goes on or when none has ended, else the
 * number of songs that still wait for the app.
 */
object GrantPassOutcome {
    @Volatile private var left: Int? = null

    /** A pass began (null) or ended with [songs] still waiting. */
    fun set(songs: Int?) {
        left = songs
    }

    /** The songs a pass that has ended could not unlock; 0 while one goes on or none has ended. */
    fun songsLeft(): Int = left ?: 0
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
                    ?: GrantWork(scope, { AppOpen.isOpen }) { grantPass(app).run() }
                        .also { work = it }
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
