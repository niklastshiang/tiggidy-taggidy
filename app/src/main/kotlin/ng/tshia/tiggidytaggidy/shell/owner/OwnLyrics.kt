package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.ReplacedLyrics
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.appGrantTaker
import ng.tshia.tiggidytaggidy.library.ownLyricsEdit
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.pipeline.AlignmentService
import ng.tshia.tiggidytaggidy.pipeline.OwnTextSong
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.pipeline.OwnTexts
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.ownTextsToTime
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import ng.tshia.tiggidytaggidy.shell.cleanup.ownLrcText
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer

/**
 * Writes the owner's own text into a song (SPEC-own-lyrics 8 to 10): with its times once the phone
 * has set them ([timed]), or without when he says so ([plain]). It goes the way of every write of
 * the owner's: through the library with its copy, its check and its undo step, in both modes; then
 * the memories go along to the stamp after the write ([follow]), what waits for the song's lyrics
 * ends ([ended]) and the index reads the song again.
 */
class OwnLyricsWrite(
    private val library: Library,
    private val texts: OwnersLyrics,
    /** The text of the `.lrc` next to a song when the app made it, else null. */
    private val ownLrc: (Song) -> String?,
    private val follow: (Uri, FileStamp, FileStamp) -> Unit,
    private val ended: (Uri, FileStamp, Set<SuggestionItem>) -> Unit,
    private val reindex: suspend (Song) -> Unit,
) {
    /**
     * Writes [lines], the times of [own] for the file of [stamp], and the `.lrc` beside it; the
     * text is done with then. Null: the owner changed the text meanwhile, nothing was written. A
     * file that changed, is gone or has no grant leaves the text waiting; one that cannot be
     * written leaves the text for the owner to decide.
     */
    suspend fun timed(own: OwnTextSong, stamp: FileStamp, lines: List<TimedLine>): WriteResult? {
        val uri = own.song.uri
        if (!texts.isWaiting(uri, own.text)) return null
        val written =
            write(
                SongResult(
                    own.song,
                    stamp,
                    ownLyricsEdit(ReplacedLyrics.Synced(lines)),
                    lrc = formatLrc(lines),
                    lyrics = lines,
                ),
            )
        when (written) {
            WriteResult.WRITTEN -> texts.written(uri, own.text)
            WriteResult.FAILED,
            WriteResult.UNSUPPORTED -> texts.settle(uri, own.text, OwnTextState.CANNOT)
            WriteResult.CHANGED,
            WriteResult.GONE,
            WriteResult.REFUSED,
            WriteResult.NO_ROOM -> Unit
        }
        return written
    }

    /**
     * Writes the text the owner pasted for [song] without times, into the file of [stamp]; an
     * `.lrc` of the app gets the same text. The text stays remembered as saved, so the app looks
     * for no other lyrics. Null: there is no text.
     */
    suspend fun plain(song: Song, stamp: FileStamp): WriteResult? {
        val own = texts.of(song.uri) ?: return null
        val text = withoutTimes(own.text)
        val written =
            write(
                SongResult(
                    song,
                    stamp,
                    ownLyricsEdit(ReplacedLyrics.Plain(text)),
                    lrc = ownLrc(song)?.let { text },
                    replaced = ReplacedLyrics.Plain(text),
                ),
            )
        if (written == WriteResult.WRITTEN) texts.settle(song.uri, own.text, OwnTextState.KEPT)
        return written
    }

    private suspend fun write(result: SongResult): WriteResult {
        val uri = result.song.uri
        val outcome = library.write(listOf(result))
        val written = outcome.results[uri] ?: WriteResult.FAILED
        // After a failed write the copy went back over the file: a new stamp too, the app's doing.
        outcome.after[uri]?.let { after ->
            follow(uri, result.stamp, after)
            if (written == WriteResult.WRITTEN) ended(uri, after, setOf(SuggestionItem.LYRICS))
        }
        reindex(result.song)
        Log.i(TAG, "the owner's text for ${result.song.displayName}: $written")
        return written
    }

    private companion object {
        const val TAG = "TiggidyOwner"
    }
}

