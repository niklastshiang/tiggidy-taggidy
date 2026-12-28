package ng.tshia.tiggidytaggidy.shell.assign

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.AssignNames
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.identify.AssignResult
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The page's searches, fronts, ticks and its one write (SPEC-assign 2 to 7, 9 and 10). */
@RunWith(RobolectricTestRunner::class)
class AssignControllerTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val job = Job()
    private var song: IndexedSong? = unnamed()
    private val searches = mutableListOf<Triple<String, String, ULong?>>()
    private var answer: AssignResult = AssignResult.Answer(emptyList())
    private val fronts = mutableMapOf<String, FrontResult>()
    private var frontThrows = false
    private val asked = mutableListOf<String>()
    private val kept = mutableListOf<Triple<OwnersChoice, FileStamp, ImageBitmap?>>()

    private fun open(scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined + job)) =
        AssignController(
            scope,
            Dispatchers.Unconfined,
            TestRows.uri(1),
            AssignSources(
                song = { song },
                search = { title, artist, length ->
                    searches += Triple(title, artist, length)
                    answer
                },
                front = {
                    asked += it
                    check(!frontThrows) { "the archive's answer is no picture" }
                    fronts[it] ?: FrontResult.NoneThere
                },
                decode = { bytes -> ImageBitmap(1, 1).takeIf { bytes[0] != 0.toByte() } },
                keep = { choice, stamp, picture -> kept += Triple(choice, stamp, picture) },
            ),
        )

    @After fun stop() = job.cancel()

    private val AssignController.now: AssignState
        get() = checkNotNull(state.value)

    @Test
    fun itStartsWithTheTagsElseTheFilesNameAndAsksNothing() {
        song = TestRows.bare(1).copy(displayName = "Lina Falter - Papierboote.mp3")
        assertEquals(AssignNames("Papierboote", "Lina Falter"), open().now.start)
        song = TestRows.complete(1)
        assertEquals(AssignNames("Title 1", "Artist 1"), open().now.start)
        assertEquals(0, searches.size)
    }

    @Test
    fun aSongTheIndexDoesNotKnowShowsNothingAndWritesNothing() {
        song = null
        val controller = open()
        controller.search("a", "b")
        assertNull(controller.state.value)
        assertFalse(controller.use())
        assertFalse(controller.useName("a", "b"))
        assertEquals(0, searches.size)
    }

    @Test
    fun aTapIsOneSearchWithTheFilesLengthAndBringsTheFronts() {
        val matches = listOf(match(), match(title = "Live", group = "g2"), match(title = "Again"))
        answer = AssignResult.Answer(matches)
        fronts["g1"] = FrontResult.Found(byteArrayOf(5))
        val controller = open()
        controller.search("Papierboote", "")
        assertEquals(listOf(Triple("Papierboote", "", 222_000uL)), searches)
        assertEquals(AssignSearch.Answer(matches), controller.now.search)
        // One front for a release, and none is no reason to stop.
        assertEquals(listOf("g1", "g2"), asked)
        assertEquals(setOf("g1"), controller.now.covers.keys)
        controller.search("Papierboote", "Lina")
        assertEquals(listOf("g1", "g2", "g2"), asked)
        controller.search(" ", "Lina")
        assertEquals(2, searches.size)
    }

    @Test
    fun aFileWithoutALengthIsSearchedWithoutOne() {
        song = unnamed().copy(durationMs = 0uL)
        open().search("Papierboote", "")
        assertNull(searches.single().third)
    }

    @Test
    fun anArchiveThatDoesNotAnswerIsNotAskedForTheRest() {
        answer = AssignResult.Answer(listOf(match(group = "g1"), match(group = "g2")))
        fronts["g1"] = FrontResult.TryLater("network: down")
        val controller = open()
        controller.search("a", "")
        assertEquals(listOf("g1"), asked)
        frontThrows = true
        controller.search("a", "")
        assertEquals(listOf("g1", "g1"), asked)
        assertEquals(2, (controller.now.search as AssignSearch.Answer).matches.size)
    }

    @Test
    fun aPictureThatIsNoneAndAMatchWithoutAReleaseLeaveThePlainTile() {
        answer = AssignResult.Answer(listOf(match(album = null), match(), match(group = "")))
        fronts["g1"] = FrontResult.Found(byteArrayOf(0))
        val controller = open()
        controller.search("a", "")
        assertEquals(listOf("g1"), asked)
        assertEquals(emptyMap<String, AssignCover>(), controller.now.covers)
    }

    @Test
    fun noAnswerSaysSoAndTheNextSearchMayHaveOne() {
        answer = AssignResult.TryLater("network: down")
        val controller = open()
        controller.search("a", "")
        assertEquals(AssignSearch.Failed, controller.now.search)
        answer = AssignResult.Answer(emptyList())
        controller.search("a", "")
        assertEquals(AssignSearch.Answer(emptyList()), controller.now.search)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aSearchStillRunningGivesWayToTheNext() {
        val scheduler = TestCoroutineScheduler()
        val controller = open(CoroutineScope(StandardTestDispatcher(scheduler) + job))
        scheduler.runCurrent()
        answer = AssignResult.Answer(listOf(match(title = "first")))
        controller.search("first", "")
        assertEquals(AssignSearch.Running, controller.now.search)
        controller.search("second", "")
        scheduler.runCurrent()
        assertEquals(listOf("second"), searches.map { it.first })
    }

    @Test
    fun theMatchPickedIsWrittenOnceWithItsTicksForTheFileAsItWasShown() {
        answer = AssignResult.Answer(listOf(match()))
        fronts["g1"] = FrontResult.Found(byteArrayOf(5))
        val controller = open()
        controller.search("a", "")
        assertFalse(controller.use())
        controller.pick(match())
        controller.tick(AssignItem.ALBUM, false)
        assertTrue(controller.use())
        assertFalse(controller.use())
        assertFalse(controller.useName("a", "b"))
        val (choice, stamp, picture) = kept.single()
        assertEquals(NewNames("Papierboote", "Lina Falter"), choice.names)
        assertNull(choice.assigned?.tags?.album)
        assertEquals(TestRows.stamp, stamp)
        assertSame(controller.now.covers.getValue("g1").picture, picture)
    }

    @Test
    fun anotherMatchStartsWithItsOwnTicksAndACoverNotTickedIsNotShown() {
        answer = AssignResult.Answer(listOf(match()))
        fronts["g1"] = FrontResult.Found(byteArrayOf(5))
        val controller = open()
        controller.search("a", "")
        controller.pick(match())
        controller.tick(AssignItem.TITLE, false)
        controller.unpick()
        assertNull(controller.now.picked)
        controller.pick(match())
        assertTrue(controller.now.changes.first().ticked)
        controller.tick(AssignItem.COVER, false)
        assertTrue(controller.use())
        assertNull(kept.single().first.cover)
        assertNull(kept.single().third)
    }

    @Test
    fun onlyTheNameIsWrittenAsTyped() {
        val controller = open()
        assertFalse(controller.useName("a", ""))
        assertTrue(controller.useName("a", "b"))
        val (choice, _, picture) = kept.single()
        assertEquals(NewNames("a", "b"), choice.names)
        assertNull(choice.assigned?.identity)
        assertNull(picture)
    }

    @Test
    fun theRealPageReadsTheIndexAndIsKeptUntilItIsLeft() {
        val app = RuntimeEnvironment.getApplication()
        SongIndex(QueueDatabase.shared(app)).put(TestRows.complete(1))
        assertEquals("Title 1", assignSources(app, TestRows.uri(1)).song(TestRows.uri(1))?.title)
        val views = AssignViewModel(app)
        val first = views.controller(TestRows.uri(1))
        assertSame(first, views.controller(TestRows.uri(1)))
        assertNotSame(first, views.controller(TestRows.uri(2)))
        views.leave()
        val again = views.controller(TestRows.uri(1))
        assertNotSame(first, again)
        views.leave()
    }
}
