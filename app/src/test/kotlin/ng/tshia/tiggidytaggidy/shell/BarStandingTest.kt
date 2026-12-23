package ng.tshia.tiggidytaggidy.shell

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.pipeline.SettledItems
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The bar's numbers with what waits and what was declined (SPEC-suggestions 9 and 15): an item
 * whose fill or mend waits counts as missing until it is answered, a declined one, while the file
 * still says what it said, as settled; a difference is never missing. Real index rows, real
 * suggestions and noes; the views of the bar are built by hand (the Rust core judges the file, and
 * has its own tests).
 */
@RunWith(RobolectricTestRunner::class)
class BarStandingTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val index = SongIndex(db)
    private val settled by lazy { SettledItems(suggestions, declined, index::get) }
    private val standings by lazy { BarStandings(suggestions, declined) }
    private val stamp = TestRows.stamp

    @After fun tearDown() = db.close()

    private val bar =
        listOf(
            BarItem.TITLE,
            BarItem.ARTIST,
            BarItem.ALBUM,
            BarItem.COVER,
            BarItem.SUBGENRE,
            BarItem.BPM,
        )

    /** A song of the index and its view: the items in [missing] are missing in the file. */
    private fun song(id: Int, missing: Set<BarItem> = emptySet()): Pair<IndexedSong, BarView> {
        var row = TestRows.complete(id)
        if (BarItem.ALBUM in missing) row = row.copy(album = null)
        if (BarItem.BPM in missing) row = row.copy(bpm = null)
        if (BarItem.COVER in missing) row = row.copy(cover = null)
        if (BarItem.TITLE in missing) row = row.copy(title = null)
        index.put(row)
        val marks = bar.map {
            Mark(it, if (it in missing) MarkState.MISSING_FILLABLE else MarkState.MET)
        }
        return row to BarView(marks, missing.isEmpty())
    }

    private fun suggest(
        id: Int,
        item: SuggestionItem,
        kind: SuggestionKind,
        at: FileStamp = stamp,
        after: String = "x",
    ) {
        suggestions.put(
            Suggestion(
                TestRows.uri(id),
                at,
                item,
                kind,
                null,
                after,
                null,
                kind != SuggestionKind.DIFFERS,
            ),
            cover = if (item == SuggestionItem.COVER) byteArrayOf(1) else null,
        )
    }

    private fun stateOf(id: Int, missing: Set<BarItem> = emptySet(), item: BarItem): Standing {
        val (row, view) = song(id, missing)
        return standings.of(row, view).items.first { it.item == item }.standing
    }

    @Test
    fun anItemTheFileHasAndNothingAnswersForIsMet() {
        val (row, view) = song(1)
        val s = standings.of(row, view)
        assertEquals(bar, s.items.map { it.item })
        assertTrue(s.items.all { it.standing == Standing.MET })
        assertTrue(s.done)
        assertFalse(s.settledByNo)
        assertEquals(emptyList<BarItem>(), s.waiting)
    }

    @Test
    fun aMissingItemWithNothingToAnswerIsMissing() {
        assertEquals(Standing.MISSING, stateOf(1, setOf(BarItem.ALBUM), BarItem.ALBUM))
    }

    @Test
    fun aWaitingFillCountsAsMissingUntilItIsAnswered() {
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        assertEquals(Standing.WAITING, stateOf(1, setOf(BarItem.ALBUM), BarItem.ALBUM))
        val (row, view) = song(1, setOf(BarItem.ALBUM))
        val s = standings.of(row, view)
        assertEquals(listOf(BarItem.ALBUM), s.waiting)
        assertFalse(s.done)
    }

    @Test
    fun aWaitingMendCountsAsMissingEvenWhereTheFileMeetsTheItem() {
        suggest(1, SuggestionItem.NAME, SuggestionKind.MENDS)
        val (row, view) = song(1)
        val s = standings.of(row, view)
        // One name item stands for the title and the artist of the bar.
        assertEquals(listOf(BarItem.TITLE, BarItem.ARTIST), s.waiting)
        assertFalse(s.done)
    }

    @Test
    fun aDifferenceIsNeverMissing() {
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.DIFFERS)
        assertEquals(Standing.MET, stateOf(1, item = BarItem.ALBUM))
        val (row, view) = song(1)
        assertTrue(standings.of(row, view).done)
    }

    @Test
    fun aGenreThatDiffersIsNeverMissing() {
        suggest(1, SuggestionItem.GENRE, SuggestionKind.DIFFERS, after = """["Dream Pop"]""")
        assertEquals(Standing.MET, stateOf(1, item = BarItem.SUBGENRE))
        val (row, view) = song(1)
        val s = standings.of(row, view)
        assertTrue(s.done)
        assertEquals(emptyList<BarItem>(), s.waiting)
    }

    @Test
    fun aSuggestionOfAnotherStampOrAnotherSongOrAnItemOffTheBarDoesNotCount() {
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS, at = FileStamp(1, 2, 3))
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(1, SuggestionItem.GENRE, SuggestionKind.FILLS)
        val (row, view) = song(1, setOf(BarItem.ALBUM))
        assertEquals(
            Standing.MISSING,
            standings.of(row, view).items.first { it.item == BarItem.ALBUM }.standing,
        )
        assertEquals(bar, standings.of(row, view).items.map { it.item })
    }

    @Test
    fun aDeclinedItemIsSettledWhileTheFileSaysWhatItSaidAndMissingAgainWhenItChanged() {
        declined.decline(TestRows.uri(1), SuggestionItem.BPM, "128", "")
        assertEquals(Standing.DECLINED, stateOf(1, setOf(BarItem.BPM), BarItem.BPM))
        val (row, view) = song(1, setOf(BarItem.BPM))
        val s = standings.of(row, view)
        assertTrue(s.done)
        assertTrue(s.settledByNo)
        // Somebody puts a tempo in: the file says another thing, the no is over; the item is not
        // missing any more in the file either.
        index.put(row.copy(bpm = 90u))
        assertEquals(
            Standing.MET,
            standings
                .of(index.get(row.uri)!!, BarView(bar.map { Mark(it, MarkState.MET) }, true))
                .items
                .first { it.item == BarItem.BPM }
                .standing,
        )
        // The cover is the declined item; somebody changes another part of the file: it stays.
        declined.decline(TestRows.uri(2), SuggestionItem.COVER, "sha", "")
        val (row2, view2) = song(2, setOf(BarItem.COVER))
        index.put(row2.copy(album = "Changed elsewhere", cover = null))
        assertEquals(
            Standing.DECLINED,
            standings
                .of(index.get(row2.uri)!!, view2)
                .items
                .first { it.item == BarItem.COVER }
                .standing,
        )
    }

    private fun coverStanding(
        id: Int,
        missing: Set<BarItem>,
        switches: CoverSwitches,
    ): SongStanding {
        val (row, view) = song(id, missing)
        return standings.of(row, view, switches)
    }

    private fun SongStanding.cover() = items.first { it.item == BarItem.COVER }.standing

    @Test
    fun waitingMendIgnoredWhileImproveOff() {
        // SPEC-says-what-it-does 22: a mend of the cover waits only for the owner who wants covers
        // improved; the row stays in the store and counts for the song's card.
        suggest(1, SuggestionItem.COVER, SuggestionKind.MENDS)
        for ((fill, improve) in listOf(true to true, false to true)) {
            val s = coverStanding(1, emptySet(), CoverSwitches(fill, improve))
            assertEquals(Standing.WAITING, s.cover())
        }
        for ((fill, improve) in listOf(true to false, false to false)) {
            val s = coverStanding(1, emptySet(), CoverSwitches(fill, improve))
            assertEquals(Standing.MET, s.cover())
            assertTrue(s.done)
            // The row stays in the store and the card, but it is no suggestion of the list's row.
            assertEquals(0, s.suggestions)
            assertEquals(0, s.writes)
        }
        assertEquals("the row stays", 1, suggestions.of(TestRows.uri(1), stamp).size)
    }

    @Test
    fun waitingFillIgnoredWhileFillOff() {
        suggest(2, SuggestionItem.COVER, SuggestionKind.FILLS)
        for ((fill, improve) in listOf(true to true, true to false)) {
            val s = coverStanding(2, setOf(BarItem.COVER), CoverSwitches(fill, improve))
            assertEquals(Standing.WAITING, s.cover())
        }
        for ((fill, improve) in listOf(false to true, false to false)) {
            val s = coverStanding(2, setOf(BarItem.COVER), CoverSwitches(fill, improve))
            assertEquals(Standing.MISSING, s.cover())
            assertEquals(0, s.suggestions)
            assertEquals(0, s.writes)
        }
        assertEquals("the row stays", 1, suggestions.of(TestRows.uri(2), stamp).size)
    }

    @Test
    fun theRowsNumberAndTheWritesFollowTheCoverSwitchesInAllFourPairs() {
        // Review fix F6: song 1 has a cover mend and an album fill, song 2 a cover fill and an
        // album fill, song 3 a cover mend and a difference. Only the cover rows depend on the
        // switches; the others always count.
        suggest(1, SuggestionItem.COVER, SuggestionKind.MENDS)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(2, SuggestionItem.COVER, SuggestionKind.FILLS)
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(3, SuggestionItem.COVER, SuggestionKind.MENDS)
        suggest(3, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        for (fill in listOf(true, false)) {
            for (improve in listOf(true, false)) {
                val switches = CoverSwitches(fill, improve)
                val one = coverStanding(1, setOf(BarItem.ALBUM), switches)
                val two = coverStanding(2, setOf(BarItem.ALBUM, BarItem.COVER), switches)
                val three = coverStanding(3, emptySet(), switches)
                val label = "$fill/$improve"
                assertEquals(label, 1 + if (improve) 1 else 0, one.suggestions)
                assertEquals(label, 1 + if (improve) 1 else 0, one.writes)
                assertEquals(label, 1 + if (fill) 1 else 0, two.suggestions)
                assertEquals(label, 1 + if (fill) 1 else 0, two.writes)
                assertEquals(label, 1 + if (improve) 1 else 0, three.suggestions)
                assertEquals(label, if (improve) 1 else 0, three.writes)
            }
        }
    }

    @Test
    fun aDeclinedCoverStaysDeclinedWhateverTheSwitchesSay() {
        declined.decline(TestRows.uri(3), SuggestionItem.COVER, "sha", "")
        for (fill in listOf(true, false)) {
            for (improve in listOf(true, false)) {
                val s = coverStanding(3, setOf(BarItem.COVER), CoverSwitches(fill, improve))
                assertEquals("$fill/$improve", Standing.DECLINED, s.cover())
            }
        }
    }

    @Test
    fun aDeclinedMendOnAnItemTheFileMeetsIsMet() {
        declined.decline(TestRows.uri(1), SuggestionItem.NAME, null, "{}")
        assertEquals(Standing.MET, stateOf(1, item = BarItem.TITLE))
        val (row, view) = song(1)
        assertFalse(standings.of(row, view).settledByNo)
    }

    @Test
    fun aNoHoldsAgainstTheRowTheViewIsDrawnFromAndNotAgainstAnotherRowOfTheIndex() {
        // One rule for the single song and the list: the row that is passed is the file as the
        // list knows it, so a no given when the file said something else does not hold for it.
        declined.decline(TestRows.uri(1), SuggestionItem.ALBUM, "x", "whatever")
        val (row, view) = song(1, setOf(BarItem.ALBUM))
        val behind = row.copy(stamp = FileStamp(5, 5, 5))
        assertEquals(
            Standing.MISSING,
            standings.of(behind, view).items.first { it.item == BarItem.ALBUM }.standing,
        )
        declined.decline(TestRows.uri(1), SuggestionItem.ALBUM, "x", "")
        assertEquals(
            Standing.DECLINED,
            standings.of(behind, view).items.first { it.item == BarItem.ALBUM }.standing,
        )
    }

    @Test
    fun aSuggestionThatWaitsBeatsANoGivenForAnotherValue() {
        declined.decline(TestRows.uri(1), SuggestionItem.ALBUM, "old", "")
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS, after = "new")
        assertEquals(Standing.WAITING, stateOf(1, setOf(BarItem.ALBUM), BarItem.ALBUM))
    }

    @Test
    fun theNumbersCountEverySongOnceAndAddUp() {
        // 1 meets the bar; 2 has a waiting fill; 3 is missing something nobody answers; 4 has the
        // missing item declined; 5 has a declined item and one that waits (it waits); 6 has a
        // waiting mend on an item the file meets.
        val all = mutableListOf<SongStanding>()
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        declined.decline(TestRows.uri(4), SuggestionItem.BPM, null, "")
        declined.decline(TestRows.uri(5), SuggestionItem.BPM, null, "")
        suggest(5, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(6, SuggestionItem.NAME, SuggestionKind.MENDS)
        val missing =
            mapOf(
                1 to emptySet(),
                2 to setOf(BarItem.ALBUM),
                3 to setOf(BarItem.COVER),
                4 to setOf(BarItem.BPM),
                5 to setOf(BarItem.ALBUM, BarItem.BPM),
                6 to emptySet(),
            )
        for ((id, items) in missing) {
            val (row, view) = song(id, items)
            all += standings.of(row, view)
        }
        val n = barNumbers(all)
        assertEquals(6, n.songs)
        assertEquals(1, n.meeting)
        assertEquals(1, n.settledByNo)
        assertEquals(3, n.waiting)
        assertEquals(1, n.missing)
        assertEquals(n.songs, n.meeting + n.settledByNo + n.waiting + n.missing)
        assertEquals(BarNumbers(0, 0, 0, 0, 0), barNumbers(emptyList()))
    }

    @Test
    fun theMeetingNumberIsTheBarViewsMeetsWhenNothingWaitsAndNothingIsDeclined() {
        // Real views of real rows, every item of the bar, quality included: songs that meet it,
        // songs that miss one item or many.
        val rows =
            listOf(
                TestRows.complete(1),
                TestRows.bare(2),
                TestRows.complete(3).copy(album = null),
                TestRows.complete(4).copy(cover = CoverInfo(300u, 300u, "image/jpeg")),
                TestRows.complete(5).copy(lyrics = LyricsStatus.NONE, syncedLines = null),
                TestRows.complete(6).copy(bpm = null, mood = null),
                TestRows.complete(7)
                    .copy(file = FileFacts(Codec.MP3, 96u, 44_100u, null, 2u.toUByte())),
                TestRows.complete(8),
            )
        rows.forEach(index::put)
        val views = rows.map { barView(it, BarItem.entries, CoverQuality.DEFAULT) }
        val numbers = barNumbers(rows.zip(views).map { (row, view) -> standings.of(row, view) })
        assertEquals(views.count { it.meets }, numbers.meeting)
        assertEquals(views.count { !it.meets }, numbers.missing)
        assertEquals(0, numbers.waiting)
        assertEquals(0, numbers.settledByNo)
        assertEquals(rows.size, numbers.songs)
        assertTrue("some meet, some do not", numbers.meeting in 1 until rows.size)
    }
}
