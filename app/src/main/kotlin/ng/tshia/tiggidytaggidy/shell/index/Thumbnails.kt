package ng.tshia.tiggidytaggidy.shell.index

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import java.io.File
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.library.FileStamp

/** The small cover files of the list (SPEC-app-shell, decision 9); named by file in a folder. */
interface Thumbnails {
    /** Writes the thumbnail of [cover] (the cover file's bytes) as [name]; false when it fails. */
    fun create(cover: ByteArray, name: String): Boolean

    /** Removes the file [name]; a missing file is ignored. */
    fun delete(name: String)
}

/**
 * The name of the thumbnail of [uri] as the file is ([stamp]): a changed file gets a new name, so
 * the old thumbnail can be told from it and removed.
 */
fun thumbnailName(uri: Uri, stamp: FileStamp): String {
    val key = "$uri|${stamp.size}|${stamp.dateModified}|${stamp.generationModified}"
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    return digest.take(HASH_BYTES).joinToString("") { "%02x".format(it) } + ".webp"
}

private const val HASH_BYTES = 12

/**
 * [Thumbnails] in [folder] (the app's cache): the cover is decoded sampled down, so a 3000 px cover
 * is never held at full size, cut square from the centre and scaled to [sizePx].
 */
class CacheThumbnails(private val folder: File, private val sizePx: Int) : Thumbnails {

    override fun create(cover: ByteArray, name: String): Boolean {
        val bitmap = decode(cover) ?: return false
        val square = centreSquare(bitmap)
        val file = File(folder, name)
        return try {
            folder.mkdirs()
            file
                .outputStream()
                .use { square.compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, it) }
                .also { if (!it) file.delete() }
        } catch (e: java.io.IOException) {
            file.delete()
            false
        }
    }

    override fun delete(name: String) {
        File(folder, name).delete()
    }

    private fun decode(cover: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(cover, 0, cover.size, bounds)
        val shorter = minOf(bounds.outWidth, bounds.outHeight)
        if (shorter <= 0) return null
        var sample = 1
        while (shorter / (sample * 2) >= sizePx) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(cover, 0, cover.size, options)
    }

    private fun centreSquare(bitmap: Bitmap): Bitmap {
        val side = minOf(bitmap.width, bitmap.height)
        val cut =
            Bitmap.createBitmap(
                bitmap,
                (bitmap.width - side) / 2,
                (bitmap.height - side) / 2,
                side,
                side,
            )
        return cut.scale(sizePx, sizePx)
    }

    private companion object {
        const val QUALITY = 80
    }
}
