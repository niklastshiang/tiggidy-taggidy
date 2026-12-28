package ng.tshia.tiggidytaggidy.shell.log

import android.net.Uri
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.list.GroupLabel
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.CardSide
import ng.tshia.tiggidytaggidy.shell.song.textItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the log shows, from real undo steps (SPEC-settings-tiles 15 to 17). */
@RunWith(RobolectricTestRunner::class)
class LogStateTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val clock = clockAt("2026-12-28T12:00", berlin)
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private var now = 0L
    private val undo = UndoSteps(db) { now }

    @After fun close() = db.close()

    private fun clockAt(time: String, zone: ZoneId) =
        Clock.fixed(LocalDateTime.parse(time).atZone(zone).toInstant(), zone)

    private fun add(id: Int, time: String, changes: String? = null): Long {
        now = LocalDateTime.parse(time).atZone(berlin).toInstant().toEpochMilli()
        return undo.add(TestRows.uri(id), "p$now", null, changes = changes)
    }

    private fun read(
        songs: List<IndexedSong> = emptyList(),
        names: Map<Uri, String> = emptyMap(),
        limit: Int = LOG_LIMIT,
        clock: Clock = this.clock,
    ) = readLog(LogSources({ undo.newestFirst(it, ::logStep) }, { songs }, { names }), clock, limit)

    @Test
    fun withoutStepsNothingElseIsRead() {
        val sources = LogSources({ emptyList() }, { error("not asked") }, { error("not asked") })
        assertEquals(LogState(), readLog(sources, clock))
    }

    @Test
    fun theDaysAreThoseOfThePhonesTimeZoneTheNewestFirst() {
        val first = add(1, "2026-12-01T09:00")
        val beforeMidnight = add(1, "2026-12-27T23:59")
        val afterMidnight = add(2, "2026-12-28T00:01")
        val last = add(1, "2026-12-28T08:00")
        val state = read()
        assertEquals(
            listOf(
                GroupLabel.Today to listOf(last, afterMidnight),
                GroupLabel.Yesterday to listOf(beforeMidnight),
                GroupLabel.Day(LocalDate.of(2026, 12, 1)) to listOf(first),
            ),
            state.days.map { day -> day.label to day.entries.map { it.step.id } },
        )
        // The same steps an hour further west: both writes around midnight were yesterday.
        val london = read(clock = clockAt("2026-12-28T12:00", ZoneId.of("Europe/London")))
        assertEquals(
            listOf(afterMidnight, beforeMidnight),
            london.days.single { it.label == GroupLabel.Yesterday }.entries.map { it.step.id },
        )
    }

    @Test
    fun aClockThatWasSetBackGivesEveryDayOnce() {
        add(1, "2026-12-28T08:00")
        add(1, "2026-12-26T08:00")
        add(1, "2026-12-28T09:00")
        val labels = read().days.map { it.label }
        assertEquals(
            listOf(GroupLabel.Today, GroupLabel.Day(LocalDate.of(2026, 12, 26))),
            labels,
        )
    }

    @Test
    fun aSongIsNamedByItsTitleThenItsFileAndOneThatIsGoneByNothing() {
        (1..4).forEach { add(it, "2026-12-28T0$it:00") }
        val state =
            read(
                songs = listOf(TestRows.complete(1), TestRows.bare(2)),
                names = mapOf(TestRows.uri(3) to "just arrived.mp3"),
            )
        val (gone, arrived, bare, whole) = state.days.single().entries
        assertEquals(TestRows.complete(1).title, whole.title)
        assertEquals(TestRows.complete(1).artist, whole.artist)
        assertEquals(TestRows.bare(2).displayName, bare.title)
        assertNull(bare.artist)
        assertEquals("just arrived.mp3", arrived.title)
        assertFalse(arrived.gone)
        assertNull(gone.title)
        assertTrue(gone.gone)
    }

    @Test
    fun aSongLeftOutSinceIsNamedByItsFileAndNotCalledGone() {
        (1..3).forEach { add(it, "2026-12-28T0$it:00") }
        add(3, "2026-12-28T04:00")
        val asked = mutableListOf<Uri>()
        val sources =
            LogSources(
                { undo.newestFirst(it, ::logStep) },
                { listOf(TestRows.complete(1)) },
                { emptyMap() },
                leftOut = { uri ->
                    "book.mp3".takeIf { uri == TestRows.uri(3) }.also { asked += uri }
                },
            )
        val (again, out, gone, there) = readLog(sources, clock).days.single().entries
        assertEquals(
            listOf("book.mp3", "book.mp3", null),
            listOf(again, out, gone).map { it.title },
        )
        assertEquals(listOf(true, true, false), listOf(again, out, gone).map { it.leftOut })
        assertEquals(listOf(false, false, true), listOf(again, out, gone).map { it.gone })
        assertEquals(
            listOf(false, false, false, true),
            listOf(again, out, gone, there).map { it.opens },
        )
        // Asked once each, and not for the song the index has.
        assertEquals(listOf(TestRows.uri(3), TestRows.uri(2)), asked)
    }

    @Test
    fun aStepSaysWhatChangedOrThatItWasNotKept() {
        val record = ChangeRecord(listOf(textItem(ChangeItem.TITLE, "Old", "New"))).toJson()
        add(1, "2026-12-28T01:00", record)
        add(1, "2026-12-28T02:00", null)
        add(1, "2026-12-28T03:00", "{")
        val (broken, none, kept) = read().days.single().entries.map { it.step.body }
        val item = (kept as CardBody.Items).items.single()
        assertEquals(CardSide.Value(ChangeValue.Text("Old")), item.before)
        assertEquals(CardSide.Value(ChangeValue.Text("New")), item.after)
        assertFalse(none is CardBody.Items)
        assertEquals(none, broken)
    }

    @Test
    fun theSmallPicturesOfACoverAreNotKept() {
        val before = ChangeValue.Picture(300, 300, "image/jpeg", "AAAA")
        val after = ChangeValue.Picture(800, 800, "image/jpeg", "BBBB")
        val record = ChangeRecord(listOf(ChangedItem(ChangeItem.COVER, before, after)))
        add(1, "2026-12-28T01:00", record.toJson())
        val body = read().days.single().entries.single().step.body as CardBody.Items
        val item = body.items.single()
        assertEquals(CardSide.Value(before.copy(thumb = null)), item.before)
        assertEquals(CardSide.Value(after.copy(thumb = null)), item.after)
    }

    @Test
    fun onlyTheNewestAreShownAndTheLogSaysThatThereAreMore() {
        val ids = (1..4).map { add(1, "2026-12-28T0$it:00") }
        val exact = read(limit = 4)
        assertFalse(exact.more)
        assertEquals(4, exact.days.single().entries.size)
        val short = read(limit = 3)
        assertTrue(short.more)
        assertEquals(ids.reversed().take(3), short.days.single().entries.map { it.step.id })
    }
}
