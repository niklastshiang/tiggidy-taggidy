package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The summary of work left that the status card counts with (SPEC-status 5 and 7). */
@RunWith(RobolectricTestRunner::class)
class WorkLeftTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "work-left-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        existingSongsStore(context).workOnExisting = true
        settingsStore(context).writeMode = WriteMode.AUTOMATIC
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L,
            id.toLong(),
        )

    @Test
    fun anEmptyQueueHasNoWorkLeft() {
        assertEquals(0, songsWithWorkLeft(context, db))
    }

    @Test
    fun queuedAndSetAsideSongsCountButDoneOnesAndOnesWaitingForTheAppDoNot() {
        queue.enqueue("external_primary", (1..6).map(::song), 6)
        queue.setAside(listOf(song(1)))
        queue.markWaiting(song(2))
        queue.markDone(song(3))
        queue.markSkipped(song(4))
        // 1 (set aside) and 5 and 6 (queued) are work left; 2 waits for the app; 3 and 4 are over.
        assertEquals(3, songsWithWorkLeft(context, db))
    }

    @Test
    fun aSongThatOnlyWaitsForItsTimesWaitsForTheModelsWhileTheyAreMissing() {
        settingsStore(context).writeMode = WriteMode.MANUAL
        val memory = PipelineMemory(db)
        val stamp = FileStamp(1, 2, 3)
        val lines = listOf(TimedLine(1_000u, "one"))
        queue.enqueue("external_primary", (1..4).map(::song), 4)
        // 1: only its text; 2: its text, and it is queued; 3: lines that are timed; 4: a check.
        listOf(1, 3, 4).forEach { queue.markDone(song(it)) }
        memory.remember(song(1).uri, stamp, Memory.Waiting("la"))
        memory.remember(song(2).uri, stamp, Memory.Waiting("la"))
        memory.rememberCheck(song(3).uri, stamp, lines)
        memory.keepAligned(song(3).uri, stamp, lines)
        memory.rememberCheck(song(4).uri, stamp, lines)
        assertEquals(4, songsWithWorkLeft(context, db))
        assertEquals(2, songsWaitingForModels(context, db) { false })
        assertEquals(0, songsWaitingForModels(context, db) { true })
    }

    @Test
    fun theBacklogCountsOnlyWhileExistingSongsAreWorkedOn() {
        queue.enqueue("external_primary", (1..3).map(::song), 3)
        queue.enqueue("external_primary", listOf(song(4)), 4)
        assertEquals(4, songsWithWorkLeft(context, db))
        existingSongsStore(context).workOnExisting = false
        assertEquals(1, songsWithWorkLeft(context, db))
    }
}
