package ng.tshia.tiggidytaggidy.shell.list

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope

/**
 * Holds the [ListController] across a turn of the screen; its work runs in the view model's scope.
 */
class ListViewModel(application: Application) : AndroidViewModel(application) {
    /** The list on the real system. */
    val controller: ListController = listController(application, viewModelScope)
}
