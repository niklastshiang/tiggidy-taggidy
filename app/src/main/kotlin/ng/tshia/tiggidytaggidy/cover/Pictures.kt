package ng.tshia.tiggidytaggidy.cover

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.get
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.pictureHash

/** Reads, compares and shrinks pictures with Android's decoder (SPEC-cover rules 5 and 6). */
object Pictures {
    /** The longer side a kept cover may have, as the core's `is_too_large` counts. */
    const val MAX_SIDE = 1200

    /** The bytes a kept cover may have, as the core's `is_too_large` counts. */
    const val MAX_BYTES = 1_000_000

    private val QUALITIES = listOf(90, 85, 80, 75)
    private const val HASH_WIDTH = 9
    private const val HASH_HEIGHT = 8

    /** The picture's size and bytes; null when Android cannot read it. */
    fun facts(bytes: ByteArray): Picture? {
        val (width, height) = bounds(bytes) ?: return null
        return Picture(width.toUInt(), height.toUInt(), bytes.size.toULong())
    }

    /** The difference hash of the picture's grey 9 × 8 version; null when it cannot be read. */
    fun hash(bytes: ByteArray): ULong? {
        val (width, height) = bounds(bytes) ?: return null
        val decoded = decode(bytes, sampleFor(width, height, HASH_WIDTH * 4)) ?: return null
        val small = decoded.scale(HASH_WIDTH, HASH_HEIGHT)
        val grey = ByteArray(HASH_WIDTH * HASH_HEIGHT)
        for (y in 0 until HASH_HEIGHT) {
            for (x in 0 until HASH_WIDTH) {
                val pixel = small[x, y]
                val luma =
                    (LUMA_R * Color.red(pixel) +
                        LUMA_G * Color.green(pixel) +
                        LUMA_B * Color.blue(pixel)) / LUMA_SUM
                grey[y * HASH_WIDTH + x] = luma.toByte()
            }
        }
        return pictureHash(grey)
    }

    /**
     * The picture made smaller (rule 6): at most [MAX_SIDE] on its longer side, the ratio kept, as
     * JPEG at quality 90, else 85, 80, 75 until it is at most [MAX_BYTES]. Null when it cannot be
     * read or is over the limit even at 75 (it is then left as it is).
     */
    fun shrink(bytes: ByteArray): ByteArray? {
        val (width, height) = bounds(bytes) ?: return null
        val longer = maxOf(width, height)
        val decoded = decode(bytes, sampleFor(width, height, MAX_SIDE)) ?: return null
        val scaled =
            if (longer > MAX_SIDE) {
                val factor = MAX_SIDE.toDouble() / longer
                decoded.scale(
                    Math.round(width * factor).toInt().coerceAtLeast(1),
                    Math.round(height * factor).toInt().coerceAtLeast(1),
                )
            } else {
                decoded
            }
        return QUALITIES.asSequence()
            .map { quality ->
                ByteArrayOutputStream()
                    .also { scaled.compress(Bitmap.CompressFormat.JPEG, quality, it) }
                    .toByteArray()
            }
            .firstOrNull { it.size <= MAX_BYTES }
    }

    private fun bounds(bytes: ByteArray): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return (options.outWidth to options.outHeight).takeIf { it.first > 0 && it.second > 0 }
    }

    /** The largest power of two that keeps the decoded longer side at least [target]. */
    private fun sampleFor(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= target) sample *= 2
        return sample
    }

    private fun decode(bytes: ByteArray, sample: Int): Bitmap? =
        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )

    private const val LUMA_R = 299
    private const val LUMA_G = 587
    private const val LUMA_B = 114
    private const val LUMA_SUM = 1000
}
