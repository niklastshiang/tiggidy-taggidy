package ng.tshia.tiggidytaggidy.identify

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SuggestionItem

/**
 * The songs whose own name the owner kept when another was suggested (SPEC-names 8): the answer
 * holds while the song has exactly that title and artist. Since release 7 it is a no of the item
 * `name` with no value, kept with the other noes ([Declined]); the names kept before moved there
 * with the upgrade of the database.
 */
class NamesKept(db: QueueDatabase) {
    private val declined = Declined(db)

    /** The owner keeps [title] and [artist] for the song at [uri]. */
    fun keep(uri: Uri, title: String, artist: String) =
        declined.decline(uri, SuggestionItem.NAME, null, Declined.nameSaid(title, artist))

    /** Whether the owner kept exactly [title] and [artist] for the song at [uri]. */
    fun isKept(uri: Uri, title: String, artist: String): Boolean =
        declined.isDeclinedAnyway(uri, SuggestionItem.NAME, Declined.nameSaid(title, artist))
}
