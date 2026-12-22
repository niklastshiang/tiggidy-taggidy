package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import java.text.Collator
import java.util.Locale
import ng.tshia.tiggidytaggidy.library.RunSong
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState

/**
 * One song of the run the dialog of "Undo the last run" lists (SPEC-changes-shown 15). [title] is
 * null for a song the index does not hold any more ([gone]); [body] says what the run changed.
 */
data class RunRow(
    val uri: Uri,
    val title: String?,
    val artist: String?,
    val body: CardBody,
    val gone: Boolean,
)

/**
 * The rows of [songs], in the order of the dialog: by title without regard to case or accents, then
 * artist, then URI; a song the undo store cannot find any more ([RunSong.known] false) last. The
 * title is the list's: the index's title, else its file name; a song only the queue knows has the
 * queue's file name.
 */
internal fun runRows(
    songs: List<RunSong>,
    known: Map<Uri, Song>,
    indexed: Map<Uri, IndexedSong>,
): List<RunRow> {
    val rows = songs.map { song ->
        val entry = indexed[song.uri]
        RunRow(
            song.uri,
            title =
                if (!song.known) {
                    null
                } else {
                    entry?.title?.takeIf { it.isNotBlank() }
                        ?: entry?.displayName
                        ?: known[song.uri]?.displayName.orEmpty()
                },
            artist = if (song.known) entry?.artist?.takeIf { it.isNotBlank() } else null,
            body = UndoCardState.bodyOf(song.record),
            gone = !song.known,
        )
    }
    // Primary strength: "Alpha" and "alpha" and "Ärger" sort by their letters, not by case or mark.
    val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
    return rows.sortedWith(
        compareBy<RunRow> { it.gone }
            .thenComparator { a, b -> collator.compare(a.title.orEmpty(), b.title.orEmpty()) }
            .thenComparator { a, b -> collator.compare(a.artist.orEmpty(), b.artist.orEmpty()) }
            .thenBy { it.uri.toString() },
    )
}
