package ng.tshia.tiggidytaggidy.library

import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * The copies of songs made before a write, in [folder] (`filesDir/safety/`, SPEC-library, "A copy
 * before every write, a check after it"). A copy is made and written back by streaming: songs are
 * tens of MB. [free] is the space the folder's volume can give.
 */
open class SafetyCopies(private val folder: File, private val free: () -> Long) {
    /** Whether [size] bytes and [RESERVE_BYTES] more fit. */
    fun hasRoomFor(size: Long): Boolean = free() >= size + RESERVE_BYTES

    /** A name for a new copy that no other copy has. */
    fun newName(): String = "${System.nanoTime()}-${(Math.random() * 1e9).toLong()}.copy"

    /**
     * Copies the whole of [from] into a new file [name] and returns its length; the copy is deleted
     * again when it cannot be made. [from] is read by position, so its offset stays where it was.
     *
     * @throws IOException when reading or writing fails, or the copy's length is not the source's.
     */
    open fun copy(from: ParcelFileDescriptor, name: String): Long {
        folder.mkdirs()
        val target = File(folder, name)
        try {
            val source = FileInputStream(from.fileDescriptor).channel
            val length = source.size()
            FileOutputStream(target).channel.use { out ->
                var position = 0L
                while (position < length) {
                    val moved = source.transferTo(position, length - position, out)
                    if (moved <= 0) throw IOException("short read at $position of $length")
                    position += moved
                }
                out.force(true)
            }
            if (target.length() != length)
                throw IOException("copy has ${target.length()} of $length")
            return length
        } catch (e: IOException) {
            target.delete()
            throw e
        }
    }

    /**
     * Writes the copy [name] over the whole of [to] (which is emptied first, so a longer fragment
     * does not stay behind). False when the copy is missing or writing fails.
     */
    open fun copyBack(name: String, to: ParcelFileDescriptor): Boolean {
        val file = File(folder, name)
        if (!file.isFile) return false
        return try {
            val out = FileOutputStream(to.fileDescriptor).channel
            FileInputStream(file).channel.use { source ->
                out.truncate(0)
                out.position(0)
                val length = source.size()
                var position = 0L
                while (position < length) {
                    val moved = source.transferTo(position, length - position, out)
                    if (moved <= 0) return false
                    position += moved
                }
            }
            out.force(true)
            // The channel is not closed here: closing it would close the descriptor under the
            // caller.
            out.size() == file.length()
        } catch (_: IOException) {
            false
        }
    }

    /** The copy [name] opened for reading; null when it is not there. */
    fun openRead(name: String): ParcelFileDescriptor? =
        File(folder, name)
            .takeIf { it.isFile }
            ?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }

    /** The copy [name] as a file. */
    fun file(name: String): File = File(folder, name)

    /** Whether the copy [name] is there. */
    fun exists(name: String): Boolean = File(folder, name).isFile

    /** Deletes the copy [name]; nothing happens when it is not there. */
    fun delete(name: String) {
        File(folder, name).delete()
    }

    /** The length of the copy [name], 0 when it is not there. */
    fun length(name: String): Long = File(folder, name).length()

    /** The names of the files in the folder. */
    fun names(): List<String> = folder.list()?.toList().orEmpty()

    companion object {
        /** What must stay free besides the copy itself. */
        const val RESERVE_BYTES = 50L * 1024 * 1024
    }
}

/**
 * What the guard keeps free on the volume besides a song's copy; the library's rule, told to the
 * shell.
 */
const val GUARD_RESERVE_BYTES: Long = SafetyCopies.RESERVE_BYTES
