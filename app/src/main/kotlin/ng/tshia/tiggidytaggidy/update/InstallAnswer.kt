package ng.tshia.tiggidytaggidy.update

import android.content.Intent

/** What Android said about an installation, and what the app does with it (SPEC-auto-update). */
class InstallAnswer(
    private val store: UpdateStore,
    private val progress: UpdateProgress,
    /** Whether the app is open. */
    private val open: () -> Boolean,
    /** Shows Android's question at once. */
    private val ask: (Intent) -> Unit,
    /** Shows a notification for [Release] that leads to Android's question. */
    private val tell: (Release, Intent) -> Unit,
    /** Deletes what was downloaded. */
    private val clear: () -> Unit,
) {
    /** The answer in [intent], as `PackageInstaller` fills it in. */
    fun came(intent: Intent) = Unit
}
