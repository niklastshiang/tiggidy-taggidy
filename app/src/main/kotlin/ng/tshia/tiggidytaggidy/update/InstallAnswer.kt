package ng.tshia.tiggidytaggidy.update

import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log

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
    fun came(intent: Intent) {
        if (!intent.hasExtra(PackageInstaller.EXTRA_STATUS)) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, 0)
        val about = intent.getIntExtra(VERSION, 0)
        // A success is the end of whatever was found; the new version may not know it any more.
        if (
            status != PackageInstaller.STATUS_SUCCESS && about != store.found?.number?.versionCode
        ) {
            Log.i(TAG, "an answer about version code $about, which is not the one found: $status")
            return
        }
        progress.set(null)
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                store.forget()
                clear()
            }
            PackageInstaller.STATUS_PENDING_USER_ACTION -> question(intent)
            PackageInstaller.STATUS_FAILURE_ABORTED -> leaveAlone()
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                store.problem = UpdateProblem.NO_SPACE
                store.leftAlone = 0
            }
            else -> {
                val why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w(TAG, "Android did not install the update: $status, $why")
                store.problem = UpdateProblem.INSTALL
                leaveAlone()
            }
        }
    }

    private fun question(intent: Intent) {
        val question = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        val release = store.found
        if (question == null || release == null) {
            Log.w(TAG, "Android has a question that cannot be shown")
            store.problem = UpdateProblem.INSTALL
        } else if (open()) {
            ask(question)
        } else {
            tell(release, question)
        }
        leaveAlone()
    }

    private fun leaveAlone() {
        store.leftAlone = store.found?.number?.versionCode ?: return
    }

    companion object {
        /** The extra that names the version code an answer is about. */
        const val VERSION = "ng.tshia.tiggidytaggidy.update.VERSION"
    }
}
