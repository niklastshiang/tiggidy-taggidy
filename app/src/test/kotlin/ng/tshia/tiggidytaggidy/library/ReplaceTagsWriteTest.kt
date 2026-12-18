package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.core.writeBasicTags
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.minimalM4aBytes
import ng.tshia.tiggidytaggidy.minimalOggVorbisBytes
import ng.tshia.tiggidytaggidy.minimalOpusBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * An album, a year and a track number put in place of the song's own (SPEC-suggestions 3,
 * identify-17), per format through the app's own write with its check, and the undo that gives the
 * file back byte for byte; the writes are the real core's.
 */
@RunWith(RobolectricTestRunner::class)
class ReplaceTagsWriteTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-replace-tags").toFile()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.audio", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.audio")
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
    private val steps = UndoSteps(db)
    private val rows = SafetyRows(db)

    /** The song as a real file whose stamp moves with every change. */
    private val disk =
        object : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
            override fun stamp(uri: Uri): FileStamp? =
                file
                    .takeIf { it.exists() }
                    ?.let { FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1) }
        }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private val formats =
        listOf(
            "mp3" to ::silentMp3Bytes,
            "flac" to ::minimalFlacBytes,
            "ogg" to ::minimalOggVorbisBytes,
            "opus" to ::minimalOpusBytes,
            "m4a" to ::minimalM4aBytes,
        )

    private val old = BasicTags(null, null, "Old LP", 1999u, 7u)

    private fun details() =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            readSongDetails(it.fd)
        }

    private fun replaceWith(replacing: BasicTags): WriteResult = runBlocking {
        val library =
            MediaLibrary(
                disk,
                queue,
                WriteGuard(
                    copies,
                    rows,
                    ::inspectWithCore,
                    active = ActiveWrites(),
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
            )
        val result =
            SongResult(
                song,
                disk.stamp(uri)!!,
                songEdit(null, null, null, replacing = replacing),
                basic = replacing,
            )
        library.write(listOf(result)).results.getValue(uri)
    }

    private fun takeBack() = runBlocking {
        UndoTaker(disk, steps, parts, copies, rows, queue, ActiveWrites(), {}, {}).takeBack(song)
    }

    /** An ID3v1.1 tag of 128 bytes: the old things, a comment, a track number, the genre Rock. */
    private fun id3v1(album: String, year: String, track: Int): ByteArray {
        fun field(text: String, length: Int) = text.toByteArray(Charsets.ISO_8859_1).copyOf(length)
        return "TAG".toByteArray() +
            field("Title v1", 30) +
            field("Artist v1", 30) +
            field(album, 30) +
            field(year, 4) +
            field("keep me", 28) +
            byteArrayOf(0, track.toByte(), 17)
    }

    @Test
    fun anMp3WithAnId3v1TagGetsTheNewValuesInBothTagsPassesItsCheckAndTheUndoGivesItBack() {
        file.writeBytes(silentMp3Bytes())
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            writeBasicTags(it.fd, old)
        }
        file.appendBytes(id3v1("Old LP v1", "1971", 9))
        val original = file.readBytes()
        assertEquals(1999u.toUShort(), details().year)
        assertEquals(
            WriteResult.WRITTEN,
            replaceWith(BasicTags(null, null, "New LP", 2005u, 2u)),
        )
        val read = details()
        assertEquals("New LP", read.tags.album)
        assertEquals(2005u.toUShort(), read.year)
        assertEquals(2u, read.trackNumber)
        val written = file.readBytes()
        val end = written.copyOfRange(written.size - 128, written.size)
        assertEquals("New LP", String(end, 63, 30, Charsets.ISO_8859_1).trimEnd { it.code == 0 })
        assertEquals("2005", String(end, 93, 4, Charsets.ISO_8859_1))
        assertEquals(2, end[126].toInt())
        assertEquals(TakeBackResult.TAKEN_BACK, takeBack().result)
        assertArrayEquals(original, file.readBytes())
    }

    @Test
    fun everyFormatTakesTheAlbumTheYearAndTheTrackInPlaceOfItsOwnAndTheUndoGivesTheFileBack() {
        val cases =
            listOf(
                BasicTags(null, null, "New LP", null, null),
                BasicTags(null, null, null, 2005u, null),
                BasicTags(null, null, null, null, 2u),
                BasicTags(null, null, "New LP", 2005u, 2u),
            )
        for ((format, bytes) in formats) {
            for (case in cases) {
                val name = "$format $case"
                file.writeBytes(bytes())
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
                    writeBasicTags(it.fd, old)
                }
                val original = file.readBytes()
                assertEquals(name, WriteResult.WRITTEN, replaceWith(case))
                val read = details()
                assertEquals(name, case.album ?: old.album, read.tags.album)
                assertEquals(name, case.year ?: old.year, read.year)
                assertEquals(name, case.trackNumber ?: old.trackNumber, read.trackNumber)
                assertEquals(name, TakeBackResult.TAKEN_BACK, takeBack().result)
                assertArrayEquals(name, original, file.readBytes())
            }
        }
    }
}
