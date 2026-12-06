package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The cover before the app is undo data (SPEC-cover rule 9, SPEC-undo 7 and 12). */
@RunWith(RobolectricTestRunner::class)
class UndoCoverBeforeTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-undo-cover").toFile()
    private val name = "undo-cover-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val steps = UndoSteps(db)
    private val before = BeforeCovers(File(dir, "covers/before"))
    private val store = UndoStore(parts, steps, before)

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
        dir.deleteRecursively()
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    @Test
    fun deleteUndoDataTakesTheCoversBeforeTheAppToo() {
        before.keep(uri(1), byteArrayOf(1, 2))
        store.clear()
        assertNull(before.get(uri(1)))
    }

    @Test
    fun forgettingASongTakesItsCoverBeforeTheApp() {
        before.keep(uri(1), byteArrayOf(1))
        before.keep(uri(2), byteArrayOf(2))
        store.forget(uri(1))
        assertNull(before.get(uri(1)))
        assertArrayEquals(byteArrayOf(2), before.get(uri(2)))
    }

    @Test
    fun theRoomTheUndoDataTakesCountsTheCoversBeforeTheApp() {
        val without = store.bytes()
        before.keep(uri(1), byteArrayOf(1, 2, 3))
        assertEquals(without + 3, store.bytes())
    }

    @Test
    fun aSongWithoutAnUndoStepLeftLosesItsCoverBeforeTheAppAtTheSweep() {
        steps.add(uri(1), null, null)
        before.keep(uri(1), byteArrayOf(1))
        before.keep(uri(2), byteArrayOf(2))
        val songs = mutableMapOf(uri(1) to File(dir, "a").apply { writeBytes(byteArrayOf(0)) })
        songs[uri(2)] = File(dir, "b").apply { writeBytes(byteArrayOf(0)) }
        store.sweep(ContentFiles(songs))
        assertArrayEquals(byteArrayOf(1), before.get(uri(1)))
        assertNull(before.get(uri(2)))
    }
}
