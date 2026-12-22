package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Showing what a write changed starts nothing and writes nothing (SPEC-changes-shown 11, CLAUDE.md
 * "Triggers"): reading the card and the list of a run leaves every table of the queue database as
 * it was, asks for no grant and changes no file's stamp.
 */
@RunWith(RobolectricTestRunner::class)
class ChangesShownTriggerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-shown-trigger").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val files = ContentFiles(mutableMapOf())
    private val steps = UndoSteps(db)
    private val taker =
        UndoTaker(
            files,
            steps,
            UndoParts(File(dir, "undo")) { Long.MAX_VALUE },
            SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
            SafetyRows(db),
            SongQueue(db),
            ActiveWrites(),
            {},
            {},
        )

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun everything(): Map<String, List<List<String?>>> =
        db.readableDatabase
            .rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'",
                null,
            )
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
            .associateWith { table ->
                db.readableDatabase.rawQuery("SELECT * FROM $table ORDER BY 1", null).use { c ->
                    generateSequence { if (c.moveToNext()) c else null }
                        .map { row -> (0 until c.columnCount).map { row.getString(it) } }
                        .toList()
                }
            }

    @Test
    fun buildingTheCardAndTheListOfARunWritesNothingAndAsksForNothing() {
        val id = steps.add(uri, "p", null, run = 1, changes = ChangeRecord(emptyList()).toJson())
        steps.setAfter(id, FileStamp(1, 2, 3))
        steps.add(uri, "q", null, run = 2)
        val before = everything()
        assertTrue(before.getValue("undo").size == 2)
        repeat(3) {
            taker.cardOf(uri)
            taker.songsOfLastRunList { null }
            taker.songsOfRunList(2) { null }
        }
        assertEquals(before, everything())
        assertEquals(emptyList<List<Uri>>(), files.requests)
        assertEquals(emptyList<Uri>(), files.opened)
    }
}
