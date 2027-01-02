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
    private fun problems(release: ReleaseNumber, entries: List<NewsEntry>): List<String> =
        buildList {
            if (release >= FIRST_NEWS_RELEASE && entries.none { it.release == release }) {
                add("release $release has no entry in NEWS_ENTRIES (SPEC-whats-new 8)")
            }
            entries.forEach {
                if (it.points.isEmpty() || it.points.size > NewsEntry.MAX_POINTS) {
                    add(
                        "release ${it.release} has ${it.points.size} points, one to five are allowed",
                    )
                }
            }
            if (entries.map { it.release } != entries.map { it.release }.sorted().distinct()) {
                add("entries are not in strictly rising order of release")
            }
        }

    @Test
    fun theReleaseOfThisBuildHasAnEntry() {
        val release = ReleaseNumber.parse(BuildConfig.VERSION_NAME)
        assertEquals(emptyList<String>(), problems(release, NEWS_ENTRIES))
    }

    @Test
    fun theCheckSeesAMissingEntryTooFewOrTooManyPointsAndAWrongOrder() {
        val point = NewsPoint(0, 0, 0)
        assertEquals(1, problems(ReleaseNumber(99, 0), NEWS_ENTRIES).count { "no entry" in it })
        assertEquals(0, problems(ReleaseNumber(FIRST_NEWS_RELEASE.major - 1, 0), emptyList()).size)
        assertTrue(
            problems(ReleaseNumber(7, 0), listOf(NewsEntry(ReleaseNumber(7, 0), 0, emptyList())))
                .isNotEmpty(),
        )
        assertEquals(
            emptyList<String>(),
            problems(
                ReleaseNumber(7, 0),
                listOf(NewsEntry(ReleaseNumber(7, 0), 0, List(5) { point })),
            ),
        )
        assertTrue(
            problems(
                    ReleaseNumber(7, 0),
                    listOf(NewsEntry(ReleaseNumber(7, 0), 0, List(6) { point })),
                )
                .isNotEmpty(),
        )
        val two =
            listOf(
                NewsEntry(ReleaseNumber(8, 0), 0, listOf(point)),
                NewsEntry(ReleaseNumber(7, 0), 0, listOf(point)),
            )
        assertTrue(problems(ReleaseNumber(8, 0), two).any { "order" in it })
    }

    @Test
    fun release8HasItsEntryReadyButTheWindowDoesNotShowItBeforeTheNumberIsRaised() {
        val eight = NEWS_ENTRIES.firstOrNull { it.release == ReleaseNumber(8, 0) }
        assertNotNull("release 8 has no entry", eight)
        assertEquals(5, eight!!.points.size)
        // The build of release 7 (code 8): an owner on release 6 gets 7 only, never 8.
        val now = decideNews(current = 8, opened = null, true, true, NEWS_ENTRIES)
        assertEquals(listOf(7), now.show.map { it.release.major })
        assertTrue(decideNews(current = 8, opened = 8, true, true, NEWS_ENTRIES).show.isEmpty())
        // The build of release 8 (code 9): an owner who updates from 7 gets 8 only.
        val later = decideNews(current = 9, opened = 8, true, true, NEWS_ENTRIES)
        assertEquals(listOf(8), later.show.map { it.release.major })
    }

    @Test
    fun release9ComesAloneAfterRelease8AndAboveTheSkippedOnes() {
        assertEquals(5, NEWS_ENTRIES.single { it.release == ReleaseNumber(9, 0) }.points.size)
        val fromEight = decideNews(current = 10, opened = 9, true, true, NEWS_ENTRIES)
        assertEquals(listOf(9), fromEight.show.map { it.release.major })
        val fromSeven = decideNews(current = 10, opened = 8, true, true, NEWS_ENTRIES)
        assertEquals(listOf(9, 8), fromSeven.show.map { it.release.major })
    }

    @Test
    fun release10ComesAloneAfterRelease9AndAboveTheSkippedOne() {
        assertEquals(5, NEWS_ENTRIES.single { it.release == ReleaseNumber(10, 0) }.points.size)
        val fromNine = decideNews(current = 11, opened = 10, true, true, NEWS_ENTRIES)
        assertEquals(listOf(10), fromNine.show.map { it.release.major })
        val fromEight = decideNews(current = 11, opened = 9, true, true, NEWS_ENTRIES)
        assertEquals(listOf(10, 9), fromEight.show.map { it.release.major })
    }

    @Test
    fun release11ComesAloneAfterRelease10AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == ReleaseNumber(11, 0) }.points.size)
        val fromTen = decideNews(current = 12, opened = 11, true, true, NEWS_ENTRIES)
        assertEquals(listOf("11.0"), fromTen.show.map { it.release.toString() })
        val fromNine = decideNews(current = 12, opened = 10, true, true, NEWS_ENTRIES)
        assertEquals(listOf("11.0", "10.0"), fromNine.show.map { it.release.toString() })
    }

    @Test
    fun release12ComesAloneAfterRelease11AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == ReleaseNumber(12, 0) }.points.size)
        // Release 11 was published with version code 12, release 12.0 has 12000.
        val fromEleven = decideNews(current = 12000, opened = 12, true, true, NEWS_ENTRIES)
        assertEquals(listOf("12.0"), fromEleven.show.map { it.release.toString() })
        val fromTen = decideNews(current = 12000, opened = 11, true, true, NEWS_ENTRIES)
        assertEquals(listOf("12.0", "11.0"), fromTen.show.map { it.release.toString() })
    }

    @Test
    fun release12Point1ComesAloneAfterRelease12AndAboveTheSkippedOne() {
        assertEquals(1, NEWS_ENTRIES.single { it.release == ReleaseNumber(12, 1) }.points.size)
        val fromTwelve = decideNews(current = 12001, opened = 12000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("12.1"), fromTwelve.show.map { it.release.toString() })
        val fromEleven = decideNews(current = 12001, opened = 12, true, true, NEWS_ENTRIES)
        assertEquals(listOf("12.1", "12.0"), fromEleven.show.map { it.release.toString() })
    }

    @Test
    fun release13ComesAloneAfterRelease12Point1AndAboveTheSkippedOne() {
        assertEquals(5, NEWS_ENTRIES.single { it.release == ReleaseNumber(13, 0) }.points.size)
        val fromTwelveOne = decideNews(current = 13000, opened = 12001, true, true, NEWS_ENTRIES)
        assertEquals(listOf("13.0"), fromTwelveOne.show.map { it.release.toString() })
        val fromTwelve = decideNews(current = 13000, opened = 12000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("13.0", "12.1"), fromTwelve.show.map { it.release.toString() })
    }

    @Test
    fun release14ComesAloneAfterRelease13AndAboveTheSkippedOnes() {
        assertEquals(5, NEWS_ENTRIES.single { it.release == ReleaseNumber(14, 0) }.points.size)
        val fromThirteen = decideNews(current = 14000, opened = 13000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("14.0"), fromThirteen.show.map { it.release.toString() })
        val fromTwelveOne = decideNews(current = 14000, opened = 12001, true, true, NEWS_ENTRIES)
        assertEquals(listOf("14.0", "13.0"), fromTwelveOne.show.map { it.release.toString() })
    }

    @Test
    fun release15ComesAloneAfterRelease14AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == ReleaseNumber(15, 0) }.points.size)
        val fromFourteen = decideNews(current = 15000, opened = 14000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("15.0"), fromFourteen.show.map { it.release.toString() })
        val fromThirteen = decideNews(current = 15000, opened = 13000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("15.0", "14.0"), fromThirteen.show.map { it.release.toString() })
    }

    @Test
    fun release16ComesAloneAfterRelease15AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == ReleaseNumber(16, 0) }.points.size)
        val fromFifteen = decideNews(current = 16000, opened = 15000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("16.0"), fromFifteen.show.map { it.release.toString() })
        val fromFourteen = decideNews(current = 16000, opened = 14000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("16.0", "15.0"), fromFourteen.show.map { it.release.toString() })
    }

    @Test
    fun release16Point1ComesAloneAfterRelease16AndAboveTheSkippedOne() {
        assertEquals(4, NEWS_ENTRIES.single { it.release == ReleaseNumber(16, 1) }.points.size)
        val fromSixteen = decideNews(current = 16001, opened = 16000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("16.1"), fromSixteen.show.map { it.release.toString() })
        val fromFifteen = decideNews(current = 16001, opened = 15000, true, true, NEWS_ENTRIES)
        assertEquals(listOf("16.1", "16.0"), fromFifteen.show.map { it.release.toString() })
    }

    @Test
    fun noEntryIsForARelease6OrEarlierWhichStoresNoNumber() {
        assertTrue(NEWS_ENTRIES.all { it.versionCode > RELEASE_6_CODE })
    }
}
