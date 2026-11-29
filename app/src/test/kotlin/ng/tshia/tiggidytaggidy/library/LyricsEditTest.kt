package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LyricsEditTest {
    @get:Rule val folder = TemporaryFolder()

    private val lines = listOf(TimedLine(0u, "one"), TimedLine(2000u, "two"))

    private fun song(mime: String) =
        Song(Uri.parse("content://media/audio/1"), "Music/", "a.x", mime, 1000, 1)

    private fun edit(mime: String, bytes: ByteArray) =
        folder
            .newFile()
            .apply { writeBytes(bytes) }
            .also {
                ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_WRITE).use { d ->
                    syncedLyricsEdit(song(mime), lines)(d)
                }
            }

    private fun syncedOf(file: java.io.File) =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            readTags(it.fd).lyrics.synced
        }

    @Test
    fun anMp3GetsSyncedLyrics() {
        assertEquals(lines, syncedOf(edit("audio/mpeg", silentMp3Bytes())))
    }

    @Test
    fun theMimeTypeIsMatchedIgnoringCase() {
        assertEquals(lines, syncedOf(edit("audio/MPEG", silentMp3Bytes())))
    }

    @Test
    fun otherFormatsAreLeftAlone() {
        val bytes = silentMp3Bytes()
        listOf("audio/flac", "audio/mp4", "").forEach {
            assertArrayEquals(it, bytes, edit(it, bytes).readBytes())
        }
    }

    @Test
    fun aBrokenMp3MakesTheEditThrow() {
        assertThrows(TagsException::class.java) { edit("audio/mpeg", ByteArray(0)) }
    }
}
