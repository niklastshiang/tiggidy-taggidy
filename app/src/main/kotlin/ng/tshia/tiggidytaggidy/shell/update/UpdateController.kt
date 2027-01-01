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
import ng.tshia.tiggidytaggidy.update.ReleaseNews
import ng.tshia.tiggidytaggidy.update.UpdateJobs
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateProgress
import ng.tshia.tiggidytaggidy.update.UpdateScheduler
import ng.tshia.tiggidytaggidy.update.UpdateStore
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.catchUpMissed
import ng.tshia.tiggidytaggidy.update.mayInstall
import ng.tshia.tiggidytaggidy.update.readNews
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
    /** What the owner's job is at. */
    val work: UpdateWork? = null,
    /** GitHub is being asked. */
    val looking: Boolean = false,
    /** [found] is installed without a tap. */
    val comesByItself: Boolean = false,
    /** The card above the songs was not answered yet. */
    val asks: Boolean = false,
    /** What [found] brings; null while it is not known. */
    val news: ReleaseNews? = null,
    /** The file of [found] lies here and was checked. */
    val ready: Boolean = false,
    /** The sheet of [found] is open. */
    val open: Boolean = false,
) {
    /** Where the sheet stands. */
    val step: SheetStep
        get() =
            when (work) {
                UpdateWork.Installing,
                UpdateWork.WaitsForSong -> SheetStep.INSTALLING
                UpdateWork.Queued -> if (ready) SheetStep.INSTALLING else SheetStep.LOADING
                is UpdateWork.Downloading -> SheetStep.LOADING
                null ->
                    when {
                        ready -> SheetStep.READY
                        problem.ofFile -> SheetStep.STOPPED
                        else -> SheetStep.OFFER
                    }
            }
}

/** What the sheet of a new version is at (SPEC-update-sheet 1, 3 and 4). */
enum class SheetStep {
    OFFER,
    LOADING,
    STOPPED,
    READY,
    INSTALLING,
}

/** Something went wrong with the file; GitHub's silence says nothing about it. */
private val UpdateProblem?.ofFile: Boolean
    get() = this != null && this != UpdateProblem.NO_ANSWER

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
    /** The language of the screen, two letters. */
    private val language: () -> String,
) {
    private val built = MutableStateFlow<UpdateState?>(null)

    /** What to draw; null until it was read once. */
    val state: StateFlow<UpdateState?> = built

    private val order = Mutex()

    @Volatile private var looking = false

    @Volatile private var open = false

    init {
        scope.launch { progress.now.collect { change(::sayHowItEnded) } }
    }

    /** Reads everything again. */
    fun reload(): Job = scope.launch { change {} }

    /**
     * The songs came to the front: the sheet of a version nobody has seen yet opens, once, if the
     * switch is on (SPEC-update-sheet 2).
     */
    fun cameToFront(): Job = scope.launch {
        change {
            sayHowItEnded()
            val news = store.found != null && !store.shown && !store.skipped
            if (news && store.wanted && progress.now.value == null) show()
        }
    }

    /** "View" on the card. */
    fun open(): Job = scope.launch { change { if (store.found != null) show() } }

    /** The sheet is gone, whichever way: "Later", a swipe, Back. */
    fun close(): Job = scope.launch { change { open = false } }

    /** "Skip": this version is left out. The sheet closes by itself. */
    fun skip(): Job = scope.launch { change { if (store.found != null) store.skipped = true } }

    private fun show() {
        store.shown = true
        if (progress.now.value == null) store.waited = false
        open = true
    }

    /** The owner's download has ended: the sheet says so, also when it was closed meanwhile. */
    private fun sayHowItEnded() {
        val ended = progress.now.value == null && (store.ready || store.problem.ofFile)
        if (store.waited && ended && store.found != null) show()
    }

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
            val looked = withContext(io) { look.invoke() }
            // The owner asked, so the answer opens; also for a version that was skipped.
            if (looked is Looked.Newer) change { show() }
        } finally {
            looking = false
        }
        change {}
    }

    /** "Download". */
    fun download(): Job = scope.launch {
        change {
            if (store.found != null) {
                store.problem = null
                store.waited = true
                progress.begin()
                jobs.download()
            }
        }
    }

    /** "Cancel": the download ends; what is there stays for the next time. */
    fun cancel(): Job = scope.launch {
        change {
            store.waited = false
            jobs.stop()
            progress.cancel()
        }
    }

    /** "Install". */
    fun install(): Job = scope.launch {
        change {
            if (store.found != null) {
                progress.begin()
                jobs.install(here = store.ready)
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
                wanted &&
                    allowed &&
                    found != null &&
                    found.number.versionCode != store.leftAlone &&
                    !store.skipped,
            asks = !store.answered,
            news = found?.let { store.news?.let { text -> readNews(text, it.number, language()) } },
            ready = found != null && store.ready,
            open = open && found != null,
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
        language = { app.resources.configuration.locales[0].language },
    )
}

/** Holds the [UpdateController] across a turn of the screen. */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    /** The updates; null in a build that a store updates. */
    val controller: UpdateController? = updateController(application, viewModelScope)
}
