package ng.tshia.tiggidytaggidy

import android.content.Context
import androidx.work.DelegatingWorkerFactory
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import ng.tshia.tiggidytaggidy.models.ModelDownloadWorkerFactory
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllWorkerFactory

/** Every worker factory of the app: the library's and the model download's. */
class TiggidyWorkerFactory(context: Context) : DelegatingWorkerFactory() {
    init {
        addFactory(LibraryWorkerFactory(context))
        addFactory(ModelDownloadWorkerFactory(context))
        addFactory(AcceptAllWorkerFactory(context))
    }
}
