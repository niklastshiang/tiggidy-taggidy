package ng.tshia.tiggidytaggidy.pipeline

import android.util.Log

/**
 * `pipeline`'s step after each run of the job (SPEC-pipeline, *The service's loop*): the battery
 * notice, then the alignment service, started only when songs wait, the exemption is granted, the
 * phone is plugged in and the model files are ready. A run the owner started with "Synchronise now"
 * is [manual][run]: it does not wait for the charger, and the service it starts is told so. A
 * refused start is logged; the next run tries again.
 */
class AfterRun(
    private val battery: BatteryCheck,
    private val pluggedIn: () -> Boolean,
    private val modelsReady: () -> Boolean,
    private val startService: (manual: Boolean) -> Unit,
    private val lyricsWanted: () -> Boolean = { true },
) {
    /**
     * Runs the step; true when the service was started. Nothing while lyrics are dropped. A
     * [manual] run starts the service unplugged too (SPEC-pipeline, *The service's loop*).
     */
    fun run(manual: Boolean = false): Boolean {
        if (!lyricsWanted()) return false
        if (!battery.update()) return false
        if (!manual && !pluggedIn()) return false
        if (!modelsReady()) {
            Log.i(TAG, "songs wait for alignment, but the model files are not ready")
            return false
        }
        return try {
            startService(manual)
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "the alignment service was not allowed to start: $e")
            false
        }
    }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
