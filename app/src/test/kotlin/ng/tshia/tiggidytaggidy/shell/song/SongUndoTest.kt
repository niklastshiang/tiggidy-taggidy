package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.TakenBack
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongUndoTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = PipelineMemory(db)
    private val song = Song(TestRows.uri(1), "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private val after = FileStamp(900, 5, 6)
    private val reindexed = mutableListOf<Song>()
    private var signals = 0
    private var answer = TakenBack(TakeBackResult.TAKEN_BACK, after)

    private val dropped = mutableListOf<Uri>()

    private val undo =
        SongUndo({ answer }, memory, { reindexed += it }, { signals++ }, { dropped += it })

    @After fun tearDown() = db.close()

    @Test
    fun aSongTakenBackIsRememberedSoReadAgainAndTheScreensAreTold() = runBlocking {
        memory.remember(song.uri, FileStamp(1_000, 1, 1), Memory.Waiting("la"))
        assertEquals(TakeBackResult.TAKEN_BACK, undo.takeBack(song).result)
        assertEquals(true, memory.isTakenBack(song.uri, after))
        assertEquals(emptyList<Any>(), memory.waiting())
        assertEquals(listOf(song), reindexed)
        assertEquals(listOf(song.uri), dropped)
        assertEquals(1, signals)
    }

    @Test
    fun theTimeOfTheStepTakenBackIsPassedOn() = runBlocking {
        answer = TakenBack(TakeBackResult.TAKEN_BACK, after, writtenAt = 1_796_299_200_000)
        assertEquals(1_796_299_200_000, undo.takeBack(song).writtenAt)
    }

    @Test
    fun aFileChangedOutsideIsReadAgainButNotRememberedAsTakenBack() = runBlocking {
        answer = TakenBack(TakeBackResult.CHANGED_OUTSIDE)
        assertEquals(TakeBackResult.CHANGED_OUTSIDE, undo.takeBack(song).result)
        assertEquals(Memory.New, memory.recall(song.uri, after))
        assertEquals(emptyList<Uri>(), dropped)
        assertEquals(listOf(song), reindexed)
        assertEquals(1, signals)
    }

    @Test
    fun whenNothingWasChangedNothingElseHappens() = runBlocking {
        for (result in
            listOf(
                TakeBackResult.NO_ROOM,
                TakeBackResult.FAILED,
                TakeBackResult.BUSY,
                TakeBackResult.NOTHING,
            )) {
            answer = TakenBack(result)
            assertEquals(result, undo.takeBack(song).result)
        }
        assertEquals(emptyList<Song>(), reindexed)
        assertEquals(emptyList<Uri>(), dropped)
        assertEquals(0, signals)
    }
}
