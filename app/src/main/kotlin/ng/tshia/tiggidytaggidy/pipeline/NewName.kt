package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song

/**
 * The song at [uri] gets a new name: "not recognised" and "no cover found" under the old one are
 * forgotten, so that both are asked with the new one (SPEC-names 10). What was found stays. Says
 * whether anything was forgotten.
 */
fun forgetNameMisses(
    identities: IdentityMemory,
    covers: CoverMemory,
    uri: Uri,
    stamp: FileStamp,
): Boolean {
    val identity = identities.recall(uri, stamp)
    val unknown = identity is Recalled.NotFound || identity is Recalled.Unsure
    if (unknown) identities.forget(uri)
    val noCover = covers.recall(uri, stamp) is CoverRecalled.NoneFound
    if (noCover) covers.forget(uri)
    return unknown || noCover
}

/**
 * What follows a name the owner took over with "Use" (SPEC-names 10): the misses under the old name
 * are forgotten, "nothing found" of the lyrics too, and the song is queued again ([requeue]) and a
 * run started ([start]) when there is something to ask again. The one place where the app's own
 * write starts work, on the owner's tap.
 */
class NewName(
    private val memory: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val requeue: (Song) -> Unit,
    private val start: () -> Unit,
) {
    /** [song] has its new name in the file that now has [stamp]. */
    fun written(song: Song, stamp: FileStamp) {
        val noLyrics = memory.recall(song.uri, stamp) is Memory.NoLyrics
        if (noLyrics) memory.forget(song.uri)
        val misses = forgetNameMisses(identities, covers, song.uri, stamp)
        if (noLyrics || misses) {
            requeue(song)
            start()
        }
    }
}
