package ng.tshia.tiggidytaggidy.pipeline

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.core.alignLyrics
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.library.readBatteryPercent
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.index.IndexingLibrary
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.owner.noticeRunEnded
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/** [Aligner] on the core's `align_lyrics` with the model files in [modelsDir]. */
fun coreAligner(modelsDir: File) = Aligner { fd, hint, text, progress, cancel ->
    alignLyrics(fd, hint, text, modelsDir.path, progress, cancel.token())
}

/**
 * The `mediaProcessing` foreground service that runs [AlignmentLoop] (SPEC-pipeline, decision 1a).
 * The job starts it (pipeline-6); it stops itself when the loop ends, on Cancel in its
 * notification, and when the system's time limit for the service type is reached. A second start
 * while it runs is ignored; whether the run is manual is the first start's.
 */
open class AlignmentService : Service() {
    /** The cancel request of this service's loop. */
    internal val handle = CancelHandle()

    /** The running loop, if any. */
    internal var running: Job? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val notifier by lazy { AlignmentNotifier(this, cancelIntent(this)) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            Log.i(TAG, "alignment cancelled by the owner")
            handle.cancel()
            return START_NOT_STICKY
        }
        if (running != null) return START_NOT_STICKY
        try {
            enterForeground(notifier.starting())
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: no exemption, or started too late.
            Log.w(TAG, "alignment service may not start in the foreground: $e")
            stopSelf()
            return START_NOT_STICKY
        }
        val manual = intent?.getBooleanExtra(EXTRA_MANUAL, false) ?: false
        val loop = newLoop(handle, PublishingNotice(notifier), manual)
        running = scope.launch {
            try {
                try {
                    undoUnfinishedWrites()
                    suggestionStore(
                            this@AlignmentService,
                            QueueDatabase.shared(this@AlignmentService),
                        )
                        .sweep()
                    val end = loop.run()
                    Log.i(TAG, "alignment loop ended: $end")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A song's error is caught in the loop; what reaches here is the loop's own.
                    Log.w(TAG, "alignment loop failed: $e", e)
                }
            } finally {
                // The loop is over, whatever came of it, also by the time limit or a cancelled
                // scope (the hook does not suspend, so a cancelled coroutine runs it too): the one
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
        )

    /** The system ends a mediaProcessing service after its time limit: cancel and stop at once. */
    override fun onTimeout(startId: Int, fgsType: Int) {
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
