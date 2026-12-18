package ng.tshia.tiggidytaggidy.shell.song

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val row = TestRows.bare(1)
    private val entry = Song(row.uri, "Music/", row.displayName, "audio/mpeg", 180_000L, 1L)

    private fun controller(uri: Uri = row.uri) =
        songController(app, uri, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

    private fun fill() {
        val db = QueueDatabase.shared(app)
        SongIndex(db).put(row)
        SongQueue(db).enqueue("external_primary", listOf(entry), 1L)
    }

    @Test
    fun aSongThatTheIndexDoesNotKnowHasNoState() {
        val controller = controller(TestRows.uri(99))
        controller.show(1080)
        assertNull(controller.state.value)
    }

    @Test
    fun aKnownSongIsBuiltFromTheRealIndexAndQueue() {
        fill()
        val controller = controller()
        controller.show(1080)
        val state = controller.state.value!!
        assertEquals("file1.flac", state.heading)
        assertEquals("Music/file1.flac", state.quality.details.path)
        assertNull(controller.cover.value)
    }

    @Test
    fun retryQueuesTheSongAgainAndSchedulesARun() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fill()
        val controller = controller()
        controller.show(1080)
        controller.retry(1080)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
                .get()
        assertEquals(1, work.size)
        assertTrue(controller.state.value!!.lyrics.line != null)
    }

    @Test
    fun nothingOfASongThatWasLeftOrReplacedGoesOn() {
        val models = SongViewModel(app)
        val views = checkNotNull(models.viewModelScope.coroutineContext[Job])
        for (i in 1..5) {
            val _ = models.controller(TestRows.uri(i))
            models.leave(TestRows.uri(i))
        }
        assertEquals(0, views.children.count { it.isActive })
        val _ = models.controller(TestRows.uri(6))
        val one = views.children.count { it.isActive }
        val _ = models.controller(TestRows.uri(7))
        assertEquals(one, views.children.count { it.isActive })
        models.leave(TestRows.uri(7))
        assertEquals(0, views.children.count { it.isActive })
    }

    @Test
    fun theViewModelKeepsTheControllerOfTheOpenSongOnly() {
        val models = SongViewModel(app)
        val first = models.controller(row.uri)
        assertSame(first, models.controller(row.uri))
        val other = models.controller(TestRows.uri(2))
        assertNotSame(first, other)
        assertNotNull(other)
    }
}
