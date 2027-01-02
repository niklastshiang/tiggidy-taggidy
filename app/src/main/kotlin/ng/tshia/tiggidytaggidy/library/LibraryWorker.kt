package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import ng.tshia.tiggidytaggidy.lyrics.HttpLrclibHttp
import ng.tshia.tiggidytaggidy.lyrics.LrclibClient
import ng.tshia.tiggidytaggidy.models.lyricsModelUpkeep
import ng.tshia.tiggidytaggidy.pipeline.LyricsLater
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.ServiceBreaker
import ng.tshia.tiggidytaggidy.pipeline.ServiceDoors
import ng.tshia.tiggidytaggidy.pipeline.SongAtWork
import ng.tshia.tiggidytaggidy.pipeline.alignmentStep
import ng.tshia.tiggidytaggidy.pipeline.canWriteNow
import ng.tshia.tiggidytaggidy.pipeline.checking
import ng.tshia.tiggidytaggidy.pipeline.forgetForRestart
import ng.tshia.tiggidytaggidy.pipeline.genreMoodDue
import ng.tshia.tiggidytaggidy.pipeline.guardingLyrics
import ng.tshia.tiggidytaggidy.pipeline.itemsThere
import ng.tshia.tiggidytaggidy.pipeline.lookupsMayUseAnyNetwork
import ng.tshia.tiggidytaggidy.pipeline.loudnessDue
import ng.tshia.tiggidytaggidy.pipeline.maestPath
import ng.tshia.tiggidytaggidy.pipeline.nameCleaning
import ng.tshia.tiggidytaggidy.pipeline.namesDue
import ng.tshia.tiggidytaggidy.pipeline.ownTextsWaiting
import ng.tshia.tiggidytaggidy.pipeline.qualityDue
import ng.tshia.tiggidytaggidy.pipeline.selfLibrary
import ng.tshia.tiggidytaggidy.pipeline.songExtras
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.pipeline.tempoDue
import ng.tshia.tiggidytaggidy.shell.backup.settleRestoredFolders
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
 * that ends unplugged with [workLeft] queues one run that waits for the charger, and a run with
 * songs whose lookups wait ([networkWaits]) one that waits for a network. [pluggedIn] is read after
 * the run, not taken from the run's own reading, because the phone may have been unplugged
 * meanwhile. A failed run is logged and still ends in success: the next trigger run is appended to
 * this one and would be dropped with it otherwise.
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
    /**
     * Whether a service did not answer in this run and songs are due for it ([failedAndDue] of the
     * factory): a run that ends plugged in then asks again later (library-36, SPEC-library).
     */
    private val failedAndDue: () -> Boolean = { false },
    /**
     * Whether the owner allowed the lookups of a run to use a network with a data limit: of one
     * they started (manual), or of every run (SPEC-work-offline 6).
     */
    private val meteredAllowed: (manual: Boolean) -> Boolean = { false },
    private val wallClock: () -> Long = System::currentTimeMillis,
    /** The count of the retries asked for a service that did not answer (SPEC-status F1). */
    private val chain: RetryChain = RetryChain.of(context),
    /** Removes an old model and asks for a missing one; it does not throw (SPEC-lyrics-speed). */
    private val keepModels: () -> Unit = {},
    /** Whether songs wait for a network their lookups may use (SPEC-work-offline 4). */
    private val networkWaits: () -> Boolean = { false },
    /** Whether the lookups of this run may use the network there is now (SPEC-work-offline 2). */
    private val networkAllows: () -> Boolean = { false },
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
            // Every run that is not itself a retry starts the count again (SPEC-status F1).
            if (LibraryScheduler.CHARGING_TAG !in tags) resetChain()
            try {
                undoUnfinishedWrites()
                // Before the run, which may end for a missing permission.
                keepModels()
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
                    } else if (plugged && serviceDidNotAnswer()) {
                        // A service that did not answer is asked again, later each time and at
                        // most three times in a row, whatever the run's origin (library-36,
                        // SPEC-status F1; the count is [RetryChain]).
                        val wait = nextRetry()
                        if (wait != null) {
                            scheduler.enqueueWhenCharging(
                                successor = LibraryScheduler.CHARGING_TAG in tags,
                                delayed = true,
                                delayMinutes = wait,
                            )
                            followUp = JournalFollowUp.CHARGING
                        } else {
                            whyNot = JournalWhyNot.RETRIES_USED
                        }
                    } else {
                        if (plugged) resetChain()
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
            if (
                outcome != null && outcome !is RunOutcome.PermissionMissing && songsWaitForNetwork()
            ) {
                val successor = LibraryScheduler.LOOKUPS_TAG in tags
                // The owner's run for the lookups had a network it may use and songs wait all the
                // same: the next one is an automatic one, or it would come back on battery every
                // 15 minutes.
                val stillManual = manual && !(successor && networkAllows())
                scheduler.enqueueForLookups(
                    stillManual,
                    successor = successor,
                    anyNetwork = meteredAllowed(stillManual),
                )
                if (followUp == JournalFollowUp.NONE) {
                    followUp = JournalFollowUp.NETWORK
                    whyNot = null
                }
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

    /**
     * The wait of the next retry; null when the chain is used up. A count that cannot be kept asks
     * as the first.
     */
    private fun nextRetry(): Long? =
        try {
            chain.next(
                try {
                    leftNow().total()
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
            chain.reset()
        } catch (e: Exception) {
            Log.w(TAG, "the count of the retries could not be reset: $e", e)
        }
    }

    /** [failedAndDue]; a read that throws says no (the next trigger asks again), and is logged. */
    private fun serviceDidNotAnswer(): Boolean =
        try {
            failedAndDue()
        } catch (e: Exception) {
            Log.w(TAG, "whether a service did not answer could not be read: $e", e)
            false
        }

    /** [networkWaits]; a read that throws says no (the next run asks again), and is logged. */
    private fun songsWaitForNetwork(): Boolean =
        try {
            networkWaits()
        } catch (e: Exception) {
            Log.w(TAG, "the songs that wait for a network could not be read: $e", e)
            false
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
    /**
     * The doors of the services and the songs that wait for LRCLIB: the process's one holder, so
     * that the status card reads what a run left (SPEC-status 7). A new run resets them
     * ([startOfRun]).
     */
    internal val doors = ServiceDoors.shared.also { it.network.connect(context) }
    private val breaker by lazy { doors.breaker }
    internal val lyricsLater = doors.lyricsLater
    private val atWork = SongAtWork.shared
    private val extras by lazy { songExtras(context, database, queue, breaker, atWork) }
    private val pipeline by lazy {
        val lrclib = LrclibClient(breaker.checking(HttpLrclibHttp()))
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
            ownText = OwnersLyrics(database)::has,
            lyricsLater = lyricsLater,
            atWork = atWork,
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
     * or loudness is to be measured or whose file is to be checked for damage and fake quality or
     * whose genre or mood is to be found ([workLeft]). The genre's lookups need no charger; the
     * songs counted here are those with any such work left, so that a run waits for the charger for
     * the mood. The songs only the service can hear for their genre ([GenreMoodDue.toHear], which
     * `songs` does not name) count too, while the MAEST file is ready; without it nothing can hear
     * them (SPEC-genre-mood 9).
     */
    internal fun workLeft(db: QueueDatabase = database): Boolean {
        val backlog = existingSongsStore(context).workOnExisting
        // A song that waits for the app's write grant is no work for a charger: nothing can be
        // done with it until the app is opened (SPEC-write-grants 3).
        val asleep = SongQueue(db).waitingUris()
        val failed = { failedAndDue(breaker, lyricsLater) { extras.due() - asleep } }
        return workLeft(SongQueue(db), backlog, failed) {
            val lyrics =
                ownTextsWaiting(context, db).size +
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
                    (loudnessDue(context, db).songs(backlog) - asleep).size +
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
     * Whether a service did not answer in the run that just ended and songs are due for it
     * ([failedAndDue] over the process's doors): the run's retry while plugged in asks it.
     */
    internal fun failedNow(): Boolean {
        val asleep = queue.waitingUris()
        return failedAndDue(breaker, lyricsLater) { extras.due() - asleep }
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

    /**
     * The songs whose damage check is due and can be done now: only while the phone is plugged in
     * (as `QualityStep` checks), so an unplugged run does not take a left-alone song for a check it
     * cannot do (SPEC-status 2a, review fix F15).
     */
    private fun damageCheckDue(context: Context, database: QueueDatabase): Set<Uri> =
        if (readPluggedIn(context)) {
            qualityDue(database).songs(existingSongsStore(context).workOnExisting).toSet()
        } else {
            emptySet()
        }

    /**
     * The songs with work that asks no service (SPEC-work-offline 3): names to clean, a genre or a
     * mood found and not written yet, and at the charger the mood, the tempo, the loudness and the
     * check of the file.
     */
    private fun workWithoutLookups(): Set<Uri> = buildSet {
        addAll(namesDue.songs())
        val plugged = readPluggedIn(context)
        addAll(
            genreMoodDue(context, database).songs(withoutCharger = !plugged, withoutLookups = true),
        )
        if (plugged) addAll(toMeasure())
    }

    private fun toMeasure(): Set<Uri> = buildSet {
        addAll(tempoDue(context, database).songs())
        addAll(loudnessDue(context, database).songs())
        addAll(qualityDue(database).songs())
    }

    /** Why the songs of a run are in it (SPEC-why-again 3); what only a charger measures, there. */
    internal fun reasonsOf(waiting: LibraryRun.Waiting): Map<RunReason, Int> {
        val measure =
            if (readPluggedIn(context)) {
                toMeasure() + genreMoodDue(context, database).songs(withoutLookups = true)
            } else {
                emptySet()
            }
        val again =
            if (settingsStore(context).lyricsWanted) {
                memory.missesDue(LocalDate.now().toEpochDay())
            } else {
                emptySet()
            }
        return RunReasonSets(
                firstTime = queue.unremembered() - waiting.ended,
                lyricsAgain = again,
                measure = measure,
                lookUp = waiting.due,
            )
            .count(waiting.songs)
    }

    /** One run of the job on the real dependencies; [permissions] is a parameter for tests. */
    internal fun libraryRun(
        permissions: () -> PermissionState = { readPermissionState(context) },
    ): LibraryRun =
        LibraryRun(
            MediaIndex(mediaSource, queue),
            queue,
            // The view behind the status card shows the song in hand (SPEC-studio-view 3).
            atWork.showing(currentSink()),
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
            restarted = forgetForRestart(context, database),
            // Other work on a song (tags, cover, names) is [moreToDo]: the run keeps those. A file
            // not yet checked for damage is read once even when it failed (SPEC-quality-check 8).
            notDue = {
                memory.notDue(
                    LocalDate.now().toEpochDay(),
                    settingsStore(context).lyricsWanted,
                ) - damageCheckDue(context, database)
            },
            // The pipeline reads a failed or taken-back song for its damage check and nothing else.
            leftAlone = { memory.leftAlone() - damageCheckDue(context, database) },
            network = doors.network,
            workWithoutLookups = ::workWithoutLookups,
            reasons = ::reasonsOf,
            stretchReasons = RunProgress.shared::stretchReasons,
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
            {
                settleRestoredFolders(context)
                restoreInterruptedWrites(context)
            },
            { noticeRunEnded(context) },
            journal = { journal.append(it) },
            leftNow = { songsLeftNow(context, database) },
            closedDoors = {
                doors.closed().map { it.service.name }
            },
            failedAndDue = { failedNow() },
            meteredAllowed = { manual -> lookupsMayUseAnyNetwork(context, manual) },
            keepModels = { lyricsModelUpkeep(context).run() },
            networkWaits = {
                queue.networkWaitingUris(existingSongsStore(context).workOnExisting).isNotEmpty()
            },
            networkAllows = doors.network::mayAsk,
        ) { manual ->
            afterRun.run(manual)
        }
    }
}

/**
 * Whether songs are left for a run that has a charger: any song queued (new ones only without
 * [includeBacklog]), or [waiting] songs, which `pipeline` counts (the songs waiting for their
 * lyrics, those to check and those to measure). A song set aside counts too (SPEC-library, "A retry
 * also while plugged in"; SPEC-status F5), with the same filter: the run for the charger tries it
 * again, and its successor's wait bounds how often.
 */
fun workLeft(
    queue: SongQueue,
    includeBacklog: Boolean,
    failedAndDue: () -> Boolean = { false },
    waiting: () -> Int,
): Boolean =
    queue.next(1, includeBacklog).isNotEmpty() ||
        queue.setAsideCount(includeBacklog) > 0 ||
        waiting() > 0 ||
        failedAndDue()
