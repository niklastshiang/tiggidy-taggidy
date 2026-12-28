package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.Cursor
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The `run_journal` table and its store (SPEC-status 9 to 11, library-33). */
@RunWith(RobolectricTestRunner::class)
class RunJournalTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "journal-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val journal = RunJournal(db)
    private val dir = Files.createTempDirectory("tiggidy-journal").toFile()

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
        dir.deleteRecursively()
    }

    private fun row(n: Int) =
        JournalRow(
            kind = JournalKind.JOB,
            started = n * 1000L,
            ended = n * 1000L + 500,
            manual = false,
            outcome = "HandedOver",
            stop = "EMPTY",
            done = n,
        )

    @Test
    fun aRowComesBackWithEveryFieldNewestFirst() {
        val full =
            JournalRow(
                kind = JournalKind.SERVICE,
                started = 10,
                ended = 20,
                manual = true,
                outcome = "HandedOver",
                stop = "BUDGET",
                done = 3,
                left = JournalCounts(1, 2, 3, 4, 5, 6, 7, 8, 9),
                followUp = JournalFollowUp.CHARGING,
                whyNot = JournalWhyNot.NOTHING_LEFT,
                closed = listOf("LRCLIB", "AcoustID"),
            )
        assertTrue(journal.append(row(1)))
        assertTrue(journal.append(full))
        assertEquals(listOf(full, row(1)), journal.last(5))
        assertEquals(listOf(full), journal.last(1))
    }

    @Test
    fun aCountThatCouldNotBeReadStaysUnknownAndIsNotZero() {
        val unknown = row(1).copy(left = JournalCounts(queued = 0, toAlign = null))
        journal.append(unknown)
        assertEquals(unknown, journal.last(1).single())
        assertEquals(null, journal.last(1).single().left.toAlign)
    }

    @Test
    fun theHundredAndFirstRowRemovesTheOldest() {
        for (n in 1..RunJournal.KEPT) journal.append(row(n))
        assertEquals(RunJournal.KEPT, journal.last(1000).size)
        assertEquals(1, journal.last(1000).last().done)
        journal.append(row(101))
        val kept = journal.last(1000)
        assertEquals(RunJournal.KEPT, kept.size)
        assertEquals(101, kept.first().done)
        assertEquals(2, kept.last().done)
    }

    @Test
    fun aFailingWriteLeavesTheCallerAloneAndAFailingReadThrows() {
        db.writableDatabase.execSQL("DROP TABLE run_journal")
        assertFalse(journal.append(row(1)))
        assertThrows(Exception::class.java) { journal.last(5) }
    }

    @Test
    fun noRowHoldsATitleOrAUri() {
        // The columns say what a row can hold: numbers, enum names and the names of services.
        val columns =
            db.readableDatabase.rawQuery("PRAGMA table_info(run_journal)", null).use { rows ->
                generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.toList()
            }
        assertTrue(columns.none { it in setOf("title", "artist", "uri", "text", "reason", "name") })
        journal.append(
            row(1)
                .copy(
                    kind = JournalKind.SERVICE,
                    whyNot = JournalWhyNot.PLUGGED,
                    followUp = JournalFollowUp.FOLLOW_UP,
                    closed = listOf("LRCLIB"),
                ),
        )
        val texts = mutableListOf<String>()
        db.readableDatabase.rawQuery("SELECT * FROM run_journal", null).use { c ->
            while (c.moveToNext()) {
                for (i in 0 until c.columnCount) {
                    if (c.getType(i) == Cursor.FIELD_TYPE_STRING) texts += c.getString(i)
                }
            }
        }
        assertTrue(texts.isNotEmpty())
        assertTrue(texts.all { it.matches(Regex("[A-Za-z_,]*")) })
    }

    @Test
    fun deletingTheUndoDataLeavesTheJournal() {
        journal.append(row(1))
        journal.append(row(2))
        val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
        UndoStore(parts, UndoSteps(db)).clear()
        assertEquals(listOf(row(2), row(1)), journal.last(5))
    }
}
