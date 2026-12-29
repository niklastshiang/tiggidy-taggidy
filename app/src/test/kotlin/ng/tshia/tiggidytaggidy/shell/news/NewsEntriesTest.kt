package ng.tshia.tiggidytaggidy.shell.news

import ng.tshia.tiggidytaggidy.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The check for a missing entry (SPEC-whats-new 8): a build of release [FIRST_NEWS_RELEASE] or
 * later fails here when [NEWS_ENTRIES] has no entry for its own release. It runs in the task and
 * full tiers of `scripts/check.sh` (the unit tests), so the pre-commit hook and CI both run it.
 */
class NewsEntriesTest {
    /** What is wrong with [entries] for a build of [release]; empty when nothing. */
    private fun problems(release: Int, entries: List<NewsEntry>): List<String> = buildList {
        if (release >= FIRST_NEWS_RELEASE && entries.none { it.release == release }) {
            add("release $release has no entry in NEWS_ENTRIES (SPEC-whats-new 8)")
        }
        entries.forEach {
            if (it.points.isEmpty() || it.points.size > NewsEntry.MAX_POINTS) {
                add("release ${it.release} has ${it.points.size} points, one to five are allowed")
            }
        }
        if (entries.map { it.release } != entries.map { it.release }.sorted().distinct()) {
            add("entries are not in strictly rising order of release")
        }
    }

    @Test
    fun theReleaseOfThisBuildHasAnEntry() {
        val release = BuildConfig.VERSION_NAME.toInt()
        assertEquals(emptyList<String>(), problems(release, NEWS_ENTRIES))
    }

    @Test
    fun theCheckSeesAMissingEntryTooFewOrTooManyPointsAndAWrongOrder() {
        val point = NewsPoint(0, 0, 0)
        assertEquals(1, problems(99, NEWS_ENTRIES).count { "no entry" in it })
        assertEquals(0, problems(FIRST_NEWS_RELEASE - 1, emptyList()).size)
        assertTrue(problems(7, listOf(NewsEntry(7, 0, emptyList()))).isNotEmpty())
        assertEquals(emptyList<String>(), problems(7, listOf(NewsEntry(7, 0, List(5) { point }))))
        assertTrue(problems(7, listOf(NewsEntry(7, 0, List(6) { point }))).isNotEmpty())
        val two = listOf(NewsEntry(8, 0, listOf(point)), NewsEntry(7, 0, listOf(point)))
        assertTrue(problems(8, two).any { "order" in it })
    }

    @Test
    fun release8HasItsEntryReadyButTheWindowDoesNotShowItBeforeTheNumberIsRaised() {
        val eight = NEWS_ENTRIES.firstOrNull { it.release == 8 }
        assertNotNull("release 8 has no entry", eight)
        assertEquals(5, eight!!.points.size)
        // The build of release 7 (code 8): an owner on release 6 gets 7 only, never 8.
        val now = decideNews(current = 8, opened = null, true, true, NEWS_ENTRIES)
        assertEquals(listOf(7), now.show.map { it.release })
        assertTrue(decideNews(current = 8, opened = 8, true, true, NEWS_ENTRIES).show.isEmpty())
        // The build of release 8 (code 9): an owner who updates from 7 gets 8 only.
        val later = decideNews(current = 9, opened = 8, true, true, NEWS_ENTRIES)
        assertEquals(listOf(8), later.show.map { it.release })
    }

    @Test
    fun release9ComesAloneAfterRelease8AndAboveTheSkippedOnes() {
        assertEquals(5, NEWS_ENTRIES.single { it.release == 9 }.points.size)
        val fromEight = decideNews(current = 10, opened = 9, true, true, NEWS_ENTRIES)
        assertEquals(listOf(9), fromEight.show.map { it.release })
        val fromSeven = decideNews(current = 10, opened = 8, true, true, NEWS_ENTRIES)
        assertEquals(listOf(9, 8), fromSeven.show.map { it.release })
    }

    @Test
    fun release10ComesAloneAfterRelease9AndAboveTheSkippedOne() {
        assertEquals(5, NEWS_ENTRIES.single { it.release == 10 }.points.size)
        val fromNine = decideNews(current = 11, opened = 10, true, true, NEWS_ENTRIES)
        assertEquals(listOf(10), fromNine.show.map { it.release })
        val fromEight = decideNews(current = 11, opened = 9, true, true, NEWS_ENTRIES)
        assertEquals(listOf(10, 9), fromEight.show.map { it.release })
    }

    @Test
    fun release11ComesAloneAfterRelease10AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == 11 }.points.size)
        val fromTen = decideNews(current = 12, opened = 11, true, true, NEWS_ENTRIES)
        assertEquals(listOf(11), fromTen.show.map { it.release })
        val fromNine = decideNews(current = 12, opened = 10, true, true, NEWS_ENTRIES)
        assertEquals(listOf(11, 10), fromNine.show.map { it.release })
    }

    @Test
    fun release12ComesAloneAfterRelease11AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == 12 }.points.size)
        val fromEleven = decideNews(current = 13, opened = 12, true, true, NEWS_ENTRIES)
        assertEquals(listOf(12), fromEleven.show.map { it.release })
        val fromTen = decideNews(current = 13, opened = 11, true, true, NEWS_ENTRIES)
        assertEquals(listOf(12, 11), fromTen.show.map { it.release })
    }

    @Test
    fun noEntryIsForARelease6OrEarlierWhichStoresNoNumber() {
        assertTrue(NEWS_ENTRIES.all { it.versionCode > RELEASE_6_CODE })
    }
}
