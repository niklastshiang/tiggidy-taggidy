package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Names
import ng.tshia.tiggidytaggidy.core.cleanNames
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The cleaning of a song's title and artist in the job (SPEC-names 1 to 5): what the core's
 * `clean_names` takes from them, for the ones that are on the [bar], read for every song.
 */
class NameCleaning(
    private val bar: () -> Set<BarItem>,
    private val clean: (String, String) -> Names = ::cleanNames,
) {
    /** Whether a name is the app's to clean. */
    fun wanted(): Boolean = bar().any { it == BarItem.TITLE || it == BarItem.ARTIST }

    /** The names to write in the place of [title] and [artist]; null when both stay. */
    fun of(title: String?, artist: String?): NewNames? {
        val items = bar()
        if (BarItem.TITLE !in items && BarItem.ARTIST !in items) return null
        // The artist at the front of the title is found by the clean artist, on the bar or not.
        val cleaned = clean(title.orEmpty(), artist.orEmpty())
        val names =
            NewNames(
                cleaned.title.takeIf { BarItem.TITLE in items && it != title.orEmpty() },
                cleaned.artist.takeIf { BarItem.ARTIST in items && it != artist.orEmpty() },
            )
        return names.takeUnless { it.title == null && it.artist == null }
    }
}

/**
 * The songs of the index ([allIndexed]) whose name the job would clean. A song the job leaves alone
 * ([leftAlone]: failed, or taken back by the owner, SPEC-names 11) is none of them.
 */
class NamesDue(
    private val cleaning: NameCleaning,
    private val allIndexed: () -> List<IndexedSong>,
    private val leftAlone: (Uri, FileStamp) -> Boolean,
    /** Whether the name counts as there: it waits as a suggestion or was declined (pipeline-27). */
    private val there: ItemsThere = NOTHING_THERE,
) {
    fun songs(): List<Uri> =
        if (!cleaning.wanted()) {
            emptyList()
        } else {
            allIndexed()
                .filter { cleaning.of(it.title, it.artist) != null }
                .filterNot { leftAlone(it.uri, it.stamp) }
                .filterNot { there(it.uri, it.stamp, SuggestionItem.NAME) }
                .map { it.uri }
        }
}
