package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.barView
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality

/**
 * Every song against the bar, remembered from one build of the list to the next. A [check] crosses
 * into Rust with the song's lyrics; over a long list that takes seconds, too long for a tap on the
 * order, the filter or a group's header. A song is checked again when its row or the bar changed.
 */
class BarViews(
    private val check: (IndexedSong, List<BarItem>, CoverQuality) -> BarView = checkOnTheBar(),
) {
    private var bar: Pair<List<BarItem>, CoverQuality>? = null
    private var known = emptyMap<Uri, Pair<IndexedSong, BarView>>()

    /** Each of [songs] with its view, in their order; songs no longer among them are forgotten. */
    @Synchronized
    fun of(
        songs: List<IndexedSong>,
        items: List<BarItem>,
        coverQuality: CoverQuality,
    ): List<Pair<IndexedSong, BarView>> {
        val before = if (bar == items to coverQuality) known else emptyMap()
        val checked = songs.map { song ->
            before[song.uri]?.takeIf { it.first == song }
                ?: (song to check(song, items, coverQuality))
        }
        bar = items to coverQuality
        known = checked.associateBy { it.first.uri }
        return checked
    }
}

private fun checkOnTheBar(): (IndexedSong, List<BarItem>, CoverQuality) -> BarView {
    val fillable by lazy { fillableItems().toSet() }
    return { song, items, coverQuality -> barView(song, items, coverQuality, fillable) }
}
