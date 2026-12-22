package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.shell.BarView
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
        assertEquals(MarkState.LOW_QUALITY, quality().stateOf(BarItem.QUALITY))
        deep = DeepCheck.Checked(18_500u, 0u, false)
        assertEquals(MarkState.MET, quality().stateOf(BarItem.QUALITY))
    }

    /** A song of the real core's rules: only its file's facts and the deep check differ. */
    private fun qualityOf(
        facts: FileFacts,
        deep: DeepCheck = DeepCheck.NotChecked,
        bar: List<BarItem> = listOf(BarItem.QUALITY),
    ): BarView {
        val song = first.copy(file = facts)
        return BarViews(deep = { _, _ -> deep })
            .of(listOf(song), bar, SettingsSnapshot().coverQuality)
            .single()
            .second
    }

    private val greenFlac = FileFacts(Codec.FLAC, 900u, 44_100u, 16u.toUByte(), 2u.toUByte())
    private val redMp3 = FileFacts(Codec.MP3, 96u, 44_100u, null, 2u.toUByte())
    private val greenOpus = FileFacts(Codec.OPUS, 160u, 48_000u, null, 2u.toUByte())
    private val redOpus = FileFacts(Codec.OPUS, 48u, 48_000u, null, 2u.toUByte())

    @Test
    fun theQualityMarkFollowsTheVerdictInEveryRowOfTheTable() {
        // SPEC-standings 16, the nine rows. The strings are the real core's thresholds.
        val damaged = { places: UInt -> DeepCheck.Checked(null, places, false) }
        val rows =
            listOf(
                // 1 and 2: the metadata is red, the check is not run or done with any result.
                Triple("metadata red, not checked", qualityOf(redMp3), MarkState.LOW_QUALITY),
                Triple(
                    "metadata red, checked",
                    qualityOf(redMp3, damaged(0u)),
                    MarkState.LOW_QUALITY,
                ),
                // 3: green, not checked yet.
                Triple("green, not checked", qualityOf(greenFlac), MarkState.MET),
                // 4: the spectrum of a lossless file ends far too early.
                Triple(
                    "spectrum ends early",
                    qualityOf(greenFlac, DeepCheck.Checked(16_100u, 0u, false)),
                    MarkState.LOW_QUALITY,
                ),
                // 5: one to nine damaged places only make it yellow.
                Triple("one damaged place", qualityOf(greenFlac, damaged(1u)), MarkState.MET),
                Triple("nine damaged places", qualityOf(greenFlac, damaged(9u)), MarkState.MET),
                // 6: ten or more damaged places, or a file that cannot be decoded.
                Triple(
                    "ten damaged places",
                    qualityOf(greenFlac, damaged(10u)),
                    MarkState.LOW_QUALITY,
                ),
                Triple(
                    "cannot be decoded",
                    qualityOf(greenFlac, DeepCheck.Checked(null, 0u, true)),
                    MarkState.LOW_QUALITY,
                ),
                // 7 and 8: a format that cannot be checked has the metadata's light.
                Triple("opus, metadata green", qualityOf(greenOpus), MarkState.MET),
                Triple("opus, metadata red", qualityOf(redOpus), MarkState.LOW_QUALITY),
            )
        for ((name, view, expected) in rows) {
            assertEquals(name, expected, view.stateOf(BarItem.QUALITY))
        }
        // 9: the owner switched the quality off the bar: no mark at all.
        val off = qualityOf(redMp3, bar = listOf(BarItem.TITLE))
        assertEquals(null, off.stateOf(BarItem.QUALITY))
    }

    @Test
    fun lowQualityStaysAGap() {
        val view = qualityOf(redMp3, bar = listOf(BarItem.TITLE, BarItem.QUALITY))
        assertEquals(listOf(BarItem.QUALITY), view.gaps)
        assertEquals(false, view.meets)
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
