package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.barView
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import ng.tshia.tiggidytaggidy.shell.withNotFillable

/**
 * Every song against the bar, remembered from one build of the list to the next. A [check] crosses
 * into Rust with the song's lyrics; over a long list that takes seconds, too long for a tap on the
 * order, the filter or a group's header. A song is checked again when its row or the bar changed.
 */
class BarViews(
    /** What the deep check found for a song's file as it is (SPEC-quality-check 4). */
    private val deep: (Uri, FileStamp) -> DeepCheck = { _, _ -> DeepCheck.NotChecked },
    /** What the app remembers it cannot fill for a song's file as it is (SPEC-standings 27a). */
    private val notFillable: (Uri, FileStamp) -> Set<BarItem> = { _, _ -> emptySet() },
    private val check: (IndexedSong, List<BarItem>, CoverQuality, CoverSwitches) -> BarView =
        checkOnTheBar(deep),
) {
    private var bar: Triple<List<BarItem>, CoverQuality, CoverSwitches>? = null
    private var known = emptyMap<Uri, Triple<IndexedSong, Pair<DeepCheck, Set<BarItem>>, BarView>>()

    /** Each of [songs] with its view, in their order; songs no longer among them are forgotten. */
    @Synchronized
    fun of(
        songs: List<IndexedSong>,
        items: List<BarItem>,
        coverQuality: CoverQuality,
        switches: CoverSwitches = CoverSwitches(fill = true, improve = true),
    ): List<Pair<IndexedSong, BarView>> {
        val before = if (bar == Triple(items, coverQuality, switches)) known else emptyMap()
        val checked = songs.map { song ->
            val found = deep(song.uri, song.stamp) to notFillable(song.uri, song.stamp)
            before[song.uri]?.takeIf { it.first == song && it.second == found }
                ?: Triple(
                    song,
                    found,
                    check(song, items, coverQuality, switches).withNotFillable(found.second),
                )
        }
        bar = Triple(items, coverQuality, switches)
        known = checked.associateBy { it.first.uri }
        return checked.map { it.first to it.third }
    }
}

private fun checkOnTheBar(
    deep: (Uri, FileStamp) -> DeepCheck,
): (IndexedSong, List<BarItem>, CoverQuality, CoverSwitches) -> BarView {
    val fillable by lazy { fillableItems().toSet() }
    return { song, items, coverQuality, switches ->
        barView(song, items, coverQuality, fillable, deep(song.uri, song.stamp), switches)
    }
}
