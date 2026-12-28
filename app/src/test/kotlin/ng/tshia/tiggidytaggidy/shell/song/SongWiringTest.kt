package ng.tshia.tiggidytaggidy.shell.song

import android.app.Application
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.ControllerScopeRule
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.owner.Assigned
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.NotWritten
import ng.tshia.tiggidytaggidy.shell.owner.NotWrittenWhy
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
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
    @get:Rule(order = 1) val controllers = ControllerScopeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val row = TestRows.bare(1)
    private val entry = Song(row.uri, "Music/", row.displayName, "audio/mpeg", 180_000L, 1L)

    private fun controller(
        uri: Uri = row.uri,
        files: MediaFiles = MediaStoreFiles(app),
        pluggedIn: Boolean = true,
    ) =
        songController(
            app,
            uri,
            controllers.scope,
            Dispatchers.Unconfined,
            files,
            pluggedIn = { pluggedIn },
        )

    /** The media store with the file as the index has it: the stamp, and bytes to open. */
    private fun storeHolding(stamp: FileStamp, writes: MutableList<String>) =
        object : MediaFiles {
            override fun stamp(uri: Uri): FileStamp? = stamp

            override fun canSee() = true

            override fun openRead(uri: Uri): ParcelFileDescriptor {
                val file = File(app.cacheDir, "wired.mp3").apply { writeBytes(byteArrayOf(1)) }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            override fun requestWriteAccess(uris: List<Uri>) {
                writes += "request"
            }

            override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

            override fun openWrite(uri: Uri): ParcelFileDescriptor? {
                writes += "open for writing"
                return null
            }

            override fun findLrc(placement: LrcPlacement): LrcFile? = null

            override fun createLrc(placement: LrcPlacement, text: String): Uri? = null

            override fun updateLrc(uri: Uri, text: String) = Unit

            override fun readLrc(uri: Uri): String? = null
        }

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
    fun startOverQueuesTheSongAgainAndSchedulesARun() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fill()
        val controller = controller(files = storeHolding(row.stamp, mutableListOf()))
        controller.show(1080)
        controller.startOver(1080)
        assertEquals(StartedOver.Done(), controller.startOverNote.value)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
                .get()
        assertEquals(1, work.size)
        assertTrue(controller.state.value!!.lyrics.line != null)
    }

    @Test
    fun aSongThatArrivesDeclinedGetsTheCardAndTheTapPutsItBackToWork() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        // SPEC-standings 13 (work left): the song was done by the owner's no; its card is there
        // from
        // the first build, and the tap leaves it queued with its no gone, writing nothing.
        fill()
        val db = QueueDatabase.shared(app)
        val queue = SongQueue(db)
        queue.markDone(entry)
        Declined(db).decline(row.uri, SuggestionItem.YEAR, null, "")
        val writes = mutableListOf<String>()
        val controller = controller(files = storeHolding(row.stamp, writes))
        controller.show(1080)
        val state = controller.state.value!!
        assertEquals(listOf(DeclinedItem(SuggestionItem.YEAR, "")), state.declined)
        assertEquals(QueueState.DONE, queue.state(entry))
        controller.suggestAfterAll(state.declined.single(), 1080)
        assertEquals(WayBack.Done(SuggestionItem.YEAR), controller.wayBackNote.value)
        assertEquals(QueueState.QUEUED, queue.state(entry))
        assertTrue(entry.uri in queue.queuedUris())
        assertEquals(emptyList<DeclinedNo>(), Declined(db).of(row.uri))
        assertEquals(emptyList<DeclinedItem>(), controller.state.value!!.declined)
        // The tap itself writes no file and asks for no write access (SPEC-standings 14); one
        // follow-up run is asked for, as Start over does.
        assertEquals(emptyList<String>(), writes)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
                .get()
        assertEquals(1, work.size)
    }

    @Test
    fun theTapOnAFileThatChangedMeanwhileChangesNothing() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fill()
        val db = QueueDatabase.shared(app)
        val queue = SongQueue(db)
        queue.markDone(entry)
        Declined(db).decline(row.uri, SuggestionItem.YEAR, null, "")
        val controller = controller(files = storeHolding(row.stamp.copy(size = 7), mutableListOf()))
        controller.show(1080)
        controller.suggestAfterAll(controller.state.value!!.declined.single(), 1080)
        assertEquals(WayBack.Changed, controller.wayBackNote.value)
        assertEquals(QueueState.DONE, queue.state(entry))
        assertEquals(1, Declined(db).of(row.uri).size)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
                .get()
        assertEquals("no run is asked for", 0, work.size)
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

    /** What became of [choice], once the write that outlives the view has ended. */
    private fun kept(choice: OwnersChoice, shownFor: FileStamp): OwnersNote? = runBlocking {
        keepOwnersChoice(app, row.uri, choice, null, shownFor)
        checkNotNull(OwnersWrites.scope.coroutineContext[Job]).children.forEach { it.join() }
        OwnersWrites.last.value.also { OwnersWrites.takenBack(row.uri) }
    }

    @Test
    fun whatTheOwnerChoseForAnotherStateOfTheFileIsNotWrittenAndSaid() {
        fill()
        val choice = OwnersChoice(names = NewNames("Song", "Band"), assigned = Assigned(null))
        val note = checkNotNull(kept(choice, row.stamp.copy(size = 7)))
        assertEquals(
            listOf(NotWritten(listOf(ChangedPart.NAME), NotWrittenWhy.CHANGED)),
            note.result.not,
        )
        assertEquals(emptyList<ChangedPart>(), note.result.written)
        // The queue does not know the song any more: there is nothing to write or to say.
        SongQueue(QueueDatabase.shared(app)).remove(entry)
        assertNull(kept(choice, row.stamp))
    }
}
