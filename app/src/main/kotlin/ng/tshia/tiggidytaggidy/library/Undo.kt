package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.database.sqlite.transaction
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** What a write did to the `.lrc` next to the song. */
enum class LrcChange {
    /** The write did not touch it. */
    NONE,

    /** The write created it: taking the write back deletes it. */
    CREATED,

    /** The write changed the app's own file: taking the write back gives it its text again. */
    CHANGED,
}

/**
 * One write of the app that can be taken back (SPEC-undo, 1): the file before is the song's first
 * [prefix] bytes, then the [part], then the song's last `sizeBefore - prefix - part length` bytes.
 */
data class UndoStep(
    val id: Long,
    val uri: Uri,
    /** The name of the part in the undo folder; null for a write of the `.lrc` alone. */
    val part: String?,
    val prefix: Long,
    val sizeBefore: Long,
    val sizeAfter: Long,
    /** SHA-256 of the file before the write, hex; empty without a part. */
    val shaBefore: String,
    /** SHA-256 of the file after the write, hex; empty without a part. */
    val shaAfter: String,
    val lrc: LrcChange,
    /** The text the `.lrc` had before, for [LrcChange.CHANGED]. */
    val lrcText: String?,
    /** The number of the run that wrote (SPEC-undo, 5). */
    val run: Long,
    val createdAt: Long,
    /**
     * The change record of the write, JSON text ([ChangeRecord]); null for a step written before
     * version 21 of the database, and for a step read by [UndoSteps.all], which leaves the column
     * out so that a sweep does not load the pictures in it.
     */
    val changes: String? = null,
    /** The stamp the song had after the write; null when the media index was late. */
    val after: FileStamp? = null,
)

/** The steps of a song older than its newest (SPEC-changes-shown 5): how many, and the oldest. */
data class EarlierSteps(val count: Int, val oldestAt: Long)

/** What two files have in common and what tells them apart. */
data class Difference(
    /** The length of the common start. */
    val prefix: Long,
    /** The length of the common end, which does not overlap the common start in either file. */
    val suffix: Long,
    val sizeBefore: Long,
    val sizeAfter: Long,
    val shaBefore: String,
    val shaAfter: String,
)

private const val CHUNK = 64 * 1024

/** Fills [buffer] from [channel] at [position]; the bytes read, fewer only at the file's end. */
private fun FileChannel.readAt(buffer: ByteBuffer, position: Long): Int {
    buffer.clear()
    var at = position
    while (buffer.hasRemaining()) {
        val read = read(buffer, at)
        if (read <= 0) break
        at += read
    }
    buffer.flip()
    return buffer.limit()
}

