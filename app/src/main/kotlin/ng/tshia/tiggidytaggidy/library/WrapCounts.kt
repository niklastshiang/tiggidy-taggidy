package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A kind of improvement the Wrap-Up counts (SPEC-wrap-up 3); [key] is what the table holds. */
enum class WrapKind(val key: String) {
    LYRICS("lyrics"),
    COVER("cover"),
    GENRE_MOOD("genre_mood"),
    TAGS("tags"),
    BPM("bpm"),
    LOUDNESS("loudness"),
}

private fun kindOf(item: ChangeItem): WrapKind =
    when (item) {
        ChangeItem.LYRICS,
        ChangeItem.LRC -> WrapKind.LYRICS
        ChangeItem.COVER -> WrapKind.COVER
        ChangeItem.GENRE,
        ChangeItem.MOOD -> WrapKind.GENRE_MOOD
        ChangeItem.BPM -> WrapKind.BPM
        ChangeItem.LOUDNESS -> WrapKind.LOUDNESS
        ChangeItem.TITLE,
        ChangeItem.ARTIST,
        ChangeItem.ALBUM,
        ChangeItem.ALBUM_ARTIST,
        ChangeItem.YEAR,
        ChangeItem.TRACK,
        ChangeItem.DISC,
        ChangeItem.EXPLICIT -> WrapKind.TAGS
    }

/** The improvements of one write: each kind once, however many of its items changed. */
internal fun workOf(record: ChangeRecord?): Set<WrapKind> =
    record?.items.orEmpty().mapTo(mutableSetOf()) { kindOf(it.item) }

/** How many songs met the bar on [day], of how many. */
data class WrapShare(val day: LocalDate, val done: Int, val total: Int)

/**
 * The app's own count of what it improved, per day and kind (SPEC-wrap-up 3 to 6). It outlives the
 * undo steps it is raised with. [UndoSteps] raises and lowers it inside its own transactions.
 */
