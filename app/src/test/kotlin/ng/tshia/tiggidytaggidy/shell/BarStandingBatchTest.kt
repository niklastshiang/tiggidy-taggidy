package ng.tshia.tiggidytaggidy.shell

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.pipeline.SettledItems
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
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
 * The list's one truth for "done" (SPEC-suggestions 15, app-shell-75): every song's standing from
 * answers read once, the same as the question per song gives, and the view as the list draws it.
 */
@RunWith(RobolectricTestRunner::class)
class BarStandingBatchTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val index = SongIndex(db)
    private val settled by lazy { SettledItems(suggestions, declined, index::get) }
    private val single by lazy { BarStandings(suggestions, declined) }
    private val stamp = TestRows.stamp
    private val bar =
        listOf(BarItem.TITLE, BarItem.ARTIST, BarItem.ALBUM, BarItem.COVER, BarItem.BPM)

    @After fun tearDown() = db.close()

    private fun song(id: Int, missing: Set<BarItem> = emptySet()): Pair<IndexedSong, BarView> {
        var row = TestRows.complete(id)
        if (BarItem.ALBUM in missing) row = row.copy(album = null)
        if (BarItem.BPM in missing) row = row.copy(bpm = null)
        if (BarItem.COVER in missing) row = row.copy(cover = null)
        index.put(row)
        SongQueue(db)
            .enqueue("v", listOf(Song(row.uri, "Music/", "s$id.mp3", "audio/mpeg", 1, 1)), 1)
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
        val cover = if (item == SuggestionItem.COVER) byteArrayOf(1, 2, 3) else null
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
            cover,
        )
    }

    private fun answers() = Answers(suggestions.waitingKinds(), declined.all())

    @Test
    fun everySongGetsTheStandingTheQuestionPerSongGives() {
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(2, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        declined.decline(TestRows.uri(4), SuggestionItem.BPM, null, "")
        declined.decline(TestRows.uri(5), SuggestionItem.BPM, "128", "")
        suggest(5, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(6, SuggestionItem.NAME, SuggestionKind.MENDS)
        suggest(7, SuggestionItem.COVER, SuggestionKind.MENDS)
        suggest(8, SuggestionItem.ALBUM, SuggestionKind.DIFFERS)
        // Rows of another stamp do not count.
        suggest(3, SuggestionItem.COVER, SuggestionKind.FILLS, at = FileStamp(1, 2, 3))
        val songs =
            listOf(
                song(1),
                song(2, setOf(BarItem.ALBUM)),
                song(3, setOf(BarItem.COVER)),
                song(4, setOf(BarItem.BPM)),
                song(5, setOf(BarItem.ALBUM, BarItem.BPM)),
                song(6),
                song(7),
                song(8),
            )
        val batch = barStandings(songs, answers())
        // Written out, song by song, for the bar title, artist, album, cover, bpm.
        val met = Standing.MET
        val miss = Standing.MISSING
        val wait = Standing.WAITING
        val no = Standing.DECLINED
        val expected =
            listOf(
                listOf(met, met, met, met, met), // 1: nothing waits
                listOf(met, met, wait, met, met), // 2: album fills; the year only differs
                listOf(met, met, met, miss, met), // 3: a row of another stamp does not count
                listOf(met, met, met, met, no), // 4: a no for any bpm
                listOf(
                    met,
                    met,
                    wait,
                    met,
                    no,
                ), // 5: album waits; a no of one bpm value settles the item
                listOf(wait, wait, met, met, met), // 6: a mend of the name
                listOf(met, met, met, wait, met), // 7: a mend of the cover
                listOf(met, met, met, met, met), // 8: only a difference
            )
        assertEquals(expected, batch.map { s -> s.items.map { it.standing } })
        assertEquals(songs.map { it.first.uri }, batch.map { it.uri })
        assertEquals(BarNumbers(8, 2, 1, 4, 1), barNumbers(batch))
        // The single question is the same rule: it gives the same for each of the songs.
        assertEquals(expected, songs.map { (r, v) -> single.of(r, v).items.map { it.standing } })
    }

    @Test
    fun theNumberOfSuggestionsIsTheRowsOfAnyKindAtTheStampTheCardShows() {
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(1, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        suggest(1, SuggestionItem.GENRE, SuggestionKind.MENDS)
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.DIFFERS)
        suggest(3, SuggestionItem.ALBUM, SuggestionKind.FILLS, at = FileStamp(1, 2, 3))
        val songs = listOf(song(1, setOf(BarItem.ALBUM)), song(2), song(3), song(4))
        val rows = songs.map { (row, _) -> suggestions.of(row.uri, row.stamp).size }
        assertEquals(listOf(3, 1, 0, 0), rows)
        assertEquals(rows, barStandings(songs, answers()).map { it.suggestions })
    }

    // Moved from NameSuggestionTest (the line of SPEC-names 9 is the filter now, app-shell-75):
    // which
    // songs count, by stamp, by song, by what was answered.

    @Test
    fun onlyTheRowsOfTheStampTheSongCarriesCountAndASongTheIndexLacksIsNotAsked() {
        val songs = (1..4).map { song(it).first }
        suggest(1, SuggestionItem.NAME, SuggestionKind.DIFFERS)
        // A name the app only tidies up is a suggestion too (the card shows a line for it).
        suggest(2, SuggestionItem.NAME, SuggestionKind.MENDS)
        // A row of a stamp the file no longer has.
        suggest(3, SuggestionItem.NAME, SuggestionKind.DIFFERS, at = FileStamp(1, 2, 3))
        // A song the index does not have.
        suggest(99, SuggestionItem.NAME, SuggestionKind.DIFFERS)
        val counted = barStandings(songs.map { it to BarView(emptyList(), true) }, answers())
        assertEquals(listOf(1, 1, 0, 0), counted.map { it.suggestions })
        assertEquals(listOf(0, 1, 0, 0), counted.map { it.writes })
    }

    @Test
    fun aSongStopsCountingWhenItsRowIsAnsweredOrGone() {
        val songs = (1..2).map { song(it).first }
        suggest(1, SuggestionItem.NAME, SuggestionKind.DIFFERS)
        suggest(2, SuggestionItem.NAME, SuggestionKind.DIFFERS)
        fun counts() =
            barStandings(songs.map { it to BarView(emptyList(), true) }, answers()).map {
                it.suggestions
            }
        assertEquals(listOf(1, 1), counts())
        // Accepted, or a no: the row is consumed, and the number follows at once.
        suggestions.remove(TestRows.uri(1), stamp, SuggestionItem.NAME)
        assertEquals(listOf(0, 1), counts())
    }

    @Test
    fun aSongOnlyWithDifferencesIsDoneAndHasTheNumberAll() {
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.DIFFERS)
        val (row, view) = song(1)
        val s = barStandings(listOf(row to view), answers()).single()
        assertTrue(s.done)
        assertEquals(1, s.suggestions)
        assertTrue(s.shownOn(view).meets)
    }

    @Test
    fun aSongDoneOnlyBecauseOfANoCountsAsDoneAndShowsTheItemAsLeftAlone() {
        declined.decline(TestRows.uri(1), SuggestionItem.BPM, null, "")
        val (row, view) = song(1, setOf(BarItem.BPM))
        val s = barStandings(listOf(row to view), answers()).single()
        assertTrue(s.settledByNo)
        val shown = s.shownOn(view)
        assertTrue(shown.meets)
        assertEquals(emptyList<BarItem>(), shown.gaps)
        assertEquals(MarkState.DECLINED, shown.stateOf(BarItem.BPM))
        assertEquals(setOf(BarItem.BPM), shown.settled)
    }

    // SPEC-standings 1 and 2: a no has its own mark, and the song still meets the bar.

    @Test
    fun aDeclinedItemIsDeclinedNotMissing() {
        declined.decline(TestRows.uri(1), SuggestionItem.BPM, null, "")
        val (row, view) = song(1, setOf(BarItem.BPM))
        val shown = barStandings(listOf(row to view), answers()).single().shownOn(view)
        assertEquals(MarkState.DECLINED, shown.stateOf(BarItem.BPM))
        assertTrue(shown.marks.none { it.state == MarkState.MISSING_NOT_FILLABLE })
    }

    @Test
    fun metBeatsDeclined() {
        // A no for an item the file meets now: the file says something else, the item is met.
        declined.decline(TestRows.uri(1), SuggestionItem.BPM, "128", "")
        val (row, view) = song(1)
        val shown = barStandings(listOf(row to view), answers()).single().shownOn(view)
        assertEquals(MarkState.MET, shown.stateOf(BarItem.BPM))
        assertEquals(emptySet<BarItem>(), shown.settled)
    }

    @Test
    fun aNoThatDoesNotHoldReadsMissing() {
        // The no was given while the file said "sha"; the file says nothing now (""): no longer
        // the same, so the item is missing again and a gap.
        declined.decline(TestRows.uri(1), SuggestionItem.COVER, "sha", "sha")
        val (row, view) = song(1, setOf(BarItem.COVER))
        val shown = barStandings(listOf(row to view), answers()).single().shownOn(view)
        assertEquals(MarkState.MISSING_FILLABLE, shown.stateOf(BarItem.COVER))
        assertEquals(listOf(BarItem.COVER), shown.gaps)
    }

    @Test
    fun titleAndArtistAreOneNo() {
        val (row, view) = song(1, setOf(BarItem.ALBUM))
        val both =
            view.copy(
                marks =
                    view.marks.map {
                        if (it.item == BarItem.TITLE || it.item == BarItem.ARTIST) {
                            Mark(it.item, MarkState.MISSING_FILLABLE)
                        } else {
                            it
                        }
                    },
            )
        declined.decline(
            TestRows.uri(1),
            SuggestionItem.NAME,
            null,
            SuggestionPlans.said(row, SuggestionItem.NAME) ?: "",
        )
        val shown = barStandings(listOf(row to both), answers()).single().shownOn(both)
        assertEquals(MarkState.DECLINED, shown.stateOf(BarItem.TITLE))
        assertEquals(MarkState.DECLINED, shown.stateOf(BarItem.ARTIST))
        // The album is no part of that no.
        assertEquals(MarkState.MISSING_FILLABLE, shown.stateOf(BarItem.ALBUM))
    }

    @Test
    fun aDeclinedSongStillMeetsTheBar() {
        declined.decline(TestRows.uri(1), SuggestionItem.BPM, null, "")
        val (row, view) = song(1, setOf(BarItem.BPM))
        val s = barStandings(listOf(row to view), answers()).single()
        assertTrue(s.done)
        assertTrue(s.settledByNo)
        assertTrue(s.shownOn(view).meets)
        assertEquals(BarNumbers(1, 0, 1, 0, 0), barNumbers(listOf(s)))
    }

    @Test
    fun declinedIsNoGap() {
        declined.decline(TestRows.uri(1), SuggestionItem.BPM, null, "")
        val (row, view) = song(1, setOf(BarItem.BPM))
        val shown = barStandings(listOf(row to view), answers()).single().shownOn(view)
        assertEquals(emptyList<BarItem>(), shown.gaps)
        assertEquals(setOf(BarItem.BPM), shown.settled)
    }

    @Test
    fun anItemThatWaitsIsMissingOnTheStripEvenWhereTheFileMeetsIt() {
        suggest(1, SuggestionItem.NAME, SuggestionKind.MENDS)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        val (row, view) = song(1, setOf(BarItem.ALBUM))
        val s = barStandings(listOf(row to view), answers()).single()
        val shown = s.shownOn(view)
        assertFalse(shown.meets)
        assertEquals(MarkState.MISSING_FILLABLE, shown.stateOf(BarItem.TITLE))
        assertEquals(MarkState.MISSING_FILLABLE, shown.stateOf(BarItem.ARTIST))
        assertEquals(MarkState.MISSING_FILLABLE, shown.stateOf(BarItem.ALBUM))
        assertEquals(MarkState.MET, shown.stateOf(BarItem.COVER))
        assertEquals(listOf(BarItem.TITLE, BarItem.ARTIST, BarItem.ALBUM), shown.gaps)
    }

    @Test
    fun aSongThatNothingAnswersForKeepsItsViewAsItIs() {
        val (row, view) = song(1, setOf(BarItem.COVER))
        val s = barStandings(listOf(row to view), answers()).single()
        assertEquals(view, s.shownOn(view))
    }

    @Test
    fun threeThousandSongsAreStoodForInOneReadOfTheAnswersAndTheNumbersAreTheSame() {
        val count = 3000
        val songs =
            (1..count).map {
                song(it, missing = if (it % 3 == 0) setOf(BarItem.ALBUM) else emptySet())
            }
        for (id in 1..count) {
            if (id % 2 == 0) suggest(id, SuggestionItem.ALBUM, SuggestionKind.FILLS)
            if (id % 5 == 0) suggest(id, SuggestionItem.YEAR, SuggestionKind.MENDS)
            if (id % 7 == 0) suggest(id, SuggestionItem.NAME, SuggestionKind.DIFFERS)
        }
        val started = System.nanoTime()
        val answers = answers()
        val read = System.nanoTime()
        val standings = barStandings(songs, answers)
        val stood = System.nanoTime()
        println(
            "3000 songs: answers read in ${(read - started) / 1_000_000} ms, standings in " +
                "${(stood - read) / 1_000_000} ms",
        )
        assertEquals(count, standings.size)
        val expected = (1..count).count { it % 2 == 0 || it % 5 == 0 || it % 7 == 0 }
        assertEquals(expected, standings.count { it.suggestions > 0 })
        assertEquals(
            (1..count).count { it % 2 == 0 || it % 5 == 0 },
            standings.count { it.writes > 0 },
        )
        // Written out for songs picked over the whole range: a song is done when its album (the
        // only item ever missing, every third song) is not missing or something answers for it.
        for (id in listOf(1, 2, 3, 6, 10, 14, 35, 1500, 2999, 3000)) {
            val missingAlbum = id % 3 == 0
            val waitsForAlbum = id % 2 == 0
            val s = standings[id - 1]
            assertEquals("song $id", !waitsForAlbum && !missingAlbum, s.done)
            assertEquals("song $id", id % 2 == 0 || id % 5 == 0 || id % 7 == 0, s.suggestions > 0)
        }
    }
}
