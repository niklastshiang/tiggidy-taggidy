package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import ng.tshia.tiggidytaggidy.lyrics.HttpLrclibHttp
import ng.tshia.tiggidytaggidy.lyrics.LrclibClient
import ng.tshia.tiggidytaggidy.pipeline.LyricsLater
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.Service
import ng.tshia.tiggidytaggidy.pipeline.ServiceBreaker
import ng.tshia.tiggidytaggidy.pipeline.alignmentStep
import ng.tshia.tiggidytaggidy.pipeline.canWriteNow
import ng.tshia.tiggidytaggidy.pipeline.genreMoodDue
import ng.tshia.tiggidytaggidy.pipeline.guardingLyrics
import ng.tshia.tiggidytaggidy.pipeline.itemsThere
import ng.tshia.tiggidytaggidy.pipeline.maestPath
import ng.tshia.tiggidytaggidy.pipeline.nameCleaning
import ng.tshia.tiggidytaggidy.pipeline.namesDue
import ng.tshia.tiggidytaggidy.pipeline.qualityDue
import ng.tshia.tiggidytaggidy.pipeline.selfLibrary
import ng.tshia.tiggidytaggidy.pipeline.songExtras
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.pipeline.tempoDue
import ng.tshia.tiggidytaggidy.shell.index.IndexRowListener
import ng.tshia.tiggidytaggidy.shell.index.IndexingLibrary
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.owner.noticeRunEnded
import ng.tshia.tiggidytaggidy.shell.owner.sweepWhatWaits
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * The background job: one [LibraryRun], a follow-up run when the work budget cut it short (a
 * continuation, tagged [LibraryScheduler.CONTINUATION_TAG]: skipped songs are not queued again, and
 * a manual run's follow-up stays manual), then the trigger is registered again. An automatic run
 * that ends unplugged with [workLeft] queues one run that waits for the charger. [pluggedIn] is
 * read after the run, not taken from the run's own reading, because the phone may have been
 * unplugged meanwhile. A failed run is logged and still ends in success: the next trigger run is
 * appended to this one and would be dropped with it otherwise.
 */
class LibraryWorker(
    context: Context,
    params: WorkerParameters,
    private val newRun: () -> LibraryRun,
    private val scheduler: LibraryScheduler,
    private val notice: PermissionNotice,
    private val pluggedIn: () -> Boolean,
    private val workLeft: () -> Boolean,
    private val restoreWrites: suspend () -> Unit = {},
    /** The end of the run, for the notification about suggestions (app-shell-77). */
    private val runEnded: () -> Unit = {},
    /** Writes the row of the run's end (SPEC-status 9). */
    private val journal: (JournalRow) -> Unit = {},
    /** How many songs are left, in the groups of the journal. */
    private val leftNow: () -> JournalCounts = { JournalCounts() },
    /** The names of the services whose door is closed now. */
    private val closedDoors: () -> List<String> = { emptyList() },
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val afterRun: (manual: Boolean) -> Unit = {},
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val manual = LibraryScheduler.MANUAL_TAG in tags
        val continuation = LibraryScheduler.CONTINUATION_TAG in tags
        val started = wallClock()
        var outcome: RunOutcome? = null
        var ending = Ending.FAILED
        var followUp = JournalFollowUp.NONE
        var whyNot: JournalWhyNot? = null
        try {
            try {
                undoUnfinishedWrites()
                outcome = newRun().run(manual, continuation)
                ending = Ending.RAN
            } catch (e: CancellationException) {
                ending = Ending.CANCELLED
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "library run failed: ${e.message}", e)
            } finally {
                // The index is refreshed by now (the run's row listener); open screens read again.
                RunSignal.emit()
                // The run is over, whatever came of it: the one place the job may announce. Nothing
                // it does may turn the run into a failed one.
                try {
                    runEnded()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "the notice at the end of the run failed: $e", e)
                }
            }
            when (outcome) {
                null -> whyNot = if (ending == Ending.FAILED) JournalWhyNot.RUN_FAILED else null
                is RunOutcome.PermissionMissing -> {
                    notice.show(outcome.missing)
                    whyNot = JournalWhyNot.PERMISSION_MISSING
                }
                else -> {
                    notice.clear()
                    // `pipeline`'s step after a run: the battery notice, the alignment service.
                    afterRun(manual)
                    val plugged = pluggedIn()
                    if (!manual && !plugged && workLeft()) {
                        scheduler.enqueueWhenCharging(
                            successor = LibraryScheduler.CHARGING_TAG in tags,
                        )
                        followUp = JournalFollowUp.CHARGING
                    } else {
                        whyNot =
                            when {
                                manual -> JournalWhyNot.MANUAL
                                plugged -> JournalWhyNot.PLUGGED
                                else -> JournalWhyNot.NOTHING_LEFT
                            }
                    }
                }
            }
            if (outcome is RunOutcome.HandedOver && outcome.stop == StopReason.BUDGET) {
                // A running unique work must not be replaced by itself.
                val policy =
                    if (LibraryScheduler.FOLLOW_UP_TAG in tags) {
                        ExistingWorkPolicy.APPEND_OR_REPLACE
                    } else {
                        ExistingWorkPolicy.KEEP
                    }
                scheduler.enqueueFollowUp(policy, manual, continuation = true)
                followUp = JournalFollowUp.FOLLOW_UP
                whyNot = null
            }
            if (LibraryScheduler.TRIGGER_TAG in tags) {
                // The trigger work is running now, so it must not be replaced by itself.
                scheduler.enqueueTrigger(ExistingWorkPolicy.APPEND_OR_REPLACE)
            } else {
                // A periodic run brings back a trigger that was lost (KEEP leaves a waiting one
                // alone).
                scheduler.enqueueTrigger(ExistingWorkPolicy.KEEP)
            }
            return Result.success()
        } finally {
            writeJournal(started, manual, outcome, ending, followUp, whyNot)
        }
    }

    private enum class Ending {
        RAN,
        FAILED,
        CANCELLED,
    }

    /**
     * The row of this run's end (SPEC-status 9, 10). Nothing in it may fail the run: the counts and
     * the doors that cannot be read are unknown, and a write that fails is logged.
     */
    private fun writeJournal(
        started: Long,
        manual: Boolean,
        outcome: RunOutcome?,
        ending: Ending,
        followUp: JournalFollowUp,
        whyNot: JournalWhyNot?,
    ) {
        try {
            val counts =
                try {
                    leftNow()
                } catch (e: Exception) {
                    Log.w(TAG, "the songs left could not be counted for the journal: $e", e)
                    JournalCounts()
                }
            val closed =
                try {
                    closedDoors()
                } catch (e: Exception) {
                    Log.w(TAG, "the closed services could not be read for the journal: $e", e)
                    emptyList()
                }
            val handed = outcome as? RunOutcome.HandedOver
            journal(
                JournalRow(
                    kind = JournalKind.JOB,
                    started = started,
                    ended = wallClock(),
                    manual = manual,
                    outcome =
                        when {
                            outcome is RunOutcome.PermissionMissing -> "PermissionMissing"
                            outcome is RunOutcome.QueuedOnly -> "QueuedOnly"
                            outcome is RunOutcome.HandedOver -> "HandedOver"
                            ending == Ending.CANCELLED -> "cancelled"
                            else -> "failed"
                        },
                    stop = handed?.stop?.name,
                    done = handed?.done ?: 0,
                    left = counts,
                    followUp = followUp,
                    whyNot = whyNot,
                    closed = closed,
                ),
            )
        } catch (e: Exception) {
            Log.w(TAG, "the run journal could not be written: $e", e)
        }
    }

    /**
     * A write that did not end is undone before any other work (SPEC-library, library-15). A
     * failure here is logged: it must not stop the job for good, and the rows stay for the next
     * start.
     */
    private suspend fun undoUnfinishedWrites() {
        try {
            restoreWrites()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "unfinished writes could not be undone: $e", e)
        }
    }

    private companion object {
        const val TAG = "TiggidyLibrary"
    }
}

