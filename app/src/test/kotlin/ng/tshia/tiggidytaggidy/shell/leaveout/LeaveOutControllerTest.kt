package ng.tshia.tiggidytaggidy.shell.leaveout

import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The taps on what is left out, and the rows of the page (SPEC-folders, SPEC-leave-out 6 and 13).
 */
@RunWith(RobolectricTestRunner::class)
class LeaveOutControllerTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val app = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(app, null)
    private val leftOut = LeftOut(db)
    private val job = Job()
    private var folders: Map<String, Int>? = mapOf("Music/" to 2, "Music/Books/" to 3)
    private var back = listOf<Song>()
    private var readFails = false
    private var dropFails = false
    private var dropWaits: CompletableDeferred<Unit>? = null
    private val log = mutableListOf<String>()

    private val controller =
        LeaveOutController(
            CoroutineScope(Dispatchers.Unconfined + job),
            Dispatchers.Unconfined,
            LeaveOutSources(
                leftOut,
                folders = { folders },
                readAgain = {
                    if (readFails) throw IOException("no answer")
                    back
                },
                drop = {
                    if (dropFails) throw IOException("the index is busy")
                    dropWaits?.await()
                    log += "drop ${it.lastPathSegment}"
                },
                index = { log += "index ${it.uri.lastPathSegment}" },
                startRun = { log += "run" },
                changed = { log += "changed" },
            ),
        )

    @After
    fun stop() {
        job.cancel()
        db.close()
    }

    private fun song(id: Int, path: String = "Music/Books/") =
        Song(TestRows.uri(id), path, "t$id.mp3", "audio/mpeg", 1, 1)

    private val state: LeaveOutState
        get() = checkNotNull(controller.state.value)

    private fun top(path: String) = state.top.single { it.path == path }

    private fun exceptions() = state.exceptions.map { it.path to it.out }

    @Test
    fun nothingIsShownBeforeTheFirstRead() {
        assertNull(controller.state.value)
        controller.reload()
        assertEquals(
            listOf(TopFolder("Music/", true, 5), TopFolder("Download/", true, 0)),
            state.top,
        )
        assertEquals(emptyList<FolderException>(), state.exceptions)
    }

    @Test
    fun aFolderSwitchedOffIsKeptAndItsSongsLeaveTheIndex() {
        SongQueue(db).enqueue("primary", listOf(song(1), song(2, "Music/")), 1)
        controller.reload()
        controller.setFolders(listOf("Music/Books/"), false)
        assertEquals(listOf("Music/Books/"), leftOut.folders())
        assertEquals(listOf("drop 1", "changed"), log)
        assertEquals(listOf("Music/Books/" to true), exceptions())
        assertFalse(state.failed)
    }

    @Test
    fun theNextTapDoesNotWaitForWhatFollowsFromTheLastOneAndTheOrderStays() {
        SongQueue(db).enqueue("primary", listOf(song(1)), 1)
        back = listOf(song(1))
        val wait = CompletableDeferred<Unit>().also { dropWaits = it }
        controller.reload()
        controller.setFolders(listOf("Music/Books/"), false)
        assertEquals(listOf("Music/Books/" to true), exceptions())
        controller.setFolders(listOf("Music/Books/"), true)
        assertEquals(emptyList<Pair<String, Boolean>>(), exceptions())
        assertEquals(emptyList<String>(), log)
        wait.complete(Unit)
        // The song leaves the index before it comes back, not the other way round.
        assertEquals(listOf("drop 1", "changed", "index 1", "run", "changed"), log)
    }

    @Test
    fun aFolderSwitchedOnBringsItsSongsAndAsksForARun() {
        leftOut.leaveOutFolder("Music/Books/")
        back = listOf(song(1), song(3))
        controller.setFolders(listOf("Music/Books/"), true)
        assertEquals(emptyList<String>(), leftOut.folders())
        assertEquals(listOf("index 1", "index 3", "run", "changed"), log)
    }

    @Test
    fun theSwitchAtTheTopKeepsTheExceptions() {
        leftOut.leaveOutFolder("Music/Books/")
        controller.reload()
        controller.setTop("Music/", false)
        assertEquals(TopFolder("Music/", false, 5), top("Music/"))
        assertEquals(emptyList<Pair<String, Boolean>>(), exceptions())
        controller.setTop("Music/", true)
        assertEquals(TopFolder("Music/", true, 2, exceptions = 1), top("Music/"))
        assertEquals(listOf("Music/Books/" to true), exceptions())
    }

    @Test
    fun oneFolderIsTakenInWhereTheRestIsLeftOut() {
        SongQueue(db).enqueue("primary", listOf(song(1)), 1)
        controller.reload()
        controller.setTop("Music/", false)
        assertEquals(listOf("Music/Books/"), state.toTakeIn.map { it.path })
        back = listOf(song(1))
        controller.setFolders(listOf("Music/Books/"), true)
        assertEquals(TopFolder("Music/", false, 3, exceptions = 1), top("Music/"))
        assertEquals(listOf(FolderException("Music/Books/", false, 3)), state.exceptions)
        assertEquals(listOf("drop 1", "changed", "index 1", "run", "changed"), log)
    }

    @Test
    fun aSongIsBroughtBack() {
        leftOut.leaveOutSong(LeftOutSong(TestRows.uri(1), "Song", null))
        controller.reload()
        assertEquals(listOf("Song"), state.songs.map { it.title })
        controller.bringBack(TestRows.uri(1))
        assertEquals(emptyList<LeftOutSong>(), state.songs)
        assertEquals(listOf("run", "changed"), log)
    }

    @Test
    fun whatFollowsFromAChoiceMayFailAndTheChoiceStays() {
        SongQueue(db).enqueue("primary", listOf(song(1)), 1)
        dropFails = true
        controller.setFolders(listOf("Music/Books/"), false)
        assertEquals(listOf("Music/Books/"), leftOut.folders())
        readFails = true
        controller.setFolders(listOf("Music/Books/"), true)
        assertEquals(emptyList<String>(), leftOut.folders())
        assertEquals(1, SongQueue(db).rereads("primary"))
        assertEquals(listOf("changed", "changed"), log)
        assertFalse(state.failed)
    }

    @Test
    fun aChoiceThatCannotBeKeptSaysSoUntilTheNextTap() {
        controller.reload()
        // Not a folder's path: the store refuses it, as a full disk would.
        controller.setFolders(listOf("Music"), false)
        assertTrue(state.failed)
        assertEquals(emptyList<String>(), log)
        controller.setFolders(listOf("Music/Books/"), false)
        assertFalse(state.failed)
    }

    @Test
    fun foldersThatCannotBeReadLeaveTheLeftOutOnesListed() {
        leftOut.leaveOutFolder("Music/Books/")
        folders = null
        controller.reload()
        assertTrue(state.unreadable)
        assertEquals(listOf(FolderException("Music/Books/", true, null)), state.exceptions)
        assertNull(top("Music/").songs)
        assertEquals(emptyList<FolderChoice>(), state.toLeaveOut + state.toTakeIn)
    }

    @Test
    fun aSongsMenuLeavesItOutOfTheRealQueueAndIndex() = runBlocking {
        val real = QueueDatabase.shared(app)
        val uri: Uri = TestRows.uri(1)
        SongQueue(real).enqueue("primary", listOf(song(1)), 1)
        SongIndex(real).put(TestRows.complete(1))
        leaveSongOut(app, LeftOutSong(uri, "Song", "Band"))
        assertEquals(listOf(uri), LeftOut(real).songs().map { it.uri })
        assertEquals(emptyList<Song>(), SongQueue(real).all())
        assertNull(SongIndex(real).get(uri))
    }
}
