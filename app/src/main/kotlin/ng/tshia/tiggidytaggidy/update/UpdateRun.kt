package ng.tshia.tiggidytaggidy.update

import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ng.tshia.tiggidytaggidy.models.ModelSource

/** What an update is at now, for the page. */
sealed interface UpdateWork {
    /** "Install now" was tapped; the job has not begun (it waits for a network). */
    data object Queued : UpdateWork

    /** [done] of [total] bytes are there. */
    data class Downloading(val done: Long, val total: Long) : UpdateWork

    /** A song is being written; the installation comes after it. */
    data object WaitsForSong : UpdateWork

    /** Android has the file or is about to get it. */
    data object Installing : UpdateWork
}

/** The update's progress inside the process; null while nothing is at work. */
class UpdateProgress {
    private val flow = MutableStateFlow<UpdateWork?>(null)

    val now: StateFlow<UpdateWork?> = flow.asStateFlow()

    internal fun set(work: UpdateWork?) {
        flow.value = work
    }

    companion object {
        /** The process's one holder. */
        val shared = UpdateProgress()
    }
}

/** An APK that Android holds and has not been told to install. */
interface Prepared {
    /** Android installs it; the answer comes to [InstallAnswer]. It may end the process. */
    fun commit()

    /** It is not installed. */
    fun abandon()
}

/** Hands an APK to Android. */
fun interface Installer {
    /** Gives Android the bytes of [file], which must have the hash of [release]. */
    @Throws(IOException::class) fun prepare(file: File, release: Release): Prepared
}

/** What a run asks of the phone and the rest of the app. */
class UpdateWorld(
    /** Whether Android lets the app install packages. */
    val allowed: () -> Boolean,
    /** Whether the app is open, or works on songs (rule 3). */
    val busy: () -> Boolean,
    /** Whether a song is being written (rule 5). */
    val writing: () -> Boolean,
    /** Why an APK is not the announced one of this app; null: it is. */
    val fault: (File, Release) -> String?,
)

/** How a run ended for the job around it. */
enum class Step {
    /** Nothing more to do now. */
    OVER,

    /** Another try is wanted later. */
    LATER,
}

/** One run of the updater (SPEC-auto-update 3, 5, 6): blocking, one at a time. */
class UpdateRun(
    private val store: UpdateStore,
    private val look: UpdateLook,
    private val folder: File,
    private val source: ModelSource,
    private val installer: Installer,
    private val world: UpdateWorld,
    private val progress: UpdateProgress,
    private val now: () -> Long,
) {
    /** The daily run; [attempt] counts from 0, [stopped] ends it at the next piece. */
    fun byItself(attempt: Int, stopped: () -> Boolean): Step = Step.OVER

    /** "Install now": the release that was found, on the owner's word. */
    fun byOwner(attempt: Int, stopped: () -> Boolean): Step = Step.OVER
}
