package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * Whether an item of a song counts as there for the file as it is (`uri`, `stamp`): the question
 * "what is still to do" of the job, the service and every list of songs that are due asks it per
 * item (SPEC-suggestions 5), so that what waits as a suggestion, or was declined, is not looked up,
 * aligned, heard or measured again. The default says nothing is.
 */
typealias ItemsThere = (Uri, FileStamp, SuggestionItem) -> Boolean

/** Nothing counts as there: the questions are as in release 6. */
val NOTHING_THERE: ItemsThere = { _, _, _ -> false }

/**
 * The item counts as there when a suggestion waits for it for this very stamp, or the owner
 * declined it and the file still says what it said then ([Declined.holds]; the file's value is read
 * from the song's row in the index when that is for this stamp, else every no holds). A suggestion
 * found for another stamp does not count: it is not about this file.
 */
class SettledItems(
    private val suggestions: Suggestions,
    private val declined: Declined,
    private val indexed: (Uri) -> IndexedSong?,
) {
    /** See the class. */
    fun isThere(uri: Uri, stamp: FileStamp, item: SuggestionItem): Boolean =
        // A name that only differs (SPEC-names 6) is not there: the name is still tidied up.
        suggestions.has(uri, stamp, item, exceptDiffers = item == SuggestionItem.NAME) ||
            noHolds(uri, stamp, item)

    /**
     * Whether the owner's no for [item] holds for the file as it is: there is one, and the file
     * still says what it said then (the index's row when that is for [stamp], else every no holds).
     */
    fun noHolds(uri: Uri, stamp: FileStamp, item: SuggestionItem): Boolean {
        // The index row (lyrics and all) is read only for a song and item that has a no at all: the
        // lists ask this for every song and item (review of phase 2, finding 5).
        if (!declined.holds(uri, item, null)) return false
        return declined.holds(
            uri,
            item,
            indexed(uri)
                ?.takeIf { it.stamp == stamp }
                ?.let { SuggestionPlans.said(it, item) ?: "" },
        )
    }
}
