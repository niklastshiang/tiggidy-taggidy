package ng.tshia.tiggidytaggidy

import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.CoverFacts
import ng.tshia.tiggidytaggidy.core.CoverStep
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.ReleaseRef
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.identifyByText
import ng.tshia.tiggidytaggidy.core.plan
import ng.tshia.tiggidytaggidy.core.readCover
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.core.writeBasicTags
import ng.tshia.tiggidytaggidy.core.writeCover
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The functions of `identify`, `cover` and the new `tags` writes, called through UniFFI (checkpoint
 * Rust of release 3).
 */
@RunWith(RobolectricTestRunner::class)
class IdentifyCoverCoreTest {
    private val files = mutableListOf<File>()

    @After
    fun deleteFiles() {
        files.forEach { it.delete() }
    }

    private fun silentMp3(): File {
        val file = Files.createTempFile("tiggidy-identify", ".mp3").toFile()
        files += file
        file.writeBytes(silentMp3Bytes())
        return file
    }

    private fun open(file: File, mode: Int) = ParcelFileDescriptor.open(file, mode)

    @Test
    fun aSearchAnswerIsChosenFrom() {
        val body =
            """
            {"recordings":[{"id":"r1","title":"Song","length":200000,
              "artist-credit":[{"artist":{"id":"a"},"name":"A"}],
              "releases":[{"id":"x","title":"LP","date":"1990-05-01","status":"Official",
                "release-group":{"id":"g","primary-type":"Album"},
                "media":[{"format":"CD","track-offset":2}]}]}]}
            """
                .trimIndent()
        val clues = SongClues("Song", "A", null, 201_000u, "song.mp3")
        val choice = identifyByText(clues, body)
        assertTrue(choice is Choice.Match)
        val release = (choice as Choice.Match).identity.release
        assertEquals("LP", release?.title)
        assertEquals(1990.toUShort(), release?.year)
        assertEquals(3u, release?.trackNumber)
    }

    @Test
    fun aRecognisedSongWithoutACoverIsFetched() {
        val facts =
            CoverFacts(
                current = null,
                currentHash = null,
                minSide = 600u,
                maxSide = null,
                keptByOwner = false,
                release = ReleaseRef("g", "x"),
                standIns = emptyList(),
                album = emptyList(),
                comparison = null,
                fetched = null,
            )
        assertEquals(CoverStep.Fetch("g", "x"), plan(facts))
        val good = facts.copy(current = Picture(1000u, 1000u, 100_000u), release = null)
        assertEquals(CoverStep.Keep, plan(good))
    }

    @Test
    fun basicTagsAndACoverAreWrittenThroughADescriptor() {
        val file = silentMp3()
        val tags = BasicTags("Song", "A", "LP", 1990u, 3u)
        val png =
            byteArrayOf(
                0x89.toByte(),
                'P'.code.toByte(),
                'N'.code.toByte(),
                'G'.code.toByte(),
                0x0D,
                0x0A,
                0x1A,
                0x0A,
                0,
                0,
                0,
                13,
                'I'.code.toByte(),
                'H'.code.toByte(),
                'D'.code.toByte(),
                'R'.code.toByte(),
                0,
                0,
                2,
                0,
                0,
                0,
                2,
                0,
                8,
                2,
                0,
                0,
                0,
            )
        open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            writeBasicTags(it.fd, tags)
            writeCover(it.fd, png)
        }
        open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            val details = readSongDetails(it.fd)
            assertEquals("Song", details.tags.title)
            assertEquals("LP", details.tags.album)
            assertEquals(1990.toUShort(), details.year)
            assertEquals(3u, details.trackNumber)
            assertEquals(512u, details.cover?.width)
        }
        open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            assertArrayEquals(png, readCover(it.fd))
        }
    }

    @Test
    fun aPictureThatIsNeitherJpegNorPngIsRefused() {
        val file = silentMp3()
        assertThrows(TagsException.Unsupported::class.java) {
            open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
                writeCover(it.fd, "GIF89a".toByteArray())
            }
        }
    }
}
