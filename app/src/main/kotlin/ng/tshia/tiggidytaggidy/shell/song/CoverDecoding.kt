package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * The largest power of two [BitmapFactory] can sample a picture [width] pixels wide down by while
 * it stays at least [target] pixels wide (1 when it is already smaller).
 */
fun coverSampleSize(width: Int, target: Int): Int {
    var sample = 1
    while (target > 0 && width / (sample * 2) >= target) sample *= 2
    return sample
}

/**
 * Decodes the cover's [bytes] with [BitmapFactory], sampled down so that it is not much wider than
 * [targetWidthPx] (a 3000 px cover is never held at full size); null when the bytes are no picture.
 * Call it off the main thread.
 */
fun decodeCover(bytes: ByteArray, targetWidthPx: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options =
        BitmapFactory.Options().apply {
            inSampleSize = coverSampleSize(bounds.outWidth, targetWidthPx)
        }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
