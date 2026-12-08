package ng.tshia.tiggidytaggidy.cover

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.isTooLarge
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

    /** The longer side a picture is decoded at, at least, before its cells are averaged. */
    private const val HASHED_SIDE = 144

    /** The picture's size and bytes; null when Android cannot read it. */
    fun facts(bytes: ByteArray): Picture? {
        val (width, height) = bounds(bytes) ?: return null
        return Picture(width.toUInt(), height.toUInt(), bytes.size.toULong())
    }

    /**
     * The difference hash of the picture's grey 9 × 8 version; null when it cannot be read. Each of
     * the 72 values is the mean of the pixels it stands for: `Bitmap.scale` reads only a few of
     * them, so fine detail gave one cover another hash in every size (measured over the archive's
     * covers, SPEC-cover rule 5).
     */
    fun hash(bytes: ByteArray): ULong? {
        val (width, height) = bounds(bytes) ?: return null
        val decoded = decode(bytes, sampleFor(width, height, HASHED_SIDE)) ?: return null
        val pixels = IntArray(decoded.width * decoded.height)
        decoded.getPixels(pixels, 0, decoded.width, 0, 0, decoded.width, decoded.height)
        val grey = ByteArray(HASH_WIDTH * HASH_HEIGHT)
        for (row in 0 until HASH_HEIGHT) {
            val ys = cell(row, HASH_HEIGHT, decoded.height)
            for (column in 0 until HASH_WIDTH) {
                val xs = cell(column, HASH_WIDTH, decoded.width)
                val sum = ys.sumOf { y -> xs.sumOf { x -> luma(pixels[y * decoded.width + x]) } }
                val count = ys.count() * xs.count()
                grey[row * HASH_WIDTH + column] = (sum / count / LUMA_SUM).toByte()
            }
        }
        return pictureHash(grey)
    }

    /** The pixels of [size] that cell [index] of [cells] stands for; at least one. */
    private fun cell(index: Int, cells: Int, size: Int): IntRange {
        val from = index * size / cells
        return from until maxOf(from + 1, (index + 1) * size / cells)
    }

    private fun luma(pixel: Int): Long =
        LUMA_R * Color.red(pixel) + LUMA_G * Color.green(pixel) + LUMA_B * Color.blue(pixel)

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

    /** Whether the core writes [bytes] as a cover: JPEG or PNG, by their first bytes. */
    fun isWritable(bytes: ByteArray): Boolean = JPEG.startsIn(bytes) || PNG.startsIn(bytes)

    /**
     * The picture as it may be written (rules 6 and 7): as it is when it is a JPEG or PNG that is
     * not too large, else made a JPEG within the limits; null when it cannot be.
     */
    fun prepared(bytes: ByteArray): ByteArray? {
        val picture = facts(bytes) ?: return null
        return if (isTooLarge(picture) || !isWritable(bytes)) shrink(bytes) else bytes
    }

    private fun ByteArray.startsIn(bytes: ByteArray) =
        bytes.size >= size && indices.all { bytes[it] == this[it] }

    private val JPEG = byteArrayOf(-1, -40, -1)
    private val PNG = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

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

    private const val LUMA_R = 299L
    private const val LUMA_G = 587L
    private const val LUMA_B = 114L
    private const val LUMA_SUM = 1000L
}
