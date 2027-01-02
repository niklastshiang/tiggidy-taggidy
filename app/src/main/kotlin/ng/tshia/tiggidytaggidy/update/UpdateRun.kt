package ng.tshia.tiggidytaggidy.update

import android.util.Log
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ng.tshia.tiggidytaggidy.models.DownloadStopped
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelFile
import ng.tshia.tiggidytaggidy.models.ModelSource
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.models.NO_SPACE_REASON
import ng.tshia.tiggidytaggidy.models.ProgressThrottle

/** What an update is at now, for the page. */
sealed interface UpdateWork {
    /** "Download" or "Install" was tapped; the job has not begun (it waits for a network). */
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
    private var cancelled = false

    val now: StateFlow<UpdateWork?> = flow.asStateFlow()

    /** The owner asked for a job: it is queued from now on. */
    @Synchronized
    internal fun begin() {
        cancelled = false
        flow.value = UpdateWork.Queued
    }

    /** "Cancel": nothing is at work, and what the job says while it ends is not shown. */
    @Synchronized
    internal fun cancel() {
        cancelled = true
        flow.value = null
    }

    @Synchronized
    internal fun set(work: UpdateWork?) {
        if (!cancelled) flow.value = work
    }

    /** The daily run's download, told to an owner whose own job waits for it; else to nobody. */
    @Synchronized
    internal fun setForWaiting(work: UpdateWork) {
        val now = flow.value
        if (now == UpdateWork.Queued || now is UpdateWork.Downloading) flow.value = work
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
    /** Whether Android has no room for this many bytes. */
    val full: (Long) -> Boolean,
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
    fun byItself(attempt: Int, stopped: () -> Boolean): Step {
        if (!store.wanted) return Step.OVER
        // A later try of the same day goes on with what the first one found.
        val known = store.found.takeIf { attempt > 0 && fresh() }
        val release =
            known
                ?: when (val looked = look.look()) {
                    is Looked.Newer -> looked.release
                    Looked.UpToDate -> {
                        clear()
                        return Step.OVER
                    }
                    Looked.NoAnswer -> return laterUnless(attempt)
                }
        if (release.number.versionCode == store.leftAlone || store.skipped) return Step.OVER
        if (!world.allowed()) {
            store.missed = true
            return Step.OVER
        }
        // The switch and "Skip" count to the end: a run the owner ended installs nothing.
        val halted = { stopped() || !store.wanted || store.skipped }
        return bring(release, attempt, halted, progress::setForWaiting) { file ->
            handOver(file, release, { halted() || world.busy() }) {
                // Before the commit: it may end the process, and then nobody notes it any more.
                store.leftAlone = release.number.versionCode
            }
        }
    }

    /** "Download": the release that was found is fetched and checked, and nothing more. */
    fun download(attempt: Int, stopped: () -> Boolean): Step =
        onTheOwnersWord(attempt, stopped) { _, _ ->
            progress.set(null)
            Step.OVER
        }

    /** "Install": the release that was found; it is fetched first when it is not here. */
    fun byOwner(attempt: Int, stopped: () -> Boolean): Step =
        onTheOwnersWord(attempt, stopped) { release, file ->
            if (stopped()) return@onTheOwnersWord Step.LATER
            progress.set(UpdateWork.Installing)
            handOver(file, release, world.writing) {}
                .also {
                    if (it == Step.LATER) progress.set(UpdateWork.WaitsForSong)
                }
        }

    private fun onTheOwnersWord(
        attempt: Int,
        stopped: () -> Boolean,
        then: (Release, File) -> Step,
    ): Step {
        val release = store.found
        if (release == null || !world.allowed()) {
            progress.set(null)
            return Step.OVER
        }
        store.problem = null
        val step = bring(release, attempt, stopped, progress::set) { file -> then(release, file) }
        // It goes on once there is internet again: no number that stands still.
        if (step == Step.LATER && progress.now.value is UpdateWork.Downloading) {
            progress.set(UpdateWork.Queued)
        }
        // While Android has it, its answer ends the progress ([InstallAnswer]).
        if (step == Step.OVER && store.problem != null) progress.set(null)
        return step
    }

    /** Deletes everything that was downloaded. */
    fun clear() = clear(folder, store)

    private fun fresh(): Boolean {
        val checked = store.checkedAt ?: return false
        return now() - checked in 0 until FRESH_MS
    }

    private fun laterUnless(attempt: Int) = if (attempt < MORE_TRIES) Step.LATER else Step.OVER

    /** Downloads [release], unless it is there, checks it and goes on with [then]. */
    private fun bring(
        release: Release,
        attempt: Int,
        stopped: () -> Boolean,
        tell: (UpdateWork) -> Unit,
        then: (File) -> Step,
    ): Step {
        // Named after the hash too, so that a file is never taken for another one's beginning.
        val own = File(folder, "${release.number}-${release.sha256}")
        folder.listFiles().orEmpty().filter { it != own }.forEach { it.deleteRecursively() }
        val files = filesOf(own, store, release)
        files.consent()
        val throttle = ProgressThrottle(TOLD_EVERY)
        val state =
            try {
                files.download(source) { done, total ->
                    if (stopped()) throw DownloadStopped()
                    if (throttle.due(done, total)) tell(UpdateWork.Downloading(done, total))
                }
                files.state().getValue(release.file)
            } catch (e: DownloadStopped) {
                Log.i(TAG, "the download was stopped; what is there stays")
                return Step.LATER
            }
        if (state is FileState.Failed) return failed(release, state, attempt)
        val file = files.readyPath(release.file) ?: return laterUnless(attempt)
        world.fault(file, release)?.let { fault ->
            Log.w(TAG, "release ${release.number} is not installed: $fault")
            return notOurs(release)
        }
        store.problem = null
        store.ready = true
        return then(file)
    }

    private fun failed(release: Release, state: FileState.Failed, attempt: Int): Step {
        Log.w(TAG, "release ${release.number} was not downloaded: ${state.reason}")
        if (state.permanent) return notOurs(release)
        if (state.reason == NO_SPACE_REASON) {
            store.problem = UpdateProblem.NO_SPACE
            return Step.OVER
        }
        val step = laterUnless(attempt)
        if (step == Step.OVER) store.problem = UpdateProblem.DOWNLOAD
        return step
    }

    private fun notOurs(release: Release): Step {
        store.problem = UpdateProblem.NOT_OURS
        store.leftAlone = release.number.versionCode
        clear()
        return Step.OVER
    }

    /**
     * Gives [file] to Android and has it installed, unless [wait] says no: before, and again once
     * Android has the bytes, because that takes a moment. [note] runs right before the last step.
     */
    private fun handOver(
        file: File,
        release: Release,
        wait: () -> Boolean,
        note: () -> Unit,
    ): Step {
        if (wait()) return Step.LATER
        try {
            val prepared = installer.prepare(file, release)
            if (wait()) {
                prepared.abandon()
                return Step.LATER
            }
            note()
            prepared.commit()
        } catch (e: IOException) {
            notTaken(release, e)
        } catch (e: RuntimeException) {
            // What the installer refuses comes as SecurityException, IllegalStateException and
            // more.
            notTaken(release, e)
        }
        return Step.OVER
    }

    private fun notTaken(release: Release, e: Exception) {
        Log.w(TAG, "Android did not take release ${release.number}: $e", e)
        // Android's installer has words of its own for a full phone, so the room is read too.
        val full =
            e.message?.let { "ENOSPC" in it || "No space left" in it } == true ||
                world.full(release.bytes)
        store.problem = if (full) UpdateProblem.NO_SPACE else UpdateProblem.INSTALL
        store.leftAlone = if (full) 0 else release.number.versionCode
    }

    private companion object {
        /** How many tries follow the first one before the next day. */
        const val MORE_TRIES = 3

        /** How many bytes lie between two numbers the page shows. */
        const val TOLD_EVERY = 1L shl 20

        /** How long an answer of GitHub's counts for the tries that follow. */
        const val FRESH_MS = 12 * 60 * 60 * 1000L
    }
}

/** The download of [release] in [own], resumed and checked like a model's (SPEC-models). */
private fun filesOf(own: File, store: UpdateStore, release: Release) =
    ModelStore(
        own,
        store.prefs,
        Manifest(
            release.url.substringBeforeLast('/'),
            listOf(ModelFile(release.file, release.bytes, release.sha256)),
        ),
        consentKey = "download.agreed",
        decidedKey = "download.decided",
        askedKey = "download.asked",
    )

/** Deletes what was downloaded into [folder] and what [store] knows of it. */
internal fun clear(folder: File, store: UpdateStore) {
    if (folder.exists() && !folder.deleteRecursively()) {
        Log.w(TAG, "old downloads could not all be deleted")
    }
    store.forgetDownloads()
}
