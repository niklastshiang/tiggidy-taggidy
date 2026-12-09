package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The names the owner kept (SPEC-names 8). */
@RunWith(RobolectricTestRunner::class)
class NamesKeptTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "names-kept-test-${System.nanoTime()}.db"
    private var db = QueueDatabase(context, name)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val other = Uri.parse("content://media/external/audio/media/2")

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun aNameIsKeptForItsSongWhileItStaysTheSame() {
        val kept = NamesKept(db)
        assertFalse(kept.isKept(uri, "Band", "Song"))
        kept.keep(uri, "Band", "Song")
        assertTrue(kept.isKept(uri, "Band", "Song"))
        assertFalse(kept.isKept(other, "Band", "Song"))
        // Another title or artist is another question.
        assertFalse(kept.isKept(uri, "Band!", "Song"))
        assertFalse(kept.isKept(uri, "Band", "Songs"))
    }

    @Test
    fun aNameKeptLaterTakesThePlaceOfTheOneBefore() {
        val kept = NamesKept(db)
        kept.keep(uri, "Band", "Song")
        kept.keep(uri, "Bands", "Song")
        assertTrue(kept.isKept(uri, "Bands", "Song"))
        assertFalse(kept.isKept(uri, "Band", "Song"))
    }

    @Test
    fun aKeptNameIsStillKeptAfterARestart() {
        NamesKept(db).keep(uri, "Band", "Song")
        db.close()
        db = QueueDatabase(context, name)
        assertTrue(NamesKept(db).isKept(uri, "Band", "Song"))
    }
}
