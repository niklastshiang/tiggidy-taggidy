package ng.tshia.tiggidytaggidy

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import androidx.work.WorkManager
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.shell.owner.resumeAcceptAll

/** The application: configures WorkManager and starts the library's background jobs. */
class TiggidyApp : Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(TiggidyWorkerFactory(this)).build()

    override fun onCreate() {
        super.onCreate()
        // A write that did not end is undone first; the job and the service call it again before
        // their own work, and a second call finds nothing left to do (library-15).
        CoroutineScope(Dispatchers.IO).launch {
            try {
                restoreInterruptedWrites(this@TiggidyApp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TiggidyApp", "unfinished writes could not be undone: $e", e)
            }
        }
        LibraryScheduler(WorkManager.getInstance(this)).start(checkIntervalStore(this).interval)
        // A run of "Accept all" that was not finished (a killed process, a reboot) goes on.
        resumeAcceptAll(this)
    }
}
