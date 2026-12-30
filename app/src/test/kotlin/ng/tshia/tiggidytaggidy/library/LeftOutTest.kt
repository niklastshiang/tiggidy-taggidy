package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import java.io.IOException
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the owner left out is outside the app's scope (SPEC-leave-out 1 to 7). */
@RunWith(RobolectricTestRunner::class)
class LeftOutTest {
    /** The media store: every row, of which a query gives those above the generation asked for. */
    private class Store : MediaSource {
        val rows = mutableMapOf("primary" to mutableListOf<MediaRow>())
        var generation = 10L
        var mounted = setOf("primary")
        var fails = false
        var permitted = true

        /** Runs once while a volume is read in full. */
        var meanwhile: () -> Unit = {}

        override fun volumes() = mounted

        override fun generation(volume: String) = generation

        override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
            if (fails) throw IOException("the media store does not answer")
            // As the phone does without the permission: no rows and no error.
            if (!permitted) return emptyList()
            val found =
                rows[volume].orEmpty().filter { row ->
                    generation == null || checkNotNull(row.stamp).generationModified > generation
                }
            if (generation == null) meanwhile().also { meanwhile = {} }
            return found
        }

        override fun readable() = permitted

        override fun song(uri: Uri) =
            rows.values.flatten().firstOrNull { permitted && it.uri == uri }?.toSong()

        override fun exists(uri: Uri) = rows.values.flatten().any { it.uri == uri }

        override fun present(uris: List<Uri>) = uris.filter(::exists).toSet()
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "left-out-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)
    private val leftOut = LeftOut(db)
    private val store = Store()
    private val index = MediaIndex(store, queue)

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private fun row(id: Int, path: String, generation: Long = 1, pending: Boolean = false) =
        MediaRow(
            uri(id),
            path,
            "t$id.mp3",
            "audio/mpeg",
            1_000,
            generation,
            pending,
            FileStamp(1, 2, generation),
        )

    /** The song [id] lies in [path] from now on; the media store counts its generation up. */
    private fun place(id: Int, path: String, pending: Boolean = false) {
        val rows = store.rows.getValue("primary")
        rows.removeAll { it.uri == uri(id) }
        store.generation++
        rows += row(id, path, store.generation, pending)
    }

    private fun known() = queue.all().map { it.uri.lastPathSegment!!.toInt() }.sorted()

    private fun song(id: Int, title: String = "Song $id") = LeftOutSong(uri(id), title, "Band")

    @Test
    fun aFolderTakesItsSongsAndThoseInItsFoldersOutOfTheQueue() {
        place(1, "Music/Books/")
        place(2, "Music/Books/One/")
        place(3, "Music/Bookshelf/")
        place(4, "Music/")
        index.refresh()
        val memory = PipelineMemory(db)
        val stamp = FileStamp(1, 2, 3)
        memory.remember(uri(1), stamp, Memory.NoLyrics(1u, 20_000))
        assertEquals(setOf(uri(1), uri(2)), leftOut.leaveOutFolder("Music/Books/").toSet())
        assertEquals(listOf(3, 4), known())
        assertEquals(Memory.New, memory.recall(uri(1), stamp))
        assertEquals(listOf("Music/Books/"), leftOut.folders())
    }

    @Test
    fun theNearestFolderDecidedAboutWins() {
        leftOut.leaveOutFolder("Music/")
        leftOut.settleIn(listOf("Music/a_b%/"))
        assertEquals(listOf("Music/a_b%/"), leftOut.taken())
        assertFalse(leftOut.holds(uri(1), "Music/a_b%/"))
        assertFalse(leftOut.holds(uri(1), "Music/a_b%/c/"))
        assertTrue(leftOut.holds(uri(1), "Music/axbc/"))
        assertTrue(leftOut.holds(uri(1), "Music/"))
        leftOut.leaveOutFolder("Music/a_b%/c/")
        assertTrue(leftOut.holds(uri(1), "Music/a_b%/c/d/"))
        leftOut.leaveOutSong(song(2))
        assertTrue("a song stays left out", leftOut.holds(uri(2), "Music/a_b%/"))
        for (path in listOf("Music/", "Music/a_b%/", "Music/a_b%/c/", "Download/")) {
            assertEquals(path, leftOut.holds(uri(1), path), leftOut.choices().leavesOut(path))
        }
    }

    @Test
    fun theSongsOfAFolderTakenInStayWhenTheOneAroundItIsLeftOut() {
        place(1, "Music/Albums/")
        place(2, "Music/")
        index.refresh()
        leftOut.keepTaken("Music/Albums/")
        assertEquals(listOf(uri(2)), leftOut.leaveOutFolder("Music/"))
        assertEquals(listOf(1), known())
        place(1, "Music/")
        index.refresh()
        assertEquals("moved out of it, it is left out", emptyList<Int>(), known())
    }

