package ng.tshia.tiggidytaggidy.pipeline

import android.util.Log

/**
 * `pipeline`'s step after each run of the job (SPEC-pipeline, *The service's loop*): the battery
 * notice, then the foreground service, started only when the exemption is granted and there is work
 * it can do now. Songs to align count while lyrics are wanted; they need the phone plugged in (a
 * run the owner started with "Synchronise now" is [manual][run] and does not wait for the charger,
 * and the service it starts is told so) and the lyrics' model files. Songs to hear for their genre
 * (SPEC-genre-mood 8, 9) need the phone plugged in whatever the run, and need neither the lyrics
 * nor their models. A refused start is logged; the next run tries again.
 */
class AfterRun(
    private val battery: BatteryCheck,
    private val pluggedIn: () -> Boolean,
    private val modelsReady: () -> Boolean,
    private val startService: (manual: Boolean) -> Unit,
    private val lyricsWanted: () -> Boolean = { true },
    /** Told when the system refused the start, with the run's kind (SPEC-status F3). */
    private val refused: (manual: Boolean) -> Unit = {},
) {
    /** Runs the step; true when the service was started. */
    fun run(manual: Boolean = false): Boolean {
        val state = battery.state()
        val toAlign = if (lyricsWanted()) state.align else 0
        if (!state.exempt || toAlign + state.genre == 0) return false
        val plugged = pluggedIn()
        val canAlign = toAlign > 0 && (manual || plugged)
        val canHear = state.genre > 0 && plugged
        if (!canAlign && !canHear) return false
        if (!canHear && !modelsReady()) {
            Log.i(TAG, "songs wait for alignment, but the model files are not ready")
            return false
        }
        return try {
            startService(manual)
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "the alignment service was not allowed to start: $e")
            try {
                refused(manual)
            } catch (e: Exception) {
                Log.w(TAG, "the refused start could not be written to the journal: $e", e)
            }
            false
        }
    }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
