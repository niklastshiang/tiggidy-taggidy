package ng.tshia.tiggidytaggidy.shell.backup

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.backup.BackupCodec
import ng.tshia.tiggidytaggidy.backup.BackupContent
import ng.tshia.tiggidytaggidy.backup.BackupFiles
import ng.tshia.tiggidytaggidy.backup.BackupHead
import ng.tshia.tiggidytaggidy.backup.OpenedBackup
import ng.tshia.tiggidytaggidy.backup.Restore
import ng.tshia.tiggidytaggidy.backup.RestoreLeft
import ng.tshia.tiggidytaggidy.backup.RestorePreview
import ng.tshia.tiggidytaggidy.library.Song

/** Why a file cannot be restored (SPEC-backup 6). */
sealed interface Refusal {
    data object NotABackup : Refusal

    data object Damaged : Refusal

    /** Written by release [version], in a form this one does not know. */
    data class Newer(val version: String) : Refusal

    /** The file cannot be read at all. */
    data object Unreadable : Refusal

    /** The songs of this phone cannot be read, so nothing can be said about them. */
    data object NoSongs : Refusal
}

/** Where the restoring of a file stands. */
sealed interface OpenFile {
    /** The file is not one to restore. */
    data class Refused(val why: Refusal) : OpenFile

    /** It needs its password; [wrong]: the last one was not it. */
    data class Locked(val head: BackupHead, val wrong: Boolean = false) : OpenFile

    /** What restoring would do; [chosen] says where a folder that is not here is on this phone. */
    data class Shown(
        val head: BackupHead,
        val songs: Int,
        val preview: RestorePreview,
        val chosen: Map<String, String> = emptyMap(),
    ) : OpenFile
}

/** What the page says about the last tap. */
enum class BackupNote {
    SAVED,
    NOT_SAVED,

    /** The songs of this phone cannot be read, so there was nothing to save of them. */
    NOT_SAVED_NO_SONGS,
    NOT_RESTORED,
    UNDONE,

    /** Another tap that could not be carried out to its end. */
    FAILED,
}

/** What the page "Backup" shows. */
data class BackupState(
    /** When the last backup was saved, in milliseconds; null: never. */
    val saved: Long? = null,
    /** Whether there is an AcoustID key to save along. */
    val keyThere: Boolean = false,
    val left: RestoreLeft? = null,
    /** The folders that hold songs on this phone, to choose from. */
    val folders: List<String> = emptyList(),
    val open: OpenFile? = null,
    /** Something is being written, read or restored. */
    val busy: Boolean = false,
    val note: BackupNote? = null,
    /** How many times a backup was restored or that undone since the app started. */
    val changes: Int = 0,
)

/** What saving and restoring touch. */
class BackupSources(
    val restore: Restore,
    val files: BackupFiles,
    /** This release, `<major>.<minor>`. */
    val version: String,
    val now: () -> Long,
    val saved: () -> Long?,
    val keepSaved: (Long) -> Unit,
    val keyThere: () -> Boolean,
    /** The folders that hold songs now; null when that cannot be told. */
    val folders: () -> Collection<String>?,
    /** The song left the app's scope: its index row goes. */
    val drop: suspend (Uri) -> Unit,
    /** Queues what came back in, and says which songs. */
    val readAgain: () -> List<Song>,
    val index: suspend (Song) -> Unit,
    /** Asks for a run of the job, once the setup is over. */
    val startRun: () -> Unit,
    /** The screens read again. */
    val changed: () -> Unit,
)

