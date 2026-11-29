package ng.tshia.tiggidytaggidy

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import ng.tshia.tiggidytaggidy.library.checkIntervalStore

/** The application: configures WorkManager and starts the library's background jobs. */
class TiggidyApp : Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(LibraryWorkerFactory(this)).build()

    override fun onCreate() {
        super.onCreate()
        LibraryScheduler(WorkManager.getInstance(this)).start(checkIntervalStore(this).interval)
    }
}
