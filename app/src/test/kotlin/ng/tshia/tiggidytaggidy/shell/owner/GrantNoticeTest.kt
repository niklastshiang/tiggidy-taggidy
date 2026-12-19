package ng.tshia.tiggidytaggidy.shell.owner

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.GrantStore
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class FakeGrantNotifier : GrantNotifier {
    var canShow = true
    var refuses = false
    val announced = mutableListOf<Int>()
    var cancels = 0

    override fun canShow() = canShow

    override fun announce(songs: Int): Boolean {
        if (refuses) return false
        announced += songs
        return true
    }

    override fun cancel() {
        cancels++
    }
}

private class GrantMemoryOnly : GrantNoticeMemory {
    override var lastAnnounced = 0L
    override var count = 0
    var fails = false

    override fun store(lastAnnounced: Long, count: Int): Boolean {
        if (fails) return false
        this.lastAnnounced = lastAnnounced
        this.count = count
        return true
    }
}

/**
 * The notification "n songs wait for you to open the app" (SPEC-write-grants 7, app-shell-91): who
 * may post it (only the end of a run), when (app not visible, the number grew, 24 hours of its own
 * passed), who only takes it away (the pass, the app opening), and that the app's own pass can
 * never raise the notification it then cancels (CLAUDE.md, "Triggers").
 */
@RunWith(RobolectricTestRunner::class)
class GrantNoticeTest {
    private val memory = GrantMemoryOnly()
    private val notifier = FakeGrantNotifier()
    private var waiting = 3
    private var open = false
    private var clock = 10 * GRANT_NOTICE_INTERVAL_MS
    private val notice = GrantNotice(memory, { waiting }, { open }, notifier, { clock })

    @Test
    fun theEndOfARunWithSongsWaitingAndTheAppClosedPostsOnceWithTheCount() {
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
        assertEquals(listOf(3), notifier.announced)
        assertEquals(clock, memory.lastAnnounced)
        assertEquals(3, memory.count)
    }

    @Test
    fun nothingIsPostedWhileTheAppIsVisibleAndWhatIsUpGoes() {
        open = true
        assertEquals(GrantNoticeOutcome.APP_OPEN, notice.runEnded())
        assertEquals(emptyList<Int>(), notifier.announced)
        assertEquals(1, notifier.cancels)
        assertEquals(0L, memory.lastAnnounced)
    }

    @Test
    fun nothingWaitingPostsNothingTakesItAwayAndForgetsTheNumber() {
        notice.runEnded()
        waiting = 0
        clock += 1
        assertEquals(GrantNoticeOutcome.NOTHING_WAITS, notice.runEnded())
        assertEquals(1, notifier.cancels)
        assertEquals(0, memory.count)
    }

    @Test
    fun withinTwentyFourHoursNothingMoreIsPostedEvenWhenTheNumberGrew() {
        notice.runEnded()
        waiting = 9
        clock += GRANT_NOTICE_INTERVAL_MS - 1
        assertEquals(GrantNoticeOutcome.WAITS_FOR_THE_DAY, notice.runEnded())
        assertEquals(listOf(3), notifier.announced)
    }

    @Test
    fun afterTheDayItIsPostedAgainOnlyWhenTheNumberGrew() {
        notice.runEnded()
        clock += GRANT_NOTICE_INTERVAL_MS
        assertEquals(GrantNoticeOutcome.NOT_GROWN, notice.runEnded())
        waiting = 4
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
        assertEquals(listOf(3, 4), notifier.announced)
    }

    @Test
    fun aNumberThatFellAndGrewAgainCountsAsGrownFromTheLowerOne() {
        notice.runEnded()
        waiting = 1
        notice.refresh()
        assertEquals(1, memory.count)
        waiting = 2
        clock += GRANT_NOTICE_INTERVAL_MS
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
        assertEquals(listOf(3, 2), notifier.announced)
    }

    @Test
    fun withoutPermissionOrChannelNothingIsPostedAndTheDayIsNotUsed() {
        notifier.canShow = false
        assertEquals(GrantNoticeOutcome.COULD_NOT_SHOW, notice.runEnded())
        assertEquals(0L, memory.lastAnnounced)
        notifier.canShow = true
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
    }

    @Test
    fun theMemoryIsWrittenBeforeThePostAndGivenBackWhenThePostIsRefused() {
        memory.fails = true
        assertEquals(GrantNoticeOutcome.STORE_FAILED, notice.runEnded())
        assertEquals(emptyList<Int>(), notifier.announced)
        memory.fails = false
        notifier.refuses = true
        assertEquals(GrantNoticeOutcome.COULD_NOT_SHOW, notice.runEnded())
        assertEquals(0L, memory.lastAnnounced)
        assertEquals(0, memory.count)
    }

    @Test
    fun aClockSetBackCountsTheDayFromNow() {
        // A post stores its number (more than 0); a settled batch would lift the day anyway.
        memory.lastAnnounced = clock + 5 * GRANT_NOTICE_INTERVAL_MS
        memory.count = 2
        waiting = 3
        assertEquals(GrantNoticeOutcome.WAITS_FOR_THE_DAY, notice.runEnded())
        clock += GRANT_NOTICE_INTERVAL_MS
        waiting = 5
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
    }

