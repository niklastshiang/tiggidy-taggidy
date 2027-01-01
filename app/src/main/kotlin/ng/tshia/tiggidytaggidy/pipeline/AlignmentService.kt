package ng.tshia.tiggidytaggidy.pipeline

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.work.WorkManager
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.Progress
import ng.tshia.tiggidytaggidy.core.alignLyrics
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RetryChain
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.library.readBatteryPercent
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.library.songsLeftNow
import ng.tshia.tiggidytaggidy.library.total
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.index.IndexingLibrary
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.owner.noticeRunEnded
import ng.tshia.tiggidytaggidy.shell.owner.ownTexts
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * [Aligner] on the core's `align_lyrics` with the model files in [modelsDir]; it stands back behind
 * the app (SPEC-quick-open 4). [align] is the core's call, which tests replace.
 */
internal fun coreAligner(
    modelsDir: File,
    align: (Int, String?, String, String, Progress, CancelHandle) -> Aligned =
        { fd, hint, text, models, progress, cancel ->
            alignLyrics(fd, hint, text, models, progress, cancel.token())
        },
) = Aligner { fd, hint, text, progress, cancel ->
    behindTheApp { align(fd, hint, text, modelsDir.path, progress, cancel) }
}

/**
 * The `mediaProcessing` foreground service that runs [AlignmentLoop] (SPEC-pipeline, decision 1a).
 * The job starts it (pipeline-6); it stops itself when the loop ends, on Cancel in its
 * notification, and when the system's time limit for the service type is reached. A second start
 * while it runs is ignored; whether the run is manual is the first start's.
 */
open class AlignmentService : Service() {
    /** The row of a refused start, while it is being written; for tests. */
    internal var refusal: Job? = null
        private set

    /** The cancel request of this service's loop. */
    internal val handle = CancelHandle()

    /** The running loop, if any. */
    internal var running: Job? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifier by lazy { AlignmentNotifier(this, cancelIntent(this)) }

    override fun onBind(intent: Intent?): IBinder? = null

