package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CoverDecodingTest {
    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()
    }

    @Test
    fun theSampleSizeIsThePowerOfTwoThatKeepsTheWidthAtLeastTheTarget() {
        assertEquals(1, coverSampleSize(800, 1080))
        assertEquals(1, coverSampleSize(1400, 1080))
        assertEquals(2, coverSampleSize(2200, 1080))
        assertEquals(2, coverSampleSize(3000, 1080))
        assertEquals(4, coverSampleSize(4400, 1080))
        assertEquals(1, coverSampleSize(3000, 0))
    }

    @Test
    fun aLargeCoverIsDecodedSmallerThanItsFileButNotBelowTheTarget() {
        val image = decodeCover(png(3000, 3000), 1080)
        assertNotNull(image)
        assertTrue("width ${image!!.width}", image.width in 1080..1500)
    }

    @Test
    fun aSmallCoverKeepsItsSize() {
        assertEquals(200, decodeCover(png(200, 200), 1080)!!.width)
    }
}
