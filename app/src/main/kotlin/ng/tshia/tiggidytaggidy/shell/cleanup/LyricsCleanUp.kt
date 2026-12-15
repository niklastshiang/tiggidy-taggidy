package ng.tshia.tiggidytaggidy.shell.cleanup

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.LineChange
import ng.tshia.tiggidytaggidy.core.cleanUp
import ng.tshia.tiggidytaggidy.core.cleanUpText
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.ReplacedLyrics
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.lrcPlacement
import ng.tshia.tiggidytaggidy.library.replacedLyricsEdit
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * A song in whose lyrics the clean-up found credits or adverts, as the index has it: what goes or
 * changes ([changes]) and the [lyrics] without it. Only the file of [stamp] is changed, so what the
 * owner was shown is what is written.
 */
data class SongToClean(
    val uri: Uri,
    val stamp: FileStamp,
    /** The title, else the file name. */
    val heading: String,
    val title: String?,
    val artist: String?,
    val changes: List<LineChange>,
    val lyrics: ReplacedLyrics,
)

/**
 * What the clean-up finds in [row]'s lyrics (SPEC-lyrics-cleanup 1 to 7): in the synced ones, else
 * in the plain ones; null when nothing goes, or when the app does not write this kind of file.
 */
fun songToClean(row: IndexedSong): SongToClean? {
    if (row.file.codec == Codec.OTHER) return null
    val title = row.title.orEmpty()
    val artist = row.artist.orEmpty()
    val synced = row.syncedLines
    val plain = row.plainText
    val (changes, lyrics) =
        when {
            synced != null ->
                cleanUp(synced, title, artist).let { it.changes to ReplacedLyrics.Synced(it.lines) }
            plain != null ->
                cleanUpText(plain, title, artist).let {
                    it.changes to ReplacedLyrics.Plain(it.text)
                }
            else -> return null
        }
    if (changes.isEmpty()) return null
    val heading = row.title?.takeIf { it.isNotBlank() } ?: row.displayName
    return SongToClean(row.uri, row.stamp, heading, row.title, row.artist, changes, lyrics)
}

/**
 * Writes the cleaned lyrics of one song (SPEC-lyrics-cleanup 13 and 17): through the library, with
 * its copy, its check and its undo step, the app's own `.lrc` along with it; then the memories go
 * along to the stamp after the write ([follow]), and a text or lines that `pipeline` still keeps
 * are cleaned too, so the app's own write neither starts work nor is undone by work that waits.
 */
class LyricsCleanUp(
    private val library: Library,
    private val songOf: (Uri) -> Song?,
    /** The text of the `.lrc` next to a song when the app made it, else null. */
    private val ownLrc: (Song) -> String?,
    private val follow: (Uri, FileStamp, FileStamp) -> Unit,
    private val memory: PipelineMemory,
    /** Reads the song into the index again. */
    private val reindex: suspend (Song) -> Unit,
    /** The owner changed these items himself: a suggestion for one of them ends. */
    private val ended: (Uri, FileStamp, Set<SuggestionItem>) -> Unit = { _, _, _ -> },
) {
    /** Cleans [wanted] and says what became of it. */
    suspend fun clean(wanted: SongToClean): WriteResult {
        val uri = wanted.uri
        val song = songOf(uri) ?: return WriteResult.GONE
        val title = wanted.title.orEmpty()
        val artist = wanted.artist.orEmpty()
        val result =
            try {
                SongResult(
                        song,
                        wanted.stamp,
                        replacedLyricsEdit(wanted.lyrics),
                        lrc = ownLrc(song)?.let { cleanedLrc(it, title, artist) },
                        replaced = wanted.lyrics,
                    )
                    .let { library.write(listOf(it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One song never stops the others.
                Log.w(TAG, "the lyrics of $uri are not cleaned up: $e")
                return WriteResult.FAILED
            }
        // After a failed write the copy went back over the file: a new stamp too, the app's doing.
        result.after[uri]?.let { after ->
            follow(uri, wanted.stamp, after)
            if (result.results[uri] == WriteResult.WRITTEN) {
                ended(uri, after, setOf(SuggestionItem.LYRICS))
                memory.cleanUp(
                    uri,
                    after,
                    { cleanUpText(it, title, artist).text },
                    { cleanUp(it, title, artist).lines },
                )
            }
        }
        // A song that was changed meanwhile is read again as well: the next look shows it as it is.
        reindex(song)
        return result.results[uri] ?: WriteResult.FAILED
    }

    /**
     * The app's `.lrc` cleaned by its own lines, because it may hold lines without a time that the
     * file does not; null when nothing in it goes, so it is not written.
     */
    private fun cleanedLrc(text: String, title: String, artist: String): String? =
        parseLrc(text)
            ?.let { cleanUp(it.lines, title, artist) }
            ?.takeIf { it.changes.isNotEmpty() }
            ?.let { formatLrc(it.lines) }

    private companion object {
        const val TAG = "TiggidyCleanUp"
    }
}

/** The text of the `.lrc` next to [song] when the app made it; null for none or another's. */
fun ownLrcText(files: MediaFiles, song: Song): String? =
    files.findLrc(lrcPlacement(song))?.takeIf { it.ownedByApp }?.let { files.readLrc(it.uri) }