    @Test
    fun refreshNeverPostsWhateverTheNumberIs() {
        waiting = 50
        notice.refresh()
        assertEquals(emptyList<Int>(), notifier.announced)
        assertEquals(0, notifier.cancels)
        open = true
        notice.refresh()
        assertEquals(1, notifier.cancels)
        assertEquals(emptyList<Int>(), notifier.announced)
    }

    @Test
    fun theAppsOwnPassTakesTheGrantsAndCancelsWithoutRaisingTheNoticeItCancels() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val name = "grant-notice-${System.nanoTime()}.db"
        val db = QueueDatabase(context, name)
        try {
            val queue = SongQueue(db)
            val song =
                ng.tshia.tiggidytaggidy.library.Song(
                    android.net.Uri.parse("content://media/external/audio/media/1"),
                    "M/",
                    "a.mp3",
                    "audio/mpeg",
                    1,
                    1,
                )
            queue.enqueue("external_primary", listOf(song), 1)
            queue.markWaiting(song)
            // The notice was posted for the waiting song; the pass takes its grant.
            val count = AtomicInteger(1)
            val real = GrantNotice(memory, { count.get() }, { true }, notifier, { clock })
            val store = GrantStore().apply { grantAfterLooks = 0 }
            val pass =
                GrantPass(
                    songs = { listOf(song.uri) },
                    taker = GrantTaker(store, { true }) {},
                    queue = queue,
                    startRun = {},
                    done = {
                        count.set(queue.waitingUris().size)
                        real.refresh()
                    },
                )
            assertEquals(1, pass.run())
            // The pass changed the count (the song left the waiting state) and cancelled; it
            // posted nothing and an app that is visible is not told anything either.
            assertEquals(emptyList<Int>(), notifier.announced)
            assertTrue(notifier.cancels >= 1)
            assertFalse(queue.waitingUris().isNotEmpty())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun theDayBeginsAnewWhenEverythingThatWasAnnouncedWasSettled() {
        // 09:00: three songs wait, the notice is posted.
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
        // 09:05: the owner opens the app, the pass grants all, the count falls to 0.
        clock += 5 * 60 * 1000L
        open = true
        waiting = 0
        notice.refresh()
        open = false
        // 14:00: a new download waits with the app closed.
        clock += 5 * 60 * 60 * 1000L
        waiting = 1
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
        assertEquals(listOf(3, 1), notifier.announced)
        assertEquals(1, memory.count)
    }

    @Test
    fun theDayBeginsAnewAlsoWhenOnlyTheEndOfARunSawTheSettling() {
        notice.runEnded()
        clock += 60 * 1000L
        waiting = 0
        assertEquals(GrantNoticeOutcome.NOTHING_WAITS, notice.runEnded())
        clock += 60 * 60 * 1000L
        waiting = 2
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.runEnded())
        assertEquals(listOf(3, 2), notifier.announced)
    }

    @Test
    fun whileSongsOfTheAnnouncedBatchStillWaitTheDayHolds() {
        notice.runEnded()
        // Two of the three were granted; the third still waits.
        waiting = 2
        notice.refresh()
        assertEquals(2, memory.count)
        clock += 5 * 60 * 60 * 1000L
        // Nothing new: not grown.
        assertEquals(GrantNoticeOutcome.NOT_GROWN, notice.runEnded())
        // A new song: grown, but the 24 hours are not over and the batch is not settled.
        waiting = 3
        assertEquals(GrantNoticeOutcome.WAITS_FOR_THE_DAY, notice.runEnded())
        assertEquals(listOf(3), notifier.announced)
    }

    @Test
    fun aRefreshOrAPassAloneNeverPostsEvenWhenTheDayIsFree() {
        notice.runEnded()
        waiting = 0
        notice.refresh()
        assertEquals(0, memory.count)
        // The day is free now; the app's own refresh, with songs waiting or not, posts nothing.
        waiting = 4
        notice.refresh()
        open = true
        notice.refresh()
        assertEquals(listOf(3), notifier.announced)
    }

    @Test
    fun aCountThatGoesOneZeroOneZeroWhileTheAppIsOpenPostsNothing() {
        notice.runEnded()
        open = true
        repeat(3) {
            waiting = 1
            assertEquals(GrantNoticeOutcome.APP_OPEN, notice.runEnded())
            notice.refresh()
            waiting = 0
            notice.refresh()
        }
        assertEquals(listOf(3), notifier.announced)
        // The owner leaves with nothing waiting: nothing is posted either.
        open = false
        assertEquals(GrantNoticeOutcome.NOTHING_WAITS, notice.appLeft())
        assertEquals(listOf(3), notifier.announced)
    }

    @Test
    fun aSettledBatchThenASongTheSystemRefusesPostsOnceAtLeavingAndThenTheDayHolds() {
        notice.runEnded()
        waiting = 0
        notice.refresh()
        waiting = 1
        assertEquals(GrantNoticeOutcome.ANNOUNCED, notice.appLeft())
        // The same song, again and again: grown is false, and nothing more is posted.
        repeat(3) { assertEquals(GrantNoticeOutcome.NOT_GROWN, notice.appLeft()) }
        assertEquals(listOf(3, 1), notifier.announced)
    }
}