    // ATOMIC below is a delicate API; its use here is the point (see the comment at the launch).
    @OptIn(DelicateCoroutinesApi::class)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            Log.i(TAG, "alignment cancelled by the owner")
            ownerCancelled = true
            handle.cancel()
            return START_NOT_STICKY
        }
        if (running != null) return START_NOT_STICKY
        val manual = intent?.getBooleanExtra(EXTRA_MANUAL, false) ?: false
        try {
            enterForeground(notifier.starting())
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: no exemption, or started too late.
            Log.w(TAG, "alignment service may not start in the foreground: $e")
            // The row of the refusal (SPEC-status F3) is written off the main thread, in a scope
            // of its own: the stop that follows destroys the service and cancels [scope].
            refusal =
                CoroutineScope(Dispatchers.Default).launch {
                    journalRow(wallClock(), manual, REFUSED, null)
                }
            stopSelf()
            return START_NOT_STICKY
        }
        val loop = newLoop(handle, PublishingNotice(notifier), manual)
        // ATOMIC: a destroy that comes before a thread is free must not cancel the coroutine before
        // its body runs, or the finally below never writes the row of this run.
        running =
            scope.launch(start = CoroutineStart.ATOMIC) {
                val started = wallClock()
                var outcome = "cancelled"
                var stop: String? = null
                try {
                    try {
                        undoUnfinishedWrites()
                        suggestionStore(
                                this@AlignmentService,
                                QueueDatabase.shared(this@AlignmentService),
                            )
                            .sweep()
                        val end = runLoop(loop)
                        outcome = "ended"
                        stop = end.name
                        Log.i(TAG, "alignment loop ended: $end")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // A song's error is caught in the loop; what reaches here is the loop's
                        // own.
                        outcome = "failed"
                        Log.w(TAG, "alignment loop failed: $e", e)
                    }
                } finally {
                    // The row of this run (SPEC-status 9); nothing in it may keep the service in
                    // the
                    // foreground, and a process that is killed leaves none.
                    journalRow(
                        started,
                        manual,
                        outcome,
                        if (timedOut) TIME_LIMIT else stop,
                        askForARun(outcome, stop),
                    )
                    // The loop is over, whatever came of it, also by the time limit or a cancelled
                    // scope (the hook does not suspend, so a cancelled coroutine runs it too): the
                    // one
                    // place the service may announce. Nothing it does may keep the service in the
                    // foreground.
                    try {
                        runEnded()
                    } catch (e: Exception) {
                        Log.w(TAG, "the notice at the end of the run failed: $e", e)
                    } finally {
                        finish()
                    }
                }
            }
        return START_NOT_STICKY
    }

    /** Whether the service has work left (what the job's step counts); a seam for tests. */
    internal open fun serviceWorkLeft(): Boolean =
        serviceWorkLeft(this, PipelineMemory(QueueDatabase.shared(this)))

    /**
     * Whether a text the owner pasted still waits and could be timed; a seam for tests. When it
     * cannot be read there is none: the next run of the job looks again.
     */
    internal open fun ownTextsLeft(): Boolean =
        try {
            ownTextsToTime(this, QueueDatabase.shared(this)).isNotEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "the owner's texts could not be read for the retry: $e", e)
            false
        }

    /** Asks for one run that waits for the charger and the delay; a seam for tests. */
    internal open fun queueRetry(delayMinutes: Long) =
        LibraryScheduler(WorkManager.getInstance(this))
            .enqueueWhenCharging(delayed = true, delayMinutes = delayMinutes)

    /** The count of the retries, shared with the job's (SPEC-status F1, F2); a seam for tests. */
    internal open fun retryChain(): RetryChain = RetryChain.of(this)

    /**
     * What the service asks of the job when its loop is over (SPEC-pipeline, "When the service ends
     * with work left"; SPEC-status F2): one run for the charger, 15 minutes later, unless the owner
     * pressed Cancel or nothing waits that was not tried. Work that cannot be counted is taken as
     * work left; a run that cannot be queued is logged and changes nothing.
     */
    private fun askForARun(outcome: String, stop: String?): JournalFollowUp {
        // A text the owner saved as the loop was ending was not seen by it (SPEC-own-lyrics 5).
        val triedAll = outcome == "ended" && stop == LoopEnd.EMPTY.name && !ownTextsLeft()
        if (ownerCancelled || triedAll) {
            resetChain()
            return JournalFollowUp.NONE
        }
        val left =
            try {
                serviceWorkLeft()
            } catch (e: Exception) {
                Log.w(TAG, "the work left could not be counted for the retry: $e", e)
                true
            }
        if (!left) {
            resetChain()
            return JournalFollowUp.NONE
        }
        return try {
            val wait = nextRetry() ?: return JournalFollowUp.NONE
            queueRetry(wait)
            JournalFollowUp.CHARGING
        } catch (e: Exception) {
            Log.w(TAG, "the run for the charger could not be queued: $e", e)
            JournalFollowUp.NONE
        }
    }

    /** The wait of the next retry, null when the chain is used up (shared with the job's). */
    private fun nextRetry(): Long? =
        try {
            retryChain()
                .next(
                    try {
                        songsLeft().total()
                    } catch (e: Exception) {
                        Log.w(TAG, "the songs left could not be counted for the retry: $e", e)
                        null
                    },
                )
        } catch (e: Exception) {
            Log.w(TAG, "the count of the retries could not be kept: $e", e)
            RetryChain.DELAYS_MINUTES.first()
        }

    private fun resetChain() {
        try {
            retryChain().reset()
        } catch (e: Exception) {
            Log.w(TAG, "the count of the retries could not be reset: $e", e)
        }
    }

    /** Writes the journal row of the loop's end (SPEC-status 9); a seam for tests. */
    internal open fun writeJournal(row: JournalRow) {
        RunJournal(QueueDatabase.shared(this)).append(row)
    }

    /** How many songs are left, in the groups of the journal; a seam for tests. */
    internal open fun songsLeft(): JournalCounts = songsLeftNow(this, QueueDatabase.shared(this))

    /** The wall clock; a seam for tests. */
    internal open fun wallClock(): Long = System.currentTimeMillis()

    /** Runs [loop]; a seam for tests, which end it in every way the loop can end. */
    internal open suspend fun runLoop(loop: AlignmentLoop): LoopEnd = loop.run()

    /** The loop is over: the notification about suggestions may be announced; a seam for tests. */
    internal open fun runEnded() = noticeRunEnded(this)

    /** The one call the system may refuse; a seam for tests. */
    internal open fun enterForeground(notification: Notification) =
        startForeground(
            AlignmentNotifier.ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING,
        )

    /**
     * Writes back the writes that did not end, before the loop starts (library-15); a seam for
     * tests.
     */
    internal open suspend fun restoreWrites() = restoreInterruptedWrites(this)

    private suspend fun undoUnfinishedWrites() {
        try {
            restoreWrites()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The rows stay for the next start; the loop must not be lost over it.
            Log.w(TAG, "unfinished writes could not be undone: $e", e)
        }
    }

    /** The loop with the real library, memory, aligner and plug state; a seam for tests. */
    internal open fun newLoop(
        handle: CancelHandle,
        notice: AlignmentNotice,
        manual: Boolean,
    ): AlignmentLoop =
        AlignmentLoop(
            selfLibrary(
                this,
                QueueDatabase.shared(this),
                IndexingLibrary(
                    FollowingLibrary(
                        MediaLibrary(
                            MediaStoreFiles(this),
                            SongQueue(QueueDatabase.shared(this)),
                            writeGuard(this),
                        ),
                        extrasFollow(QueueDatabase.shared(this)),
                    ),
                    songIndexer(this),
                ),
            ),
            PipelineMemory(QueueDatabase.shared(this)),
            coreAligner(File(filesDir, "models")),
            { readPluggedIn(this) },
            notice,
            handle,
            includeBacklog = { existingSongsStore(this).workOnExisting },
            batteryPercent = { readBatteryPercent(this) },
            manual = manual,
            titleOf = { SongIndex(QueueDatabase.shared(this)).get(it.uri)?.title },
            genre = genreHearing(this, QueueDatabase.shared(this)),
            alignWanted = {
                settingsStore(this).lyricsWanted &&
                    modelStore(this).state().values.all { it == FileState.Ready }
            },
            restarts = restarts(this, QueueDatabase.shared(this)),
            ownTexts = ownTexts(this),
        )

    /** True once the system's time limit for the service type was reached. */
    @Volatile private var timedOut = false

    /**
     * True once the owner pressed Cancel (the button's action), not for the other ways to cancel.
     */
    @Volatile private var ownerCancelled = false

    private fun journalRow(
        started: Long,
        manual: Boolean,
        outcome: String,
        stop: String?,
        followUp: JournalFollowUp = JournalFollowUp.NONE,
    ) {
        try {
            val left =
                try {
                    songsLeft()
                } catch (e: Exception) {
                    Log.w(TAG, "the songs left could not be counted for the journal: $e", e)
                    JournalCounts()
                }
            writeJournal(
                JournalRow(
                    kind = JournalKind.SERVICE,
                    started = started,
                    ended = wallClock(),
                    manual = manual,
                    outcome = outcome,
                    stop = stop,
                    left = left,
                    followUp = followUp,
                ),
            )
        } catch (e: Exception) {
            Log.w(TAG, "the run journal could not be written: $e", e)
        }
    }

    /** The system ends a mediaProcessing service after its time limit: cancel and stop at once. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut = true
        Log.i(TAG, "alignment service reached its time limit")
        handle.cancel()
        finish()
    }

    override fun onDestroy() {
        handle.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        /** The action of the notification's Cancel button. */
        const val ACTION_CANCEL = "ng.tshia.tiggidytaggidy.pipeline.CANCEL_ALIGNMENT"
        private const val TAG = "TiggidyPipeline"

        /** The outcome of a journal row for a start the system refused (SPEC-status F3). */
        const val REFUSED = "refused"

        /** The stop a journal row names when the system's time limit ended the service. */
        const val TIME_LIMIT = "TIME_LIMIT"

        /**
         * The boolean extra of the start intent that says the owner started this run with
         * "Synchronise now": the loop then goes on unplugged (until the charge is low). It lives
         * only as long as the service; nothing is stored.
         */
        const val EXTRA_MANUAL = "ng.tshia.tiggidytaggidy.pipeline.MANUAL"

        /** What the notification's Cancel button sends. */
        fun cancelIntent(context: Context): PendingIntent =
            PendingIntent.getService(
                context,
                0,
                Intent(context, AlignmentService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE,
            )

        /**
         * Starts the service in the foreground; throws when the system does not allow it. A
         * [manual] start comes from "Synchronise now" and aligns unplugged too.
         */
        fun start(context: Context, manual: Boolean = false) {
            context.startForegroundService(
                Intent(context, AlignmentService::class.java).putExtra(EXTRA_MANUAL, manual),
            )
        }
    }
}
