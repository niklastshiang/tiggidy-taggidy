package ng.tshia.tiggidytaggidy.cover

import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import androidx.core.database.sqlite.transaction
import java.io.File
import java.util.UUID
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/**
 * A cover the swipe found and kept: the [candidate] with its picture's bytes, the picture's [hash]
 * and the [width] and [height] it had (null for an archive's front, whose size is not shown).
 */
class Kept(
    val candidate: Candidate,
    val hash: ULong? = null,
    val width: Int? = null,
    val height: Int? = null,
)

/** Where the covers the swipe found are kept for a song (SPEC-cover 13, from release 6 on). */
interface KeptCovers {
    /**
     * The covers kept for [uri] as the file is now ([stamp]); those of another file are dropped.
     */
    fun open(uri: Uri, stamp: FileStamp): List<Kept>

    /** Replaces the archive's and the earlier covers of [uri] by [covers]; the pick stays. */
    fun remember(uri: Uri, stamp: FileStamp, covers: List<Kept>)

    /** Adds [cover] to [uri]'s; a picture the owner picked takes the place of the one before. */
    fun add(uri: Uri, stamp: FileStamp, cover: Kept)
}

/** Keeps nothing. */
object NoKeptCovers : KeptCovers {
    override fun open(uri: Uri, stamp: FileStamp): List<Kept> = emptyList()

    override fun remember(uri: Uri, stamp: FileStamp, covers: List<Kept>) = Unit

    override fun add(uri: Uri, stamp: FileStamp, cover: Kept) = Unit
}

/**
 * The covers the swipe found for a song, kept across a restart (SPEC-cover rule 13, "From release 6
 * on"): their order and facts in the table `covers_found` of the queue's database, each with the
 * stamp of the file it was found for, their pictures as files in [folder]
 * (`filesDir/covers/found/`), named by the row. Archive fronts are the 500 px thumbnails and are
 * fetched in full again when written; a picture the owner picked and a cover the file had earlier
 * have no place to be fetched from again, so they are kept as the 1200 px version a write uses.
 */
