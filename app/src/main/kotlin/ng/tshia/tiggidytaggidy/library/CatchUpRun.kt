package ng.tshia.tiggidytaggidy.library

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.work.ExistingWorkPolicy

/** How long the catch-up run at the start of the process keeps quiet after it was asked for. */
const val CATCH_UP_INTERVAL_MS = 24L * 60 * 60 * 1000

private const val TAG = "TiggidyLibrary"

/** What the catch-up keeps between processes. */
interface CatchUpMemory {
    /** When a catch-up run was last asked for, in epoch milliseconds; 0 when never. */
    val lastAsked: Long

    /** The timestamp of the newest user-requested exit that was answered; 0 when none. */
    val answeredExit: Long

    /** Keeps [time] and [answeredExit] in one write; false when the write failed. */
    fun store(time: Long, answeredExit: Long): Boolean
}

/** The newest exit of the app's process: only its reason's kind and its timestamp. */
data class ExitRecord(val userRequested: Boolean, val timestamp: Long)

/** [CatchUpMemory] on one preferences file, written with `commit`. */
class PreferencesCatchUpMemory(private val prefs: SharedPreferences) : CatchUpMemory {
    override val lastAsked: Long
        get() = prefs.getLong(KEY, 0L)

    override val answeredExit: Long
        get() = prefs.getLong(EXIT, 0L)

    override fun store(time: Long, answeredExit: Long): Boolean {
        return newEditor().putLong(KEY, time).putLong(EXIT, answeredExit).commit()
    }

    /** The KTX `edit(commit = true)` drops the result of `commit`, which is the answer here. */
    private fun newEditor(): SharedPreferences.Editor = prefs.edit()

    private companion object {
        const val KEY = "last_asked"
        const val EXIT = "answered_exit"
    }
}

/**
 * One run without a content trigger at the start of the process (SPEC-library, library-43): the
 * system takes the removal of the task for a force stop and cancels the trigger job the process was
 * started for, so a song that arrived just then is read by this run instead. At most once in
 * [CATCH_UP_INTERVAL_MS] (24 hours, the net for causes not known), and always when the newest exit
 * ([exit]) was requested by the user and is newer than the one answered; the times are stored
 * before [ask] runs, so an [ask] that throws does not make every start ask again. [exit] gives null
 * when the records cannot be read.
 */
class CatchUpRun(
    private val memory: CatchUpMemory,
    private val now: () -> Long,
    private val exit: () -> ExitRecord? = { null },
    private val ask: () -> Unit,
) {
    /** The process started: true when a run was asked for. */
    fun atStart(): Boolean {
        val t = now()
        val last = memory.lastAsked
        // A time to come is a clock set back: it counts as none and is replaced below, so it cannot
        // block the catch-up for ever. The same holds for the answered exit's timestamp.
        val answered = memory.answeredExit.takeIf { it <= t } ?: 0L
        val newest = exit()
        val byExit = newest != null && newest.userRequested && newest.timestamp > answered
        if (!byExit && last in 1..t && t - last < CATCH_UP_INTERVAL_MS) return false
        // The times first, then the ask: an ask that throws does not make every start ask again.
        if (!memory.store(t, if (byExit) newest.timestamp else answered)) {
            Log.w(TAG, "the time of the catch-up run could not be kept, none asked for")
            return false
        }
        Log.i(TAG, "catch-up run asked for at the start of the process")
        try {
            ask()
        } catch (e: Exception) {
            Log.w(TAG, "the catch-up run could not be asked for: $e", e)
        }
        return true
    }
}

/** The catch-up run on the real store and clock, asking through [scheduler]. */
fun catchUpRunAtStart(context: Context, scheduler: LibraryScheduler): Boolean =
    CatchUpRun(
            PreferencesCatchUpMemory(
                context.applicationContext.getSharedPreferences("catch_up", Context.MODE_PRIVATE),
            ),
            System::currentTimeMillis,
            { newestExit(context) },
        ) {
            scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        }
        .atStart()

/**
 * The newest exit of the app's process, its reason's kind and timestamp only; null when the records
 * cannot be read or none exists (then the limit alone decides).
 */
fun newestExit(context: Context): ExitRecord? =
    try {
        context
            .getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1)
            .firstOrNull()
            ?.let {
                ExitRecord(it.reason == ApplicationExitInfo.REASON_USER_REQUESTED, it.timestamp)
            }
    } catch (e: Exception) {
        Log.w(TAG, "the exit records could not be read: $e")
        null
    }
