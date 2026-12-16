package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WaitingRow
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The name to offer instead of the own one of the song in [row], from what `identify` remembers of
 * it ([recalled]); null when there is none, when the owner [kept] the song's own, or when the app
 * cannot write the file (SPEC-names 8). The song view's card and the list's line both ask here.
 */
fun suggestionFor(
    row: IndexedSong,
    recalled: Recalled,
    kept: (Uri, String, String) -> Boolean,
): Suggestion? {
    if (row.file.codec == Codec.OTHER) return null
    val clues = SongClues(row.title, row.artist, row.album, row.durationMs, row.displayName)
    return recalled.suggestion(clues)?.takeUnless {
        kept(row.uri, row.title.orEmpty(), row.artist.orEmpty())
    }
}

/**
 * The songs that may have a wrong name, for the list's line (SPEC-names 9): those with a waiting
 * suggestion of the item name that *differs* ([waiting], the rows at the stamp the index holds), so
 * that the line and the song view's card never say different things.
 */
class WrongNames(private val waiting: () -> List<WaitingRow>) {
    /** Those of [songs] with a name to suggest. */
    fun of(songs: List<IndexedSong>): Set<Uri> {
        val rows =
            waiting()
                .filter { it.item == SuggestionItem.NAME && it.kind == SuggestionKind.DIFFERS }
                .groupBy { it.uri }
        if (rows.isEmpty()) return emptySet()
        return songs
            .filter { song -> rows[song.uri]?.any { it.stamp == song.stamp } == true }
            .map { it.uri }
            .toSet()
    }
}