/**
 * Builds [LibraryWorker] with the real dependencies; other classes are left to WorkManager. One
 * queue database (the queue and `pipeline`'s memory) and one LRCLIB client (its rate limit spans
 * lookups) serve every run of the process.
 */
class LibraryWorkerFactory(private val context: Context) : WorkerFactory() {
    private val database by lazy { QueueDatabase.shared(context) }
    private val queue by lazy { SongQueue(database) }
    private val progress by lazy { ProgressToAll(RunProgress.shared, ProgressNotifier(context)) }
    private val journal by lazy { RunJournal(database) }
    private val notice by lazy { PermissionNotifier(context) }
    private val mediaSource by lazy { MediaStoreSource(context) }
    private val memory by lazy { PipelineMemory(database) }
    private val indexer by lazy { songIndexer(context) }
    /** The services that did not answer in this run; a new run asks them again. */
    private val breaker by lazy { ServiceBreaker() }
    /** The songs whose lyrics wait for a service that did not answer in this run. */
    internal val lyricsLater = LyricsLater()
    private val extras by lazy { songExtras(context, database, queue, breaker) }
    private val pipeline by lazy {
        val lrclib = LrclibClient(HttpLrclibHttp())
        Pipeline(
            selfLibrary(
                context,
                database,
                IndexingLibrary(
                    MediaLibrary(MediaStoreFiles(context), queue, writeGuard(context)),
                    indexer,
                ),
            ),
            breaker.guardingLyrics(lrclib::lookup),
            memory,
            lyricsWanted = { settingsStore(context).lyricsWanted },
            checkWanted = { settingsStore(context).checkLyrics },
            extras = extras,
            cleaning = nameCleaning(context),
            there = itemsThere(context, database),
            lyricsLater = lyricsLater,
        )
    }
    private val namesDue by lazy { namesDue(context, database) }
    private val afterRun by lazy { alignmentStep(context, memory) }

