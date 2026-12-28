package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.GUARD_RESERVE_BYTES
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches

/**
 * "Accept all" (SPEC-suggestions 10, library-32), below the screens: the question's numbers
 * ([askAcceptAll]), the record of a run in two files ([AcceptAllStore]), the run itself
 * ([AcceptAllRun]), its start ([AcceptAllStarter]) and the work that carries it
 * ([AcceptAllWorker]). The buttons, the question and the card are app-shell-75.
 */

/**
 * The numbers the question of "Accept all" names. [toWrite] are the songs with a suggestion that
 * fills or mends, in scope and at the stamp the index holds: the songs the run will write, and
 * those "Switching to automatic" names (SPEC-suggestions 7). [onlyDiffers] are the songs that,
 * apart from them, have nothing but differences and are left as they are.
 */
data class AcceptAllNumbers(val toWrite: Int, val onlyDiffers: Int)

/**
 * One song of the plan: the [stamp] its suggestions were found for and what the owner confirms for
 * it, per item the SHA-256 of the suggested value (the value itself may be a whole lyrics text).
 * The run reads the stamp from the index again when it comes to the song (the file may have changed
 * since the question); the plan's stamp is kept for its size, which tells whether the volume could
 * take the smallest song left when songs are refused for room.
 */
data class PlannedSong(val uri: Uri, val stamp: FileStamp, val items: Map<SuggestionItem, String>)

/**
 * What "Accept all" would write when the owner confirms: the fills and mends of every song of the
 * index, by song, item and value, as they wait at the moment the question was asked
 * (SPEC-suggestions 10; what joins after is not taken). A difference is never in it.
 */
class AcceptAllPlan(val songs: List<PlannedSong>, val onlyDiffers: Int) {
    /** The numbers of the question. */
    val numbers: AcceptAllNumbers
        get() = AcceptAllNumbers(songs.size, onlyDiffers)
}

private fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") {
        "%02x".format(it)
    }

/**
 * The plan of what waits now: one query over the suggestions, the index and the queue, and no file
 * of music is opened. A song counts only at the stamp the index holds for it; a song out of scope,
 * gone, or whose file changed since (its rows are inert) is not counted at all.
 */
fun askAcceptAll(
    suggestions: Suggestions,
    switches: CoverSwitches = CoverSwitches(fill = true, improve = true),
): AcceptAllPlan {
    var onlyDiffers = 0
    val songs = mutableListOf<PlannedSong>()
    // A cover row the switches do not want is no suggestion of the card and no write of the plan
    // (review fix F6): the card's numbers, this plan and the automatic sweep agree.
    val waiting =
        suggestions.waitingInTheIndex().filter {
            it.item != SuggestionItem.COVER || switches.wants(it.kind)
        }
    for ((uri, rows) in waiting.groupBy { it.uri }) {
        val writes = rows.filter { it.kind != SuggestionKind.DIFFERS }
        if (writes.isEmpty()) {
            onlyDiffers++
        } else {
            songs +=
                PlannedSong(
                    uri,
                    writes.first().stamp,
                    writes.associate { it.item to sha256(it.after) },
                )
        }
    }
    return AcceptAllPlan(songs, onlyDiffers)
}

/** How a run ends (a run that is cut by its budget or a kill is not over: it goes on). */
enum class AcceptAllEnd {
    /** Every song of the plan has an end. */
    DONE,

    /** The owner tapped "Cancel": stopped between two songs. */
    CANCELLED,

    /**
     * There is no write access to the music files at the start, or after a song was refused the
     * general permission is gone. A single song that is refused does not end the run.
     */
    NO_WRITE_ACCESS,

    /**
     * There was no room for [AcceptAll.STOP_IN_A_ROW] songs in a row, and the volume could not take
     * the smallest song left (twice its size and the guard's reserve).
     */
    NO_ROOM,

    /** The phone is not charging and the charge is low (the rule of every run the owner starts). */
    BATTERY_LOW,

    /**
     * The plan of the run cannot be read (another version, damaged): over, what was written stays.
     */
    UNREADABLE,

    /** Three starts in a row made no progress (the record cannot be kept): over. */
    INTERRUPTED,
}

/** What became of one song of a run; [written] says whether the song was written. */
enum class SongEnd(val written: Boolean) {
    /** The confirmed suggestions are in the file, with one undo step of the run. */
    WRITTEN(true),

    /** The core does not write this kind of file: the lyrics are placed as an .lrc. */
    LRC_ONLY(true),

    /** Nothing that was confirmed waits any more (the owner took it, or somebody else did). */
    NOTHING_WAITING(false),

