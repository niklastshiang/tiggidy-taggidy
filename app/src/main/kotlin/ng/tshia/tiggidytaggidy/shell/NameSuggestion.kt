package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.suggestion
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
        // What the memory suggests may be what the file says by now (the owner took it, the memory
        // followed the write): that is no difference (SPEC-names 6, "equal names are no
        // suggestion").
        (it.title == row.title.orEmpty() && it.artist == row.artist.orEmpty()) ||
            kept(row.uri, row.title.orEmpty(), row.artist.orEmpty())
    }
}