    /**
     * Whether a service that did not answer in this run ([breaker]) leaves songs with work due
     * ([due]: those whose names or cover are still to be asked for). Such songs are not queued (a
     * service that is down is no fault of the song), so they are work left for the charger on their
     * own account; the job asks again at its next run, with one probe of the service first. So are
     * the songs whose lyrics wait for LRCLIB ([lyricsLater], noted by `Pipeline`; a door need not
     * be closed for that: one failed request is enough), the only item this counts by the song and
     * not by the door.
     */
    internal fun failedAndDue(
        breaker: ServiceBreaker,
        lyricsLater: LyricsLater = LyricsLater(),
        due: () -> Collection<android.net.Uri>,
    ): Boolean = !lyricsLater.isEmpty() || (breaker.anyClosed() && due().isNotEmpty())

    /**
     * Whether work is left that only a charger lets go on: queued songs the run could not hand
     * over, songs waiting for alignment or to check while lyrics are wanted, or songs whose tempo
     * is to be measured or whose file is to be checked for damage and fake quality or whose genre
     * or mood is to be found ([workLeft]). The genre's lookups need no charger; the songs counted
     * here are those with any such work left, so that a run waits for the charger for the mood. The
     * songs only the service can hear for their genre ([GenreMoodDue.toHear], which `songs` does
     * not name) count too, while the MAEST file is ready; without it nothing can hear them
     * (SPEC-genre-mood 9).
     */
    internal fun workLeft(db: QueueDatabase = database): Boolean {
        val backlog = existingSongsStore(context).workOnExisting
        // A song that waits for the app's write grant is no work for a charger: nothing can be
        // done with it until the app is opened (SPEC-write-grants 3).
        val asleep = SongQueue(db).waitingUris()
        val failed = { failedAndDue(breaker, lyricsLater) { extras.due() - asleep } }
        return workLeft(SongQueue(db), backlog, failed) {
            val lyrics =
                if (settingsStore(context).lyricsWanted) {
                    PipelineMemory(db).toAlign(backlog, canWriteNow(context))
                } else {
                    0
                }
            if (lyrics > 0) {
                lyrics
            } else {
                val due = genreMoodDue(context, db)
                (tempoDue(context, db).songs(backlog) - asleep).size +
                    (qualityDue(db).songs(backlog) - asleep).size +
                    (due.songs(backlog) - asleep).size +
                    (if (maestPath(context) != null) {
                        due.toHear(backlog).count { it.uri !in asleep }
                    } else {
                        0
                    })
            }
        }
    }

