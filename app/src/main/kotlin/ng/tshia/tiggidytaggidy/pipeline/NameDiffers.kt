package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.suggestionFor
import org.json.JSONArray
import org.json.JSONObject

/**
 * The name MusicBrainz or AcoustID knows for a song whose own seems swapped or misspelt (SPEC-names
 * 6), kept as a suggestion of the item name of the kind *differs*: not ticked, in both modes, never
 * written by itself and never taken by "Accept all" (SPEC-suggestions 3). It is made from what
 * `identify` remembers for the file as the index holds it, so it costs no request: [sync] after an
 * answer was remembered, [syncAll] for what release 6 remembered and at the start of the app. What
 * the owner declined or kept (release 5) is not kept again; what is remembered for another stamp is
 * not this file's. A name that is only tidied up (a row of the kind mends or fills) is left where
 * it is, and only a row of this kind is ever taken away.
 */
class NameDiffers(
    private val identities: IdentityMemory,
    private val suggestions: Suggestions,
    private val declined: Declined,
    private val indexed: (Uri) -> IndexedSong?,
    private val all: () -> List<IndexedSong>,
) {
    /** Makes the row of [uri] agree with what is remembered for it now; true when a row changed. */
    fun sync(uri: Uri): Boolean {
        val row = indexed(uri) ?: return false
        val stamp = row.stamp
        val recalled = identities.recall(uri, stamp)
        // Nothing remembered for this stamp is no word to delete on: after a write the rows moved
        // before the identity followed (SPEC-suggestions 13).
        if (recalled is Recalled.New) return false
        val wanted =
            suggestionFor(row, recalled) { u, title, artist ->
                declined.isDeclinedAnyway(u, SuggestionItem.NAME, Declined.nameSaid(title, artist))
            }
        val fileSays = Declined.nameSaid(row.title, row.artist)
        val after = wanted?.let {
            JSONObject().put("names", JSONArray(listOf(it.title, it.artist))).toString()
        }
        val current = suggestions.of(uri, stamp).firstOrNull { it.item == SuggestionItem.NAME }
        val own = current?.takeIf { it.kind == SuggestionKind.DIFFERS }
        if (after == null || declined.isDeclined(uri, SuggestionItem.NAME, after, fileSays)) {
            return own != null &&
                suggestions.remove(uri, stamp, SuggestionItem.NAME, SuggestionKind.DIFFERS)
        }
        // A tidying up of the name stands in its place; the same name already waits.
        if (current != null && (own == null || own.after == after)) return false
        val source = if (recalled is Recalled.Found) "heard" else "musicbrainz"
        return suggestions.putAll(
            listOf(
                Suggestion(
                    uri,
                    stamp,
                    SuggestionItem.NAME,
                    SuggestionKind.DIFFERS,
                    fileSays,
                    after,
                    source,
                    ticked = false,
                ) to null,
            ),
        ) {
            // Inside the transaction, as late as can be: the file, the noes and the row of the name
            // are what they were when this was decided, or nothing is written.
            indexed(uri)?.stamp == stamp &&
                !declined.isDeclined(uri, SuggestionItem.NAME, after, fileSays) &&
                suggestions.of(uri, stamp).firstOrNull { it.item == SuggestionItem.NAME } == current
        }
    }

    /**
     * [sync] for every song that has something remembered to suggest, or a row of this kind; calls
     * [changed] once, after the last, when any row changed (so the list can read again).
     */
    fun syncAll(changed: () -> Unit = {}): Int {
        val remembered = identities.suggesting().keys
        val rows =
            suggestions
                .waitingInTheIndex()
                .filter { it.item == SuggestionItem.NAME && it.kind == SuggestionKind.DIFFERS }
                .map { it.uri }
        val count = (remembered + rows).toSet().count(::sync)
        if (count > 0) changed()
        return count
    }
}
