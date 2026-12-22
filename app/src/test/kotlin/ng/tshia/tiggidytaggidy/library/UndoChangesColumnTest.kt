package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The change record's column of a step (SPEC-changes-shown 1, 10). */
@RunWith(RobolectricTestRunner::class)
class UndoChangesColumnTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-undo-changes").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val steps = UndoSteps(db)

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    @Test
    fun aStepKeepsItsRecordAndAStepWithoutOneHasNone() {
        steps.add(uri, "a", null)
        assertNull(steps.newest(uri)!!.changes)
        steps.add(uri, "b", null, changes = """{"v":1,"items":[]}""")
        assertEquals("""{"v":1,"items":[]}""", steps.newest(uri)!!.changes)
    }

    @Test
    fun aStepOfTheListOfAllStepsIsReadWithoutItsRecordSoThatASweepStaysSmall() {
        steps.add(uri, "a", null, changes = """{"v":1}""")
        assertNull(steps.all().single().changes)
    }

    @Test
    fun theRecordIsStoredInTheStepsTransactionOrNotAtAll() {
        assertThrows(IllegalStateException::class.java) {
            steps.add(
                uri,
                "a",
                null,
                alongside = { error("the rest of the step failed") },
                changes = "{}",
            )
        }
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(0L, steps.changesBytes())
    }

    @Test
    fun theRecordIsCountedInTheRoomTheUndoDataTakesAndFreedWithIt() {
        val store = UndoStore(parts, steps)
        assertEquals(0L, store.bytes())
        steps.add(uri, "a", null, changes = "x".repeat(300))
        // Counted in bytes, not characters: a title with an umlaut takes two.
        steps.add(Uri.parse("content://media/external/audio/media/2"), "b", null, changes = "ä")
        assertEquals(302L, steps.changesBytes())
        assertEquals(302L, store.bytes())
        store.clear()
        assertEquals(0L, store.bytes())
    }
}
