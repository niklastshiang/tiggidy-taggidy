package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.WrapCounts
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.library.WrapShare
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.news.NEWS_ENTRIES
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What a Wrap-Up is worked out from, read from the real tables. */
@RunWith(RobolectricTestRunner::class)
class WrapUpReaderTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val counts = WrapCounts(db)

    @After fun tearDown() = db.close()

    @Test
    fun theCountsOfTheSpanAreReadAndNothingBeyondIt() {
        val span = WrapFixtures.finished
        for (day in listOf(span.from.minusDays(1), span.from, span.day.minusDays(1), span.day)) {
            counts.keepShare(day, 1, 2)
            val noon = day.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
            WrapCounts.change(
                db.writableDatabase,
                noon.toEpochMilli(),
                setOf(WrapKind.COVER),
                1,
            )
        }
        val facts = WrapUpReader(db).facts(span)
        assertEquals(mapOf(WrapKind.COVER to 2), facts.work)
        assertEquals(span.from, facts.firstWork)
        assertEquals(
            listOf(WrapShare(span.from, 1, 2), WrapShare(span.day.minusDays(1), 1, 2)),
            facts.shares,
        )
        assertTrue(facts.songs.isEmpty())
    }

    @Test
    fun aReleaseThatIsStillToComeIsNotOnTour() {
        val facts =
            WrapUpReader(db, code = ReleaseNumber(9, 0).versionCode)
                .facts(
                    WrapFixtures.finished,
                )
        assertEquals(
            listOf(7, 8, 9).map { ReleaseNumber(it, 0) },
            facts.releases.map { it.first },
        )
    }

    @Test
    fun everyReleaseHasItsDayInTheirOrder() {
        for (entry in NEWS_ENTRIES) assertNotNull("${entry.release} has no day", entry.day)
        val days = NEWS_ENTRIES.mapNotNull { it.day }
        assertEquals(days.sorted(), days)
        assertEquals(LocalDate.of(2026, 12, 21), days.first())
    }

    @Test
    fun aSongOfTheIndexIsReadWithWhereItCameFromAndIsGoneWithItsRow() {
        val index = SongIndex(db)
        index.put(TestRows.complete(1, dateAdded = 1_800_000_000))
        index.put(TestRows.bare(2, dateAdded = 5, origin = Origin.EXISTING))
        fun songs() = WrapUpReader(db).facts(WrapFixtures.finished).songs.sortedBy { it.title }
        assertEquals(
            listOf(
                WrapSong(
                    "Title 1",
                    "Artist 1",
                    "Shoegaze",
                    "Calm",
                    120,
                    1999,
                    1_800_000_000,
                    true,
                ),
                WrapSong("file2.flac", null, null, null, null, null, 5, false),
            ),
            songs(),
        )
        index.delete(TestRows.uri(1))
        assertEquals(listOf("file2.flac"), songs().map { it.title })
    }
}
