package ng.tshia.tiggidytaggidy.shell.owntext

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.sungLines
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.owner.OWN_TEXT_MAX
import ng.tshia.tiggidytaggidy.shell.owner.saveOwnText
import ng.tshia.tiggidytaggidy.shell.owner.tidied

/** What the page says of the song and starts with. */
data class OwnTextPageState(
    /** The song's title, else the file's name. */
    val heading: String,
    val artist: String?,
    /** The text the owner pasted before; empty when there is none. */
    val start: String,
    /** The song has lyrics, which the text replaces. */
    val replaces: Boolean,
    /** The text could not be kept: it is still in the field. */
    val notKept: Boolean = false,
    val saving: Boolean = false,
)

/** What the page says of the text in its field (SPEC-own-lyrics 3). */
data class OwnTextFacts(
    /** The lines that are sung: neither blank nor the name of a part. */
    val lines: Int,
    /** The text brings its times along. */
    val timed: Boolean,
    val tooLong: Boolean,
) {
    val canSave: Boolean
        get() = lines > 0 && !tooLong

    companion object {
        /** The facts of what stands in the field, by the core's own reading. */
        fun of(text: String): OwnTextFacts {
            val tidy = tidied(text)
            if (tidy.length > OWN_TEXT_MAX) return OwnTextFacts(0, timed = false, tooLong = true)
            return OwnTextFacts(sungLines(tidy).toInt(), parseLrc(tidy) != null, tooLong = false)
        }
    }
}

/** What the page reads and does. */
class OwnTextSources(
    val song: (Uri) -> IndexedSong?,
    /** The text pasted before; null when there is none. */
    val before: (Uri) -> String?,
    /** Keeps the text and has it timed; false when it could not be kept. */
    val save: (Uri, String) -> Boolean,
)

/** The state holder of the page "Paste lyrics" for the song at [uri] (SPEC-own-lyrics 2). */
class OwnTextController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    val uri: Uri,
    private val sources: OwnTextSources,
) {
    private val shown = MutableStateFlow<OwnTextPageState?>(null)

    /** What the page shows; null until the song was read, and for a song the index has not. */
    val state: StateFlow<OwnTextPageState?> = shown.asStateFlow()

    init {
        scope.launch {
            shown.value =
                withContext(io) {
                    sources.song(uri)?.let { song ->
                        OwnTextPageState(
                            heading = song.title?.takeIf { it.isNotBlank() } ?: song.displayName,
                            artist = song.artist?.takeIf { it.isNotBlank() },
                            start = sources.before(uri).orEmpty(),
                            replaces =
                                song.lyrics == LyricsStatus.SYNCED ||
                                    song.lyrics == LyricsStatus.PLAIN,
                        )
                    }
                }
        }
    }

    /**
     * "Save and time" with [text]: [saved] is called once it is kept. A text that could not be kept
     * stays in the field, and the page says so. A second tap meanwhile does nothing.
     */
    fun save(text: String, saved: () -> Unit) {
        val now = shown.value ?: return
        if (now.saving) return
        shown.update { it?.copy(saving = true, notKept = false) }
        scope.launch {
            val kept =
                withContext(io + NonCancellable) {
                    val tidy = tidied(text)
                    OwnTextFacts.of(tidy).canSave && sources.save(uri, tidy)
                }
            shown.update { it?.copy(saving = false, notKept = !kept) }
            if (kept) saved()
        }
    }
}

internal fun ownTextSources(context: Context): OwnTextSources {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    return OwnTextSources(
        song = SongIndex(database)::get,
        before = { OwnersLyrics(database).of(it)?.text },
        save = { uri, text -> saveOwnText(app, uri, text) },
    )
}

/** Holds the page's [OwnTextController] across a turn of the screen; one song at a time. */
class OwnTextViewModel(application: Application) : AndroidViewModel(application) {
    private class Open(val controller: OwnTextController, val scope: CoroutineScope)

    private var current: Open? = null

    /** The page for [uri]; the one before is dropped. */
    fun controller(uri: Uri): OwnTextController {
        current
            ?.takeIf { it.controller.uri == uri }
            ?.let {
                return it.controller
            }
        leave()
        val views = viewModelScope.coroutineContext
        val scope = CoroutineScope(views + SupervisorJob(views[Job]))
        val controller =
            OwnTextController(scope, Dispatchers.IO, uri, ownTextSources(getApplication()))
        current = Open(controller, scope)
        return controller
    }

    /** The page is closed: it starts anew the next time. */
    fun leave() {
        current?.scope?.cancel()
        current = null
    }
}
