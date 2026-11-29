package ng.tshia.tiggidytaggidy.library

import java.util.concurrent.TimeUnit

/**
 * The time one run may spend before it must not start another song. It starts counting when it is
 * created; [now] is a monotonic clock in milliseconds.
 */
class WorkBudget(
    private val now: () -> Long,
    private val startCutoffMs: Long = START_CUTOFF_MS,
) {
    private val started = now()

    /** True while the run may still begin a song. */
    fun mayStartAnotherSong(): Boolean = now() - started < startCutoffMs

    companion object {
        /**
         * No new song starts after this long, which leaves room for a song of several minutes
         * before JobScheduler's 10-minute limit.
         */
        val START_CUTOFF_MS = TimeUnit.MINUTES.toMillis(5)
    }
}
