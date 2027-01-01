package ng.tshia.tiggidytaggidy.shell.studio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.EndedSong
import ng.tshia.tiggidytaggidy.pipeline.Outcome
import ng.tshia.tiggidytaggidy.pipeline.SongInHand
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** When the view behind the status card is read, and what stays when nothing is read. */
@RunWith(RobolectricTestRunner::class)
class StudioControllerTest {
    private var hand: SongInHand? = null
    private var ended = listOf<EndedSong>()
    private var broken = false
    private var recentReads = 0
    private var now = 0L
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private val controller =
        StudioController(
            scope,
            Dispatchers.Unconfined,
            StudioReader(
                StudioSources(
                    atWork = {
                        if (broken) error("the database is locked")
                        hand
                    },
                    ended = { ended },
                    service = { null },
                    row = { null },
                    queue = { emptyList() },
                    queued = { 0 },
                    toTime = { emptySequence() },
                    changes = {
                        recentReads++
                        emptyList()
                    },
                    newestChange = { null },
                    suggested = { false },
                    network = { null },
                ),
            ),
            clock = { now },
        )

    @After fun tearDown() = scope.cancel()

    private fun song(id: Int) = Song(TestRows.uri(id), "Music/", "$id.mp3", "", 1, 1)

    private fun shown() = controller.state.value?.work?.current?.song?.title

    @Test
    fun nothingIsReadBeforeTheViewAsks() {
        assertNull(controller.state.value)
        assertEquals(0, recentReads)
        controller.follow()
        assertNotNull(controller.state.value)
    }

    @Test
    fun theSongInHandIsReadEachTimeAndTheLastOnesOnlyWhenASongEndedOrAfterAWhile() {
        hand = SongInHand(song(1), 0)
        controller.follow()
        hand = SongInHand(song(2), 0)
        now += 1_000
        controller.follow()
        assertEquals("2.mp3", shown())
        assertEquals(1, recentReads)
        ended = listOf(EndedSong(song(1), 0, 1, Outcome.UNCHANGED))
        controller.follow()
        assertEquals(2, recentReads)
        now += RECENT_EVERY_MS
        controller.follow()
        assertEquals(3, recentReads)
    }

    @Test
    fun theGapBetweenTwoSongsKeepsTheLastOneForFiveSeconds() {
        hand = SongInHand(song(1), 0)
        controller.follow()
        hand = null
        for (second in 1..5) {
            controller.follow()
            assertEquals("after reading $second", "1.mp3", shown())
            now += 1_000
        }
        controller.follow()
        assertNull(shown())
        // The next song after a gap gets a gap of its own.
        hand = SongInHand(song(2), 0)
        controller.follow()
        hand = null
        controller.follow()
        assertEquals("2.mp3", shown())
    }

    @Test
    fun aReadingThatFailsKeepsWhatIsShownAndTheNextOneWorks() {
        hand = SongInHand(song(1), 0)
        controller.follow()
        broken = true
        controller.follow()
        assertEquals("1.mp3", shown())
        broken = false
        hand = SongInHand(song(2), 0)
        controller.follow()
        assertEquals("2.mp3", shown())
    }

    @Test
    fun openingForgetsWhatAnEarlierOpeningRead() {
        hand = SongInHand(song(1), 0)
        controller.follow()
        broken = true
        controller.open()
        assertNull("no old song that is replaced at once", controller.state.value)
        broken = false
        hand = null
        controller.open()
        assertNotNull("opening reads at once", controller.state.value)
        assertNull(shown())
    }

    @Test
    fun theRealSourcesReadAnEmptyAppWithoutAFault() {
        val reader = StudioReader(realStudioSources(RuntimeEnvironment.getApplication()))
        assertEquals(StudioWork(), reader.work())
        val recent = reader.recent()
        assertEquals(emptyList<StudioEnded>(), recent.songs)
        assertNull(recent.network)
    }
}
