package ng.tshia.tiggidytaggidy.models

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * What an update of the app leaves to do for the lyrics' models, without a tap (SPEC-lyrics-speed
 * 11 to 13): the old model's files go, and a file this version needs and the phone does not have is
 * asked for. Called at every start of the app and at every run of the library job.
 */
class LyricsModelUpkeep(
    private val store: ModelStore,
    /** Whether synced lyrics are on the bar: without them nothing is downloaded. */
    private val lyricsWanted: () -> Boolean,
    /** Enqueues the download as the owner's tap does: unmetered, a waiting job is kept. */
    private val enqueue: () -> Unit,
) {
    /**
     * Does both. Neither may take its caller down or keep the other from its turn: a failure is
     * logged and tried again at the next call.
     */
    fun run() {
        guarded("the old model could not be removed") { store.deleteRetired() }
        guarded("the missing model could not be asked for") { if (due()) enqueue() }
    }

    /**
     * With consent and synced lyrics wanted, when a file is missing and none has failed for good
     * (only the owner's tap tries such a one again).
     */
    private fun due(): Boolean {
        if (!store.hasConsent || !lyricsWanted()) return false
        val states = store.state().values
        return states.any { it != FileState.Ready } &&
            states.none { it is FileState.Failed && it.permanent }
    }

    private fun guarded(what: String, step: () -> Unit) {
        try {
            step()
        } catch (e: Exception) {
            Log.w(TAG, "$what: $e", e)
        }
    }

    private companion object {
        const val TAG = "TiggidyModels"
    }
}

/** The [LyricsModelUpkeep] of the app's own store, settings and WorkManager. */
fun lyricsModelUpkeep(context: Context): LyricsModelUpkeep {
    val store = modelStore(context)
    return LyricsModelUpkeep(store, { settingsStore(context).lyricsWanted }) {
        ModelDownloadScheduler(WorkManager.getInstance(context), store).enqueue()
    }
}
