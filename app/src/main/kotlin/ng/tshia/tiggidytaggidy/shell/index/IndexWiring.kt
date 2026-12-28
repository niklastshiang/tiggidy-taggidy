package ng.tshia.tiggidytaggidy.shell.index

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.quality.QualityMemory

/** The side of a list thumbnail in dp (SPEC-app-shell, decision 9). */
const val THUMBNAIL_DP = 64

/** The `DATE_ADDED` of [uri] in the media index (seconds), or null when there is no row. */
fun mediaStoreDateAdded(context: Context, uri: Uri): Long? =
    context.contentResolver
        .query(uri, arrayOf(MediaStore.Audio.Media.DATE_ADDED), null, null, null)
        ?.use { if (it.moveToFirst()) it.getLong(0) else null }

/** The folder of the list's thumbnails in the app's cache. */
fun thumbnailFolder(context: Context) = File(context.cacheDir, "thumbnails")

/**
 * What the app forgets of a song that is gone from the library: the covers the swipe found, its
 * quality memory and fingerprint, and its suggestions and noes (SPEC-suggestions 13).
 */
fun goneFollow(context: Context, database: QueueDatabase): (Uri, Boolean) -> Unit =
    { uri, reallyGone ->
        CoversFound(database, File(context.filesDir, "covers/found")).drop(uri)
        QualityMemory(database).forget(uri)
        SoundPrintMemory(database).forget(uri)
        // A file that only left the scope still exists: its suggestions and the owner's noes stay.
        if (reallyGone) {
            suggestionStore(context, database).forget(uri)
            Declined(database).forget(uri)
        }
    }

/** The indexer on the real library, media index, queue and the app's cache. */
fun songIndexer(context: Context): SongIndexer {
    val database = QueueDatabase.shared(context)
    val queue = SongQueue(database)
    val files = MediaStoreFiles(context)
    val sizePx = (THUMBNAIL_DP * context.resources.displayMetrics.density).toInt()
    return SongIndexer(
        MediaLibrary(files, queue, writeGuard(context)),
        SongIndex(database),
        CacheThumbnails(thumbnailFolder(context), sizePx),
        files::stamp,
        { mediaStoreDateAdded(context, it) },
        queue::origin,
        onGone = goneFollow(context, database),
        leftOut = queue::leftOut,
    )
}
