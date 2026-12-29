package ng.tshia.tiggidytaggidy.shell.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The decision at the start (SPEC-whats-new 1, 3, 4, 6, testing strategy): fresh, update from 6,
 * from 7 to 8, over two versions, tick out, downgrade. Version codes are release + 1.
 */
class NewsDecisionTest {
    private fun entry(release: Int) = NewsEntry(ReleaseNumber(release, 0), 0, emptyList())

    private val entries = listOf(entry(7), entry(8), entry(9))

    private fun decide(
        current: Int,
        opened: Int?,
        finished: Boolean = true,
        wanted: Boolean = true,
    ) = decideNews(current, opened, finished, wanted, entries)

    private fun NewsDecision.releases() = show.map { it.release.major }

    @Test
    fun aFreshInstallShowsNothingAndSetsTheVersionAtOnce() {
        val d = decide(current = 8, opened = null, finished = false)
        assertTrue(d.show.isEmpty())
        assertTrue(d.setNow)
    }

    @Test
    fun anUpdateFromRelease6HasNoNumberAndAFinishedSetupSoItShowsRelease7() {
        val d = decide(current = 8, opened = null)
        assertEquals(listOf(7), d.releases())
        assertEquals(false, d.setNow)
    }

    @Test
    fun anUpdateFrom7To8ShowsOnlyRelease8() {
        assertEquals(listOf(8), decide(current = 9, opened = 8).releases())
    }

    @Test
    fun twoVersionsSkippedShowOneWindowNewestFirst() {
        assertEquals(listOf(9, 8), decide(current = 10, opened = 8).releases())
        assertEquals(listOf(9, 8, 7), decide(current = 10, opened = 7).releases())
    }

    @Test
    fun theSameVersionAgainShowsNothingAndSetsNothing() {
        val d = decide(current = 8, opened = 8)
        assertTrue(d.show.isEmpty())
        assertEquals(false, d.setNow)
    }

    @Test
    fun aStartWithNoNumberAndNothingToTellStillSetsTheVersion() {
        val d =
            decideNews(
                current = 7,
                opened = null,
                setupFinished = true,
                wanted = true,
                entries = entries,
            )
        assertTrue(d.show.isEmpty())
        assertTrue(d.setNow)
    }

    @Test
    fun aDowngradeShowsNothingAndSetsNothing() {
        val d = decide(current = 8, opened = 9)
        assertTrue(d.show.isEmpty())
        assertEquals(false, d.setNow)
    }

    @Test
    fun withTheTickOutAnUpdateShowsNothingButTheVersionIsSet() {
        val d = decide(current = 9, opened = 8, wanted = false)
        assertTrue(d.show.isEmpty())
        assertTrue(d.setNow)
    }

    @Test
    fun anUpdateWithASetupThatIsNotFinishedShowsNothingAndSetsTheVersion() {
        val d = decide(current = 9, opened = 8, finished = false)
        assertTrue(d.show.isEmpty())
        assertTrue(d.setNow)
    }

    @Test
    fun anUpdateToAReleaseWithoutAnEntryShowsNothingAndSetsTheVersion() {
        val d = decide(current = 12, opened = 11)
        assertTrue(d.show.isEmpty())
        assertTrue(d.setNow)
    }

    @Test
    fun skippedReleasesWithoutAnEntryAreLeftOut() {
        val sparse = listOf(entry(7), entry(9))
        assertEquals(listOf(9), decideNews(13, 8, true, true, sparse).show.map { it.release.major })
    }

    @Test
    fun aPhoneThatOpenedRelease10SeesNothingOfTheOldNewsAgain() {
        val d = decideNews(current = 11, opened = 11, true, true, NEWS_ENTRIES)
        assertTrue(d.show.isEmpty())
        assertEquals(false, d.setNow)
    }

    @Test
    fun aMinorAndAMajorReleaseAfterRelease10ComeOnce() {
        for (next in listOf(ReleaseNumber(10, 1), ReleaseNumber(11, 0))) {
            val with = listOf(entry(10), NewsEntry(next, 0, emptyList()))
            val code = next.versionCode
            val update = decideNews(code, opened = 11, true, true, with)
            assertEquals(listOf(next.toString()), update.show.map { it.release.toString() })
            assertTrue(decideNews(code, opened = code, true, true, with).show.isEmpty())
        }
        assertEquals(10001, ReleaseNumber(10, 1).versionCode)
        assertEquals(11000, ReleaseNumber(11, 0).versionCode)
    }

    @Test
    fun releasesSkippedAcrossTheDotComeNewestFirst() {
        val with = listOf(entry(10), NewsEntry(ReleaseNumber(10, 1), 0, emptyList()), entry(11))
        val shown = decideNews(current = 11000, opened = 11, true, true, with).show
        assertEquals(listOf("11.0", "10.1"), shown.map { it.release.toString() })
    }

    @Test
    fun theNewestEntryIsFoundAndNoEntryIsNull() {
        assertEquals(9, newestEntry(entries)?.release?.major)
        assertEquals(null, newestEntry(emptyList()))
    }
}