    /** What waits is not what was confirmed: the value was replaced, or became a difference. */
    CARD_CHANGED(false),

    /** Another program, or the user, changed the file: its suggestions are gone (rule 13). */
    FILE_CHANGED(false),

    /** The song is gone, or cannot be opened. */
    GONE(false),

    /** Write access was refused for this song. */
    REFUSED(false),

    /** A job, the service or an undo held the song at every try. */
    BUSY(false),

    /** The index stayed behind the file's own stamp at every try. */
    BEHIND(false),

    /** No room for the copy and the undo step. */
    NO_ROOM(false),

    /** The edit failed or its check did not pass: the file is as it was. */
    FAILED(false),

    /** An error out of the library: whether the file is as it was is for the repair to settle. */
    UNCLEAR(false),

    /** The kind of file is not written and there are no lyrics to place. */
    UNSUPPORTED(false),
}

/**
 * How far a run is, for a screen that observes it ([AcceptAllProgress.now], or
 * [AcceptAllStore.state] after the process began anew): the [total] of songs, how many were
 * [written], those not written by reason ([notWritten]), the song [inHand] with its [title] while
 * it is worked on, and how the run ended ([end], null while it goes on).
 */
data class AcceptAllState(
    val run: Long,
    val total: Int,
    val written: Int,
    val notWritten: Map<SongEnd, Int>,
    val inHand: Uri?,
    val title: String?,
    val end: AcceptAllEnd?,
) {
    /** Songs with an end. */
    val done: Int
        get() = written + notWritten.values.sum()

    /** Songs a run that ended did not reach. */
    val notReached: Int
        get() = if (end == null) 0 else total - done
}

/**
 * The run as the record says it, unless it is a run that ended having written and has no step left
 * in the undo store: its songs were taken back (the take-back clears the record after it, and a
 * death between the two leaves it here). Such a record is forgotten, and the card does not come
 * back. A run that wrote nothing has no steps and is not told by this.
 *
 * The undo store is asked outside the store's lock (no lock is held while it is read); the record
 * is then forgotten by [AcceptAllStore.forgetRun], which compares the run's number under the lock,
 * so a run that began meanwhile keeps its record.
 */
fun AcceptAllStore.stateUnlessTakenBack(hasStepOfRun: (Long) -> Boolean): AcceptAllState? {
    val state = state() ?: return null
    if (state.end != null && state.written > 0 && !hasStepOfRun(state.run)) {
        forgetRun(state.run)
        return null
    }
    return state
}

/** The run this process shows live, when it ended, wrote and was taken back, is not shown. */
fun AcceptAllProgress.dropIfTakenBack(hasStepOfRun: (Long) -> Boolean) {
    val live = now.value ?: return
    if (live.end != null && live.written > 0 && !hasStepOfRun(live.run)) clearIf(live)
}

