package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * How often the job and the alignment service may ask for a run that waits for the charger because
 * a service did not answer or the loop ended with work left (SPEC-status F1 and F2, review fix F2
 * of 2026-12-23). The two chains share this one count, kept in the app's preferences so that it
 * survives the process: the number of retries asked since the last run that was not itself a retry,
 * and the number of songs left at the last one. A retry waits [DELAYS_MINUTES] in turn; after the
 * last there is none until the count is reset. Who resets it ([reset]): every run of the job that
 * is not a run for the charger (the periodic run, the trigger run, a continuation, the owner's
 * manual run), a retry that finds nothing left to retry, the owner's Cancel, and progress ([next]
 * with fewer songs left than at the last retry).
 */
class RetryChain(private val prefs: SharedPreferences) {

    /**
     * The wait in minutes of the next retry, and the count taken up; null when the chain is used
     * up. [left] is the number of songs left now (null: not known, which is never progress).
     */
    fun next(left: Int?): Long? =
        synchronized(LOCK) {
            val asked = prefs.getInt(ASKED, 0)
            val last = prefs.getInt(LEFT, UNKNOWN)
            val progress = left != null && last != UNKNOWN && left < last
            val n = if (progress) 0 else asked
            if (n >= DELAYS_MINUTES.size) return null
            prefs.edit(commit = true) {
                putInt(ASKED, n + 1)
                putInt(LEFT, left ?: last)
            }
            DELAYS_MINUTES[n]
        }

    /** The chain starts again. */
    fun reset() =
        synchronized(LOCK) {
            prefs.edit(commit = true) {
                remove(ASKED)
                remove(LEFT)
            }
        }

    /** How many retries have been asked for since the last reset. */
    fun asked(): Int = synchronized(LOCK) { prefs.getInt(ASKED, 0) }

    companion object {
        /** The waits of the first, second and third retry (Claude's choice, SPEC-status F2). */
        val DELAYS_MINUTES = longArrayOf(15, 60, 240)
        private const val ASKED = "retry_chain_asked"
        private const val LEFT = "retry_chain_left"
        private const val UNKNOWN = -1
        private val LOCK = Any()

        /** The chain on the app's "library" preferences, next to the check interval. */
        fun of(context: Context) =
            RetryChain(context.getSharedPreferences("library", Context.MODE_PRIVATE))
    }
}

/** The songs left, summed over the groups that are work; null when one group is not known. */
fun JournalCounts.total(): Int? {
    val groups = listOf(queued, toAlign, toCheck, tempo, quality, genreMood, setAside, loudness)
    return if (groups.any { it == null }) null else groups.sumOf { it!! }
}