    /**
     * How many songs are left, in the groups of the run journal (SPEC-status 9); a group that
     * cannot be read is null. "Waiting for the app" is the queue's songs that wait for a grant (no
     * check per song: Claude's choice, library-34); the card's own count is read elsewhere.
     */
    internal fun leftNow(db: QueueDatabase = database): JournalCounts {
        val backlog = existingSongsStore(context).workOnExisting
        val queue = SongQueue(db)
        val asleep by lazy { queue.waitingUris() }
        fun read(what: String, count: () -> Int): Int? =
            try {
                count()
            } catch (e: Exception) {
                Log.w("TiggidyLibrary", "$what could not be counted for the journal: $e", e)
                null
            }
        val lyrics = settingsStore(context).lyricsWanted
        val memory = PipelineMemory(db)
        return JournalCounts(
            queued = read("queued") { queue.toHandOver(backlog) },
            toAlign =
                read("to align") {
                    if (lyrics) {
                        val canWrite = canWriteNow(context)
                        memory.waiting(backlog).count { canWrite(it.song) } +
                            memory.aligned(backlog).count { canWrite(it.song) }
                    } else {
                        0
                    }
                },
            toCheck =
                read("to check") {
                    if (lyrics) {
                        val canWrite = canWriteNow(context)
                        memory.checks(backlog).count { canWrite(it.song) }
                    } else {
                        0
                    }
                },
            tempo = read("tempo") { (tempoDue(context, db).songs(backlog) - asleep).size },
            quality = read("quality") { (qualityDue(db).songs(backlog) - asleep).size },
            genreMood =
                read("genre and mood") {
                    val due = genreMoodDue(context, db)
                    (due.songs(backlog) - asleep).size +
                        (if (maestPath(context) != null) {
                            due.toHear(backlog).count { it.uri !in asleep }
                        } else {
                            0
                        })
                },
            setAside = read("set aside") { queue.setAsideCount() },
            waitingForTheApp = read("waiting for the app") { asleep.size },
        )
    }

    /** What a new run does before it looks at a song. */
    internal fun startOfRun() {
        UndoSteps(database).nextRun()
        // A song still without an answer is noted again by this run.
        lyricsLater.clear()
        suggestionStore(context, database).sweep()
        // Also the doors of the outside services (GenreMoodStep.newRun).
        extras.newRun()
    }

    /** One run of the job on the real dependencies; [permissions] is a parameter for tests. */
    internal fun libraryRun(
        permissions: () -> PermissionState = { readPermissionState(context) },
    ): LibraryRun =
        LibraryRun(
            MediaIndex(mediaSource, queue),
            queue,
            currentSink(),
            mediaSource::exists,
            permissions,
            { readPluggedIn(context) },
            { WorkBudget(SystemClock::elapsedRealtime) },
            progress,
            { existingSongsStore(context).workOnExisting },
            IndexRowListener(indexer),
            { readBatteryPercent(context) },
            { memory.takeBackAttempt(it.uri) },
            ::startOfRun,
            { (extras.due() + namesDue.songs()).distinct() },
            sweep = { mayContinue -> sweepWhatWaits(context, mayContinue) },
            hasGrant = { MediaStoreFiles(context).hasWriteGrant(it) },
            stretchDone = RunProgress.shared::stretchDone,
        )

    /** The variant sink (debug switch on) or `pipeline`; read again for every new run. */
    internal fun currentSink(): SongSink = variantSongSink(context) ?: pipeline

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != LibraryWorker::class.java.name) return null
        val newRun = { libraryRun() }
        return LibraryWorker(
            appContext,
            workerParameters,
            newRun,
            LibraryScheduler(WorkManager.getInstance(context)),
            notice,
            { readPluggedIn(context) },
            { workLeft() },
            { restoreInterruptedWrites(context) },
            { noticeRunEnded(context) },
            journal = { journal.append(it) },
            leftNow = { leftNow() },
            closedDoors = {
                Service.entries.filter { breaker.reasonClosed(it) != null }.map { it.name }
            },
        ) { manual ->
            afterRun.run(manual)
        }
    }
}

/**
 * Whether songs are left for a run that has a charger: any song queued (new ones only without
 * [includeBacklog]), or [waiting] songs, which `pipeline` counts (the songs waiting for their
 * lyrics, those to check and those to measure).
 */
fun workLeft(
    queue: SongQueue,
    includeBacklog: Boolean,
    failedAndDue: () -> Boolean = { false },
    waiting: () -> Int,
): Boolean = queue.next(1, includeBacklog).isNotEmpty() || waiting() > 0 || failedAndDue()
