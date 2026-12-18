package ng.tshia.tiggidytaggidy.shell.owner

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A UI test that starts `MainActivity` runs no real grant pass (CLAUDE.md, "Background work in
 * tests"): the real pass reads the process's one queue database and the media store through the
 * application of the first test that started it, on a thread no test owns, so it would run beside a
 * test or outlive it. `NoticeWorkRule` puts a pass that does nothing in its place. Under
 * Robolectric every song has its grant, so a real pass would put this waiting song back in the
 * queue.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class NoRealGrantPassInUiTestsTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val compose = createEmptyComposeRule()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoticeWorkRule()).around(compose)

    private val context: Application = RuntimeEnvironment.getApplication()
    private val queue = SongQueue(QueueDatabase.shared(context))
    private val song = Song(TestRows.uri(1), "Music/", "s1.flac", "audio/flac", 1, 1)
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        setupStore(context).finished = true
        queue.enqueue("v", listOf(song), 1)
        queue.markWaiting(song)
    }

    @After
    fun tearDown() {
        scenario?.close()
        compose.waitForIdle()
        queue.remove(song)
    }

    @Test
    fun aWaitingSongStaysWaitingWhileTheActivityIsStarted() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Your songs").fetchSemanticsNodes().isNotEmpty()
        }
        scenario!!.close()
        scenario = null
        GrantWorks.idle()
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song))
    }
}

/**
 * The rule above only helps a test class that has it: every test source that starts `MainActivity`
 * names `NoticeWorkRule`, so a new one that forgets it fails here and not on some later run.
 */
class EveryActivityTestUsesNoticeWorkRuleTest {
    private val sources =
        listOf(File("src/test/kotlin"), File("app/src/test/kotlin")).first { it.isDirectory }

    @Test
    fun everyTestSourceThatStartsTheActivityHasTheRule() {
        val starts = Regex("MainActivity::class|<MainActivity>")
        val without =
            sources
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.name != "NoticeWorkRule.kt" }
                .filter { starts.containsMatchIn(it.readText()) }
                .filterNot { "NoticeWorkRule()" in it.readText() }
                .map { it.name }
                .toList()
        assertEquals(emptyList<String>(), without)
        assertTrue(sources.walkTopDown().any { it.name == "MainActivityTest.kt" })
    }
}
