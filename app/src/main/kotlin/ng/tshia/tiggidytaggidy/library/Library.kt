package ng.tshia.tiggidytaggidy.library

import android.app.ActivityOptions
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

/**
 * What identifies a file's content at a moment: size, `DATE_MODIFIED` and `GENERATION_MODIFIED`.
 */
data class FileStamp(val size: Long, val dateModified: Long, val generationModified: Long)

/** A song opened read-only, with its [stamp] at that moment; [close] closes the descriptor. */
class OpenedSong(val song: Song, val descriptor: ParcelFileDescriptor, val stamp: FileStamp) :
    Closeable {
    override fun close() = descriptor.close()
}

/**
 * What `pipeline` wants written for [song]: [edit] changes the open read-write descriptor, and
 * [stamp] is the one from reading.
 */
class SongResult(val song: Song, val stamp: FileStamp, val edit: (ParcelFileDescriptor) -> Unit)

/** What became of one song of a batch. */
enum class WriteResult {
    /** The edit ran. */
    WRITTEN,

    /** The file changed since it was read; nothing was written. */
    CHANGED,

    /** The file is gone; nothing was written. */
    GONE,

    /** Write access was not granted in time. */
    REFUSED,

    /** The edit threw. */
    FAILED,
}

/** The result of each song of a batch, by URI. */
data class WriteOutcome(val results: Map<Uri, WriteResult>)

/** What the library offers `pipeline` for reading and writing files. */
interface Library {
    /** Opens [song] read-only; the caller closes the result. Throws when the song is gone. */
    fun openForReading(song: Song): OpenedSong

    /** Writes a batch with one write request; see [WriteResult]. */
    suspend fun write(batch: List<SongResult>): WriteOutcome
}

/** The thin boundary to the media store, so [MediaLibrary] runs without a device. */
interface MediaFiles {
    /** The current stamp of [uri], or null when the file is gone. */
    fun stamp(uri: Uri): FileStamp?

    /** Opens [uri] read-only. */
    fun openRead(uri: Uri): ParcelFileDescriptor

    /** Asks for write access to [uris] in one request. */
    fun requestWriteAccess(uris: List<Uri>)

    /** Opens [uri] `"rw"`, or returns null while write access is refused. */
    fun openWrite(uri: Uri): ParcelFileDescriptor?
}

/** [Library] on top of [MediaFiles]; [pause] waits between tries to open for writing. */
class MediaLibrary(
    private val files: MediaFiles,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) : Library {

    override fun openForReading(song: Song): OpenedSong {
        val stamp = checkNotNull(files.stamp(song.uri)) { "gone: ${song.uri}" }
        return OpenedSong(song, files.openRead(song.uri), stamp)
    }

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        if (batch.isEmpty()) return WriteOutcome(emptyMap())
        files.requestWriteAccess(batch.map { it.song.uri })
        return WriteOutcome(batch.associate { it.song.uri to writeOne(it) })
    }

    private suspend fun writeOne(result: SongResult): WriteResult {
        val uri = result.song.uri
        val descriptor = openWithRetries(uri) ?: return WriteResult.REFUSED
        return descriptor.use {
            val now = files.stamp(uri)
            when {
                now == null -> WriteResult.GONE
                now != result.stamp -> WriteResult.CHANGED
                else -> edit(result, descriptor)
            }
        }
    }

    private fun edit(result: SongResult, descriptor: ParcelFileDescriptor): WriteResult =
        try {
            result.edit(descriptor)
            WriteResult.WRITTEN
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "edit of ${result.song.uri} failed: $e")
            WriteResult.FAILED
        }

    /** Tries up to [TRIES] times, once a second, while the grant arrives. */
    private suspend fun openWithRetries(uri: Uri): ParcelFileDescriptor? {
        repeat(TRIES) { attempt ->
            files.openWrite(uri)?.let {
                return it
            }
            if (attempt < TRIES - 1) pause(RETRY_MS)
        }
        return null
    }

    private companion object {
        const val TAG = "TiggidyLibrary"
        const val TRIES = 10
        const val RETRY_MS = 1000L
    }
}

/** The media store of the phone; a failed send of the write request is logged, not thrown. */
class MediaStoreFiles(private val context: Context) : MediaFiles {
    private val resolver = context.contentResolver

    override fun stamp(uri: Uri): FileStamp? =
        resolver
            .query(
                uri,
                arrayOf(
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.GENERATION_MODIFIED,
                ),
                null,
                null,
                null,
            )
            ?.use {
                if (it.moveToFirst()) FileStamp(it.getLong(0), it.getLong(1), it.getLong(2))
                else null
            }

    override fun openRead(uri: Uri): ParcelFileDescriptor =
        checkNotNull(resolver.openFileDescriptor(uri, "r")) { "cannot open: $uri" }

    override fun requestWriteAccess(uris: List<Uri>) {
        val request = MediaStore.createWriteRequest(resolver, uris)
        try {
            request.send(context, 0, null, null, null, null, sendOptions())
        } catch (e: android.app.PendingIntent.CanceledException) {
            Log.w("TiggidyLibrary", "send of the write request failed: $e")
        }
    }

    /**
     * Lets the request's activity start from the background. The spike used the constant that is
     * deprecated since API 36, and its alternatives before 36 are deprecated too, so older systems
     * get no option (the owner's phone runs 17).
     */
    private fun sendOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS,
                )
                .toBundle()
        } else {
            null
        }

    override fun openWrite(uri: Uri): ParcelFileDescriptor? =
        try {
            resolver.openFileDescriptor(uri, "rw")
        } catch (_: SecurityException) {
            null
        }
}

/** Reads byte 0 and writes it back at offset 0 (the spike's test edit); does nothing if empty. */
fun rewriteFirstByte(descriptor: ParcelFileDescriptor) {
    val byte = ByteBuffer.allocate(1)
    // The channels are not closed here: closing one would close the descriptor under the caller.
    FileInputStream(descriptor.fileDescriptor).channel.read(byte, 0)
    byte.flip()
    if (!byte.hasRemaining()) return
    FileOutputStream(descriptor.fileDescriptor).channel.write(byte, 0)
}
