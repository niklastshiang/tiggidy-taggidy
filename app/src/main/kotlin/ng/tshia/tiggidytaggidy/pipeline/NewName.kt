package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song

/**
 * The song at [uri] gets a new name: "not recognised", "no cover found" and a genre MusicBrainz was
 * asked for in vain under the old one are forgotten, so that they are asked with the new one
 * (SPEC-names 10, SPEC-genre-mood 11). What was found stays. Says whether anything was forgotten.
 */
fun forgetNameMisses(
    identities: IdentityMemory,
    covers: CoverMemory,
    genres: GenreMoodMemory,
    uri: Uri,
    stamp: FileStamp,
): Boolean {
    val identity = identities.recall(uri, stamp)
    val unknown = identity is Recalled.NotFound || identity is Recalled.Unsure
    if (unknown) identities.forget(uri)
    val noCover = covers.recall(uri, stamp) is CoverRecalled.NoneFound
    if (noCover) covers.forget(uri)
    val noGenre = genres.forgetAskedGenre(uri, stamp)
    return unknown || noCover || noGenre
}

/**
 * What follows a name the owner took over with "Use" (SPEC-names 10): the misses under the old name
 * (the genre's included) are forgotten, "nothing found" of the lyrics too, the count of failed
 * further LRCLIB requests starts over (SPEC-lyrics-artist-fallback 9: the old failures say nothing
 * about the new name), and the song is queued again ([requeue]) and a run started ([start]) when
 * there is something to ask again. The one place where the app's own write starts work, on the
 * owner's tap.
 */
class NewName(
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val genres: GenreMoodMemory,
    private val requeue: (Song) -> Unit,
    private val start: () -> Unit,
) {
    /** [song] has its new name in the file that now has [stamp]. */
    fun written(song: Song, stamp: FileStamp) {
        val noLyrics = memory.recall(song.uri, stamp) is Memory.NoLyrics
        if (noLyrics) memory.forget(song.uri)
        // A song that only holds a count is due anyway: nothing to queue for it.
        memory.resetFurtherFailures(song.uri, stamp)
        val misses = forgetNameMisses(identities, covers, genres, song.uri, stamp)
        if (noLyrics || misses) {
            requeue(song)
            start()
        }
    }
}
