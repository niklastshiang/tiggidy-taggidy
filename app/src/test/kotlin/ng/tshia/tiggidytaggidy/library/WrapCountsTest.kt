package ng.tshia.tiggidytaggidy.library

import android.database.sqlite.SQLiteException
import android.net.Uri
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The count of improvements beside the undo steps (SPEC-wrap-up 3 to 6, the table of rule 5). */
@RunWith(RobolectricTestRunner::class)
class WrapCountsTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val day = LocalDate.of(2027, 3, 14)
    private var today = day
    private val steps =
        UndoSteps(db) {
            today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
    private val counts = WrapCounts(db)
    private val uri = Uri.parse("content://media/external/audio/media/1")

    @After fun tearDown() = db.close()

    private fun changed(item: ChangeItem) = ChangedItem(item, null, ChangeValue.Text("x"))

    private fun record(vararg items: ChangeItem) = ChangeRecord(items.map(::changed)).toJson()

    private fun write(vararg items: ChangeItem) =
        steps.add(uri, null, null, changes = record(*items))

    private fun on(date: LocalDate) = counts.between(date, date.plusDays(1))

    /** As if every step so far had been written by a version without the count. */
    private fun forgetTheCount() {
        val w = db.writableDatabase
        w.execSQL("DROP TABLE wrap_counts")
        w.execSQL("DROP TABLE wrap_share")
        WrapCounts.create(w)
    }

    @Test
    fun aWriteCountsEachKindOnceOnItsDay() {
        write(
            ChangeItem.TITLE,
            ChangeItem.ALBUM,
            ChangeItem.EXPLICIT,
            ChangeItem.GENRE,
            ChangeItem.MOOD,
            ChangeItem.COVER,
        )
        today = day.plusDays(1)
        write(ChangeItem.BPM, ChangeItem.LOUDNESS)
        assertEquals(
            mapOf(WrapKind.TAGS to 1, WrapKind.GENRE_MOOD to 1, WrapKind.COVER to 1),
            on(day),
        )
        assertEquals(mapOf(WrapKind.BPM to 1, WrapKind.LOUDNESS to 1), on(today))
        assertEquals(day, counts.firstDay(day.minusDays(9), day.plusDays(9)))
        assertNull(counts.firstDay(day.plusDays(2), day.plusDays(9)))
        assertEquals(emptyMap<WrapKind, Int>(), counts.between(day.minusDays(9), day))
    }

    @Test
    fun theLrcBesideTheTagsIsOneImprovementWithThem() {
        val both = write(ChangeItem.LYRICS)
        steps.setLrc(both, LrcChange.CREATED, null, changed(ChangeItem.LRC))
        assertEquals(mapOf(WrapKind.LYRICS to 1), on(day))
        val tagsFirst = write(ChangeItem.YEAR)
        steps.setLrc(tagsFirst, LrcChange.CREATED, null, changed(ChangeItem.LRC))
        assertEquals(mapOf(WrapKind.LYRICS to 2, WrapKind.TAGS to 1), on(day))
        steps.deleteUndone(tagsFirst)
        assertEquals(mapOf(WrapKind.LYRICS to 1), on(day))
    }

    @Test
    fun onlyAnUndoThatWentThroughLowersTheCount() {
        val undone = write(ChangeItem.COVER)
        val cleared = write(ChangeItem.COVER)
        today = day.plusDays(40)
        steps.deleteUndone(undone)
        assertEquals(mapOf(WrapKind.COVER to 1), on(day))
        steps.delete(cleared)
        assertEquals(mapOf(WrapKind.COVER to 1), on(day))
        steps.deleteUndone(cleared)
        assertEquals(mapOf(WrapKind.COVER to 1), on(day))
    }

    @Test
    fun whatWasThereBeforeTheCountIsCountedOnceHoweverOftenItIsAskedFor() {
        repeat(5) { write(ChangeItem.BPM) }
        steps.add(uri, null, null, changes = null)
        steps.add(uri, null, null, changes = "{")
        forgetTheCount()
        write(ChangeItem.COVER)
        assertEquals(mapOf(WrapKind.COVER to 1), on(day))
        counts.catchUp(batch = 2)
        counts.catchUp(batch = 2)
        assertEquals(mapOf(WrapKind.COVER to 1, WrapKind.BPM to 5), on(day))
    }

    @Test
    fun aStepUndoneBeforeItsTurnIsNeitherCountedNorTakenOff() {
        val old = write(ChangeItem.BPM)
        write(ChangeItem.BPM)
        forgetTheCount()
        write(ChangeItem.BPM)
        steps.deleteUndone(old)
        assertEquals(mapOf(WrapKind.BPM to 1), on(day))
        counts.catchUp()
        assertEquals(mapOf(WrapKind.BPM to 2), on(day))
    }

    @Test
    fun aStepOfAnOldVersionThatWasCountedIsTakenOffWhenItIsUndone() {
        val old = write(ChangeItem.BPM)
        forgetTheCount()
        counts.catchUp()
        steps.deleteUndone(old)
        assertTrue(on(day).isEmpty())
    }

    @Test
    fun theLastShareOfADayStaysAndAnEmptyListSaysNothing() {
        counts.keepShare(day, 3, 10)
        counts.keepShare(day, 5, 10)
        counts.keepShare(day, 0, 0)
        counts.keepShare(day.plusDays(1), 9, 11)
        assertEquals(
            listOf(WrapShare(day, 5, 10), WrapShare(day.plusDays(1), 9, 11)),
            counts.shares(day, day.plusDays(2)),
        )
        assertEquals(1, counts.shares(day, day.plusDays(1)).size)
    }

    /** From now on the database refuses [what], as if the process ended there. */
    private fun refuse(what: String) =
        db.writableDatabase.execSQL(
            "CREATE TRIGGER refused BEFORE $what BEGIN SELECT RAISE(ABORT, 'refused'); END",
        )

    @Test
    fun aWriteAndItsCountAreOneTransaction() {
        refuse("INSERT ON wrap_counts")
        assertThrows(SQLiteException::class.java) { write(ChangeItem.COVER) }
        db.writableDatabase.execSQL("DROP TRIGGER refused")
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM undo", null).use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun aProcessThatEndsInTheMiddleOfCatchingUpNeitherForgetsNorRepeatsAStep() {
        repeat(5) { write(ChangeItem.BPM) }
        forgetTheCount()
        // The first batch of two is through, the second ends before its note is written.
        refuse("INSERT ON counters WHEN NEW.name = 'wrap_not_counted' AND NEW.value < 3")
        assertThrows(SQLiteException::class.java) { counts.catchUp(batch = 2) }
        assertEquals(mapOf(WrapKind.BPM to 2), on(day))
        db.writableDatabase.execSQL("DROP TRIGGER refused")
        counts.catchUp(batch = 2)
        assertEquals(mapOf(WrapKind.BPM to 5), on(day))
    }
}
