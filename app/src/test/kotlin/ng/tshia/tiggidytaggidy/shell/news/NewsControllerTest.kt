package ng.tshia.tiggidytaggidy.shell.news

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The controller on real preferences: the table of SPEC-whats-new (fresh, update from 6, from 7 to
 * 8, over two versions, tick out, tick out and in again, process death, downgrade) and the trigger
 * table (who can change the state). A "start" is a new controller on the same preferences, as a new
 * process builds one. Nothing here runs in the background: the controller does its work when it is
 * built and when it is called.
 */
@RunWith(RobolectricTestRunner::class)
class NewsControllerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val newsPrefs = context.getSharedPreferences("news-test", Context.MODE_PRIVATE)
    private val settingsPrefs = context.getSharedPreferences("settings-test", Context.MODE_PRIVATE)
    private val libraryPrefs = context.getSharedPreferences("lib-test", Context.MODE_PRIVATE)
    private var finished = true

    private fun entry(release: Int) = NewsEntry(ReleaseNumber(release, 0), 0, emptyList())

    private val entries = listOf(entry(7), entry(8), entry(9))

    @Before
    fun clean() {
        newsPrefs.edit().clear().commit()
        settingsPrefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    private fun settings() =
        SettingsStore(
            settingsPrefs,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { finished },
        )

    /** One start of the app with version code [code]. */
    private fun start(code: Int): NewsController {
        val settings = settings()
        return NewsController(
            NewsStore(newsPrefs),
            code,
            setupFinished = { finished },
            wanted = { settings.newsWanted },
            setWanted = { settings.newsWanted = it },
            entries = entries,
        )
    }

    private fun NewsController.releases() = shown.value?.entries?.map { it.release.major }

    private fun opened() = NewsStore(newsPrefs).opened

    @Test
    fun aFreshInstallShowsNothingAndTheSetupEndingInTheRunDoesNotBringTheWindow() {
        finished = false
        val news = start(8)
        assertNull(news.shown.value)
        assertEquals(8, opened())
        // The setup ends in this very run: nothing asks again, now or at the next start.
        finished = true
        assertNull(news.shown.value)
        assertNull(start(8).shown.value)
    }

    @Test
    fun clearedDataIsAFreshInstall() {
        start(9).close(true)
        newsPrefs.edit().clear().commit()
        settingsPrefs.edit().clear().commit()
        finished = false
        assertNull(start(9).shown.value)
        assertEquals(9, opened())
    }

    @Test
    fun anUpdateFromRelease6ShowsRelease7OnceAndClosingSetsTheVersion() {
        val news = start(8)
        assertEquals(listOf(7), news.releases())
        assertNull(opened())
        news.close(true)
        assertNull(news.shown.value)
        assertEquals(8, opened())
        assertNull(start(8).shown.value)
    }

    @Test
    fun from7To8TheNextStartShowsOnlyRelease8() {
        start(8).close(true)
        assertEquals(listOf(8), start(9).releases())
    }

    @Test
    fun overTwoVersionsOneWindowNewestFirst() {
        start(8).close(true)
        assertEquals(listOf(9, 8), start(10).releases())
        assertTrue(start(10).shown.value!!.missed)
    }

    @Test
    fun aProcessThatDiesWithTheWindowOpenShowsItOnceMore() {
        assertTrue(start(8).shown.value != null)
        // no close: the process was killed
        assertNull(opened())
        val again = start(8)
        assertEquals(listOf(7), again.releases())
        again.close(true)
        assertNull(start(8).shown.value)
    }

    @Test
    fun theTickTakenOutInTheWindowHoldsAndNoNewsComeAnyMore() {
        val news = start(8)
        news.close(false)
        assertFalse(settings().newsWanted)
        assertNull(start(9).shown.value)
        assertEquals(9, opened())
    }

    @Test
    fun theTickTakenOutAndInAgainBringsNoOldNewsOnlyTheNextOnes() {
        start(8).close(false)
        assertNull(start(9).shown.value)
        // switched on again in the settings: nothing from 8 or 9 comes
        settings().newsWanted = true
        assertNull(start(9).shown.value)
        assertEquals(listOf(9), start(10).releases())
    }

    @Test
    fun theTickIsSetAsItStandsWhenTheWindowIsClosedAndNotBefore() {
        val news = start(8)
        assertTrue(settings().newsWanted)
        news.close(false)
        assertFalse(settings().newsWanted)
        val again = start(8)
        assertNull(again.shown.value)
        again.openAll()
        assertFalse(again.shown.value!!.tick)
        again.close(true)
        assertTrue(settings().newsWanted)
    }

    @Test
    fun aDowngradeShowsNothingAndNeverLowersTheVersion() {
        start(9).close(true)
        assertNull(start(8).shown.value)
        assertEquals(9, opened())
        // up again to 9: nothing, it was opened already
        assertNull(start(9).shown.value)
    }

    @Test
    fun whatIsNewAfterADowngradeDoesNotLowerTheVersionEither() {
        start(9).close(true)
        val news = start(8)
        news.openAll()
        news.close(true)
        assertEquals(9, opened())
        assertNull(start(9).shown.value)
    }

    @Test
    fun anUpdateWithASetupThatIsNotFinishedShowsNothingButRemembersTheVersion() {
        start(8).close(true)
        finished = false
        assertNull(start(9).shown.value)
        assertEquals(9, opened())
    }

    @Test
    fun whatIsNewInTheSettingsOpensEveryVersionWheneverAndLeavesTheVersionAlone() {
        start(9).close(true)
        val news = start(9)
        assertNull(news.shown.value)
        news.openAll()
        assertEquals("newest first", listOf(9, 8, 7), news.releases())
        assertFalse("an overview, nothing was missed", news.shown.value!!.missed)
        news.close(true)
        assertEquals(9, opened())
        assertNull(news.shown.value)
    }

    @Test
    fun whatIsNewWithoutAnEntryOpensNothing() {
        val settings = settings()
        val news =
            NewsController(
                NewsStore(newsPrefs),
                7,
                { true },
                { settings.newsWanted },
                { settings.newsWanted = it },
                entries = emptyList(),
            )
        news.openAll()
        assertNull(news.shown.value)
    }

    @Test
    fun closingWithoutAWindowChangesNothing() {
        finished = false
        val news = start(8)
        news.close(false)
        assertTrue(settings().newsWanted)
    }

    @Test
    fun switchingTheTickInTheSettingsAloneShowsNoWindowAndSetsNoVersion() {
        val news = start(8)
        news.close(true)
        settings().newsWanted = false
        settings().newsWanted = true
        assertNull(news.shown.value)
        assertEquals(8, opened())
    }

    @Test
    fun nothingButTheNewsCodeAndTheSettingsKeyTouchesTheVersionOrTheTick() {
        val root = File("src/main/kotlin/ng/tshia/tiggidytaggidy")
        val offenders =
            root
                .walkTopDown()
                .filter { it.extension == "kt" && !it.path.contains("/shell/news/") }
                .filter {
                    val text = it.readText()
                    "NewsStore" in text ||
                        "newsStore(" in text ||
                        (it.name != "Settings.kt" && "NEWS_WANTED_KEY" in text)
                }
                .map { it.name }
                .toList()
        assertEquals(emptyList<String>(), offenders)
    }

    @Test
    fun aReleaseFromTheWrapUpIsShownAloneAndAnUnknownOneNotAtAll() {
        start(10).close(true)
        val news = start(10)
        news.open(ReleaseNumber(6, 0))
        assertNull(news.shown.value)
        news.open(ReleaseNumber(8, 0))
        assertEquals(listOf(8), news.releases())
        news.close(true)
        assertEquals(10, opened())
    }
}
