package ng.tshia.tiggidytaggidy.shell.update

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.update.Looked
import ng.tshia.tiggidytaggidy.update.Release
import ng.tshia.tiggidytaggidy.update.UpdateJobs
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateProgress
import ng.tshia.tiggidytaggidy.update.UpdateScheduler
import ng.tshia.tiggidytaggidy.update.UpdateStore
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.catchUpMissed
import ng.tshia.tiggidytaggidy.update.mayInstall
import ng.tshia.tiggidytaggidy.update.updateLook
import ng.tshia.tiggidytaggidy.update.updateStore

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
    /** What went wrong last. */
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

/**
 * The state holder of the updates, without Compose. The owner's taps are written at once and in
 * their order; the state is read again after each, whenever the job says something, and when the
 * screen comes to the front ([reload]), because Android's permission has no signal of its own.
 */
class UpdateController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val store: UpdateStore,
    /** Asks GitHub; blocks. */
    private val look: () -> Looked,
    private val allowed: () -> Boolean,
    private val jobs: UpdateJobs,
    private val progress: UpdateProgress,
) {
    private val built = MutableStateFlow<UpdateState?>(null)

    /** What to draw; null until it was read once. */
    val state: StateFlow<UpdateState?> = built

    private val order = Mutex()

    @Volatile private var looking = false

    init {
        scope.launch { progress.now.collect { change {} } }
    }

    /** Reads everything again. */
    fun reload(): Job = scope.launch { change {} }

    /** The switch was turned, on the page, in the search or with "Turn on" on the card. */
    fun setWanted(on: Boolean): Job = scope.launch {
        change {
            store.wanted = on
            jobs.follow(on)
        }
    }

    /** "No thanks" on the card. */
    fun decline(): Job = scope.launch { change { store.answer() } }

    /** "Look for updates now"; a tap while GitHub is being asked is no second question. */
    fun look(): Job = scope.launch {
        if (looking) return@launch
        looking = true
        try {
            change {}
            withContext(io) {
                val _ = look.invoke()
            }
        } finally {
            looking = false
        }
        change {}
    }

    /** "Install now". */
    fun install(): Job = scope.launch {
        change {
            if (store.found != null) {
                progress.set(UpdateWork.Queued)
                jobs.now()
            }
        }
    }

    private suspend fun change(what: () -> Unit) = order.withLock {
        built.value =
            withContext(io) {
                what()
                catchUpMissed(store, jobs, allowed)
                read()
            }
    }

    private fun read(): UpdateState {
        val wanted = store.wanted
        val allowed = allowed()
        val found = store.found
        return UpdateState(
            wanted = wanted,
            allowed = allowed,
            checkedAt = store.checkedAt,
            found = found,
            problem = store.problem,
            work = progress.now.value,
            looking = looking,
            comesByItself =
                wanted && allowed && found != null && found.number.versionCode != store.leftAlone,
            asks = !store.answered,
        )
    }
}

/** The updates on the real app; null in a build that a store updates ([on] is false). */
fun updateController(
    context: Context,
    scope: CoroutineScope,
    on: Boolean = BuildConfig.UPDATES,
): UpdateController? {
    if (!on) return null
    val app = context.applicationContext
    return UpdateController(
        scope,
        Dispatchers.IO,
        updateStore(app),
        look = { updateLook(app).look() },
        allowed = { mayInstall(app) },
        jobs = UpdateScheduler(WorkManager.getInstance(app)),
        progress = UpdateProgress.shared,
    )
}

/** Holds the [UpdateController] across a turn of the screen. */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    /** The updates; null in a build that a store updates. */
    val controller: UpdateController? = updateController(application, viewModelScope)
}