    @Test
    fun aFolderTakenInBringsItsSongsAndLeavesAgainWithThem() {
        place(1, "Music/Albums/")
        place(2, "Music/")
        index.refresh()
        leftOut.leaveOutFolder("Music/")
        leftOut.settleIn(listOf("Music/Albums/"))
        assertEquals(listOf(uri(1)), index.readAgain().map { it.uri })
        assertEquals(listOf(uri(1)), leftOut.settleOut(listOf("Music/Albums/")))
        assertEquals(emptyList<String>(), leftOut.taken())
        assertEquals("what is around it says so", listOf("Music/"), leftOut.folders())
    }

    @Test
    fun aTapOnAFolderSettlesEverythingInIt() {
        leftOut.leaveOutFolder("Music/A/")
        leftOut.leaveOutFolder("Music/A/One/")
        leftOut.leaveOutFolder("Music/Ab/")
        leftOut.settleIn(listOf("Music/A/"))
        assertEquals(listOf("Music/Ab/"), leftOut.folders())
        assertEquals("nothing around it is left out", emptyList<String>(), leftOut.taken())
        leftOut.leaveOutFolder("Music/")
        leftOut.settleIn(listOf("Music/A/One/", "Music/B/"))
        leftOut.leaveOutFolder("Music/A/Two/")
        leftOut.settleOut(listOf("Music/A/"))
        assertEquals(listOf("Music/B/"), leftOut.taken())
        // Kept, though it says nothing else than what is around it.
        assertEquals(listOf("Music/", "Music/A/Two/", "Music/Ab/"), leftOut.folders())
        assertEquals(setOf("Music/"), leftOut.choices().exceptionsOut)
        assertEquals(setOf("Music/B/"), leftOut.choices().exceptionsTaken)
    }

