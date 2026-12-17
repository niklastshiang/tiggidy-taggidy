package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri

/**
 * Everything that MusicBrainz or AcoustID knows otherwise than a file (SPEC-suggestions 3), kept as
 * suggestions that differ: the name ([NameDiffers]) and the album, year and track number
 * ([TagDiffers]). Both work from what `identify` remembers, so neither asks for anything.
 */
class Differs(private val names: NameDiffers, private val tags: TagDiffers) {
    /** Makes the rows of [uri] agree with what is remembered for it; true when a row changed. */
    fun sync(uri: Uri): Boolean {
        val named = names.sync(uri)
        val tagged = tags.sync(uri)
        return named || tagged
    }

    /** [sync] for every song that has something to keep; [changed] once when any row changed. */
    fun syncAll(changed: () -> Unit = {}): Int {
        var moved = false
        val count = names.syncAll { moved = true } + tags.syncAll { moved = true }
        if (moved) changed()
        return count
    }
}
