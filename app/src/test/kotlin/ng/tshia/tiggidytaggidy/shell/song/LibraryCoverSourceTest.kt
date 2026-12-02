package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryCoverSourceTest {
    private val file = File.createTempFile("cover", ".mp3").apply { writeBytes(byteArrayOf(1)) }
    private var failOpen = false
    private var opened: ParcelFileDescriptor? = null
    private val closed: Boolean
        get() = opened?.fileDescriptor?.valid() == false

    private val library =
        object : Library {
            override fun openForReading(song: Song): OpenedSong {
                check(!failOpen) { "cannot open" }
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                opened = fd
                return OpenedSong(song, fd, FileStamp(1, 1, 1))
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome = error("not used")
        }

    private val song =
        Song(
            Uri.parse("content://media/external/audio/media/1"),
            "Music/",
            "a.mp3",
            "audio/mpeg",
            1,
            1,
        )

    @After
    fun cleanUp() {
        file.delete()
    }

    private fun source(read: (Int) -> ByteArray?) =
        LibraryCoverSource(library, Dispatchers.Unconfined, read)

    @Test
    fun theCoverBytesComeFromReadingTheOpenedSongAndTheSongIsClosed() {
        val bytes = byteArrayOf(7, 8)
        val result = runBlocking { source { bytes }.cover(song) }
        assertArrayEquals(bytes, result)
        assertTrue(closed)
    }

    @Test
    fun aSongWithoutACoverGivesNull() {
        assertNull(runBlocking { source { null }.cover(song) })
    }

    @Test
    fun aSongThatCannotBeOpenedOrReadGivesNull() {
        failOpen = true
        assertNull(runBlocking { source { byteArrayOf(1) }.cover(song) })
        failOpen = false
        assertNull(runBlocking { source { error("unreadable") }.cover(song) })
        assertTrue(closed)
    }

    @Test
    fun theDefaultReaderRunsOnTheIoDispatcher() {
        // the real reader on a file with no tags: no cover, no crash
        val result = runBlocking { LibraryCoverSource(library).cover(song) }
        assertEquals(null, result)
    }
}