    @Test
    fun oneOfSeveralFoldersThatCannotBeKeptKeepsNone() {
        assertThrows(IllegalArgumentException::class.java) {
            leftOut.settleOut(listOf("Music/A/", "Music/B"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            leftOut.settleIn(listOf("Music/A/", "Music/B"))
        }
        assertEquals(FolderChoices(), leftOut.choices())
    }

    @Test
    fun aFoldersNameIsNoPattern() {
        leftOut.leaveOutFolder("Music/a_b%/")
        assertTrue(leftOut.holds(uri(1), "Music/a_b%/"))
        assertTrue(leftOut.holds(uri(1), "Music/a_b%/c/"))
        assertFalse(leftOut.holds(uri(1), "Music/axbc/"))
        assertFalse(leftOut.holds(uri(1), "Music/"))
        assertThrows(IllegalArgumentException::class.java) { leftOut.leaveOutFolder("Music/Bo") }
    }

    @Test
    fun aSongIsLeftOutWhereverItGoesAndIsListedByItsTitle() {
        place(1, "Music/")
        place(2, "Music/")
        index.refresh()
        assertEquals(listOf(uri(2)), leftOut.leaveOutSong(song(2, "alpha")))
        assertEquals(emptyList<Uri>(), leftOut.leaveOutSong(song(9, "Beta")))
        assertEquals(listOf(song(2, "alpha"), song(9, "Beta")), leftOut.songs())
        place(2, "Download/")
        index.refresh()
        assertEquals(listOf(1), known())
    }

    @Test
    fun aRefreshBringsNothingLeftOutAndASongMovedInLeaves() {
        place(1, "Music/")
        index.refresh()
        leftOut.leaveOutFolder("Music/Books/")
        place(1, "Music/Books/")
        place(2, "Music/Books/")
        val changes = index.refresh()
        assertEquals(emptyList<Song>(), changes.songs)
        assertEquals(listOf(uri(1)), changes.gone)
        assertEquals(emptyList<Int>(), known())
        // Moved out of the folder it is a song like any other.
        place(1, "Music/")
        assertEquals(listOf(uri(1)), index.refresh().songs.map { it.uri })
        assertEquals(listOf(1), known())
    }

    @Test
    fun aSongLeftOutWhileARefreshReadsIsNotQueuedByIt() {
        place(1, "Music/Books/")
        store.meanwhile = { leftOut.leaveOutFolder("Music/Books/") }
        index.refresh()
        assertEquals(emptyList<Int>(), known())
    }

    @Test
    fun whatComesBackInIsNewWhateverItsGeneration() {
        place(1, "Music/Books/")
        place(2, "Music/")
        index.refresh()
        queue.markDone(queue.all().single { it.uri == uri(2) })
        leftOut.leaveOutFolder("Music/Books/")
        index.refresh()
        leftOut.takeInFolder("Music/Books/")
        assertEquals(emptyList<String>(), leftOut.folders())
        assertEquals(listOf(uri(1)), index.refresh().songs.map { it.uri })
        val back = queue.all().single { it.uri == uri(1) }
        assertEquals(Origin.NEW, queue.origin(back))
        assertEquals(QueueState.QUEUED, queue.state(back))
        // A song that was there all along keeps its state.
        assertEquals(QueueState.DONE, queue.state(queue.all().single { it.uri == uri(2) }))
        assertEquals(0, queue.rereads("primary"))
        assertEquals(emptyList<Song>(), index.readAgain())
    }

    @Test
    fun aSongComesBackInButNotFromAFolderThatStaysOut() {
        place(1, "Music/Books/")
        index.refresh()
        leftOut.leaveOutSong(song(1))
        leftOut.leaveOutFolder("Music/Books/")
        leftOut.takeInSong(uri(1))
        assertEquals(emptyList<Song>(), index.readAgain())
        leftOut.takeInFolder("Music/Books/")
        assertEquals(listOf(uri(1)), index.readAgain().map { it.uri })
    }

    @Test
    fun aSongStillPendingComesWithTheRefreshAfterItIsWhole() {
        place(1, "Music/")
        index.refresh()
        leftOut.leaveOutSong(song(1))
        place(1, "Music/", pending = true)
        leftOut.takeInSong(uri(1))
        assertEquals(emptyList<Song>(), index.refresh().songs)
        place(1, "Music/")
        index.refresh()
        assertEquals(listOf(1), known())
    }

    @Test
    fun anErrorOrAVolumeThatIsNotThereLeavesTheMark() {
        place(1, "Music/")
        store.rows["card"] = mutableListOf(row(5, "Music/"))
        store.mounted = setOf("primary", "card")
        index.refresh()
        leftOut.leaveOutFolder("Music/")
        store.mounted = setOf("primary")
        leftOut.takeInFolder("Music/")
        store.fails = true
        assertThrows(IOException::class.java) { index.readAgain() }
        assertEquals(1, queue.rereads("primary"))
        store.fails = false
        assertEquals(listOf(uri(1)), index.readAgain().map { it.uri })
        assertEquals(1, queue.rereads("card"))
        store.mounted = setOf("primary", "card")
        assertEquals(listOf(uri(5)), index.readAgain().map { it.uri })
        assertEquals(0, queue.rereads("card"))
    }

    @Test
    fun anAnswerThatSaysNothingLeavesTheMark() {
        place(1, "Music/")
        index.refresh()
        leftOut.leaveOutFolder("Music/")
        leftOut.takeInFolder("Music/")
        store.permitted = false
        assertEquals(emptyList<Song>(), index.readAgain())
        assertEquals(1, queue.rereads("primary"))
        // Permitted, but the index is being built anew and has no row yet.
        store.permitted = true
        val rows = store.rows.getValue("primary").toList()
        store.rows.getValue("primary").clear()
        assertEquals(emptyList<Song>(), index.readAgain())
        assertEquals(1, queue.rereads("primary"))
        store.rows.getValue("primary") += rows
        assertEquals(listOf(uri(1)), index.readAgain().map { it.uri })
        assertEquals(0, queue.rereads("primary"))
    }

    @Test
    fun aSongLeftOutIsFoundForAnUndoAndNoOtherIs() {
        place(1, "Music/Books/")
        place(2, "Music/")
        index.refresh()
        leftOut.leaveOutFolder("Music/Books/")
        assertEquals("t1.mp3", leftOut.songOf(uri(1), store)?.displayName)
        assertNull(leftOut.songOf(uri(2), store))
        store.rows.getValue("primary").clear()
        assertNull(leftOut.songOf(uri(1), store))
    }

    @Test
    fun aMarkSetWhileAVolumeIsReadStays() {
        place(1, "Music/A/")
        place(2, "Music/B/")
        index.refresh()
        leftOut.leaveOutFolder("Music/A/")
        leftOut.leaveOutFolder("Music/B/")
        leftOut.takeInFolder("Music/A/")
        store.meanwhile = { leftOut.takeInFolder("Music/B/") }
        index.readAgain()
        assertEquals(2, queue.rereads("primary"))
        index.readAgain()
        assertEquals(listOf(1, 2), known())
        assertEquals(0, queue.rereads("primary"))
    }

    @Test
    fun takingInWhatIsNotLeftOutMarksNothing() {
        place(1, "Music/")
        index.refresh()
        leftOut.takeInFolder("Music/")
        leftOut.takeInSong(uri(1))
        assertEquals(0, queue.rereads("primary"))
        assertEquals(0, queue.rereads("a volume never seen"))
    }

    @Test
    fun theQueueAnswersForASong() {
        val inside = Song(uri(1), "Music/Books/", "t1.mp3", "audio/mpeg", 1, 1)
        assertFalse(queue.leftOut(inside))
        leftOut.leaveOutFolder("Music/Books/")
        assertTrue(queue.leftOut(inside))
        queue.enqueue("primary", listOf(inside), 3)
        assertNull(queue.state(inside))
    }

    @Test
    fun whatTheOwnerBringsBackIsNoNewsButASongThatCameMeanwhileIs() {
        place(1, "Music/Books/")
        index.refresh()
        leftOut.leaveOutFolder("Music/Books/")
        leftOut.takeInFolder("Music/Books/")
        place(2, "Music/")
        index.refresh()
        assertEquals(listOf(1, 2), known())
        assertEquals(setOf(uri(2)), queue.unseen())
    }
}
