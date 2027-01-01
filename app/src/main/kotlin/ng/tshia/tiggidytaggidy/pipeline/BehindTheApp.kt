package ng.tshia.tiggidytaggidy.pipeline

import android.os.Process

/**
 * Runs [work], which keeps the cores busy for minutes, behind everything the owner waits for
 * (SPEC-quick-open 4): the calling thread has Android's background priority meanwhile, and so has
 * every thread started from it. It has its own priority again afterwards, however [work] ends.
 */
internal fun <T> behindTheApp(work: () -> T): T {
    val before = Process.getThreadPriority(Process.myTid())
    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
    try {
        return work()
    } finally {
        Process.setThreadPriority(before)
    }
}