/** The state holder of the page "Backup" and of the setup's first question (SPEC-backup 16-18). */
class BackupController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val sources: BackupSources,
) {
    private val shown = MutableStateFlow(BackupState())

    /** What the page shows. */
    val state: StateFlow<BackupState> = shown.asStateFlow()

    private val turn = Mutex()

    /** The next backup, between the tap and the file picker's answer. */
    private class Request(val password: CharArray?)

    private var request: Request? = null
    private var locked: OpenedBackup.Locked? = null
    private var read: OpenedBackup.Read? = null

    /** Reads again what the page says, when it comes to the front. */
    fun reload() = work {
        try {
            look()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the page could not be read: ${e.javaClass.simpleName}")
        }
    }

    private fun look() {
        if (sources.restore.settleFolders()) sources.changed()
        shown.update {
            it.copy(
                saved = sources.saved(),
                keyThere = sources.keyThere(),
                left = sources.restore.left(),
                folders = sources.folders().orEmpty().sorted(),
            )
        }
    }

    /**
     * "Save backup" was tapped: with a [password] the AcoustID key goes along and everything is
     * encrypted. The file picker is asked next, and [save] is its answer.
     */
    fun prepare(password: String?) {
        request = Request(password?.toCharArray())
        shown.update { it.copy(note = null) }
    }

    /** The owner chose the file [uri]; null: the picker was closed. */
    fun save(uri: Uri?) {
        val asked = request
        request = null
        if (uri == null) return
        busy(BackupNote.NOT_SAVED) {
            // Without a request the process died behind the picker: whether a password was wanted
            // is not known any more, so nothing is written.
            val note = if (asked == null) BackupNote.NOT_SAVED else write(uri, asked.password)
            if (note != BackupNote.SAVED) sources.files.delete(uri)
            look()
            shown.update { it.copy(note = note) }
        }
    }

    private fun write(uri: Uri, password: CharArray?): BackupNote {
        val content =
            sources.restore.contents(withKey = password != null)
                ?: return BackupNote.NOT_SAVED_NO_SONGS
        val now = sources.now()
        val bytes = BackupCodec.write(content, BackupHead(sources.version, now), password)
        password?.fill(' ')
        if (!sources.files.write(uri, bytes)) return BackupNote.NOT_SAVED
        sources.keepSaved(now)
        return BackupNote.SAVED
    }

    /** The owner chose [uri] to restore; null: the picker was closed. */
    fun open(uri: Uri?) {
        if (uri == null) return
        busy {
            val bytes = sources.files.read(uri)
            if (bytes == null) refuse(Refusal.Unreadable) else show(BackupCodec.read(bytes))
        }
    }

    /** Android has no file picker to open: nothing was saved or read. */
    fun withoutPicker() {
        request = null
        shown.update { it.copy(note = BackupNote.FAILED) }
    }

    /** The music may not be read, which restoring needs first. */
    fun openWithoutSongs() = refuse(Refusal.NoSongs)

    /** The [password] of the file that is open. */
    fun unlock(password: String) {
        val file = locked ?: return
        busy {
            val opened = BackupCodec.unlock(file, password.toCharArray())
            if (opened == null) show(OpenFile.Locked(file.head, wrong = true)) else show(opened)
        }
    }

    private fun show(opened: OpenedBackup) {
        when (opened) {
            OpenedBackup.NotABackup -> refuse(Refusal.NotABackup)
            OpenedBackup.Damaged -> refuse(Refusal.Damaged)
            is OpenedBackup.Newer -> refuse(Refusal.Newer(opened.version))
            is OpenedBackup.Locked -> {
                locked = opened
                show(OpenFile.Locked(opened.head))
            }
            is OpenedBackup.Read -> {
                val preview =
                    sources.restore.preview(opened.content) ?: return refuse(Refusal.NoSongs)
                read = opened
                look()
                show(OpenFile.Shown(opened.head, opened.content.songs.size, preview))
            }
        }
    }

    private fun refuse(why: Refusal) = show(OpenFile.Refused(why))

    private fun show(file: OpenFile) = shown.update { it.copy(open = file, note = null) }

    /** The [folder] of the open backup is [now] on this phone. */
    fun choose(folder: String, now: String) = shown.update { state ->
        val file = state.open as? OpenFile.Shown ?: return@update state
        state.copy(open = file.copy(chosen = file.chosen + (folder to now)))
    }

    /** "Cancel": the file is closed and nothing has changed. A restore that runs ends first. */
    fun close() {
        if (!state.value.busy) forget()
    }

    private fun forget() {
        locked = null
        read = null
        shown.update { it.copy(open = null, note = null) }
    }

    /** "Restore". */
    fun restore() {
        val file = state.value.open as? OpenFile.Shown ?: return
        val opened = read ?: return
        busy(BackupNote.NOT_RESTORED) {
            val restored = restore(opened.head, opened.content, file.chosen)
            if (restored == null) {
                shown.update { it.copy(note = BackupNote.NOT_RESTORED) }
                return@busy
            }
            forget()
            look()
            shown.update { it.copy(changes = it.changes + 1) }
            follow(restored)
        }
    }

    private fun restore(
        head: BackupHead,
        content: BackupContent,
        chosen: Map<String, String>,
    ): List<Uri>? {
        val gone = sources.restore.restore(head, content)?.gone ?: return null
        return gone + chosen.flatMap { (folder, now) -> sources.restore.settle(folder, now) }
    }

    /** The open [folder] is [now] here; null: it is gone. */
    fun settle(folder: String, now: String?) = busy {
        val gone = sources.restore.settle(folder, now)
        look()
        follow(gone)
    }

    /** "Undo" of the last restore. */
    fun undo() = busy {
        sources.restore.undo()
        look()
        shown.update { it.copy(note = BackupNote.UNDONE, changes = it.changes + 1) }
        follow(emptyList())
    }

    /** Tidying up that the next refresh or scan does as well when it fails here. */
    private suspend fun follow(gone: List<Uri>) {
        sources.changed()
        try {
            gone.forEach { sources.drop(it) }
            sources.readAgain().forEach { sources.index(it) }
            sources.startRun()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the index is left to the next refresh: ${e.javaClass.simpleName}")
        }
        sources.changed()
    }

    private fun busy(failure: BackupNote = BackupNote.FAILED, block: suspend () -> Unit) = work {
        shown.update { it.copy(busy = true) }
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "not finished: ${e.javaClass.simpleName}")
            shown.update { it.copy(note = failure) }
        } finally {
            shown.update { it.copy(busy = false) }
        }
    }

    /** One tap to its end, also when the page is left meanwhile. */
    private fun work(block: suspend () -> Unit) = scope.launch {
        withContext(NonCancellable + io) { turn.withLock { block() } }
    }

    private companion object {
        const val TAG = "TiggidyBackup"
    }
}
