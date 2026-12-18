package ng.tshia.tiggidytaggidy.shell.news

import ng.tshia.tiggidytaggidy.BuildConfig
import org.junit.Assert.assertEquals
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
                add("release ${it.release} has ${it.points.size} points, one to three are allowed")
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
        assertTrue(problems(7, listOf(NewsEntry(7, 0, List(4) { point }))).isNotEmpty())
        val two = listOf(NewsEntry(8, 0, listOf(point)), NewsEntry(7, 0, listOf(point)))
        assertTrue(problems(8, two).any { "order" in it })
    }

    @Test
    fun noEntryIsForARelease6OrEarlierWhichStoresNoNumber() {
        assertTrue(NEWS_ENTRIES.all { it.versionCode > RELEASE_6_CODE })
    }
}
