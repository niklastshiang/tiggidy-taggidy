package ng.tshia.tiggidytaggidy

import android.content.Context
import androidx.work.DelegatingWorkerFactory
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import ng.tshia.tiggidytaggidy.models.ModelDownloadWorkerFactory
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllWorkerFactory
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpWorkerFactory

/**
 * Every worker factory of the app: the library's, the model download's, the owner's and the
 * Wrap-Up's.
 */
class TiggidyWorkerFactory(context: Context) : DelegatingWorkerFactory() {
    init {
        addFactory(LibraryWorkerFactory(context))
        addFactory(ModelDownloadWorkerFactory(context))
        addFactory(AcceptAllWorkerFactory(context))
        addFactory(WrapUpWorkerFactory(context))
    }
}
