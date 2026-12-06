package ng.tshia.tiggidytaggidy.identify

/**
 * Keeps requests to one service at least [gapMs] apart, counted from the end of the last one, for
 * every client that shares it (SPEC-identify rule 7). [nowMs] is a monotonic clock and [sleep]
 * waits; both are injected so tests do not wait.
 */
class Pacer(
    private val gapMs: Long,
    private val nowMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    private var lastAt: Long? = null

    /** Runs [request] once the gap since the last one has passed. */
    @Synchronized
    fun <T> paced(request: () -> T): T {
        lastAt?.let { last ->
            val wait = gapMs - (nowMs() - last)
            if (wait > 0) sleep(wait)
        }
        try {
            return request()
        } finally {
            lastAt = nowMs()
        }
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L

        /** The one pacer for MusicBrainz in the whole process: one request a second. */
        val musicBrainz = Pacer(1_000L)

        /** The one pacer for AcoustID: two requests a second. */
        val acoustId = Pacer(500L)
    }
}
