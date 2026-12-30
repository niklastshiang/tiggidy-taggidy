package ng.tshia.tiggidytaggidy.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate

/** The name a new backup is offered under. */
fun backupName(day: LocalDate): String = "tiggidy-taggidy-$day.json"

/** The backup's file where the owner put it, through Android's file picker (SPEC-backup 4). */
class BackupFiles(private val resolver: ContentResolver) {

    /**
     * Writes [bytes] to [uri] and reads them back; one that did not arrive whole is deleted. Says
     * whether it is there.
     */
    fun write(uri: Uri, bytes: ByteArray): Boolean {
        val whole =
            try {
                // "wt": a file that is replaced by a shorter one keeps none of its old end.
                val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
                out.use { it.write(bytes) }
                open(uri).use { it.readNBytes(bytes.size + 1) }.contentEquals(bytes)
            } catch (e: IOException) {
                notDone("written", e)
            } catch (e: RuntimeException) {
                // What a provider of another app throws: SecurityException, IllegalState and so on.
                notDone("written", e)
            }
        if (!whole) delete(uri)
        return whole
    }

    /** What is at [uri], up to one byte more than a backup may have; null when it is unreadable. */
    fun read(uri: Uri): ByteArray? =
        try {
            open(uri).use { it.readNBytes(BackupCodec.MAX_BYTES + 1) }
        } catch (e: IOException) {
            notDone("read", e)
            null
        } catch (e: RuntimeException) {
            notDone("read", e)
            null
        }

    private fun open(uri: Uri): InputStream =
        resolver.openInputStream(uri) ?: throw IOException("no stream")

    /** Deletes what the file picker made at [uri] for a backup that was not written. */
    fun delete(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: IOException) {
            notDone("deleted", e)
        } catch (e: RuntimeException) {
            notDone("deleted", e)
        }
    }

    private fun notDone(what: String, e: Exception): Boolean {
        Log.w("TiggidyBackup", "the backup could not be $what: ${e.javaClass.simpleName}")
        return false
    }
}
