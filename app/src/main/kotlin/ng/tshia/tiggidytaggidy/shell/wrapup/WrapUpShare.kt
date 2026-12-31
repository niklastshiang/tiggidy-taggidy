package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.Locale
import ng.tshia.tiggidytaggidy.R

/**
 * The two shapes a page is shared in (SPEC-wrap-up 16), in pixels. [clear] is left without text at
 * the top and the bottom: there the apps lay their own signs over a story. Sizes from
 * buffer.com/resources/social-media-image-sizes, read on 2026-12-31.
 */
enum class PictureShape(val width: Int, val height: Int, val clear: Int) {
    /** 9:16: the stories of Instagram, Facebook, WhatsApp and Snapchat, and TikTok. */
    STORY(1080, 1920, 310),

    /** 4:5: a post on Instagram, Threads, Bluesky, Mastodon, X, Facebook and LinkedIn. */
    POST(1080, 1350, 40),
}

/** The name of the file for a picture of [page]; the app it is shared with may show it. */
internal fun pictureName(year: Int, page: WrapPage, shape: PictureShape): String =
    "wrap-up-$year-${page.name}-${shape.name}.jpg".lowercase(Locale.ROOT)

/**
 * Writes [picture] as [name] into the app's cache in place of those of the times before. A JPEG: a
 * gradient as PNG can be larger than the 1 MB Bluesky takes.
 */
@Throws(IOException::class)
internal fun writePicture(context: Context, picture: Bitmap, name: String): File {
    val folder = File(context.cacheDir, FOLDER)
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException("no folder $folder")
    for (old in folder.listFiles().orEmpty()) {
        // The app the last one was shared with may read it only now.
        val inUse = System.currentTimeMillis() - old.lastModified() < IN_USE_MS
        if (old.name != name && !inUse && !old.delete()) Log.w("WrapUp", "$old stays")
    }
    val file = File(folder, name)
    file.outputStream().use {
        if (!picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) {
            throw IOException("$file could not be written")
        }
    }
    return file
}

/** Hands [file] to Android's share sheet; false when the phone has none. */
internal fun sharePicture(context: Context, file: File): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.pictures", file)
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The share sheet itself draws a preview: it reads the picture through this.
    send.clipData = ClipData.newRawUri(null, uri)
    return try {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.wrap_share)),
        )
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("WrapUp", "nothing to share with: $e", e)
        false
    }
}

private const val FOLDER = "wrap-up"
private const val QUALITY = 94
private const val IN_USE_MS = 60 * 60_000L