/** SHA-256 of the whole of [channel], hex; read by position, so its offset stays. */
fun sha256(channel: FileChannel): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteBuffer.allocate(CHUNK)
    var position = 0L
    while (true) {
        val read = channel.readAt(buffer, position)
        if (read == 0) break
        digest.update(buffer)
        position += read
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** The length of the common start of [a] and [b]. */
internal fun commonStart(a: FileChannel, b: FileChannel): Long {
    val one = ByteBuffer.allocate(CHUNK)
    val two = ByteBuffer.allocate(CHUNK)
    var position = 0L
    while (true) {
        val n = minOf(a.readAt(one, position), b.readAt(two, position))
        for (i in 0 until n) if (one[i] != two[i]) return position + i
        if (n < CHUNK) return position + n
        position += n
    }
}

/** The length of the common end of [a] and [b], at most [limit] bytes. */
internal fun commonEnd(a: FileChannel, b: FileChannel, limit: Long): Long {
    val one = ByteBuffer.allocate(CHUNK)
    val two = ByteBuffer.allocate(CHUNK)
    val (sizeA, sizeB) = a.size() to b.size()
    var same = 0L
    while (same < limit) {
        val n = minOf(CHUNK.toLong(), limit - same).toInt()
        one.clear().limit(n)
        two.clear().limit(n)
        a.readAtExactly(one, sizeA - same - n)
        b.readAtExactly(two, sizeB - same - n)
        for (i in n - 1 downTo 0) if (one[i] != two[i]) return same + (n - 1 - i)
        same += n
    }
    return same
}

private fun FileChannel.readAtExactly(buffer: ByteBuffer, position: Long) {
    var at = position
    while (buffer.hasRemaining()) {
        val read = read(buffer, at)
        if (read <= 0) throw IOException("short read at $at")
        at += read
    }
    buffer.flip()
}

/** How [before] and [after] differ. */
fun difference(before: FileChannel, after: FileChannel): Difference {
    val prefix = commonStart(before, after)
    val suffix = commonEnd(before, after, minOf(before.size(), after.size()) - prefix)
    return Difference(
        prefix,
        suffix,
        before.size(),
        after.size(),
        sha256(before),
        sha256(after),
    )
}

/**
 * The parts of the files before a write, in [folder] (`filesDir/undo/`); [free] is the space the
 * folder's volume can give.
 */
open class UndoParts(private val folder: File, private val free: () -> Long) {
    /** Whether [size] bytes and the reserve fit. */
    fun hasRoomFor(size: Long): Boolean = free() >= size + SafetyCopies.RESERVE_BYTES

    /** A name no other part has. */
    fun newName(): String = "${System.nanoTime()}-${(Math.random() * 1e9).toLong()}.part"

    /**
     * Stores [length] bytes of [from], starting at [start], as the part [name]; the part is deleted
     * again when it cannot be made.
     */
    open fun store(from: FileChannel, start: Long, length: Long, name: String) {
        folder.mkdirs()
        val target = File(folder, name)
        try {
            FileOutputStream(target).channel.use { out ->
                var position = start
                val end = start + length
                while (position < end) {
                    val moved = from.transferTo(position, end - position, out)
                    if (moved <= 0) throw IOException("short read at $position")
                    position += moved
                }
                out.force(true)
            }
            if (target.length() != length) throw IOException("part has ${target.length()}")
        } catch (e: IOException) {
            target.delete()
            throw e
        }
    }

    /** The part [name] as a file. */
    fun file(name: String): File = File(folder, name)

    /** Deletes the part [name]; nothing happens when it is not there. */
    fun delete(name: String) {
        File(folder, name).delete()
    }

    /** The names of the files in the folder. */
    fun names(): List<String> = folder.list()?.toList().orEmpty()

    /** The bytes every part takes together. */
    fun bytes(): Long = folder.listFiles()?.sumOf { it.length() } ?: 0L
}

/** The `undo` table of [QueueDatabase] and its counters (SPEC-undo, 8). */
class UndoSteps(
    private val db: QueueDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Writes a step and returns its id; it carries the run as the counter stands. */
    fun add(
        uri: Uri,
        part: String?,
        difference: Difference?,
        alongside: ((SQLiteDatabase) -> Unit)? = null,
        /** The change to the `.lrc` and the text it had before, for a step of an `.lrc` alone. */
        lrc: Pair<LrcChange, String?>? = null,
        /** The run the step belongs to; null: the one the counter stands at (SPEC-undo, 5). */
        run: Long? = null,
        /** The change record of the write (JSON), stored in the step's transaction. */
        changes: String? = null,
    ): Long {
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("part", part)
        row.put("prefix", difference?.prefix ?: 0)
        row.put("size_before", difference?.sizeBefore ?: 0)
        row.put("size_after", difference?.sizeAfter ?: 0)
        row.put("sha_before", difference?.shaBefore.orEmpty())
        row.put("sha_after", difference?.shaAfter.orEmpty())
        row.put("lrc", (lrc?.first ?: LrcChange.NONE).name)
        row.put("lrc_text", lrc?.second)
        row.put("changes", changes)
        val run = run ?: counter(RUN)
        row.put("run", run)
        row.put("created_at", now())
        // The step and what comes with it are one transaction: all of it or none.
        return db.writableDatabase.transaction {
            insertOrThrow(TABLE, null, row).also {
                alongside?.invoke(this)
                WrapCounts.change(
                    this,
                    row.getAsLong("created_at"),
                    workOf(ChangeRecord.parse(changes)),
                    1,
                )
                // The highest run a step ever carried, not the latest step's: a run that keeps
                // its own number is not made the older one by a write of the job that was at work
                // before it began.
                setCounter(LAST_RUN, maxOf(counter(LAST_RUN), run))
            }
        }
    }

    /**
     * Says what the write of step [id] did to the `.lrc`; [item] is the `.lrc`'s part of the change
     * record, added to the step's record when it has one (a step without a record gets none: a
     * record of the `.lrc` alone would claim that nothing else changed).
     */
    fun setLrc(id: Long, change: LrcChange, textBefore: String?, item: ChangedItem? = null) {
        val row = ContentValues()
        row.put("lrc", change.name)
        row.put("lrc_text", textBefore)
        db.writableDatabase.transaction {
            if (item != null) {
                val current =
                    rawQuery(
                            "SELECT changes, created_at FROM $TABLE WHERE id = ?",
                            arrayOf(id.toString()),
                        )
                        .use { if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null }
                ChangeRecord.parse(current?.first)?.let { before ->
                    val after = before.with(item)
                    row.put("changes", after.toJson())
                    val added = workOf(after) - workOf(before)
                    WrapCounts.change(this, checkNotNull(current).second, added, 1)
                }
            }
            update(TABLE, row, "id = ?", arrayOf(id.toString()))
        }
    }

    /** Says which stamp the song had after the write of step [id]. */
    fun setAfter(id: Long, stamp: FileStamp) {
        val row = ContentValues()
        row.put("after_size", stamp.size)
        row.put("after_date_modified", stamp.dateModified)
        row.put("after_generation_modified", stamp.generationModified)
        db.writableDatabase.update(TABLE, row, "id = ?", arrayOf(id.toString()))
    }

    /** The newest step of [uri] with its change record, or null. */
    fun newest(uri: Uri): UndoStep? =
        query("WHERE uri = ? ORDER BY id DESC LIMIT 1", arrayOf(uri.toString()), withChanges = true)
            .firstOrNull()

    /**
     * Every step, oldest first, without the change records: a sweep reads them all and has no use
     * for the pictures in the records.
     */
    fun all(): List<UndoStep> = query("ORDER BY id", null)

    /**
     * What [map] makes of the newest [limit] steps with their change records, the newest first
     * (SPEC-settings-tiles 15 to 17). One step is held at a time, so the pictures in the records
     * stay in memory only when [map] keeps them.
     */
    fun <T> newestFirst(limit: Int, map: (UndoStep) -> T): List<T> =
        query("ORDER BY id DESC LIMIT ?", arrayOf(limit.toString()), withChanges = true, map)

    /** The steps of [uri] older than its newest, or null when there are none. */
    fun earlier(uri: Uri): EarlierSteps? {
        val ofSong = query("WHERE uri = ? ORDER BY id", arrayOf(uri.toString()))
        return if (ofSong.size < 2) null
        else EarlierSteps(ofSong.size - 1, ofSong.first().createdAt)
    }

    /**
     * The newest step of every song whose newest step is of run [run], with the change records, in
     * one query (SPEC-changes-shown 14, 15).
     */
    fun ofRunWithRecords(run: Long): List<UndoStep> =
        query(
            "WHERE run = ? AND id = (SELECT MAX(o.id) FROM $TABLE AS o WHERE o.uri = $TABLE.uri) " +
                "ORDER BY id",
            arrayOf(run.toString()),
            withChanges = true,
        )

    /** The bytes the change records of all steps take (counted in the undo data's room). */
    fun changesBytes(): Long =
        db.readableDatabase
            .rawQuery("SELECT COALESCE(SUM(LENGTH(CAST(changes AS BLOB))), 0) FROM $TABLE", null)
            .use { if (it.moveToFirst()) it.getLong(0) else 0L }

    /** Deletes the step [id]. */
    fun delete(id: Long) {
        db.writableDatabase.delete(TABLE, "id = ?", arrayOf(id.toString()))
    }

    /** Deletes the step [id], whose undo went through: the Wrap-Up counts it no more. */
    fun deleteUndone(id: Long) {
        db.writableDatabase.transaction {
            WrapCounts.undone(this, id)
            delete(TABLE, "id = ?", arrayOf(id.toString()))
        }
    }

    /**
     * A new run begins: the counter goes up by one, past every number reserved for a run of its own
     * ([reserveRun]).
     */
    fun nextRun() =
        synchronized(RUNS) { setCounter(RUN, maxOf(counter(RUN), counter(RESERVED)) + 1) }

    /**
     * Reserves a number for a run that keeps it to the end ("Accept all", SPEC-suggestions 10): its
     * steps carry it whatever the counter stands at, and no run of the job takes it. The counter
     * itself is not moved, so the job and the service, which write with the number as it stands,
     * stay in their own run.
     */
    fun reserveRun(): Long =
        synchronized(RUNS) {
            val number = maxOf(counter(RUN), counter(RESERVED)) + 1
            setCounter(RESERVED, number)
            number
        }

    /** Whether [uri] has a step of run [run]. */
    fun hasStepOfRun(uri: Uri, run: Long): Boolean =
        db.readableDatabase
            .rawQuery(
                "SELECT 1 FROM $TABLE WHERE uri = ? AND run = ? LIMIT 1",
                arrayOf(uri.toString(), run.toString()),
            )
            .use { it.moveToFirst() }

    /** Whether any step of run [run] is still kept. */
    fun hasStepOfRun(run: Long): Boolean =
        db.readableDatabase
            .rawQuery("SELECT 1 FROM $TABLE WHERE run = ? LIMIT 1", arrayOf(run.toString()))
            .use { it.moveToFirst() }

    /** The newest step of every song that has a step of the last run (SPEC-undo, 5). */
    fun ofLastRun(): List<UndoStep> {
        val last = counter(LAST_RUN)
        return all().groupBy { it.uri }.values.map { it.last() }.filter { it.run == last }
    }

    /**
     * The newest step of every song that has a step of run [run], and only those (SPEC-undo, 5).
     */
    fun ofRun(run: Long): List<UndoStep> =
        all().groupBy { it.uri }.values.map { it.last() }.filter { it.run == run }

    /** The number of the last run: the highest a step ever carried; 0 when there is none. */
    fun lastRun(): Long = counter(LAST_RUN)

    /** The value of the counter [name], 0 when it was never set. */
    fun counter(name: String): Long =
        db.readableDatabase
            .rawQuery("SELECT value FROM counters WHERE name = ?", arrayOf(name))
            .use { if (it.moveToFirst()) it.getLong(0) else 0L }

    /** Sets the counter [name]. */
    fun setCounter(name: String, value: Long) {
        val row = ContentValues()
        row.put("name", name)
        row.put("value", value)
        db.writableDatabase.insertWithOnConflict(
            "counters",
            null,
            row,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun query(
        tail: String,
        args: Array<String>?,
        withChanges: Boolean = false,
    ): List<UndoStep> = query(tail, args, withChanges) { it }

    private fun <T> query(
        tail: String,
        args: Array<String>?,
        withChanges: Boolean,
        map: (UndoStep) -> T,
    ): List<T> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT id, uri, part, prefix, size_before, size_after, sha_before, sha_after, lrc,
                    lrc_text, run, created_at, ${if (withChanges) "changes" else "NULL"},
                    after_size, after_date_modified, after_generation_modified
                FROM $TABLE $tail
                """
                    .trimIndent(),
                args,
            )
            .use {
                buildList {
                    while (it.moveToNext()) {
                        val step =
                            UndoStep(
                                it.getLong(0),
                                Uri.parse(it.getString(1)),
                                it.getString(2),
                                it.getLong(3),
                                it.getLong(4),
                                it.getLong(5),
                                it.getString(6),
                                it.getString(7),
                                LrcChange.valueOf(it.getString(8)),
                                it.getString(9),
                                it.getLong(10),
                                it.getLong(11),
                                it.getString(12),
                                if (it.isNull(13)) null
                                else FileStamp(it.getLong(13), it.getLong(14), it.getLong(15)),
                            )
                        add(map(step))
                    }
                }
            }

    companion object {
        /** The counter of runs: every step carries its value (SPEC-undo, 5). */
        const val RUN = "run"

        /** The highest run a step ever carried: it stays when its steps are taken back. */
        const val LAST_RUN = "last_run"

        /** The highest number reserved for a run of its own (see [reserveRun]). */
        const val RESERVED = "reserved_run"
        private const val TABLE = "undo"

        /** One lock for every instance: the numbers are read and then set. */
        private val RUNS = Any()
    }
}

/** A step could not be stored: there is no room for its part. */
class NoRoomForUndo(size: Long) : IOException("no room for an undo part of $size B")

/**
 * Keeps what a write changed (SPEC-undo, 1): [record] is called with the copy made before the write
 * and the song after it, before the copy goes.
 */
/**
 * Undo data kept apart from the steps, per song (the cover before the app, SPEC-cover rule 9):
 * counted in the room the undo data takes and deleted with it.
 */
interface SongUndoExtras {
    /** Drops what is kept for [uri]. */
    fun delete(uri: Uri)

    /** Drops everything. */
    fun deleteAll()

    /** The bytes it takes. */
    fun bytes(): Long

    /** Drops what is kept for every song not in [uris]. */
    fun retainOnly(uris: Set<Uri>)
}

/** No undo data apart from the steps. */
object NoUndoExtras : SongUndoExtras {
    override fun delete(uri: Uri) = Unit

    override fun deleteAll() = Unit

    override fun bytes(): Long = 0

    override fun retainOnly(uris: Set<Uri>) = Unit
}

/**
 * [extras] with what is [also] counted in its room: kept with the undo data in the settings' line.
 * Forgetting one song leaves it ([also]'s covers are kept per file, not per step); "Delete undo
 * data" ([deleteAll]) runs [alsoDeleteAll] too, so the room counted is the room freed (SPEC-cover
 * 13, from release 6 on; owner, 2026-12-11).
 */
class CountsToo(
    private val extras: SongUndoExtras,
    private val also: () -> Long,
    private val alsoDeleteAll: () -> Unit,
) : SongUndoExtras by extras {
    override fun bytes(): Long = extras.bytes() + also()

    override fun deleteAll() {
        extras.deleteAll()
        alsoDeleteAll()
    }
}

class UndoStore(
    private val parts: UndoParts,
    private val steps: UndoSteps,
    private val extras: SongUndoExtras = NoUndoExtras,
) {
    /**
     * Stores the step of a write of [uri]: [before] is the file before, [after] the song now. The
     * part goes first and the row second, so a step never points at a part that is not there.
     *
     * @throws IOException when the part cannot be stored; [NoRoomForUndo] when the room is short.
     *   Nothing is left behind.
     */
    fun record(
        uri: Uri,
        before: File,
        after: ParcelFileDescriptor,
        run: Long? = null,
        alongside: ((SQLiteDatabase) -> Unit)? = null,
        /** The change record of the write (JSON), stored in the step's transaction. */
        changes: String? = null,
    ): Long =
        FileInputStream(before).channel.use { old ->
            // Not closed: closing the channel would close the descriptor under the caller.
            val new = FileInputStream(after.fileDescriptor).channel
            val difference = difference(old, new)
            val length = difference.sizeBefore - difference.prefix - difference.suffix
            if (!parts.hasRoomFor(length)) throw NoRoomForUndo(length)
            // Part and row in one step: a sweep or "Delete undo data" never sees the part without
            // its row (review of release 2, finding 2).
            synchronized(LOCK) {
                val name = parts.newName()
                parts.store(old, difference.prefix, length, name)
                try {
                    steps.add(uri, name, difference, alongside, run = run, changes = changes)
                } catch (e: RuntimeException) {
                    parts.delete(name)
                    throw e
                }
            }
        }

    /**
     * Says what the write did to the `.lrc` of [uri]: on the step [id] of that write, or, when the
     * tags were not written ([id] null), on a step of its own without a part.
     */
    fun recordLrc(
        uri: Uri,
        id: Long?,
        change: LrcChange,
        textBefore: String?,
        run: Long? = null,
        alongside: ((SQLiteDatabase) -> Unit)? = null,
        /** The `.lrc`'s part of the change record. */
        item: ChangedItem? = null,
    ) {
        if (change == LrcChange.NONE) return
        if (id != null) {
            steps.setLrc(id, change, textBefore, item)
        } else {
            // The step of its own carries its change from the start: step, change and what comes
            // with them are one transaction.
            val record = item?.let { ChangeRecord(listOf(it)).toJson() }
            steps.add(uri, null, null, alongside, change to textBefore, run, record)
        }
    }

    /** Says which stamp the song had after the write of step [id]. */
    fun stampAfter(id: Long, stamp: FileStamp) = steps.setAfter(id, stamp)

    /**
     * Whether the step of the write that took [uri]'s file from the checksum [before] to [after] is
     * completely kept: its row is there and so is its part. An older step of the song has other
     * checksums and does not count. The part is stored before the row, so a row that is there means
     * the part was stored whole; a part without a row is not a kept step.
     */
    fun keeps(uri: Uri, before: String, after: String): Boolean =
        synchronized(LOCK) {
            steps.all().any {
                it.uri == uri &&
                    it.shaBefore == before &&
                    it.shaAfter == after &&
                    (it.part == null || parts.file(it.part).isFile)
            }
        }

    /**
     * Whether a settling row that leads [uri]'s file from [before] to [after] is an undo's: a step
     * of the song leads from [after] to [before] (the same test as `settledFollow`). A write that
     * undoes an older write by chance reads the same; it is then taken for an undo, which is left
     * alone.
     */
    fun isUndo(uri: Uri, before: String, after: String): Boolean =
        steps.all().any { it.uri == uri && it.shaAfter == before && it.shaBefore == after }

    /**
     * What makes steps go without the owner (SPEC-undo, 7): the steps of songs the media store is
     * known to no longer hold (only while the app can see its songs; [MediaFiles.isGone], so a song
     * in the trash or a failed query keeps its steps), a step whose part is missing, a part without
     * a step. A part that is being stored holds [LOCK] with its row, so none of those is taken for
     * one without a step.
     */
    fun sweep(files: MediaFiles) =
        synchronized(LOCK) {
            val all = steps.all()
            val seen = files.canSee()
            for ((uri, ofSong) in all.groupBy { it.uri }) {
                // A missing stamp is no proof (a song in the trash, a failed query): the steps go
                // only when the file is known to be gone (SPEC-write-grants, "R7").
                val gone = seen && files.stamp(uri) == null && files.isGone(uri)
                // A step without its part cuts off every older step of the song too.
                val broken = ofSong.any { it.part != null && !parts.file(it.part).isFile }
                if (gone || broken) forget(uri)
            }
            val left = steps.all()
            val known = left.mapNotNull { it.part }.toSet()
            for (name in parts.names()) if (name !in known) parts.delete(name)
            // What is kept apart goes with the song's last step (SPEC-cover rule 9).
            extras.retainOnly(left.map { it.uri }.toSet())
        }

    /** Every step of [uri] and its part go. */
    fun forget(uri: Uri) {
        for (step in steps.all().filter { it.uri == uri }) {
            steps.delete(step.id)
            step.part?.let(parts::delete)
        }
        extras.delete(uri)
    }

    /**
     * The owner's "Delete undo data": every step and every part go; a step being stored goes whole,
     * after its row.
     */
    fun clear() =
        synchronized(LOCK) {
            for (step in steps.all()) steps.delete(step.id)
            for (name in parts.names()) parts.delete(name)
            extras.deleteAll()
        }

    /** The bytes the undo data takes. */
    fun bytes(): Long = parts.bytes() + extras.bytes() + steps.changesBytes()

    internal companion object {
        /**
         * What storing a part with its row, the sweep and "Delete undo data" share in the process
         * (the app, the job and the alignment service run in one): as `synchronized(active)` in
         * [WriteGuard.begin] for a copy and its row.
         */
        val LOCK = Any()
    }
}
