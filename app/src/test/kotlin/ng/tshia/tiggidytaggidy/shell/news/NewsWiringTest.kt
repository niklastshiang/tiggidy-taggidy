package ng.tshia.tiggidytaggidy.shell.news

import android.content.Context
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The controller on the app's real stores (`newsController`): which preferences it reads and sets.
 */
@RunWith(RobolectricTestRunner::class)
class NewsWiringTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun clean() {
        for (name in listOf("news", "setup", "settings")) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun opened() = newsStore(context).opened

    @Test
    fun aFreshInstallSetsTheVersionOfTheBuildAndShowsNothing() {
        assertFalse(setupStore(context).finished)
        val news = newsController(context, code = 8)
        assertNull(news.shown.value)
        assertEquals(8, opened())
    }

    @Test
    fun theBuildsOwnVersionIsTheDefaultCode() {
        newsController(context)
        assertEquals(BuildConfig.VERSION_CODE, opened())
    }

    @Test
    fun aFinishedSetupWithoutANumberIsReleaseSixAndShowsWhatTheEntriesSay() {
        setupStore(context).finished = true
        val news = newsController(context, code = 8)
        assertEquals(listOf(7), news.shown.value?.entries?.map { it.release.major })
        assertNull(opened())
        news.close(true)
        assertEquals(8, opened())
        assertNull(newsController(context, code = 8).shown.value)
    }

    @Test
    fun theBuildOfReleaseSixItselfShowsNothingAndRemembersItsVersion() {
        setupStore(context).finished = true
        assertNull(newsController(context, code = RELEASE_6_CODE).shown.value)
        assertEquals(RELEASE_6_CODE, opened())
    }

    @Test
    fun theTickIsTheSettingsSwitchOfTheSameNameInBothDirections() {
        setupStore(context).finished = true
        settingsStore(context).newsWanted = false
        val news = newsController(context)
        news.openNewest()
        assertFalse(news.shown.value!!.tick)
        news.close(true)
        assertTrue(settingsStore(context).newsWanted)
        news.openNewest()
        assertTrue(news.shown.value!!.tick)
        news.close(false)
        assertFalse(settingsStore(context).newsWanted)
        assertNotNull(opened())
    }
}
