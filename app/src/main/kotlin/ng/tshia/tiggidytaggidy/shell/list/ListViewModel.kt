package ng.tshia.tiggidytaggidy.shell.list

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ng.tshia.tiggidytaggidy.shell.studio.StudioController
import ng.tshia.tiggidytaggidy.shell.studio.realStudioController

/**
 * Holds the [ListController] across a turn of the screen; its work runs in the view model's scope.
 */
class ListViewModel(application: Application) : AndroidViewModel(application) {
    /** The list on the real system. */
    val controller: ListController = listController(application, viewModelScope)

    /** The view behind the status card. */
    val studio: StudioController = realStudioController(application, viewModelScope)
}
