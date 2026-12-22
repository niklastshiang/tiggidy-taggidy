package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.barView
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BarViewsTest {
    private val checked = mutableListOf<String?>()
    private val views = BarViews { song, items, quality, switches ->
        checked += song.title
        barView(song, items, quality, switches = switches)
    }
    private val items = SettingsSnapshot().barItems
    private val first = TestRows.complete(1, 100).copy(title = "First")
    private val second = TestRows.complete(2, 200).copy(title = "Second")

    private fun checkedFor(
        vararg songs: IndexedSong,
        items: List<BarItem> = this.items,
        quality: CoverQuality = SettingsSnapshot().coverQuality,
    ): List<String?> {
        checked.clear()
        val result = views.of(songs.toList(), items, quality)
        // Whatever was remembered, the answer is that of a fresh check.
        assertEquals(songs.map { it to barView(it, items, quality) }, result)
        return checked.toList()
    }

    @Test
    fun aSongIsCheckedOnceWhileNothingChanged() {
        assertEquals(listOf("First", "Second"), checkedFor(first, second))
        assertEquals(emptyList<String>(), checkedFor(second.copy(), first.copy()))
    }

    @Test
    fun aChangedRowIsCheckedAgainAndOnlyThatOne() {
        val _ = checkedFor(first, second)
        assertEquals(listOf("Second"), checkedFor(first, second.copy(mood = null)))
        assertEquals(listOf("Second"), checkedFor(first, second))
    }

    @Test
    fun anotherBarChecksEverySongAgain() {
        val _ = checkedFor(first, second)
        val fewer = items - BarItem.MOOD
        assertEquals(listOf("First", "Second"), checkedFor(first, second, items = fewer))
        val other = CoverQuality.entries.first { it != SettingsSnapshot().coverQuality }
        assertEquals(
            listOf("First", "Second"),
            checkedFor(first, second, items = fewer, quality = other),
        )
    }

    @Test
    fun aVerdictThatArrivesChecksTheSongAgainAndARedOneMissesTheQuality() {
        // SPEC-quality-check 4: the row does not change when the job's check lands.
        var deep: DeepCheck = DeepCheck.NotChecked
        val real = BarViews(deep = { _, _ -> deep })
        val bar = listOf(BarItem.QUALITY)
        fun quality() = real.of(listOf(first), bar, SettingsSnapshot().coverQuality).single().second
        assertEquals(MarkState.MET, quality().stateOf(BarItem.QUALITY))
        deep = DeepCheck.Checked(16_100u, 0u, false)
        assertEquals(MarkState.MISSING_NOT_FILLABLE, quality().stateOf(BarItem.QUALITY))
        deep = DeepCheck.Checked(18_500u, 0u, false)
        assertEquals(MarkState.MET, quality().stateOf(BarItem.QUALITY))
    }

    @Test
    fun aSongThatLeftTheListIsForgotten() {
        val _ = checkedFor(first, second)
        val _ = checkedFor(first)
        assertEquals(listOf("Second"), checkedFor(first, second))
    }

    @Test
    fun theListAsksForEverySongOnlyInItsFirstBuild() {
        val builder = ListStateBuilder({ _, _ -> Memory.New }, views = views)
        val input =
            ListInput(
                songs = listOf(first, second),
                queued = emptySet(),
                settings = SettingsSnapshot(),
                steps = emptyList(),
                aligning = null,
                onlyMissing = false,
                existingFolded = false,
            )
        val _ = builder.build(input)
        checked.clear()
        val _ = builder.build(input.copy(onlyMissing = true))
        assertEquals(emptyList<String>(), checked)
    }
}
