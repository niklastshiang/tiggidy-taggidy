package ng.tshia.tiggidytaggidy.debug

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QueueScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/Album/",
            "t$id.mp3",
            "audio/mpeg",
            1,
            1,
        )

    @Test
    fun showsCountAndOneRowPerSong() {
        val songs = listOf(song(1), song(2))
        compose.setContent {
            QueueScreen(songs, { if (it == songs[0]) Origin.NEW else Origin.BACKLOG }, {})
        }
        compose.onNodeWithText("2 songs queued").assertExists()
        compose.onNodeWithText("t1.mp3").assertExists()
        compose.onNodeWithText("t2.mp3").assertExists()
        compose.onNodeWithText("Music/Album/ - NEW").assertExists()
        compose.onNodeWithText("Music/Album/ - BACKLOG").assertExists()
    }

    @Test
    fun refreshButtonCallsBack() {
        var calls = 0
        compose.setContent { QueueScreen(emptyList(), { null }, { calls++ }) }
        compose.onNodeWithText("Refresh").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun emptyQueueSaysSo() {
        compose.setContent { QueueScreen(emptyList(), { null }, {}) }
        compose.onNodeWithText("Queue is empty").assertExists()
        compose.onNodeWithText("0 songs queued").assertExists()
    }

    @Test
    fun testWriteButtonCallsBack() {
        var calls = 0
        compose.setContent {
            QueueScreen(emptyList(), { null }, {}, onTestWrite = { calls++ })
        }
        compose.onNodeWithText("Test write (first song)").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun testWriteResultIsShownWhenGiven() {
        compose.setContent {
            QueueScreen(emptyList(), { null }, {}, testWriteResult = "Test write: WRITTEN")
        }
        compose.onNodeWithText("Test write: WRITTEN").assertExists()
    }

    @Test
    fun noTestWriteLineWithoutAResult() {
        compose.setContent { QueueScreen(emptyList(), { null }, {}) }
        compose.onAllNodesWithText("Test write:", substring = true).assertCountEquals(0)
    }

    @Test
    fun probeButtonCallsBack() {
        var calls = 0
        compose.setContent {
            QueueScreen(emptyList(), { null }, {}, onProbeAudio = { calls++ })
        }
        compose.onNodeWithText("Probe audio (test files)").performClick()
        assertEquals(1, calls)
    }

    @Test
    fun probeLinesAreShown() {
        compose.setContent {
            QueueScreen(
                emptyList(),
                { null },
                {},
                probeLines = listOf("tiggidy-test-a.mp3: 44100 Hz", "peak memory: 300 MB"),
            )
        }
        compose.onNodeWithText("tiggidy-test-a.mp3: 44100 Hz").assertExists()
        compose.onNodeWithText("peak memory: 300 MB").assertExists()
    }

    private class FakeLibrary(val outcome: WriteResult? = WriteResult.WRITTEN) : Library {
        var batch: List<SongResult>? = null
        var read: Song? = null
        val stamp = FileStamp(1, 2, 3)
        val file = File.createTempFile("fake", ".bin")

        override fun openForReading(song: Song): OpenedSong {
            read = song
            check(outcome != null) { "gone" }
            return OpenedSong(
                song,
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                stamp,
            )
        }

        override suspend fun write(batch: List<SongResult>): WriteOutcome {
            this.batch = batch
            return WriteOutcome(batch.associate { it.song.uri to outcome!! })
        }
    }

    @Test
    fun runTestWriteWritesTheFirstSongWithItsStampAndNamesTheResult() = runBlocking {
        val library = FakeLibrary(WriteResult.CHANGED)
        assertEquals("Test write: CHANGED", runTestWrite(song(1), library))
        assertEquals(song(1), library.read)
        val result = library.batch!!.single()
        assertEquals(library.stamp, result.stamp)
        assertEquals(song(1), result.song)
        val content = File.createTempFile("edit", ".bin").apply { writeBytes(byteArrayOf(9, 8)) }
        ParcelFileDescriptor.open(content, ParcelFileDescriptor.MODE_READ_WRITE).use(result.edit)
        assertEquals(listOf<Byte>(9, 8), content.readBytes().toList())
    }

    @Test
    fun runTestWriteWithoutASongSaysSo() = runBlocking {
        assertEquals("Test write: no queued song", runTestWrite(null, FakeLibrary()))
    }

    @Test
    fun runTestWriteReportsAFailureToOpen() = runBlocking {
        assertEquals("Test write: error (gone)", runTestWrite(song(1), FakeLibrary(null)))
    }
}
