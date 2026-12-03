package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LastRunTakenBack
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LastRunUndoTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = PipelineMemory(db)
    private val songs =
        (1..3).map { Song(TestRows.uri(it), "Music/", "f$it.mp3", "audio/mpeg", 1, 1) }
    private val reindexed = mutableListOf<Uri>()
    private val asked = mutableListOf<Song?>()
    private val after = FileStamp(900, 5, 6)

    @After fun tearDown() = db.close()

    @Test
    fun everySongThatWentBackIsRememberedAndReadAgainAndTheCountsAreSaid() = runBlocking {
        val undo =
            LastRunUndo(
                take = { songOf ->
                    asked += songOf(TestRows.uri(1))
                    asked += songOf(TestRows.uri(9))
                    LastRunTakenBack(2, 1, mapOf(TestRows.uri(1) to after, TestRows.uri(2) to null))
                },
                songs = { songs },
                memory = memory,
                reindex = { reindexed += it.uri },
            )
        assertEquals(LastRunResult(2, 1), undo.takeBack())
        // The taker is given the queue's songs by URI.
        assertEquals(listOf(songs[0], null), asked)
        assertEquals(true, memory.isTakenBack(TestRows.uri(1), after))
        // Without a stamp there is nothing to remember it under; the song is still read again.
        assertEquals(Memory.New, memory.recall(TestRows.uri(2), after))
        assertEquals(listOf(TestRows.uri(1), TestRows.uri(2)), reindexed)
    }
}
