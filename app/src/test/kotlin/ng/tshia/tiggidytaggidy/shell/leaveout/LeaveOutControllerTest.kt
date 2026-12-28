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

/** The taps on what is left out, and the rows of the page (SPEC-leave-out 6, 9 to 11 and 13). */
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

    private fun row(path: String) = state.folders.single { it.path == path }

    @Test
    fun nothingIsShownBeforeTheFirstRead() {
        assertNull(controller.state.value)
        controller.reload()
        assertEquals(listOf("Music", "Music/Books", "Download"), state.folders.map { it.name })
        assertEquals(listOf(5, 3, 0), state.folders.map { it.songs })
    }

    @Test
    fun aFolderSwitchedOffIsKeptAndItsSongsLeaveTheIndex() {
        SongQueue(db).enqueue("primary", listOf(song(1), song(2, "Music/")), 1)
        controller.reload()
        controller.setFolder("Music/Books/", false)
        assertEquals(listOf("Music/Books/"), leftOut.folders())
        assertEquals(listOf("drop 1", "changed"), log)
        assertTrue(row("Music/Books/").out)
        assertFalse(state.failed)
    }

    @Test
    fun theNextTapDoesNotWaitForWhatFollowsFromTheLastOneAndTheOrderStays() {
        SongQueue(db).enqueue("primary", listOf(song(1)), 1)
        back = listOf(song(1))
        val wait = CompletableDeferred<Unit>().also { dropWaits = it }
        controller.reload()
        controller.setFolder("Music/Books/", false)
        assertTrue(row("Music/Books/").out)
        controller.setFolder("Music/Books/", true)
        assertFalse(row("Music/Books/").out)
        assertEquals(emptyList<String>(), log)
        wait.complete(Unit)
        // The song leaves the index before it comes back, not the other way round.
        assertEquals(listOf("drop 1", "changed", "index 1", "run", "changed"), log)
    }

    @Test
    fun aFolderCountsOnlyTheSongsTheAppWorksOn() {
        val counts = mapOf("Music/" to 2, "Music/Books/" to 3, "Music/Books/One/" to 4)
        fun songs(vararg out: String) =
            folderRows(counts, out.toSet(), open = setOf("Music/Books/")).associate {
                it.path to it.songs
            }
        assertEquals(9, songs()["Music/"])
        val books = songs("Music/Books/")
        // What is left out keeps its number: that many would come back.
        assertEquals(
            listOf(2, 7, 4),
            listOf("Music/", "Music/Books/", "Music/Books/One/").map { books[it] },
        )
        val one = songs("Music/Books/One/")
        assertEquals(
            listOf(5, 3, 4),
            listOf("Music/", "Music/Books/", "Music/Books/One/").map { one[it] },
        )
    }

    @Test
    fun aFolderSwitchedOnBringsItsSongsAndAsksForARun() {
        leftOut.leaveOutFolder("Music/Books/")
        back = listOf(song(1), song(3))
        controller.setFolder("Music/Books/", true)
        assertEquals(emptyList<String>(), leftOut.folders())
        assertEquals(listOf("index 1", "index 3", "run", "changed"), log)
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
        controller.setFolder("Music/Books/", false)
        assertEquals(listOf("Music/Books/"), leftOut.folders())
        readFails = true
        controller.setFolder("Music/Books/", true)
        assertEquals(emptyList<String>(), leftOut.folders())
        assertEquals(1, SongQueue(db).rereads("primary"))
        assertEquals(listOf("changed", "changed"), log)
        assertFalse(state.failed)
    }

    @Test
    fun aChoiceThatCannotBeKeptSaysSoUntilTheNextTap() {
        controller.reload()
        // Not a folder's path: the store refuses it, as a full disk would.
        controller.setFolder("Music", false)
        assertTrue(state.failed)
        assertEquals(emptyList<String>(), log)
        controller.toggle("Music/Books/")
        assertFalse(state.failed)
    }

    @Test
    fun foldersThatCannotBeReadLeaveTheLeftOutOnesListed() {
        leftOut.leaveOutFolder("Music/Books/")
        folders = null
        controller.reload()
        assertTrue(state.unreadable)
        assertTrue(row("Music/Books/").out)
        assertNull(row("Music/Books/").songs)
    }

    @Test
    fun foldersOpenAndClose() {
        folders = mapOf("Music/Books/One/" to 1)
        controller.reload()
        assertEquals(listOf("Music/", "Music/Books/", "Download/"), state.folders.map { it.path })
        assertTrue(row("Music/Books/").opens)
        controller.toggle("Music/Books/")
        assertTrue(row("Music/Books/").open)
        assertEquals(1, row("Music/Books/One/").songs)
        controller.toggle("Music/Books/")
        assertFalse(row("Music/Books/").open)
        assertEquals(3, state.folders.size)
    }

    @Test
    fun theRowsAreInTheOrderOfTheFoldersAndALeftOutOneIsAlwaysThere() {
        val rows =
            folderRows(
                mapOf("Download/x/" to 1, "Music/b/" to 1, "Music/A/" to 1, "Music/A/z/" to 2),
                out = setOf("Music/A/z/deep/", "Music/b/", "Music/b/in/"),
                open = emptySet(),
            )
        assertEquals(
            listOf(
                "Music/",
                "Music/A/",
                "Music/A/z/deep/",
                "Music/b/",
                "Music/b/in/",
                "Download/",
                "Download/x/",
            ),
            rows.map { it.path },
        )
        assertEquals(
            FolderRow("Music/b/in/", 0, out = true, within = "Music/b/"),
            rows.single { it.path == "Music/b/in/" },
        )
        // The one in the left-out folder "b" is not counted.
        assertEquals(3, rows.first().songs)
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
