package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * The tap on the notification (SPEC-suggestions 16, app-shell-77), through the real intent the
 * notification carries and the real activity, list and stores: it opens the place Suggestions, from
 * a closed app, from the background and from another screen, during a running "Accept all", and
 * says that none waits when nothing waits any more. In English here, in German below.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
open class SuggestionTapTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val compose = createEmptyComposeRule()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoticeWorkRule()).around(compose)

    /** The two places of the bar, as they are read out. */
    protected open val place = "Suggestions"
    protected open val songs = "Songs"
    protected open val none = "No song is waiting for your answer."
    protected open val settings = "Settings"
    protected open val workTitle = "Work"
    protected open val card = "2 songs have suggestions"

    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val db = QueueDatabase.shared(context)
    private val suggestions = suggestionStore(context, db)
    private var activity: ActivityController<MainActivity>? = null

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        setupStore(context).finished = true
        settingsStore(context).storeWriteMode(WriteMode.MANUAL)
        (1..3).forEach {
            // Song 3 misses its tempo, so its group is not folded away as complete.
            SongIndex(db)
                .put(
                    TestRows.complete(it).let { row -> if (it == 3) row.copy(bpm = null) else row },
                )
            SongQueue(db)
                .enqueue(
                    "v",
                    listOf(Song(TestRows.uri(it), "Music/", "s$it.flac", "audio/flac", 1, 1)),
                    1,
                )
        }
    }

    @After
    fun tearDown() {
        // A run at work draws an endless animation, with which the screen is never idle.
        AcceptAllProgress.SHARED.set(null)
        activity?.pause()?.stop()?.destroy()
        compose.waitForIdle()
        (1..3).forEach {
            suggestions.forget(TestRows.uri(it))
            SongIndex(db).delete(TestRows.uri(it))
        }
        File(context.filesDir, "accept-all").deleteRecursively()
    }

    private fun suggest(vararg ids: Int) = ids.forEach { id ->
        suggestions.put(
            Suggestion(
                TestRows.uri(id),
                TestRows.stamp,
                SuggestionItem.ALBUM,
                SuggestionKind.FILLS,
                null,
                "x",
                null,
                true,
            ),
        )
    }

    /** The intent the notification itself carries. */
    private fun tap(): Intent {
        assertTrue(PlatformSuggestionNotifier(context).announce(2))
        val intent = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent
        manager.cancelAll()
        return intent
    }

    private fun start(intent: Intent) {
        activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
    }

    private fun launch(intent: Intent? = null) {
        start(intent ?: Intent(context, MainActivity::class.java))
        waitFor("Title 1")
    }

    private fun waitFor(text: String) {
        try {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("no \"$text\" in: " + compose.onRoot().printToString(), e)
        }
    }

    private fun shown(text: String) =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun placeShown() =
        compose
            .onAllNodes(hasContentDescription(place) and isSelected())
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun deliver(intent: Intent) {
        activity!!.newIntent(intent)
    }

    private fun assertSuggestions() {
        compose.waitUntil(10_000) { placeShown() && shown("Title 1") }
        assertTrue(shown("Title 1"))
        assertTrue(shown("Title 2"))
        assertFalse(shown("Title 3"))
    }

    private fun assertPlain() {
        waitFor("Title 3")
        assertTrue(shown("Title 1"))
        assertTrue(shown("Title 3"))
        assertFalse(placeShown())
    }

    @Test
    fun fromAClosedAppThePlaceSuggestionsOpens() {
        suggest(1, 2)
        launch(tap())
        assertSuggestions()
        compose.onNodeWithText(card).assertExists()
    }

    @Test
    fun anIntentReplayedFromTheRecentsIsAnOrdinaryStart() {
        suggest(1, 2)
        launch(tap().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertPlain()
    }

    @Test
    fun anOpenSentByAnotherAppActsAsTheTapDoes() {
        suggest(1, 2)
        launch(
            Intent(PlatformSuggestionNotifier.ACTION_OPEN)
                .setClass(context, MainActivity::class.java),
        )
        assertSuggestions()
    }

    @Test
    fun anOrdinaryStartShowsTheSongs() {
        suggest(1, 2)
        launch()
        assertPlain()
    }

    @Test
    fun fromTheBackgroundTheRunningAppShowsItToo() {
        suggest(1, 2)
        val intent = tap()
        launch()
        assertPlain()
        activity!!.pause().stop()
        deliver(intent)
        // `restart()` starts the activity itself (Activity.performRestart): a `start()` after it
        // would be a second start with one stop, and the app would stay "open" for the next class.
        activity!!.restart().resume()
        assertSuggestions()
    }

    @Test
    fun fromAnotherScreenOfTheAppItLeavesThatScreenForThePlace() {
        suggest(1, 2)
        val intent = tap()
        launch()
        compose.onNodeWithContentDescription(settings).performClick()
        waitFor(workTitle)
        deliver(intent)
        assertSuggestions()
        assertFalse(shown(workTitle))
    }

    @Test
    fun duringARunningAcceptAllThePlaceShowsTheProgressToo() {
        suggest(1, 2)
        AcceptAllProgress.SHARED.set(
            AcceptAllState(7, 10, 3, emptyMap(), null, "Night shift", null),
        )
        val intent = tap()
        launch()
        // The card of the run names the song in hand.
        waitFor("Night shift")
        deliver(intent)
        assertSuggestions()
        assertTrue(shown("Night shift"))
    }

    @Test
    fun whenNothingWaitsAnyMoreThePlaceSaysSo() {
        suggest(1, 2)
        val intent = tap()
        suggestions.forget(TestRows.uri(1))
        suggestions.forget(TestRows.uri(2))
        launch()
        deliver(intent)
        compose.waitUntil(10_000) { placeShown() }
        compose.onNodeWithText(none, substring = true).assertExists()
        assertFalse(shown("Title 1"))
        assertFalse(shown(card))
    }

    @Test
    fun thePlaceCanBeLeftAndARecreatedActivityDoesNotOpenItAgain() {
        suggest(1, 2)
        launch(tap())
        assertSuggestions()
        compose.onNodeWithContentDescription(songs).performClick()
        assertPlain()
        activity!!.recreate()
        waitFor("Title 1")
        assertPlain()
    }
}

/** The same in German. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SuggestionTapGermanTest : SuggestionTapTest() {
    override val place = "Vorschläge"
    override val none = "Kein Song wartet auf deine Antwort."
    override val settings = "Einstellungen"
    override val workTitle = "Arbeit"
    override val card = "2 Songs haben Vorschläge"
}
