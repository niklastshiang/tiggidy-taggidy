package ng.tshia.tiggidytaggidy.cover

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.isTooLarge
import ng.tshia.tiggidytaggidy.core.samePicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Reading, comparing and shrinking pictures with Android's decoder (SPEC-cover rules 5 and 6). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    private fun bitmap(width: Int, height: Int, color: (Int, Int) -> Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) for (x in 0 until width) bitmap.setPixel(x, y, color(x, y))
        return bitmap
    }

    private fun Bitmap.encode(format: Bitmap.CompressFormat, quality: Int = 100): ByteArray =
        ByteArrayOutputStream().also { compress(format, quality, it) }.toByteArray()

    /** Brighter to the right. */
    private fun gradient(width: Int, height: Int) =
        bitmap(width, height) { x, _ ->
            val v = x * 255 / (width - 1)
            Color.rgb(v, v, v)
        }

    /** Noise that does not compress: [seed] makes it the same each run. */
    private fun noise(width: Int, height: Int, seed: Int = 1): Bitmap {
        val random = Random(seed)
        return bitmap(width, height) { _, _ ->
            Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
        }
    }

    private fun size(bytes: ByteArray): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return options.outWidth to options.outHeight
    }

    private fun isJpeg(bytes: ByteArray) =
        bytes.size > 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

    @Test
    fun theFactsAreTheSizeAndTheBytes() {
        val png = gradient(300, 200).encode(Bitmap.CompressFormat.PNG)
        val facts = Pictures.facts(png)
        assertEquals(300u, facts?.width)
        assertEquals(200u, facts?.height)
        assertEquals(png.size.toULong(), facts?.bytes)
        assertNull(Pictures.facts(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun aLargePictureIsScaledTo1200OnItsLongerSideAsJpeg() {
        val png = gradient(2400, 1600).encode(Bitmap.CompressFormat.PNG)
        val shrunk = checkNotNull(Pictures.shrink(png))
        assertEquals(1200 to 800, size(shrunk))
        assertTrue(isJpeg(shrunk))
    }

    @Test
    fun aTallPictureKeepsItsRatioToo() {
        val png = gradient(1000, 3000).encode(Bitmap.CompressFormat.PNG)
        assertEquals(400 to 1200, size(Pictures.shrink(png)!!))
    }

    @Test
    fun aPictureOf1200OverOneMegabyteIsOnlyReencodedAtALowerQuality() {
        // Noise: 5 MB as PNG, 1.19 MB as JPEG at 90, 0.83 MB at 75 (measured).
        val bitmap = noise(1200, 1200)
        val png = bitmap.encode(Bitmap.CompressFormat.PNG)
        val shrunk = checkNotNull(Pictures.shrink(png))
        assertEquals(1200 to 1200, size(shrunk))
        assertTrue(isJpeg(shrunk))
        assertTrue(shrunk.size <= Pictures.MAX_BYTES)
        assertTrue(bitmap.encode(Bitmap.CompressFormat.JPEG, 90).size > Pictures.MAX_BYTES)
    }

    @Test
    fun aLargeHeavyPictureIsScaledAndUnderOneMegabyte() {
        val png = noise(2000, 2000, seed = 2).encode(Bitmap.CompressFormat.PNG)
        val shrunk = checkNotNull(Pictures.shrink(png))
        assertEquals(1200 to 1200, size(shrunk))
        assertTrue(shrunk.size <= Pictures.MAX_BYTES)
    }

    @Test
    fun aPictureThatCannotBeReadIsNotShrunk() {
        assertNull(Pictures.shrink(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun theGreyVersionRisesWhereThePictureGetsBrighter() {
        val rising = gradient(500, 500).encode(Bitmap.CompressFormat.PNG)
        assertEquals(ULong.MAX_VALUE, Pictures.hash(rising))
        val falling =
            bitmap(500, 500) { x, _ ->
                val v = 255 - x * 255 / 499
                Color.rgb(v, v, v)
            }
        assertEquals(0uL, Pictures.hash(falling.encode(Bitmap.CompressFormat.PNG)))
        assertNull(Pictures.hash(byteArrayOf(1, 2, 3)))
    }

    /** A cover-like picture: coarse fields of colour, different for each [seed]. */
    private fun blocks(seed: Int, side: Int = 600): Bitmap {
        val random = Random(seed)
        val fields =
            List(36) { Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        return bitmap(side, side) { x, y -> fields[(y * 6 / side) * 6 + x * 6 / side] }
    }

    @Test
    fun theSamePictureInTwoSizesAndAsJpegIsTheSame() {
        val cover = blocks(seed = 3)
        val large = cover.encode(Bitmap.CompressFormat.PNG)
        val small =
            Bitmap.createScaledBitmap(cover, 250, 250, true).encode(Bitmap.CompressFormat.JPEG, 80)
        val a = checkNotNull(Pictures.hash(large))
        val b = checkNotNull(Pictures.hash(small))
        assertTrue("${(a xor b).countOneBits()} bits apart", samePicture(a, b))
        for (seed in 4..8) {
            val other = checkNotNull(Pictures.hash(blocks(seed).encode(Bitmap.CompressFormat.PNG)))
            assertFalse("seed $seed", samePicture(a, other))
        }
    }

    /**
     * A cover-like picture with fine detail over its fields, as print, hair or text have: pixels up
     * to 90 brighter or darker than their field.
     */
    private fun detailed(seed: Int, side: Int): Bitmap {
        val random = Random(seed)
        val fields = List(36) { random.nextInt(90, 166) }
        return bitmap(side, side) { x, y ->
            val v = fields[(y * 6 / side) * 6 + x * 6 / side] + random.nextInt(-90, 91)
            Color.rgb(v, v, v)
        }
    }

    @Test
    fun fineDetailDoesNotMakeTheSamePictureAnother() {
        for (seed in 1..8) {
            val cover = detailed(seed, side = 1200)
            val small = cover.scale(600, 600).scale(300, 300).scale(250, 250)
            val a = checkNotNull(Pictures.hash(cover.encode(Bitmap.CompressFormat.JPEG, 90)))
            val b = checkNotNull(Pictures.hash(small.encode(Bitmap.CompressFormat.JPEG, 80)))
            val apart = (a xor b).countOneBits()
            assertTrue("seed $seed: $apart bits apart", samePicture(a, b))
        }
    }

    @Test
    fun aPictureNarrowerThanTheGreyVersionHasAHashToo() {
        val narrow = gradient(4, 400).encode(Bitmap.CompressFormat.PNG)
        assertNotNull(Pictures.hash(narrow))
        assertNotNull(Pictures.hash(gradient(2000, 3).encode(Bitmap.CompressFormat.PNG)))
    }

    @Test
    fun theLimitsAreTheCoresOwn() {
        val side = Pictures.MAX_SIDE.toUInt()
        val bytes = Pictures.MAX_BYTES.toULong()
        assertFalse(isTooLarge(Picture(side, side, bytes)))
        assertTrue(isTooLarge(Picture(side + 1u, side, bytes)))
        assertTrue(isTooLarge(Picture(side, side, bytes + 1u)))
    }
}
