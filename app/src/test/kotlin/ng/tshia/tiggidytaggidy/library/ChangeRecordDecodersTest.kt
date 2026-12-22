package ng.tshia.tiggidytaggidy.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The platform's decoder behind the thumbnails: every answer it can give for a cover that is JPEG,
 * PNG, something else, nothing, or huge (SPEC-changes-shown 13). Memory is bounded by sampling.
 */
@RunWith(RobolectricTestRunner::class)
class ChangeRecordDecodersTest {
    private fun picture(format: Bitmap.CompressFormat, width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        return ByteArrayOutputStream().also { bitmap.compress(format, 90, it) }.toByteArray()
    }

    private fun sizeOf(jpeg: ByteArray): Pair<Int, Int> =
        BitmapFactory.Options()
            .apply { inJustDecodeBounds = true }
            .also { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, it) }
            .let { it.outWidth to it.outHeight }

    @Test
    fun aJpegAndAPngBecomeAJpegOf96PixelsOnTheLongerEdge() {
        for (format in listOf(Bitmap.CompressFormat.JPEG, Bitmap.CompressFormat.PNG)) {
            val thumb = Thumbnails.PLATFORM.of(picture(format, 1_200, 600))
            assertNotNull(thumb)
            assertEquals(0xFF.toByte(), thumb!![0])
            assertEquals(0xD8.toByte(), thumb[1])
            assertEquals(96 to 48, sizeOf(thumb))
            assertTrue(thumb.size <= ChangeRecords.THUMB_LIMIT)
        }
    }

    @Test
    fun aSmallPictureIsNotMadeLarger() {
        assertEquals(
            40 to 40,
            sizeOf(Thumbnails.PLATFORM.of(picture(Bitmap.CompressFormat.PNG, 40, 40))!!),
        )
    }

    @Test
    fun bytesThatAreNoPictureNeverThrowAndNeverGiveAnythingButAJpeg() {
        // Robolectric's decoder is not the phone's: it makes a bitmap of anything. What is held
        // here is the contract: no exception, and a result is a JPEG within the limit.
        val cut = picture(Bitmap.CompressFormat.JPEG, 800, 800).let { it.copyOf(it.size / 4) }
        for (bytes in listOf(ByteArray(0), "not a picture at all".toByteArray(), cut)) {
            val thumb = Thumbnails.PLATFORM.of(bytes)
            if (thumb != null) {
                assertEquals(0xFF.toByte(), thumb[0])
                assertTrue(thumb.size <= ChangeRecords.THUMB_LIMIT)
            }
        }
    }

    private fun chunk(kind: String, body: ByteArray): ByteArray {
        val crc =
            CRC32().apply {
                update(kind.toByteArray())
                update(body)
            }
        return ByteBuffer.allocate(12 + body.size)
            .putInt(body.size)
            .put(kind.toByteArray())
            .put(body)
            .putInt(crc.value.toInt())
            .array()
    }

    @Test
    fun aHeaderThatSays20000By20000WithoutTheDataIsNeitherDecodedWholeNorACrash() {
        val header =
            ByteBuffer.allocate(13)
                .putInt(20_000)
                .putInt(20_000)
                .put(8)
                .put(6)
                .put(0)
                .put(0)
                .put(0)
                .array()
        val png =
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
                chunk("IHDR", header) +
                chunk("IEND", ByteArray(0))
        // Whatever the decoder answers, it answers with null or a small picture, and it returns.
        val thumb = Thumbnails.PLATFORM.of(png)
        if (thumb != null) assertTrue(sizeOf(thumb).first <= 96)
    }
}