/** The most characters a pasted text may have: several times the longest song's. */
const val OWN_TEXT_MAX = 20_000

/**
 * What the owner pasted, as it is kept: line ends as `\n`, no byte order mark, no blank lines
 * before and after.
 */
fun tidied(pasted: String): String =
    pasted.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()

/** The words of [text] alone, when its lines bring times along. */
internal fun withoutTimes(text: String): String =
    parseLrc(text)?.lines?.joinToString("\n") { it.text }?.trim() ?: text

private fun ownLyricsWrite(app: Context, atTheTap: Boolean): OwnLyricsWrite {
    val database = QueueDatabase.shared(app)
    val files = MediaStoreFiles(app)
    val indexer = songIndexer(app)
    return OwnLyricsWrite(
        MediaLibrary(files, SongQueue(database), writeGuard(app), atTheTap = atTheTap),
        OwnersLyrics(database),
        { ownLrcText(files, it) },
        memoriesFollow(database),
        ownersItemsEnd(database),
        { indexer.update(it) },
    )
}

/** The owner's texts as the service's loop times and writes them, on the real files. */
fun ownTexts(context: Context): OwnTexts =
    object : OwnTexts {
        private val app = context.applicationContext
        private val texts = OwnersLyrics(QueueDatabase.shared(app))

        override fun waiting() = ownTextsToTime(app, QueueDatabase.shared(app))

        override fun has(song: Song) = texts.has(song.uri)

        override fun begin(own: OwnTextSong) = texts.beginAttempt(own.song.uri, own.text)

        override fun end(own: OwnTextSong) = texts.endAttempt(own.song.uri, own.text)

        override fun settle(own: OwnTextSong, state: OwnTextState) =
            texts.settle(own.song.uri, own.text, state)

        // No tap is behind this write, the loop may have worked for minutes: it asks the system
        // for nothing, the grant was taken when the text was saved.
        override suspend fun write(
            own: OwnTextSong,
            stamp: FileStamp,
            lines: List<TimedLine>,
        ): Boolean =
            OwnersWrites.inTurn {
                ownLyricsWrite(app, atTheTap = false).timed(own, stamp, lines)
            } == WriteResult.NO_ROOM
    }

/**
 * "Save and time" (SPEC-own-lyrics 4, 5): keeps [text] for the song at [uri], and then has it timed
 * ([timeOwnText]), beyond the page's life. False when the text could not be kept.
 */
fun saveOwnText(app: Context, uri: Uri, text: String): Boolean {
    val database = QueueDatabase.shared(app)
    try {
        OwnersLyrics(database).save(uri, text)
    } catch (e: RuntimeException) {
        Log.w(TAG, "the owner's text for $uri could not be kept: $e", e)
        return false
    }
    RunSignal.emit()
    OwnersWrites.scope.launch { timeOwnText(app, uri) }
    return true
}

/**
 * Takes the grant to write the song at [uri] at the owner's tap (the system may ask him) and starts
 * the service when a text can be timed now. What does not work out here is made up for by the next
 * run, which counts the text as work left.
 */
private suspend fun timeOwnText(app: Context, uri: Uri) {
    val database = QueueDatabase.shared(app)
    try {
        appGrantTaker(MediaStoreFiles(app), atTheTap = true).take(listOf(uri))
        if (ownTextsToTime(app, database).isNotEmpty()) AlignmentService.start(app)
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        // Not allowed to start, or the system did not answer: the next run starts it.
        Log.w(TAG, "the owner's text for $uri waits, the timing did not start: $e", e)
    }
}

/** "Save without times" for the song at [uri]; null when there is no text or no such song. */
suspend fun keepOwnText(app: Context, uri: Uri): WriteResult? = OwnersWrites.inTurn {
    val database = QueueDatabase.shared(app)
    val row = SongIndex(database).get(uri)
    val song = SongQueue(database).all().firstOrNull { it.uri == uri }
    if (row == null || song == null) null
    else ownLyricsWrite(app, atTheTap = true).plain(song, row.stamp)
}

private const val TAG = "TiggidyOwner"
