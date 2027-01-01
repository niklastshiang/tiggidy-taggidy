package ng.tshia.tiggidytaggidy.pipeline

import android.os.Process
import java.io.File
import ng.tshia.tiggidytaggidy.core.LyricsException
import ng.tshia.tiggidytaggidy.core.Progress
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The long work of the service stands back behind the app (SPEC-quick-open 4). */
@RunWith(RobolectricTestRunner::class)
class BehindTheAppTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val during = mutableListOf<Int>()

    private fun priority() = Process.getThreadPriority(Process.myTid())

    /** A priority of its own, so that "as before" is not mistaken for the default. */
    @Before fun before() = Process.setThreadPriority(OWN)

    @After
    fun after() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
        db.close()
    }

    private val silent =
        object : Progress {
            override fun step(done: UInt, total: UInt) = Unit

            override fun note(text: String) = Unit
        }

    @Test
    fun aSongIsTimedInTheBackgroundAndThePriorityComesBackAfterAFailure() {
        val aligner =
            coreAligner(File("models")) { _, _, _, models, _, _ ->
                during += priority()
                assertEquals("models", models)
                throw LyricsException.NoText()
            }
        assertThrows(LyricsException.NoText::class.java) {
            aligner.align(3, null, "text", silent, CancelHandle())
        }
        assertEquals(listOf(Process.THREAD_PRIORITY_BACKGROUND), during)
        assertEquals(OWN, priority())
    }

    @Test
    fun aGenreIsHeardInTheBackgroundAndThePriorityComesBackWithTheResult() {
        val hearing =
            GenreHearing(
                { emptyList() },
                { true },
                GenreMoodMemory(db),
                { "maest" },
            ) { _, _ ->
                during += priority()
                listOf("Trip Hop")
            }
        assertEquals(listOf("Trip Hop"), hearing.hear(3))
        assertEquals(listOf(Process.THREAD_PRIORITY_BACKGROUND), during)
        assertEquals(OWN, priority())
    }

    private companion object {
        const val OWN = 2
    }
}
