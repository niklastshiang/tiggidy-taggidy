package ng.tshia.tiggidytaggidy.shell.setup

import android.app.Application
import androidx.lifecycle.AndroidViewModel

/**
 * Holds the [SetupFlow] across a turn of the screen, so the step the user is at (and a scan that
 * runs) is not lost; the flow's coroutines run in the view model's scope.
 */
class SetupViewModel(application: Application) : AndroidViewModel(application) {
    /** The setup on the real system. */
    val flow: SetupFlow = setupFlow(application)
}
