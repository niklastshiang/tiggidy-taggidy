package ng.tshia.tiggidytaggidy.library

import android.os.ParcelFileDescriptor
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LyricsEditTest {
    @get:Rule val folder = TemporaryFolder()

    private val lines = listOf(TimedLine(0u, "one"), TimedLine(2000u, "two"))

    private fun edit(bytes: ByteArray, with: List<TimedLine> = lines) =
        folder.newFile().apply { writeBytes(bytes) }.also { apply(it, with) }

    private fun apply(file: java.io.File, with: List<TimedLine>) =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use { d ->
            syncedLyricsEdit(with)(d)
        }

    private fun syncedOf(file: java.io.File) =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            readTags(it.fd).lyrics.synced
        }

    @Test
    fun anMp3GetsSyncedLyrics() {
        assertEquals(lines, syncedOf(edit(silentMp3Bytes())))
    }

    @Test
    fun aSecondEditReplacesTheLyricsOfAnMp3() {
        val other = listOf(TimedLine(500u, "three"))
        val file = edit(silentMp3Bytes())
        apply(file, other)
        assertEquals(other, syncedOf(file))
    }

    @Test
    fun aFlacGetsTheLrcTextInItsLyricsField() {
        val file = edit(minimalFlacBytes())
        val tags =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                readTags(it.fd)
            }
        assertEquals(lines, tags.lyrics.synced)
        assertEquals("[00:00.00]one\n[00:02.00]two\n", formatLrc(lines))
        // The field is `LYRICS`: the Vorbis comment sits right behind the STREAMINFO block.
        assertTrue(
            String(file.readBytes(), Charsets.ISO_8859_1).contains("LYRICS=" + formatLrc(lines)),
        )
    }

    @Test
    fun aSecondEditReplacesTheLyricsOfAFlac() {
        val other = listOf(TimedLine(500u, "three"))
        val file = edit(minimalFlacBytes())
        apply(file, other)
        assertEquals(other, syncedOf(file))
    }

    @Test
    fun aBrokenMp3MakesTheEditThrow() {
        assertThrows(TagsException::class.java) { edit(ByteArray(0)) }
    }
}
