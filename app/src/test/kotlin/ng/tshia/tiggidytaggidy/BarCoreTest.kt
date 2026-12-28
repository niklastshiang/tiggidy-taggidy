package ng.tshia.tiggidytaggidy

import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.ItemState
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.checkBar
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.core.qualityMet
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.core.readCover
import ng.tshia.tiggidytaggidy.core.readSongDetails
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The bar, details and quality functions of the Rust core, called through UniFFI (the rules are
 * tested in Rust; this proves the binding works).
 */
@RunWith(RobolectricTestRunner::class)
class BarCoreTest {
    private val files = mutableListOf<File>()

    @After
    fun deleteFiles() {
        files.forEach { it.delete() }
    }

    private fun silentMp3(): File {
        val file = Files.createTempFile("tiggidy-bar", ".mp3").toFile()
        files += file
        file.writeBytes(silentMp3Bytes())
        return file
    }

    private fun <T> reading(block: (Int) -> T): T =
        ParcelFileDescriptor.open(silentMp3(), ParcelFileDescriptor.MODE_READ_ONLY).use {
            block(it.fd)
        }

    @Test
    fun readSongDetailsReadsAFileThroughItsDescriptor() {
        val details = reading { readSongDetails(it) }
        assertNull(details.tags.title)
        assertNull(details.cover)
        assertEquals(Codec.MP3, details.file.codec)
        assertTrue(details.tags.durationMs in 900u..1100u)
    }

    @Test
    fun readCoverIsNullWithoutACover() {
        assertNull(reading { readCover(it) })
    }

    @Test
    fun readingErrorsArriveAsExceptions() {
        assertThrows(TagsException.Io::class.java) { readSongDetails(-1) }
        assertThrows(TagsException.Io::class.java) { readCover(-1) }
    }

    @Test
    fun checkBarMarksWhatTheFileLacks() {
        val details = reading { readSongDetails(it) }
        val result = checkBar(details, true, listOf(BarItem.TITLE, BarItem.COVER), 600u)
        assertEquals(
            listOf(
                ItemCheck(BarItem.TITLE, ItemState.MISSING),
                ItemCheck(BarItem.COVER, ItemState.MISSING),
            ),
            result.items.map { ItemCheck(it.item, it.state) },
        )
        assertFalse(result.meets)
        assertTrue(checkBar(details, true, emptyList(), 600u).meets)
    }

    @Test
    fun checkBarTakesTheFillableItemsAndTheQualityFlag() {
        val details = reading { readSongDetails(it) }
        val items = fillableItems()
        assertEquals(
            listOf(
                BarItem.TITLE,
                BarItem.ARTIST,
                BarItem.ALBUM,
                BarItem.ALBUM_ARTIST,
                BarItem.YEAR,
                BarItem.TRACK_NUMBER,
                BarItem.DISC_NUMBER,
                BarItem.COVER,
                BarItem.BPM,
                BarItem.LOUDNESS,
                BarItem.SUBGENRE,
                BarItem.MOOD,
                BarItem.SYNCED_LYRICS,
            ),
            items,
        )
        assertEquals(items, checkBar(details, true, items, 600u).items.map { it.item })
        val quality = checkBar(details, false, listOf(BarItem.QUALITY), 600u)
        assertEquals(ItemState.MISSING, quality.items.single().state)
        assertFalse(quality.meets)
        assertTrue(checkBar(details, true, listOf(BarItem.QUALITY), 600u).meets)
    }

    @Test
    fun qualityVerdictAndQualityMetAgree() {
        val good =
            qualityVerdict(FileFacts(Codec.FLAC, null, 44_100u, 16u, 2u), DeepCheck.NotChecked)
        assertEquals(Light.GREEN, good.light)
        assertTrue(qualityMet(good))
        val low =
            qualityVerdict(FileFacts(Codec.MP3, 128u, 44_100u, null, 2u), DeepCheck.NotChecked)
        assertTrue(Reason.LowBitrate(128u) in low.reasons)
        assertFalse(qualityMet(low))
    }

    private data class ItemCheck(val item: BarItem, val state: ItemState)
}