class WrapCounts(private val db: QueueDatabase) {
    /**
     * What was improved from [from] up to and without [until], by kind; a kind without is left out.
     */
    fun between(from: LocalDate, until: LocalDate): Map<WrapKind, Int> {
        val kinds = WrapKind.entries.associateBy { it.key }
        return db.readableDatabase
            .rawQuery(
                "SELECT kind, SUM(n) FROM $TABLE WHERE day >= ? AND day < ? " +
                    "GROUP BY kind HAVING SUM(n) > 0",
                arrayOf(from.toEpochDay().toString(), until.toEpochDay().toString()),
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        kinds[rows.getString(0)]?.let { put(it, rows.getInt(1)) }
                    }
                }
            }
    }

    /** The first day from [from] on, before [until], with an improvement; null: there is none. */
    fun firstDay(from: LocalDate, until: LocalDate): LocalDate? =
        db.readableDatabase
            .rawQuery(
                "SELECT MIN(day) FROM $TABLE WHERE n > 0 AND day >= ? AND day < ?",
                arrayOf(from.toEpochDay().toString(), until.toEpochDay().toString()),
            )
            .use {
                if (it.moveToFirst() && !it.isNull(0)) LocalDate.ofEpochDay(it.getLong(0)) else null
            }

    /**
     * Counts the undo steps that were there before the count was (SPEC-wrap-up 5), the newest
     * first, [batch] of them in a transaction. Nothing to do once it is through.
     */
    fun catchUp(batch: Int = CATCH_UP_BATCH) {
        var more = true
        while (more) more = catchUpOnce(batch)
    }

    private fun catchUpOnce(batch: Int): Boolean =
        db.writableDatabase.transaction {
            val upTo = notCountedUpTo(this)
            if (upTo == 0L) return@transaction false
            val counted = mutableListOf<Long>()
            rawQuery(
                    "SELECT id, created_at, changes FROM undo WHERE id <= ? " +
                        "ORDER BY id DESC LIMIT ?",
                    arrayOf(upTo.toString(), batch.toString()),
                )
                .use { rows ->
                    while (rows.moveToNext()) {
                        counted += rows.getLong(0)
                        val work = workOf(ChangeRecord.parse(rows.getString(2)))
                        change(this, rows.getLong(1), work, 1)
                    }
                }
            setNotCounted(this, if (counted.size < batch) 0L else counted.last() - 1)
            counted.size == batch
        }

    /** Keeps how many songs met the bar on [day] (SPEC-wrap-up 6); no song at all says nothing. */
    fun keepShare(day: LocalDate, done: Int, total: Int) {
        if (total <= 0) return
        val row = ContentValues()
        row.put("day", day.toEpochDay())
        row.put("done", done)
        row.put("total", total)
        db.writableDatabase.insertWithOnConflict(
            SHARES,
            null,
            row,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** The shares kept from [from] up to and without [until], the oldest first. */
    fun shares(from: LocalDate, until: LocalDate): List<WrapShare> =
        db.readableDatabase
            .rawQuery(
                "SELECT day, done, total FROM $SHARES WHERE day >= ? AND day < ? ORDER BY day",
                arrayOf(from.toEpochDay().toString(), until.toEpochDay().toString()),
            )
            .use {
                buildList {
                    while (it.moveToNext()) {
                        add(
                            WrapShare(
                                LocalDate.ofEpochDay(it.getLong(0)),
                                it.getInt(1),
                                it.getInt(2),
                            ),
                        )
                    }
                }
            }

    internal companion object {
        private const val TABLE = "wrap_counts"
        private const val SHARES = "wrap_share"

        /** The counter that holds the newest undo step not counted yet; 0: every one is. */
        private const val NOT_COUNTED = "wrap_not_counted"
        private const val CATCH_UP_BATCH = 100

        /** The two tables, and the note of the steps that were written before them. */
        fun create(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (day INTEGER NOT NULL, kind TEXT NOT NULL, " +
                    "n INTEGER NOT NULL, PRIMARY KEY (day, kind))",
            )
            db.execSQL(
                "CREATE TABLE $SHARES (day INTEGER PRIMARY KEY, done INTEGER NOT NULL, " +
                    "total INTEGER NOT NULL)",
            )
            db.execSQL(
                "INSERT OR REPLACE INTO counters (name, value) " +
                    "SELECT '$NOT_COUNTED', COALESCE(MAX(id), 0) FROM undo",
            )
        }

        /** Adds [by] to each of [work] on the day of [at] (ms), in the caller's transaction. */
        fun change(db: SQLiteDatabase, at: Long, work: Set<WrapKind>, by: Int) {
            val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
            for (kind in work) {
                db.execSQL(
                    "INSERT OR IGNORE INTO $TABLE (day, kind, n) VALUES (?, ?, 0)",
                    arrayOf<Any>(day.toEpochDay(), kind.key),
                )
                db.execSQL(
                    "UPDATE $TABLE SET n = MAX(0, n + ?) WHERE day = ? AND kind = ?",
                    arrayOf<Any>(by, day.toEpochDay(), kind.key),
                )
            }
        }

        /**
         * The undo of step [id] went through: what it had added goes again, in the caller's
         * transaction, unless it was not counted yet. The step is still there.
         */
        fun undone(db: SQLiteDatabase, id: Long) {
            if (id <= notCountedUpTo(db)) return
            db.rawQuery("SELECT created_at, changes FROM undo WHERE id = ?", arrayOf("$id")).use {
                if (it.moveToFirst()) {
                    change(db, it.getLong(0), workOf(ChangeRecord.parse(it.getString(1))), -1)
                }
            }
        }

        private fun notCountedUpTo(db: SQLiteDatabase): Long =
            db.rawQuery("SELECT value FROM counters WHERE name = ?", arrayOf(NOT_COUNTED)).use {
                if (it.moveToFirst()) it.getLong(0) else 0L
            }

        private fun setNotCounted(db: SQLiteDatabase, id: Long) =
            db.execSQL(
                "INSERT OR REPLACE INTO counters (name, value) VALUES (?, ?)",
                arrayOf<Any>(NOT_COUNTED, id),
            )
    }
}
