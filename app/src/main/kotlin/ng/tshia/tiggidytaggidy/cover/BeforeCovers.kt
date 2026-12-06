package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import java.io.File
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.library.SongUndoExtras

/**
 * The cover each song had before the app first changed it (SPEC-cover rule 9), one file per song in
 * [folder] (`filesDir/covers/before/`), named by the SHA-256 of the song's URI. It is the swipe's
 * "Before the app" and undo data: counted with it ([bytes]) and deleted with it.
 */
class BeforeCovers(private val folder: File) : SongUndoExtras {
    /** Keeps [bytes] as the cover of [uri] before the app, unless one is kept already. */
    fun keep(uri: Uri, bytes: ByteArray?) {
        if (bytes == null) return
        val file = fileOf(uri)
        if (file.exists()) return
        folder.mkdirs()
        val part = File(folder, "${file.name}.part")
        part.writeBytes(bytes)
        part.renameTo(file)
    }

    /** The cover of [uri] before the app, if one is kept. */
    fun get(uri: Uri): ByteArray? = fileOf(uri).takeIf { it.isFile }?.readBytes()

    /** Drops the cover kept for [uri]. */
    override fun delete(uri: Uri) {
        fileOf(uri).delete()
    }

    /** Drops every kept cover ("Delete undo data"). */
    override fun deleteAll() {
        folder.listFiles()?.forEach { it.delete() }
    }

    /** The room the kept covers take, in bytes. */
    override fun bytes(): Long = folder.listFiles()?.sumOf { it.length() } ?: 0L

    /** Drops the covers of every song not in [uris] (songs without an undo step left). */
    override fun retainOnly(uris: Set<Uri>) {
        val kept = uris.map { fileOf(it).name }.toSet()
        folder.listFiles()?.filter { it.name !in kept }?.forEach { it.delete() }
    }

    private fun fileOf(uri: Uri): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
        return File(folder, digest.joinToString("") { "%02x".format(it) })
    }
}
