package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.library.readBatteryPercent
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.library.songsLeftNow
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * `pipeline`'s step after each run of the job with the real battery check, plug state, model files,
 * lyrics setting and service start.
 */
fun alignmentStep(
    context: Context,
    memory: PipelineMemory,
    start: (Context, Boolean) -> Unit = AlignmentService::start,
): AfterRun {
    val genre = genreHearing(context, QueueDatabase.shared(context))
    val canWrite = canWriteNow(context)
    return AfterRun(
        BatteryCheck(
            { songsToAlign(context, memory, canWrite) },
            { readBatteryExempt(context) },
            BatteryNotifier(context),
            { genreWaiting(context, memory, genre, canWrite) },
        ),
        { readPluggedIn(context) },
        { modelStore(context).state().values.all { it == FileState.Ready } },
        { manual -> start(context, manual) },
        { settingsStore(context).lyricsWanted },
        { manual -> journalRefusal(context, manual) },
        { songsToHear(context, genre, canWrite) },
        { ownTextsToTime(context, QueueDatabase.shared(context)).size },
        { readBatteryPercent(context) },
    )
}

/**
 * The owner's own texts that wait and that the app may write into their songs now, whatever the
 * models say: work left for the service (SPEC-own-lyrics 5). An owner's write needs the system's
 * grant in both modes.
 */
fun ownTextsWaiting(context: Context, database: QueueDatabase): List<OwnTextSong> {
    val waiting = OwnersLyrics(database).waiting()
    if (waiting.isEmpty()) return waiting
    val granted = MediaStoreFiles(context).hasWriteGrant(waiting.map { it.song.uri }).toSet()
    return waiting.filter { it.song.uri in granted }
}

/** Those of [ownTextsWaiting] that can get their times now: with their own, or with the models. */
fun ownTextsToTime(context: Context, database: QueueDatabase): List<OwnTextSong> {
    val waiting = ownTextsWaiting(context, database)
    if (waiting.isEmpty()) return waiting
    val models = modelStore(context).state().values.all { it == FileState.Ready }
    return if (models) waiting else waiting.filter { parseLrc(it.text) != null }
}

private fun songsToAlign(context: Context, memory: PipelineMemory, canWrite: (Song) -> Boolean) =
    ownTextsWaiting(context, QueueDatabase.shared(context)).size +
        if (settingsStore(context).lyricsWanted) memory.toAlign(canWrite = canWrite) else 0

/**
 * The row of a start the system refused (SPEC-status F3): the service's kind, outcome "refused",
 * the counts of the songs left; no text of the refusal. It never throws.
 */
private fun journalRefusal(context: Context, manual: Boolean) {
    val db = QueueDatabase.shared(context)
    val now = System.currentTimeMillis()
    RunJournal(db)
        .append(
            JournalRow(
                kind = JournalKind.SERVICE,
                started = now,
                ended = now,
                manual = manual,
                outcome = AlignmentService.REFUSED,
                left = songsLeftNow(context, db),
            ),
        )
}

/**
 * Whether the service has work left: the songs the step after a run counts for it (to align while
 * lyrics are wanted, to hear for their genre), without that step's battery notice and whatever the
 * plug, the models and the battery setting say (SPEC-pipeline, "When the service ends with work
 * left").
 */
fun serviceWorkLeft(context: Context, memory: PipelineMemory): Boolean {
    val canWrite = canWriteNow(context)
    val genre = genreHearing(context, QueueDatabase.shared(context))
    return songsToAlign(context, memory, canWrite) +
        genreWaiting(context, memory, genre, canWrite) > 0
}

/**
 * The songs that wait to be heard for their genre and not also for their alignment (a song that
 * waits for both is counted once, with the alignment); none while the MAEST file is not ready.
 */
private fun genreWaiting(
    context: Context,
    memory: PipelineMemory,
    genre: GenreHearing,
    canWrite: (Song) -> Boolean,
): Int {
    val own = ownTextsWaiting(context, QueueDatabase.shared(context)).map { it.song.uri }
    val aligning =
        if (settingsStore(context).lyricsWanted) {
            (memory.waiting().map { it.song.uri } +
                    memory.checks().map { it.song.uri } +
                    memory.aligned().map { it.song.uri })
                .toSet()
        } else {
            emptySet()
        }
    return songsToHear(context, genre, canWrite, except = aligning + own)
}

/** The songs that wait to be heard for their genre, without those in [except]. */
private fun songsToHear(
    context: Context,
    genre: GenreHearing,
    canWrite: (Song) -> Boolean,
    except: Set<Uri> = emptySet(),
): Int {
    // A song that waits for the app's write grant is no work for the service (SPEC-write-grants 3).
    val asleep = SongQueue(QueueDatabase.shared(context)).waitingUris()
    return genre.pending(existingSongsStore(context).workOnExisting).count {
        it.song.uri !in except && it.song.uri !in asleep && canWrite(it.song)
    }
}

/**
 * The owner's "Synchronise now" (SPEC-app-shell, *The list*; SPEC-pipeline, *The service's loop*).
 * The manual run is a state that lives in two places and nowhere else: the one-time run of the job
 * ([LibraryScheduler.enqueueManual], its own network rules stay), whose step after the run may
 * start the alignment service unplugged, and the service's start intent, which tells its loop to go
 * on unplugged until the charge is low. Both end by themselves, the service with its loop, the work
 * request with the work; nothing is stored, so no restart can leave it on. The alignment of the
 * songs that already wait starts at once, without waiting for the job's network.
 */
class ManualSync(
    private val scheduler: LibraryScheduler,
    private val alignment: AfterRun,
    private val meteredAllowed: () -> Boolean = { false },
) {
    /**
     * Starts the run. [AfterRun] may touch the database, so call this off the main thread. Songs
     * that get their text from this run's lookups are aligned too: the service reads the memory
     * before every song, and the job's own step starts it again if it has already ended.
     */
    fun start() {
        scheduler.enqueueManual(anyNetwork = meteredAllowed())
        alignment.run(manual = true)
    }

    companion object {
        /** [ManualSync] on the real work manager and the real alignment step. */
        fun of(context: Context, memory: PipelineMemory): ManualSync =
            ManualSync(
                LibraryScheduler(WorkManager.getInstance(context)),
                alignmentStep(context, memory),
            ) {
                settingsStore(context).manualMetered
            }
    }
}