class CoversFound(
    private val db: QueueDatabase,
    private val folder: File,
    private val hashOf: (ByteArray) -> ULong? = Pictures::hash,
    private val rename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
    private val prepare: (ByteArray) -> ByteArray? = Pictures::prepared,
) : KeptCovers {
    /** The covers kept for [uri] as the file is now ([stamp]), in the swipe's order. */
    fun recall(uri: Uri, stamp: FileStamp): List<Kept> =
        synchronized(LOCK) {
            db.readableDatabase
                .rawQuery(
                    "SELECT kind, title, year, compilation, path, hash, width, height, thumbnail " +
                        "FROM $TABLE WHERE uri = ? AND $SAME_FILE ORDER BY $ORDER",
                    arrayOf(uri.toString()) + stamp.args(),
                )
                .use { rows ->
                    buildList {
                        while (rows.moveToNext()) rows.toKept()?.let { add(it) }
                    }
                }
        }

    /**
     * The covers kept for [uri] as the file is now; the rows of another stamp are dropped with
     * their pictures: the file changed from outside, no write of the app moved them along.
     */
    override fun open(uri: Uri, stamp: FileStamp): List<Kept> {
        synchronized(LOCK) { dropOtherFiles(uri, stamp) }
        return recall(uri, stamp)
    }

    /**
     * Replaces the archive's and the earlier covers of [uri] kept for [stamp] by [covers]; the
     * owner's pick stays. One transaction: a failure leaves what was kept before. Rows of another
     * stamp are not touched: the caller's stamp may be an old one, the rows may have followed a
     * write meanwhile (only [open] drops them).
     */
    override fun remember(uri: Uri, stamp: FileStamp, covers: List<Kept>) =
        synchronized(LOCK) {
            inTransaction {
                db.writableDatabase.delete(
                    TABLE,
                    "uri = ? AND kind IN ('$ARCHIVE', '$EARLIER') AND $SAME_FILE",
                    arrayOf(uri.toString()) + stamp.args(),
                )
                covers.forEach { insert(uri, stamp, it) }
            }
        }

    /** Adds [cover] to [uri]'s; a picture the owner picked takes the place of the one before. */
    override fun add(uri: Uri, stamp: FileStamp, cover: Kept) =
        synchronized(LOCK) {
            inTransaction {
                if (cover.candidate is Candidate.OwnPicture) {
                    db.writableDatabase.delete(
                        TABLE,
                        "uri = ? AND kind = '$OWN' AND $SAME_FILE",
                        arrayOf(uri.toString()) + stamp.args(),
                    )
                }
                insert(uri, stamp, cover)
            }
        }

    /**
     * Runs [change] as one transaction, then removes the files no row names (also after a failure).
     */
    private fun inTransaction(change: () -> Unit) {
        try {
            db.writableDatabase.transaction { change() }
        } finally {
            removeUnnamedFiles()
        }
    }

    /** The app's own write changed the file from [before] to [after]: the covers go along. */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) = follow(db, uri, before, after)

    /** Drops what is kept for [uri] (Retry, the song gone from the library). */
    fun drop(uri: Uri) =
        synchronized(LOCK) {
            db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
            removeUnnamedFiles()
        }

    /** Forgets every cover of every song: all rows and all pictures ("Delete undo data"). */
    fun deleteAll() =
        synchronized(LOCK) {
            db.writableDatabase.delete(TABLE, null, null)
            removeUnnamedFiles()
        }

    /** The room the pictures take, in bytes. */
    fun bytes(): Long = folder.listFiles()?.sumOf { it.length() } ?: 0L

    /** Drops the rows of [uri] that were found for a file other than [stamp]. */
    private fun dropOtherFiles(uri: Uri, stamp: FileStamp) {
        val rows =
            db.writableDatabase.delete(
                TABLE,
                "uri = ? AND NOT ($SAME_FILE)",
                arrayOf(uri.toString()) + stamp.args(),
            )
        if (rows > 0) removeUnnamedFiles()
    }

    /** Writes [cover]'s picture and its row; a picture that cannot be kept is left out. */
    private fun insert(uri: Uri, stamp: FileStamp, cover: Kept) {
        val (kind, bytes) =
            when (val candidate = cover.candidate) {
                is Candidate.FromArchive -> ARCHIVE to candidate.preview
                is Candidate.OwnPicture -> OWN to prepare(candidate.bytes)
                is Candidate.Earlier -> EARLIER to prepare(candidate.bytes)
                else -> return
            }
        if (bytes == null) return
        folder.mkdirs()
        val name = UUID.randomUUID().toString()
        val part = File(folder, "$name.part")
        part.writeBytes(bytes)
        if (!rename(part, File(folder, name))) {
            part.delete()
            return
        }
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("position", nextPosition(uri))
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        row.put("kind", kind)
        row.put("compilation", 0)
        (cover.candidate as? Candidate.FromArchive)?.let {
            row.put("title", it.title)
            row.put("year", it.year)
            row.put("compilation", if (it.compilation) 1 else 0)
            row.put("path", it.path)
        }
        (cover.hash ?: hashOf(bytes))?.let { row.put("hash", it.toLong()) }
        row.put("width", cover.width)
        row.put("height", cover.height)
        row.put("thumbnail", name)
        db.writableDatabase.insertOrThrow(TABLE, null, row)
    }

    private fun nextPosition(uri: Uri): Int =
        db.readableDatabase
            .rawQuery(
                "SELECT COALESCE(MAX(position), -1) + 1 FROM $TABLE WHERE uri = ?",
                arrayOf(uri.toString()),
            )
            .use {
                it.moveToFirst()
                it.getInt(0)
            }

    /** Removes the files no row names: of rows that went, and of a write that did not end. */
    private fun removeUnnamedFiles() {
        val named =
            db.readableDatabase.rawQuery("SELECT thumbnail FROM $TABLE", null).use { rows ->
                buildSet { while (rows.moveToNext()) add(rows.getString(0)) }
            }
        folder.listFiles()?.filter { it.name !in named }?.forEach { it.delete() }
    }

    private fun Cursor.toKept(): Kept? {
        val bytes = File(folder, getString(8)).takeIf { it.isFile }?.readBytes() ?: return null
        val hash = if (isNull(5)) null else getLong(5).toULong()
        val width = if (isNull(6)) null else getInt(6)
        val height = if (isNull(7)) null else getInt(7)
        val candidate =
            when (getString(0)) {
                ARCHIVE ->
                    Candidate.FromArchive(
                        bytes,
                        getString(4).orEmpty(),
                        getString(1).orEmpty(),
                        if (isNull(2)) null else getInt(2),
                        getInt(3) != 0,
                    )
                EARLIER -> Candidate.Earlier(bytes)
                else -> Candidate.OwnPicture(bytes)
            }
        return Kept(candidate, hash, width, height)
    }

    companion object {
        /**
         * The app's own write changed [uri]'s file from [before] to [after]: the rows go along. The
         * pictures stay where they are, so the rows alone are enough: every path that writes a file
         * moves the memories this way (CLAUDE.md, "Memories").
         */
        fun follow(db: QueueDatabase, uri: Uri, before: FileStamp, after: FileStamp) {
            val moved = ContentValues()
            moved.put("size", after.size)
            moved.put("date_modified", after.dateModified)
            moved.put("generation_modified", after.generationModified)
            synchronized(LOCK) {
                db.writableDatabase.update(
                    TABLE,
                    moved,
                    "uri = ? AND $SAME_FILE",
                    arrayOf(uri.toString()) + before.args(),
                )
            }
        }

        private fun FileStamp.args() =
            arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

        private const val TABLE = "covers_found"
        private const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
        private const val ARCHIVE = "archive"
        private const val EARLIER = "earlier"
        private const val OWN = "own"
        private const val ORDER =
            "CASE kind WHEN '$ARCHIVE' THEN 0 WHEN '$EARLIER' THEN 1 ELSE 2 END, position"

        /** The app, the job and the service run in one process: one lock for the rows and files. */
        private val LOCK = Any()
    }
}
