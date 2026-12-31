package ng.tshia.tiggidytaggidy.shell.update

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.update.Looked
import ng.tshia.tiggidytaggidy.update.Release
import ng.tshia.tiggidytaggidy.update.UpdateJobs
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateProgress
import ng.tshia.tiggidytaggidy.update.UpdateStore
import ng.tshia.tiggidytaggidy.update.UpdateWork

/** The app's own updates as the page "About" and the card above the songs draw them. */
data class UpdateState(
    /** The switch "Install updates by themselves". */
    val wanted: Boolean = false,
    /** Android lets the app install packages. */
    val allowed: Boolean = true,
    /** When GitHub last answered; null: never. */
    val checkedAt: Long? = null,
    /** The newer version there is. */
    val found: Release? = null,
    val problem: UpdateProblem? = null,
    /** What "Install now" is at. */
    val work: UpdateWork? = null,
    /** GitHub is being asked. */
    val looking: Boolean = false,
    /** [found] is installed without a tap. */
    val comesByItself: Boolean = false,
    /** The card above the songs was not answered yet. */
    val asks: Boolean = false,
)

class UpdateController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val store: UpdateStore,
    private val look: () -> Looked,
    private val allowed: () -> Boolean,
    private val jobs: UpdateJobs,
    private val progress: UpdateProgress,
) {
    val state: StateFlow<UpdateState?> = MutableStateFlow(UpdateState())

    fun reload() = nothing()

    fun setWanted(on: Boolean) = nothing("$on")

    fun decline() = nothing()

    fun look(): Job = nothing()

    fun install() = nothing()

    private fun nothing(what: String = ""): Job = scope.launch {
        Log.i("Updates", "$io $store $look $allowed $jobs $progress $what")
    }
}

fun updateController(
    context: Context,
    scope: CoroutineScope,
    on: Boolean = BuildConfig.UPDATES,
): UpdateController? {
    Log.i("Updates", "$context $scope $on ${Dispatchers.IO}")
    return null
}
