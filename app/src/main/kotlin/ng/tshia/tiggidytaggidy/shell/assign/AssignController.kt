package ng.tshia.tiggidytaggidy.shell.assign

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.AssignMatch
import ng.tshia.tiggidytaggidy.core.AssignNames
import ng.tshia.tiggidytaggidy.core.assignStart
import ng.tshia.tiggidytaggidy.cover.CoverArchiveClient
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.cover.HttpPictureHttp
import ng.tshia.tiggidytaggidy.identify.AssignResult
import ng.tshia.tiggidytaggidy.identify.HttpServiceHttp
import ng.tshia.tiggidytaggidy.identify.MusicBrainzClient
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.THUMBNAIL_DP
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.song.decodeCover
import ng.tshia.tiggidytaggidy.shell.song.keepOwnersChoice

/** What the page "Assign song" asks and writes with. */
class AssignSources(
    /** The song as indexed; null when the index does not know it. */
    val song: (Uri) -> IndexedSong?,
    /** The one search per tap ([MusicBrainzClient.matches]). */
    val search: (title: String, artist: String, durationMs: ULong?) -> AssignResult,
    /** The small front of a release group. */
    val front: (groupId: String) -> FrontResult,
    val decode: (ByteArray) -> ImageBitmap?,
    /** Writes the choice for the file with this stamp, beyond the page's life. */
    val keep: (OwnersChoice, FileStamp, ImageBitmap?) -> Unit,
    /** What the fields begin with. */
    val start: (IndexedSong) -> AssignNames = { assignStart(it.title, it.artist, it.displayName) },
)

/**
 * The state holder of the page "Assign song" for the song at [uri] (SPEC-assign): a search per tap,
 * the matches' fronts one after the other, the match picked and its ticks, and the write.
 */
class AssignController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    val uri: Uri,
    private val sources: AssignSources,
) {
    private val shown = MutableStateFlow<AssignState?>(null)

    /** What the page shows; null until the song was read, and for a song the index has not. */
    val state: StateFlow<AssignState?> = shown.asStateFlow()

    private var searching: Job? = null
    private var used = false

    init {
        scope.launch {
            val song = withContext(io) { sources.song(uri) } ?: return@launch
            shown.value = AssignState(song, withContext(io) { sources.start(song) })
        }
    }

    /** "Search" with what is typed; a search still running gives way. */
    fun search(title: String, artist: String) {
        val song = shown.value?.song ?: return
        if (title.isBlank()) return
        searching?.cancel()
        shown.update {
            it?.copy(search = AssignSearch.Running, picked = null, ticks = emptyMap())
        }
        searching = scope.launch {
            val length = song.durationMs.takeIf { it > 0uL }
            val answer = withContext(io) { sources.search(title, artist, length) }
            val found =
                when (answer) {
                    is AssignResult.Answer -> AssignSearch.Answer(answer.matches)
                    is AssignResult.TryLater -> {
                        Log.i(TAG, "no answer to the owner's search: ${answer.reason}")
                        AssignSearch.Failed
                    }
                }
            shown.update { it?.copy(search = found) }
            if (found is AssignSearch.Answer) loadFronts(found.matches)
        }
    }

    /**
     * The fronts of [matches] that are not there yet, one after the other; an archive that does not
     * answer ends it, and those that are missing keep the plain tile.
     */
    private suspend fun loadFronts(matches: List<AssignMatch>) {
        for (group in matches.mapNotNull { it.groupId }.distinct()) {
            if (shown.value?.covers?.containsKey(group) == true) continue
            val front =
                withContext(io) {
                    try {
                        sources.front(group)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        FrontResult.TryLater("$e")
                    }
                }
            when (front) {
                is FrontResult.Found -> {
                    val picture = withContext(io) { sources.decode(front.bytes) } ?: continue
                    val cover = AssignCover(front.bytes, picture)
                    shown.update { it?.copy(covers = it.covers + (group to cover)) }
                }
                FrontResult.NoneThere -> Unit
                is FrontResult.TryLater -> {
                    Log.i(TAG, "no more fronts: ${front.reason}")
                    return
                }
            }
        }
    }

    /** The owner tapped [match]. */
    fun pick(match: AssignMatch) = shown.update { it?.copy(picked = match, ticks = emptyMap()) }

    /** "Another match", or back: the list again. */
    fun unpick() = shown.update { it?.copy(picked = null, ticks = emptyMap()) }

    /** The tick of [item] of the picked match. */
    fun tick(item: AssignItem, on: Boolean) = shown.update {
        it?.copy(ticks = it.ticks + (item to on))
    }

    /** "Use": writes what is ticked. False when there is nothing to write, or it was used. */
    fun use(): Boolean {
        val now = shown.value ?: return false
        return keep(now, choiceOf(now))
    }

    /** "Use only the name" with what is typed. */
    fun useName(title: String, artist: String): Boolean {
        val now = shown.value ?: return false
        return keep(now, nameOnly(title, artist))
    }

    private fun keep(now: AssignState, choice: OwnersChoice?): Boolean {
        if (used || choice == null) return false
        used = true
        val picture = now.picked?.let(now::coverOf)?.picture?.takeIf { choice.cover != null }
        sources.keep(choice, now.song.stamp, picture)
        return true
    }

    private companion object {
        const val TAG = "TiggidyAssign"
    }
}

/** The page on the real index and services. */
fun assignSources(context: Context, uri: Uri): AssignSources {
    val app = context.applicationContext
    val index = SongIndex(QueueDatabase.shared(app))
    val musicBrainz = MusicBrainzClient(HttpServiceHttp())
    val archive = CoverArchiveClient(HttpPictureHttp())
    val widthPx = (THUMBNAIL_DP * 2 * app.resources.displayMetrics.density).toInt()
    return AssignSources(
        song = index::get,
        search = musicBrainz::matches,
        front = archive::small,
        decode = { decodeCover(it, widthPx) },
        keep = { choice, stamp, picture -> keepOwnersChoice(app, uri, choice, picture, stamp) },
    )
}

/** Holds the [AssignController] of the open page across a turn of the screen. */
class AssignViewModel(application: Application) : AndroidViewModel(application) {
    private class Open(val controller: AssignController, val scope: CoroutineScope)

    private var current: Open? = null

    /** The page for [uri]; the one before is dropped. */
    fun controller(uri: Uri): AssignController {
        current
            ?.takeIf { it.controller.uri == uri }
            ?.let {
                return it.controller
            }
        leave()
        val views = viewModelScope.coroutineContext
        val scope = CoroutineScope(views + SupervisorJob(views[Job]))
        val controller =
            AssignController(scope, Dispatchers.IO, uri, assignSources(getApplication(), uri))
        current = Open(controller, scope)
        return controller
    }

    /** The page is closed: what it still asks for ends, and it starts anew the next time. */
    fun leave() {
        current?.scope?.cancel()
        current = null
    }
}
