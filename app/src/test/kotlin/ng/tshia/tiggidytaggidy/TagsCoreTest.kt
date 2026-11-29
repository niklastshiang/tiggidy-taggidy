package ng.tshia.tiggidytaggidy

import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.instrumentalLrc
import ng.tshia.tiggidytaggidy.core.lyricsDone
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.core.writeSyncedLyrics
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The tags functions of the Rust core, called through UniFFI on a real descriptor of a real file.
 */
@RunWith(RobolectricTestRunner::class)
class TagsCoreTest {
    private val files = mutableListOf<File>()

    @After
    fun deleteFiles() {
        files.forEach { it.delete() }
    }

    /** About one second of silent MPEG-1 Layer III: 39 frames of 417 bytes, header FF FB 90 00. */
    private fun silentMp3(): File {
        val bytes = ByteArray(417 * 39)
        for (i in 0 until 39) byteArrayOf(-1, -5, -112, 0).copyInto(bytes, i * 417)
        val file = Files.createTempFile("tiggidy-tags", ".mp3").toFile()
        files += file
        file.writeBytes(bytes)
        return file
    }

    private fun open(file: File, mode: Int) = ParcelFileDescriptor.open(file, mode)

    @Test
    fun theDescriptorNumberIsARealOperatingSystemDescriptor() {
        val file = silentMp3()
        open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            val target = Files.readSymbolicLink(File("/proc/self/fd/${it.fd}").toPath())
            assertEquals(file.canonicalFile.toPath(), target)
        }
    }

    @Test
    fun readTagsReadsAFileThroughItsDescriptor() {
        val tags = open(silentMp3(), ParcelFileDescriptor.MODE_READ_ONLY).use { readTags(it.fd) }
        assertNull(tags.title)
        assertTrue(tags.durationMs in 900u..1100u)
        assertNull(tags.lyrics.synced)
    }

    @Test
    fun writeSyncedLyricsThenReadTagsRoundTrips() {
        val file = silentMp3()
        val lines = listOf(TimedLine(1000u, "one"), TimedLine(2500u, "two"))
        open(file, ParcelFileDescriptor.MODE_READ_WRITE).use { writeSyncedLyrics(it.fd, lines) }
        val tags = open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { readTags(it.fd) }
        assertEquals(lines, tags.lyrics.synced)
    }

    @Test
    fun anErrorArrivesAsAnException() {
        val file = silentMp3()
        assertThrows(TagsException.NothingToWrite::class.java) {
            open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
                writeSyncedLyrics(it.fd, emptyList())
            }
        }
        assertThrows(TagsException.Io::class.java) { readTags(-1) }
    }

    @Test
    fun lrcFunctionsAgreeWithEachOther() {
        val text = formatLrc(listOf(TimedLine(1500u, "hello")))
        val lrc = parseLrc(text)
        assertNotNull(lrc)
        assertEquals(listOf(TimedLine(1500u, "hello")), lrc!!.lines)
        assertFalse(lrc.instrumental)
        assertTrue(parseLrc(instrumentalLrc())!!.instrumental)
        assertNull(parseLrc("just words"))
    }

    @Test
    fun lyricsDoneChecksTheStateAndTheLrcNextToIt() {
        val none = LyricsState(synced = null, plain = null, instrumental = false)
        assertFalse(lyricsDone(none, null))
        assertTrue(lyricsDone(none, "[00:01.00]hi"))
        assertTrue(lyricsDone(none.copy(instrumental = true), null))
    }
}