/** The plan of a run cannot be read. */
class UnreadableRun(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A run as the files hold it: its [songs], what became of them ([ends]) and [end] when over. */
class StoredRun(
    val run: Long,
    val startedAt: Long,
    val songs: List<PlannedSong>,
    val ends: Map<Uri, SongEnd>,
    val end: AcceptAllEnd?,
)

/**
 * The record of a run, in two files of [folder] (no database version): `plan`, written whole and
 * renamed into place once, and `log`, one line per song that has an end and a last line for the end
 * of the run, appended and synced one at a time. A line cut off by a death is ignored (the song is
 * done again, which finds nothing left to write). A run is unfinished from [begin] until its end is
 * in the log, whichever process reads it. `cancel` is the owner's tap on "Cancel".
 */
open class AcceptAllStore(private val folder: File) {
    private val plan = File(folder, "plan")
    private val log = File(folder, "log")
    private val cancel = File(folder, "cancel")
    private val tries = File(folder, "tries")

    private fun path() = plan.absolutePath

    /** How the record's files are read; a seam, so that a test can fail a read. */
    @Throws(IOException::class) protected open fun readFile(file: File): String = file.readText()

    private fun stampKey() = "${plan.lastModified()}:${plan.length()}"

    /** The end this process noted for the plan as it is, when the log could not take it. */
    private fun overOf(): AcceptAllEnd? = OVER[path()]?.takeIf { it.first == stampKey() }?.second

    /** Whether a run was begun and has no end yet. */
    fun unfinished(): Boolean =
        synchronized(LOCK) {
            if (!plan.isFile || overOf() != null) return false
            // A log that cannot be read does not say the run is over: it is not taken for over.
            // The run's work (or the start's) reads the same record, finds it unreadable and ends
            // the run as UNREADABLE.
            try {
                readEnd() == null
            } catch (_: UnreadableRun) {
                true
            }
        }

    /**
     * Begins a run: false, and nothing changed, when one is unfinished. What is left of an earlier
     * run that ended goes.
     */
    open fun begin(plan: AcceptAllPlan, run: Long, startedAt: Long): Boolean =
        synchronized(LOCK) {
            if (unfinished()) return false
            folder.mkdirs()
            this.plan.delete()
            log.delete()
            cancel.delete()
            tries.delete()
            OVER.remove(path())
            TRIES.remove(path())
            val temporary = File(folder, "plan.tmp")
            try {
                FileOutputStream(temporary).use { out ->
                    val text = StringBuilder()
                    text.append("v1\t$run\t$startedAt\n")
                    for (song in plan.songs) {
                        text.append(song.uri).append('\t')
                        text.append(song.stamp.size).append('\t')
                        text.append(song.stamp.dateModified).append('\t')
                        text.append(song.stamp.generationModified).append('\t')
                        text.append(
                            song.items.entries.joinToString(";") { "${it.key.name}=${it.value}" },
                        )
                        text.append('\n')
                    }
                    out.write(text.toString().toByteArray())
                    out.fd.sync()
                }
                check(temporary.renameTo(this.plan)) { "cannot rename $temporary" }
            } finally {
                // A disk that was full leaves no half plan behind.
                temporary.delete()
            }
            true
        }

    /**
     * The run as the files hold it, or null when none was begun.
     *
     * @throws UnreadableRun when the plan is there and cannot be read (another version, a number or
     *   an item that does not parse, a line that is cut off, a file that cannot be opened).
     */
    fun load(): StoredRun? =
        synchronized(LOCK) {
            if (!plan.isFile) return null
            val lines =
                try {
                    readFile(plan).split('\n')
                } catch (e: IOException) {
                    throw UnreadableRun("the plan cannot be read", e)
                }
            val header = lines.first().split('\t')
            if (header.size != 3 || header[0] != "v1") {
                throw UnreadableRun("the plan is of another version")
            }
            val songs =
                try {
                    readSongs(lines)
                } catch (e: RuntimeException) {
                    throw UnreadableRun("the plan is damaged", e)
                }
            val ends = linkedMapOf<Uri, SongEnd>()
            var end: AcceptAllEnd? = null
            for (line in logLines()) {
                val part = line.split('\t')
                if (part.size != 2) continue
                if (part[0] == END) {
                    end = AcceptAllEnd.entries.firstOrNull { it.name == part[1] } ?: end
                } else {
                    val songEnd = SongEnd.entries.firstOrNull { it.name == part[1] } ?: continue
                    ends[part[0].toUri()] = songEnd
                }
            }
            val numbers =
                try {
                    header[1].toLong() to header[2].toLong()
                } catch (e: NumberFormatException) {
                    throw UnreadableRun("the header of the plan is damaged", e)
                }
            StoredRun(numbers.first, numbers.second, songs, ends, end ?: overOf())
        }

    private fun readSongs(lines: List<String>): List<PlannedSong> = run {
        val songs =
            lines
                .drop(1)
                .filter { it.isNotEmpty() }
                .map { line ->
                    val part = line.split('\t')
                    PlannedSong(
                        part[0].toUri(),
                        FileStamp(part[1].toLong(), part[2].toLong(), part[3].toLong()),
                        part[4]
                            .split(';')
                            .filter { it.isNotEmpty() }
                            .associate {
                                SuggestionItem.valueOf(it.substringBefore('=')) to
                                    it.substringAfter('=')
                            },
                    )
                }
        songs
    }

    /** [uri] has the [end]; a song recorded again keeps its last. */
    open fun record(uri: Uri, end: SongEnd) = append("$uri\t${end.name}")

    /** The run is over. */
    open fun end(reason: AcceptAllEnd) = append("$END\t${reason.name}")

    /** The owner tapped "Cancel": the run stops between two songs; nothing if none is at work. */
    fun requestCancel() {
        synchronized(LOCK) {
            if (!unfinished()) return
            FileOutputStream(cancel).use { it.fd.sync() }
        }
    }

    /** Whether the plan of the run at work can be read (true when there is none). */
    fun readable(): Boolean =
        try {
            load()
            true
        } catch (_: UnreadableRun) {
            false
        }

    /** The files of the run go; an exception when one cannot. */
    open fun deleteFiles() {
        synchronized(LOCK) {
            for (file in listOf(plan, log, cancel, tries)) {
                if (file.exists() && !file.delete()) throw IOException("cannot delete $file")
            }
        }
    }

    /**
     * Ends the run, whatever the disk says: the end goes into the log; when it cannot, the files of
     * the run go; when they cannot go either, this process counts the run as over (the plan as it
     * is now), so that nothing waits for ever on a record that cannot be kept.
     */
    fun endAnyway(reason: AcceptAllEnd) {
        synchronized(LOCK) {
            try {
                end(reason)
                // An end that cannot be read back is no end: nothing could tell the run is over.
                if (endOfAnyRun() != null) return
                Log.w(TAG, "the end of the run is written but cannot be read back")
            } catch (e: Exception) {
                Log.w(TAG, "the end of the run cannot be written: $e")
            }
            try {
                deleteFiles()
                return
            } catch (e: Exception) {
                Log.w(TAG, "the files of the run cannot be deleted: $e")
            }
            OVER[path()] = stampKey() to reason
        }
    }

    /**
     * Notes a start of the run, which has [done] songs with an end, and says how many starts before
     * it made no progress (the same number of songs done). Kept in the memory of the process and in
     * the file `tries`, when that can be written.
     */
    fun noteStart(done: Int): Int =
        synchronized(LOCK) {
            val before = TRIES[path()] ?: readTries()
            val fruitless = if (before != null && before.second == done) before.first else 0
            val now = (fruitless + 1) to done
            TRIES[path()] = now
            try {
                folder.mkdirs()
                tries.writeText("${now.first}\t${now.second}")
            } catch (e: IOException) {
                Log.w(TAG, "the starts cannot be counted on disk: $e")
            }
            fruitless
        }

    private fun readTries(): Pair<Int, Int>? =
        try {
            tries.readText().split('\t').let { it[0].toInt() to it[1].toInt() }
        } catch (_: Exception) {
            null
        }

    /** Whether "Cancel" was tapped for the run at work. */
    fun cancelRequested(): Boolean = cancel.isFile

    /** How far the run is as the files say it (no song in hand); null when none was begun. */
    fun state(): AcceptAllState? {
        val run =
            try {
                load()
            } catch (_: UnreadableRun) {
                // The plan is gone for good, but its end may be known: the screens say how it
                // ended.
                val end = endOfAnyRun()
                return end?.let { AcceptAllState(0, 0, 0, emptyMap(), null, null, it) }
            } ?: return null
        val written = run.ends.values.count { it.written }
        val not = run.ends.values.filter { !it.written }.groupingBy { it }.eachCount()
        return AcceptAllState(run.run, run.songs.size, written, not, null, null, run.end)
    }

    /** The record of a run that has ended goes; one that has not stays. */
    fun forget() {
        synchronized(LOCK) {
            if (unfinished()) return
            plan.delete()
            log.delete()
            cancel.delete()
            tries.delete()
        }
    }

    /**
     * The record of run [run] goes, when it is the record there is, it has ended and nothing of it
     * is at work: one step under the store's lock, so that a run that began since the record was
     * judged keeps its own. True when it went.
     */
    fun forgetRun(run: Long): Boolean =
        synchronized(LOCK) {
            if (unfinished()) return false
            val there =
                try {
                    state()
                } catch (_: UnreadableRun) {
                    null
                }
            if (there == null || there.run != run || there.end == null) return false
            plan.delete()
            log.delete()
            cancel.delete()
            tries.delete()
            true
        }

    /** How the run ended as far as a log that can be read says; null when it does not say. */
    private fun endOfAnyRun(): AcceptAllEnd? =
        (try {
            readEnd()
        } catch (_: UnreadableRun) {
            null
        }) ?: overOf()

    /** The end the log names, or null; [UnreadableRun] when the log cannot be read. */
    private fun readEnd(): AcceptAllEnd? =
        logLines()
            .mapNotNull { line ->
                line.split('\t').takeIf { it.size == 2 && it[0] == END }?.get(1)
            }
            .lastOrNull()
            ?.let { name -> AcceptAllEnd.entries.firstOrNull { it.name == name } }

    /**
     * The complete lines of the log: one cut off by a death has no end of line and is ignored.
     *
     * @throws UnreadableRun when the log is there and cannot be read (a failing disk): what it says
     *   of the run is not known, which is told the way a plan that cannot be read is told.
     */
    private fun logLines(): List<String> {
        if (!log.isFile) return emptyList()
        // Split at every end of line: what follows the last one is empty or the cut line.
        return try {
            readFile(log).split('\n').dropLast(1)
        } catch (e: IOException) {
            throw UnreadableRun("the log cannot be read", e)
        }
    }

    private fun append(line: String) {
        synchronized(LOCK) {
            folder.mkdirs()
            val cut =
                log.isFile &&
                    log.length() > 0 &&
                    RandomAccessFile(log, "r").use {
                        it.seek(it.length() - 1)
                        it.read() != '\n'.code
                    }
            FileOutputStream(log, true).use {
                // A line cut off by a death is closed first, so that this one starts on its own.
                if (cut) it.write('\n'.code)
                it.write((line + "\n").toByteArray())
                it.fd.sync()
            }
        }
    }

    private companion object {
        const val END = "END"
        const val TAG = "TiggidyAcceptAll"

        /** Runs this process counts as over because the log could not take their end. */
        val OVER = HashMap<String, Pair<String, AcceptAllEnd>>()

        /** Starts per plan: how many made no progress, and the songs done at the last start. */
        val TRIES = HashMap<String, Pair<Int, Int>>()

        /** One lock for every instance: a run is begun, read and appended to by several. */
        val LOCK = Any()
    }
}

/**
 * The progress of the run inside the process, for the screens ([AcceptAllState]); null while none
 * is known. The last state of a run that ended stays until the next one begins. A process that
 * began anew reads [AcceptAllStore.state] instead.
 */
class AcceptAllProgress {
    private val state = MutableStateFlow<AcceptAllState?>(null)

    /** The state of the run, null when none. */
    val now: StateFlow<AcceptAllState?> = state.asStateFlow()

    internal fun set(value: AcceptAllState?) {
        state.value = value
    }

    /** Clears the state only while it is still [expected] (a newer run is left alone). */
    internal fun clearIf(expected: AcceptAllState) {
        state.compareAndSet(expected, null)
    }

    companion object {
        /** The process's one. */
        val SHARED = AcceptAllProgress()
    }
}

/** How a call of [AcceptAllRun.run] ended. */
sealed interface Ran {
    /** No run was begun, or it had ended already. */
    data object NoRun : Ran

    /** The run is over, for [end]. */
    data class Ended(val end: AcceptAllEnd) : Ran

    /** The budget of this call ran out: the run is not over and goes on in another call. */
    data object MoreToDo : Ran

    /** The record could not be kept: the run is not over; the next start tries again. */
    data object Failed : Ran
}

/** What starting a run did. */
sealed interface Started {
    /** A run was begun with the number [run] (SPEC-undo 5). */
    data class Run(val run: Long) : Started

    /** One is at work: it is the one run; nothing was begun. */
    data object AlreadyRunning : Started

    /** The plan has no song to write. */
    data object NothingToWrite : Started

    /** The run could not be begun (the disk or the database): nothing is left of it. */
    data object Failed : Started
}

/**
 * Begins a run for the [plan] the owner confirmed: reserves its number for the undo (steps of the
 * run carry it, the job's own runs never take it), records the plan, and asks for the work
 * ([enqueue]). Started twice, it is one run: the second tap finds the first and starts nothing.
 */
class AcceptAllStarter(
    private val store: AcceptAllStore,
    private val steps: UndoSteps,
    private val enqueue: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
    /** Whether the work of an unfinished run is queued or running (WorkManager says). */
    private val workQueued: () -> Boolean = { true },
    /**
     * Takes the write grants of the plan's songs through `GrantTaker` (SPEC-write-grants 4): the
     * tap is a visible moment and the run goes on after the app is left, when the system blocks a
     * request. Called before the run is begun and its work is enqueued. A song that has no grant
     * after it is not dropped: the run ends it as refused ("Android did not allow the change; its
     * suggestions wait"), its suggestions untouched.
     */
    private val takeGrants: (List<Uri>) -> Unit = {},
) {
    /** Starts the run of [plan], unless one is at work or the plan names no song. */
    fun start(plan: AcceptAllPlan): Started =
        synchronized(LOCK) {
            try {
                if (store.unfinished()) {
                    val queued = workQueued()
                    if (store.readable()) {
                        // One is at work. When the work is not queued or running (it was lost),
                        // this tap asks for it again, so that no run waits for ever.
                        if (!queued) asked()
                        return Started.AlreadyRunning
                    }
                    // A run whose record cannot be read is over, what it wrote stays; but not
                    // while its work is queued or running: that work reads the record, ends the
                    // run itself and may be writing this very moment.
                    if (queued) return Started.AlreadyRunning
                    store.endAnyway(AcceptAllEnd.UNREADABLE)
                }
                if (plan.songs.isEmpty()) return Started.NothingToWrite
                grantsTaken(plan)
                val run = steps.reserveRun()
                if (!store.begin(plan, run, now())) return Started.AlreadyRunning
                asked()
                Started.Run(run)
            } catch (e: Exception) {
                Log.w("TiggidyAcceptAll", "the run cannot be started: $e", e)
                Started.Failed
            }
        }

    private fun grantsTaken(plan: AcceptAllPlan) {
        try {
            takeGrants(plan.songs.map { it.uri })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The songs without a grant end as refused; the run is still the owner's.
            Log.w("TiggidyAcceptAll", "the grants could not be taken: $e", e)
        }
    }

    private fun asked() {
        try {
            enqueue()
        } catch (e: Exception) {
            // The run is begun; the start of the app, or the next tap, asks for its work again.
            Log.w("TiggidyAcceptAll", "the work cannot be queued: $e", e)
        }
    }

    private companion object {
        val LOCK = Any()
    }
}

/** What a worker runs. */
fun interface AcceptAllRunner {
    suspend fun run(): Ran
}

/** The numbers of the run that are the same everywhere. */
object AcceptAll {
    /** How often a song that is busy or behind is tried in one run. */
    const val TRIES = 4

    /**
     * How many songs in a row without room end the run, when the volume could not take the smallest
     * song left either (a song refused for want of room only because of its own size stops
     * nothing). Refused songs never end a run by their number.
     */
    const val STOP_IN_A_ROW = 3

    /**
     * How many starts in a row without a song more done end the run (the record cannot be kept).
     */
    const val FRUITLESS_STARTS = 3

    /** The wait before the second pass, and longer before each later one. */
    const val PAUSE_MS = 2_000L
}

/**
 * The run of "Accept all" (SPEC-suggestions 10, library-32): the songs of the plan, one after the
 * other, each written through [AcceptSuggestions.accept], which makes one write and one undo step.
 *
 * - **What is written** is what the owner confirmed: per song the items of the plan whose row still
 *   has that value and is no difference; a row that joined, or was replaced, waits for the owner.
 *   The tap is [Saw.withoutDiffers]: a difference is never taken, whatever tick it has.
 * - **One run for the undo:** every step carries the number the starter reserved.
 * - **Beside the job and the service:** nothing is waited for and no lock is held between songs. A
 *   song that is held (Busy) or whose index is behind (Behind) is tried again in a later pass of
 *   the same run, [AcceptAll.TRIES] times in all with a pause before each pass, then told as not
 *   written; the other songs go on meanwhile.
 * - **Ends:** see [AcceptAllEnd]; [Ran.MoreToDo] when [budget] runs out (the work asks for a
 *   continuation). The run's record is the store; a process that dies leaves it unfinished and the
 *   next call goes on with the songs that have no end.
 * - **Songs of an earlier call** that were written but whose line was not kept (a death between)
 *   are found by their step of this run and counted as written, not written again.
 */
class AcceptAllRun(
    private val store: AcceptAllStore,
    private val steps: UndoSteps,
    private val suggestions: Suggestions,
    private val accepting: AcceptSuggestions,
    /** The song of a URI; null when the queue does not know it (gone). */
    private val songOf: (Uri) -> Song?,
    /** The stamp the index holds for a song; null when it has no row (out of scope, gone). */
    private val stampOf: (Uri) -> FileStamp?,
    private val titleOf: (Uri) -> String?,
    /** Whether the app may write into the music files at all (no request is made without). */
    private val permitted: () -> Boolean,
    /** Whether the phone is not charging and the charge is low. */
    private val lowBattery: () -> Boolean,
    private val budget: () -> WorkBudget,
    /** Waits before a later pass; a parameter so that no test sleeps. */
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val progress: AcceptAllProgress = AcceptAllProgress.SHARED,
    /** Called after a song has its end (the screens may read again). */
    private val tell: () -> Unit = {},
    /** What the volume can give; 0 when it cannot be said. */
    private val spaceLeft: () -> Long = { 0L },
) : AcceptAllRunner {
    private var run = 0L
    private var total = 0
    private var written = 0
    private val notWritten = linkedMapOf<SongEnd, Int>()

    override suspend fun run(): Ran {
        val stored =
            try {
                store.load() ?: return Ran.NoRun
            } catch (e: UnreadableRun) {
                // A run that cannot be read cannot go on, and must not wait for ever: it is over,
                // what it wrote stays and can be taken back.
                Log.w(TAG, "the run cannot be read, it ends: $e")
                store.endAnyway(AcceptAllEnd.UNREADABLE)
                progress.set(null)
                return Ran.Ended(AcceptAllEnd.UNREADABLE)
            }
        if (stored.end != null) return Ran.NoRun
        run = stored.run
        total = stored.songs.size
        written = stored.ends.values.count { it.written }
        notWritten.clear()
        stored.ends.values.filter { !it.written }.forEach { notWritten.merge(it, 1, Int::plus) }
        publish()
        // Starts that make no progress are counted, so that a record that cannot be kept (or a
        // song that kills the process) does not make the run start for ever.
        if (store.noteStart(stored.ends.size) >= AcceptAll.FRUITLESS_STARTS) {
            return finish(AcceptAllEnd.INTERRUPTED)
        }
        return try {
            go(stored)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The record (or the phone's charge, or the permission) cannot be read or kept: this
            // start ends; the next one goes on, or the third without progress ends the run.
            Log.w(TAG, "the run could not go on: $e", e)
            Ran.Failed
        }
    }

    private suspend fun go(stored: StoredRun): Ran {
        if (store.cancelRequested()) return finish(AcceptAllEnd.CANCELLED)
        if (!permitted()) return finish(AcceptAllEnd.NO_WRITE_ACCESS)
        val work = budget()
        var queue = stored.songs.filter { it.uri !in stored.ends }
        val finished = stored.ends.keys.toMutableSet()
        var noRoom = 0
        var pass = 0
        while (queue.isNotEmpty()) {
            if (pass > 0) pause(AcceptAll.PAUSE_MS * pass)
            val again = mutableListOf<PlannedSong>()
            for (planned in queue) {
                if (store.cancelRequested()) return finish(AcceptAllEnd.CANCELLED)
                if (lowBattery()) return finish(AcceptAllEnd.BATTERY_LOW)
                if (!work.mayStartAnotherSong()) {
                    publish()
                    return Ran.MoreToDo
                }
                currentCoroutineContext().ensureActive()
                // Everything done for one song is guarded: an error of its own (the database, a
                // file) is told for that song, and the run goes on with the next.
                val end =
                    try {
                        publish(planned.uri, titleOf(planned.uri))
                        one(planned)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "the song ${planned.uri} could not be done: $e", e)
                        SongEnd.FAILED
                    }
                if ((end == SongEnd.BUSY || end == SongEnd.BEHIND) && pass + 1 < AcceptAll.TRIES) {
                    again += planned
                    continue
                }
                store.record(planned.uri, end)
                finished += planned.uri
                if (end.written) written++ else notWritten.merge(end, 1, Int::plus)
                publish()
                tell()
                // A refusal belongs to the song, as long as the general permission is there; when
                // it is gone, no other song will do better.
                if (end == SongEnd.REFUSED && !permitted()) {
                    return finish(AcceptAllEnd.NO_WRITE_ACCESS)
                }
                noRoom = if (end == SongEnd.NO_ROOM) noRoom + 1 else 0
                if (noRoom >= AcceptAll.STOP_IN_A_ROW && volumeIsFull(stored, finished)) {
                    return finish(AcceptAllEnd.NO_ROOM)
                }
            }
            queue = again
            pass++
        }
        return finish(AcceptAllEnd.DONE)
    }

    /**
     * Whether the volume could not take the smallest song left (its copy and the undo part, twice
     * its size, and the guard's own reserve, [GUARD_RESERVE_BYTES], as the guard asks for it before
     * the edit). Songs refused for room only because of their own size do not stop the smaller
     * ones.
     */
    private fun volumeIsFull(stored: StoredRun, finished: Set<Uri>): Boolean {
        val smallest = stored.songs.filter { it.uri !in finished }.minOfOrNull { it.stamp.size }
        return smallest != null && spaceLeft() < 2 * smallest + GUARD_RESERVE_BYTES
    }

    private fun finish(end: AcceptAllEnd): Ran {
        store.endAnyway(end)
        progress.set(state(null, null, end))
        return Ran.Ended(end)
    }

    private fun publish(inHand: Uri? = null, title: String? = null) =
        progress.set(state(inHand, title, null))

    private fun state(inHand: Uri?, title: String?, end: AcceptAllEnd?) =
        AcceptAllState(run, total, written, notWritten.toMap(), inHand, title, end)

    /** What becomes of one song of the plan. */
    private suspend fun one(planned: PlannedSong): SongEnd {
        val uri = planned.uri
        val song = songOf(uri) ?: return SongEnd.GONE
        val stamp = stampOf(uri) ?: return SongEnd.GONE
        val rows = suggestions.of(uri, stamp)
        // What the owner confirmed and still waits as it was, and is no difference.
        val confirmed = rows.filter {
            it.kind != SuggestionKind.DIFFERS && planned.items[it.item] == sha256(it.after)
        }
        val saw =
            if (confirmed.isEmpty()) {
                // Rows that wait but are none of what was confirmed: the card changed. No rows at
                // all: the question is for the tap, which tells nothing left from a view behind.
                if (rows.isNotEmpty()) return notConfirmed(uri, SongEnd.CARD_CHANGED)
                Saw(emptyMap(), emptySet(), withoutDiffers = true)
            } else {
                val keys =
                    confirmed
                        .mapNotNull { row -> accepting.keyOf(row)?.let { row.item to it } }
                        .toMap()
                Saw(keys, keys.keys, withoutDiffers = true)
            }
        val result =
            try {
                accepting.accept(song, stamp, saw, run)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the write of $uri ended with an error: $e", e)
                return SongEnd.FAILED
            }
        return when (result) {
            is Accepted.Written -> SongEnd.WRITTEN
            is Accepted.LrcOnly -> SongEnd.LRC_ONLY
            Accepted.NothingWaiting -> notConfirmed(uri, SongEnd.NOTHING_WAITING)
            Accepted.NothingTicked,
            Accepted.CardChanged,
            Accepted.OwnersPictureMissing -> notConfirmed(uri, SongEnd.CARD_CHANGED)
            Accepted.Behind -> if (wroteIt(uri)) SongEnd.WRITTEN else SongEnd.BEHIND
            Accepted.Changed -> SongEnd.FILE_CHANGED
            Accepted.Gone -> SongEnd.GONE
            Accepted.Refused -> SongEnd.REFUSED
            Accepted.Busy -> SongEnd.BUSY
            Accepted.NoRoom -> SongEnd.NO_ROOM
            Accepted.Failed -> SongEnd.FAILED
            Accepted.Unclear -> SongEnd.UNCLEAR
            Accepted.Unsupported -> SongEnd.UNSUPPORTED
            is Accepted.AllDeclined -> SongEnd.FAILED
        }
    }

    /**
     * Nothing that was confirmed waits: when this run wrote the song earlier (a death came between
     * its write and its line), it counts as written; else it is [otherwise].
     */
    private fun notConfirmed(uri: Uri, otherwise: SongEnd) =
        if (wroteIt(uri)) SongEnd.WRITTEN else otherwise

    private fun wroteIt(uri: Uri) = steps.hasStepOfRun(uri, run)

    private companion object {
        const val TAG = "TiggidyAcceptAll"
    }
}

/**
 * Asks for one follow-up run of the job after the new names a run accepted (SPEC-names 10): each
 * accepted name only says [wanted], and [flush] at the end of the run starts the one run, so that a
 * thousand names do not ask a thousand times.
 */
class FollowUpOnce(private val start: () -> Unit) {
    private val asked = AtomicBoolean(false)

    /** A name was accepted: the lookups are to run again. */
    fun wanted() = asked.set(true)

    /** Starts the follow-up when one was asked for. */
    fun flush() {
        if (asked.getAndSet(false)) start()
    }
}

/** Registers the run as work of its own: expedited, with no network and no charger needed. */
class AcceptAllScheduler(private val workManager: WorkManager) {
    /**
     * Asks for the work. One at a time: a request while one is waiting or running is left alone
     * (KEEP), so a second tap or a start of the app does not make a second run; the work's own
     * [continuation], when its budget ran out, goes behind the one that asks. An expedited request
     * that finds no quota runs as an ordinary one.
     */
    fun enqueue(continuation: Boolean = false) {
        val request =
            OneTimeWorkRequestBuilder<AcceptAllWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag(TAG)
                .build()
        val policy =
            if (continuation) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
        workManager.enqueueUniqueWork(WORK, policy, request)
    }

    companion object {
        /** Unique name of the work. */
        const val WORK = "accept-all"

        /** Tag of its requests. */
        const val TAG = "accept-all"
    }
}

/**
 * The work of the run: the writes that did not end are settled first (as at every start), then the
 * run goes on from where the record says; when its budget ran out it asks for its continuation. A
 * run that ended, or none, is nothing to do. Whatever the run does, the work ends in success: the
 * record, not the work's result, says how far it is, and a run that is not over is taken up again
 * at the next start of the app.
 */
class AcceptAllWorker(
    context: Context,
    params: WorkerParameters,
    private val runner: () -> AcceptAllRunner,
    private val scheduler: AcceptAllScheduler,
    private val restoreWrites: suspend () -> Unit = {},
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            restoreWrites()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "unfinished writes could not be settled: $e", e)
        }
        val ran =
            try {
                runner().run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the run failed: $e", e)
                Ran.NoRun
            }
        if (ran == Ran.MoreToDo) scheduler.enqueue(continuation = true)
        return Result.success()
    }

    private companion object {
        const val TAG = "TiggidyAcceptAll"
    }
}
