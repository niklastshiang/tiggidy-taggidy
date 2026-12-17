package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A notifier that remembers what it was asked and can be told it cannot show anything. */
class FakeNotifier : SuggestionNotifier {
    var up = false
    var canShow = true
    var announceRefuses = false
    val announced = mutableListOf<Int>()
    val updates = mutableListOf<Int>()
    var cancels = 0

    override fun isUp() = up

    override fun canShow() = canShow

    override fun announce(songs: Int): Boolean {
        if (!canShow || announceRefuses) return false
        announced += songs
        up = true
        return true
    }

    override fun update(songs: Int) {
        if (up) updates += songs
    }

    override fun cancel() {
        up = false
        cancels++
    }
}

/** The notice's memory in the process only. */
class MemoryOnly : NoticeMemory {
    override var lastAnnounced = 0L
    override var known: Set<String> = emptySet()
    var stores = 0
    var fails = false

    override fun store(lastAnnounced: Long, known: Set<String>): Boolean {
        stores++
        if (fails) return false
        this.lastAnnounced = lastAnnounced
        this.known = known
        return true
    }
}

/**
 * When the owner is told about suggestions (SPEC-suggestions 16, "As built", app-shell-77): the
 * logic of the notice with a clock that is passed in, a notifier that records and a memory in the
 * process; the real stores and the real notification are in the other tests of this task.
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionNoticeTest {
    private val day = 24L * 60 * 60 * 1000
    private val memory = MemoryOnly()
    private val notifier = FakeNotifier()
    private var clock = 1_000_000_000_000L
    private var mode = WriteMode.MANUAL
    private var open = false
    private var rows = listOf<WaitingKind>()
    private var live: Set<Uri> = (1..50).map { TestRows.uri(it) }.toSet()

    /** What the notice asks to know whether nothing is being written; true is "nothing is". */
    private var calm: () -> Boolean = { true }

    private fun notice() =
        SuggestionNotice(
            memory,
            { rows },
            { mode },
            { open },
            { live },
            notifier,
            { clock },
            { calm() },
        )

    private fun row(
        id: Int,
        item: SuggestionItem = SuggestionItem.ALBUM,
        stamp: FileStamp = TestRows.stamp,
    ) = WaitingKind(TestRows.uri(id), stamp, item, SuggestionKind.FILLS)

    @Test
    fun newSuggestionsAreAnnouncedWithTheNumberOfSongsNotOfSuggestions() {
        rows = listOf(row(1), row(1, SuggestionItem.YEAR), row(2))
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(2), notifier.announced)
        assertEquals(clock, memory.lastAnnounced)
    }

    @Test
    fun nothingNewIsNothingToSay() {
        rows = listOf(row(1))
        notice().runEnded()
        clock += 3 * day
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(listOf(1), notifier.announced)
    }

    @Test
    fun atMostOneInTwentyFourHours() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = listOf(row(1), row(2))
        clock += day - 1
        assertEquals(NoticeOutcome.WAITS_FOR_THE_DAY, notice().runEnded())
        assertEquals(listOf(1), notifier.announced)
    }

    @Test
    fun suggestionsOfTheDayComeAtTheNextRunAfterItHasPassedIfTheyStillWait() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = listOf(row(1), row(2), row(3))
        clock += day / 2
        notice().runEnded()
        // Another run, still inside the day: nothing; the two are still new.
        clock += day / 4
        assertEquals(NoticeOutcome.WAITS_FOR_THE_DAY, notice().runEnded())
        clock += day / 4
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(1, 3), notifier.announced)
    }

    @Test
    fun suggestionsOfTheDayThatWereDealtWithMeanwhileAreNotAnnounced() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = listOf(row(1), row(2))
        clock += day / 2
        notice().runEnded()
        // The new one was accepted: only the old one is left, which was announced already.
        rows = listOf(row(1))
        clock += day
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(listOf(1), notifier.announced)
    }

    @Test
    fun aRunThatEndsWhileTheAppIsOpenAnnouncesNothingAndNeitherDoesALaterOne() {
        rows = listOf(row(1), row(2))
        open = true
        assertEquals(NoticeOutcome.SEEN, notice().runEnded())
        open = false
        clock += 3 * day
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(emptyList<Int>(), notifier.announced)
        assertEquals(0L, memory.lastAnnounced)
    }

    @Test
    fun whatIsFoundWhileTheAppIsOpenIsSeenButTheNextFindIsNot() {
        rows = listOf(row(1))
        open = true
        notice().runEnded()
        open = false
        rows = listOf(row(1), row(2))
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(2), notifier.announced)
    }

    @Test
    fun theAppOpenedOrClosedCountsEverythingThatWaitsAsSeen() {
        rows = listOf(row(1), row(2))
        notice().seen()
        assertEquals(2, memory.known.size)
        clock += 3 * day
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        // Something arrived while the app was open and the app went to the background.
        rows = rows + row(3)
        notice().seen()
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(emptyList<Int>(), notifier.announced)
    }

    @Test
    fun suggestionsThatOnlyMovedToANewStampAreNotNew() {
        rows = listOf(row(1), row(2))
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        clock += 3 * day
        rows = listOf(row(1, stamp = FileStamp(9, 9, 9)), row(2, stamp = FileStamp(8, 8, 8)))
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
    }

    @Test
    fun suggestionsStoredAgainWithAnotherValueOfTheSameItemAreNotNew() {
        // The key is the song and the item (Claude's choice, "As built"): a row put again, or
        // replaced by a newer find for the same item, is not news.
        rows = listOf(row(1))
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        clock += 3 * day
        rows = listOf(row(1))
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
    }

    @Test
    fun suggestionsThatCameBackAfterANoRowRunAreNotNew() {
        // Rows are away while a write is being followed or after an undo, and back afterwards.
        rows = listOf(row(1), row(2))
        notice().runEnded()
        rows = emptyList()
        clock += 3 * day
        assertEquals(NoticeOutcome.NOTHING_WAITS, notice().runEnded())
        rows = listOf(row(1), row(2))
        clock += 3 * day
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(listOf(2), notifier.announced)
    }

    @Test
    fun aNewItemOfASongThatHadSuggestionsIsNew() {
        rows = listOf(row(1))
        notice().runEnded()
        clock += day
        rows = listOf(row(1), row(1, SuggestionItem.YEAR))
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(1, 1), notifier.announced)
    }

    @Test
    fun theNumberStaysTrueWithoutSoundingAgain() {
        rows = listOf(row(1), row(2), row(3))
        notice().runEnded()
        rows = listOf(row(1), row(2))
        notice().runEnded()
        assertEquals(listOf(3), notifier.announced)
        assertEquals(listOf(2), notifier.updates)
        notice().refresh()
        assertEquals(listOf(2, 2), notifier.updates)
    }

    @Test
    fun theNotificationGoesWhenNothingWaitsAnyMore() {
        rows = listOf(row(1))
        notice().runEnded()
        assertTrue(notifier.up)
        rows = emptyList()
        assertEquals(NoticeOutcome.NOTHING_WAITS, notice().runEnded())
        assertFalse(notifier.up)
        rows = listOf(row(1))
        notice().runEnded()
        notifier.up = true
        rows = emptyList()
        notice().refresh()
        assertFalse(notifier.up)
    }

    @Test
    fun refreshNeverAnnounces() {
        rows = listOf(row(1))
        notifier.up = true
        notice().refresh()
        notice().seen()
        assertEquals(listOf(1, 1), notifier.updates)
        assertEquals(emptyList<Int>(), notifier.announced)
        assertEquals(0L, memory.lastAnnounced)
    }

    @Test
    fun theAutomaticModeAnnouncesNothingTakesTheNotificationAwayAndKeepsWhatWaitedQuiet() {
        rows = listOf(row(1))
        notice().runEnded()
        assertTrue(notifier.up)
        mode = WriteMode.AUTOMATIC
        rows = listOf(row(1), row(2))
        assertEquals(NoticeOutcome.AUTOMATIC, notice().runEnded())
        assertFalse(notifier.up)
        // Back to manual, days later: what waited in the automatic mode is not announced.
        mode = WriteMode.MANUAL
        clock += 3 * day
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(listOf(1), notifier.announced)
        // The switch itself also takes the notification away.
        notifier.up = true
        mode = WriteMode.AUTOMATIC
        notice().refresh()
        assertFalse(notifier.up)
    }

    @Test
    fun aNotificationThatCouldNotBeShownDoesNotUseUpTheDay() {
        rows = listOf(row(1))
        notifier.canShow = false
        assertEquals(NoticeOutcome.COULD_NOT_SHOW, notice().runEnded())
        assertEquals(0L, memory.lastAnnounced)
        assertEquals(emptySet<String>(), memory.known)
        clock += 60_000
        notifier.canShow = true
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(1), notifier.announced)
    }

    @Test
    fun theClockSetBackDoesNotSilenceTheNoticeForLong() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = listOf(row(1), row(2))
        // A year back: the last announcement lies in the future.
        clock -= 365 * day
        assertEquals(NoticeOutcome.WAITS_FOR_THE_DAY, notice().runEnded())
        clock += day
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(1, 2), notifier.announced)
    }

    @Test
    fun theClockSetForwardAnnouncesOnceAndThenWaitsAgain() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = listOf(row(1), row(2))
        clock += 30 * day
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        rows = listOf(row(1), row(2), row(3))
        assertEquals(NoticeOutcome.WAITS_FOR_THE_DAY, notice().runEnded())
        assertEquals(listOf(1, 2), notifier.announced)
    }

    @Test
    fun theMemoryOfSongsThatAreGoneIsLetGo() {
        rows = listOf(row(1), row(2), row(3))
        notice().runEnded()
        assertEquals(3, memory.known.size)
        live = setOf(TestRows.uri(1), TestRows.uri(4))
        rows = listOf(row(1), row(4))
        clock += day
        notice().runEnded()
        assertEquals(2, memory.known.size)
        assertEquals(listOf(3, 2), notifier.announced)
    }

    @Test
    fun aMemoryThatCannotBeWrittenAnnouncesNothingAndNeverTwice() {
        memory.fails = true
        rows = listOf(row(1))
        assertEquals(NoticeOutcome.STORE_FAILED, notice().runEnded())
        clock += 60_000
        assertEquals(NoticeOutcome.STORE_FAILED, notice().runEnded())
        assertEquals(emptyList<Int>(), notifier.announced)
        memory.fails = false
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        assertEquals(listOf(1), notifier.announced)
    }

    @Test
    fun aPostThatIsRefusedAfterTheMemoryWasWrittenGivesTheDayAndTheNewsBack() {
        rows = listOf(row(1))
        notifier.announceRefuses = true
        assertEquals(NoticeOutcome.COULD_NOT_SHOW, notice().runEnded())
        assertEquals(0L, memory.lastAnnounced)
        assertEquals(emptySet<String>(), memory.known)
        notifier.announceRefuses = false
        clock += 60_000
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
    }

    @Test
    fun whenNothingCanBeShownTheMemoryIsNotWrittenAtAll() {
        rows = listOf(row(1))
        notifier.canShow = false
        notice().runEnded()
        assertEquals(0, memory.stores)
    }

    @Test
    fun anEmptyReadWhileAWriteIsBeingFollowedLeavesTheNotificationForTheNextRefresh() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = emptyList()
        calm = { false }
        assertEquals(NoticeOutcome.UNSETTLED, notice().runEnded())
        notice().refresh()
        notice().seen()
        assertTrue(notifier.up)
        assertEquals(0, notifier.cancels)
        calm = { true }
        assertEquals(NoticeOutcome.NOTHING_WAITS, notice().runEnded())
        assertFalse(notifier.up)
    }

    @Test
    fun aWriteThatBeginsDuringTheReadMakesTheEmptyReadUncertainToo() {
        rows = listOf(row(1))
        notice().runEnded()
        rows = emptyList()
        // Calm before the read, busy after it.
        val answers = ArrayDeque(listOf(true, false))
        calm = { answers.removeFirst() }
        assertEquals(NoticeOutcome.UNSETTLED, notice().runEnded())
        assertTrue(notifier.up)
    }

    @Test
    fun aNumberThatIsNotEmptyIsTrustedEvenWhileAWriteIsGoingOn() {
        rows = listOf(row(1), row(2))
        notice().runEnded()
        rows = listOf(row(1))
        calm = { false }
        notice().refresh()
        assertEquals(listOf(1), notifier.updates)
    }

    @Test
    fun nothingIsPrunedWhenTheIndexIsEmptyOrTheReadIsUncertain() {
        rows = listOf(row(1), row(2))
        notice().runEnded()
        assertEquals(2, memory.known.size)
        live = emptySet()
        rows = listOf(row(1), row(2), row(3))
        clock += day
        notice().runEnded()
        assertEquals(3, memory.known.size)
        live = setOf(TestRows.uri(1))
        calm = { false }
        rows = listOf(row(1), row(4))
        clock += day
        notice().runEnded()
        assertEquals(4, memory.known.size)
    }

    @Test
    fun theSongsOfTheRowsAreNeverPrunedEvenWhenTheIndexListLacksThem() {
        live = setOf(TestRows.uri(9))
        rows = listOf(row(1))
        notice().runEnded()
        assertEquals(1, memory.known.size)
    }

    @Test
    fun theKeysDoNotTellTheUriNorCollideForItems() {
        val keys = SuggestionItem.entries.map { noticeKey(TestRows.uri(1), it) }.toSet()
        assertEquals(SuggestionItem.entries.size, keys.size)
        assertFalse(keys.any { "audio" in it })
        assertTrue(
            noticeKey(TestRows.uri(1), SuggestionItem.NAME) !=
                noticeKey(TestRows.uri(2), SuggestionItem.NAME),
        )
    }
}
