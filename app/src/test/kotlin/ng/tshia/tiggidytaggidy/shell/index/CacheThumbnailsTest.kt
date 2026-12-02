package ng.tshia.tiggidytaggidy.shell.index

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import ng.tshia.tiggidytaggidy.library.FileStamp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CacheThumbnailsTest {
    private val folder = Files.createTempDirectory("thumbs").toFile()
    private val thumbnails = CacheThumbnails(File(folder, "sub"), 64)

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()
    }

    @Test
    fun aWideCoverBecomesASmallSquareFile() {
        assertTrue(thumbnails.create(png(400, 200), "a.webp"))
        val file = File(folder, "sub/a.webp")
        assertTrue(file.length() > 0)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        assertEquals(64, bounds.outWidth)
        assertEquals(64, bounds.outHeight)
    }

    @Test
    fun aLargeCoverIsSampledDownBeforeItIsCut() {
        assertTrue(thumbnails.create(png(3000, 3000), "big.webp"))
        assertTrue(File(folder, "sub/big.webp").exists())
    }

    @Test
    fun aFileThatCannotBeWrittenIsReportedAsFailed() {
        File(folder, "sub").mkdirs()
        File(folder, "sub/blocked.webp").mkdirs()
        assertFalse(thumbnails.create(png(100, 100), "blocked.webp"))
    }

    @Test
    fun deleteRemovesTheFileAndIgnoresAMissingOne() {
        thumbnails.create(png(100, 100), "d.webp")
        thumbnails.delete("d.webp")
        thumbnails.delete("never.webp")
        assertFalse(File(folder, "sub/d.webp").exists())
    }

    @Test
    fun theNameChangesWithTheStampAndTheUri() {
        val uri = Uri.parse("content://media/external/audio/media/1")
        val stamp = FileStamp(1, 2, 3)
        assertEquals(thumbnailName(uri, stamp), thumbnailName(uri, stamp))
        assertNotEquals(thumbnailName(uri, stamp), thumbnailName(uri, stamp.copy(size = 2)))
        assertNotEquals(
            thumbnailName(uri, stamp),
            thumbnailName(Uri.parse("content://media/external/audio/media/2"), stamp),
        )
        assertTrue(thumbnailName(uri, stamp).endsWith(".webp"))
    }
}
