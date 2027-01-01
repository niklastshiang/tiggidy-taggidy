package ng.tshia.tiggidytaggidy.pipeline

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.askAgainOn

/**
 * A song waiting for alignment: the song as queued, the file it was read as, the text and the
 * song's [origin] (new songs come before existing ones). [other] is set when the text is another
 * version's (SPEC-lyrics-wider-search): it must fit better, and when it does not, nothing was found
 * once more than [misses] times.
 */
data class WaitingSong(
    val song: Song,
    val stamp: FileStamp,
    val text: String,
    val origin: Origin,
    val other: Boolean = false,
    val misses: UInt = 0u,
)

/**
 * A song whose lyrics were aligned but not written because the app had no write grant at the moment
 * of the write (SPEC-write-grants, second slice): the song as queued, the file it was aligned for,
 * the aligned lines and the song's origin. Only the write is left.
 */
data class AlignedSong(
    val song: Song,
    val stamp: FileStamp,
    val lines: List<TimedLine>,
    val origin: Origin,
)

/**
 * A song to check: the song as queued, the file's stamp after LRCLIB's lyrics were written to it,
 * and those lyrics.
 */
data class CheckSong(val song: Song, val stamp: FileStamp, val lines: List<TimedLine>)

/**
 * What `pipeline` remembers per song (SPEC-pipeline, *Memory*), in the queue's database. An entry
 * holds for the file as it was ([FileStamp]); a changed file reads as [Memory.New]. The outcomes
 * are `no_lyrics`, `waiting`, `waiting_other`, `aligned`, `failed`, `check` and `taken_back`.
 */
class PipelineMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): Memory =
        db.readableDatabase
            .rawQuery(
                """
                SELECT outcome, misses, last_day, text FROM pipeline
                WHERE uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?
                """
                    .trimIndent(),
                arrayOf(
                    uri.toString(),
                    stamp.size.toString(),
                    stamp.dateModified.toString(),
                    stamp.generationModified.toString(),
                ),
            )
            .use { if (it.moveToFirst()) it.toMemory() else Memory.New }

    /**
     * The songs whose remembered answer leaves the job nothing to do on [today] (epoch day): the
     * file failed or the owner took the app's write back (both wait for the file to change), LRCLIB
     * found nothing and is not asked again yet or any more ([askAgainOn]), or the lyrics are found
     * and wait for the service to time or to write them (SPEC-why-again 1). While no lyrics are
     * wanted ([lyricsWanted]) no song has anything to do on their account, but for one whose last
     * attempt threw (2). Only where the memory is for the file as the index has it now: a changed
     * file is work again. Other work on these songs (tags, cover, names) is not weighed here; the
     * caller sets it against its own list.
     */
    fun notDue(today: Long, lyricsWanted: Boolean = true): Set<Uri> = buildSet {
        current(FAILED, TAKEN_BACK, WAITING, WAITING_OTHER, ALIGNED).mapTo(this) { it.uri }
        current(NO_LYRICS).filterNot { it.asksOn(today) }.mapTo(this) { it.uri }
        if (!lyricsWanted) addAll(indexedWithoutAttempts())
    }

    /** The songs LRCLIB had nothing for and is to be asked for again on [today] (epoch day). */
    fun missesDue(today: Long): Set<Uri> =
        current(NO_LYRICS).filter { it.asksOn(today) }.mapTo(HashSet()) { it.uri }

    private class Remembered(val uri: Uri, val misses: UInt, val lastDay: Long) {
        fun asksOn(today: Long): Boolean =
            askAgainOn(misses, lastDay)?.let { it.toEpochDay() <= today } == true
    }

    /** The rows with one of [outcomes] that are for the file as the index has it. */
    private fun current(vararg outcomes: String): List<Remembered> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT p.uri, p.misses, p.last_day FROM pipeline p
                JOIN song_index i ON i.uri = p.uri AND i.size = p.size
                    AND i.date_modified = p.date_modified
                    AND i.generation_modified = p.generation_modified
                WHERE p.outcome IN (${outcomes.joinToString { "?" }})
                """
                    .trimIndent(),
                outcomes,
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val uri = Uri.parse(cursor.getString(0))
                        add(Remembered(uri, cursor.getLong(1).toUInt(), cursor.getLong(2)))
                    }
                }
            }

    /** The songs of the index without an attempt that threw and is to be made again. */
    private fun indexedWithoutAttempts(): Set<Uri> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri FROM song_index " +
                    "WHERE uri NOT IN (SELECT uri FROM pipeline WHERE attempts > 0)",
                null,
            )
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
            }

    /**
     * The songs the job leaves alone whatever else is due: the file failed, or the owner took the
     * app's write back (both wait for the file to change), where the memory is for the file as the
     * index has it. The pipeline reads such a song for its damage check and does nothing else, so
     * its tags, cover and names are no work for a run (SPEC-status, review fix F15).
     */
    fun leftAlone(): Set<Uri> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT p.uri FROM pipeline p
                JOIN song_index i ON i.uri = p.uri AND i.size = p.size
                    AND i.date_modified = p.date_modified
                    AND i.generation_modified = p.generation_modified
                WHERE p.outcome IN (?, ?)
                """
                    .trimIndent(),
                arrayOf(FAILED, TAKEN_BACK),
            )
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
            }

    /** Remembers [memory] for [uri] as the file is ([stamp]); [Memory.New] forgets the song. */
    fun remember(uri: Uri, stamp: FileStamp, memory: Memory) {
        db.writableDatabase.transaction {
            if (memory is Memory.New) {
                delete(TABLE, "uri = ?", arrayOf(uri.toString()))
                return@transaction
            }
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put("size", stamp.size)
            row.put("date_modified", stamp.dateModified)
            row.put("generation_modified", stamp.generationModified)
            row.put("outcome", memory.outcome())
            if (memory is Memory.NoLyrics) {
                row.put("misses", memory.misses.toLong())
                row.put("last_day", memory.lastDay)
            }
            if (memory is Memory.Waiting) {
                row.put("text", memory.text)
                row.put("since", nextSince(this))
            }
            if (memory is Memory.WaitingOther) {
                row.put("text", memory.text)
                row.put("misses", memory.misses.toLong())
                row.put("since", nextSince(this))
            }
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /**
     * Counts an attempt on the file [stamp] of [uri], before the step that can fail (SPEC-pipeline,
     * "One song never stops the others"). Returns false, and remembers the song as [Memory.Failed],
     * when [MAX_ATTEMPTS] attempts are already counted for this file: the process died in the step,
     * or it threw, that often. A count belongs to the file as it was; another stamp starts over.
     * The count sits on the song's row, or on a row of its own while the song has no outcome.
     */
    fun beginAttempt(uri: Uri, stamp: FileStamp): Boolean {
        val counted = attempts(uri, stamp)
        if (counted != null && counted >= MAX_ATTEMPTS) {
            remember(uri, stamp, Memory.Failed)
            return false
        }
        db.writableDatabase.transaction {
            if (counted != null) {
                execSQL(
                    "UPDATE $TABLE SET attempts = attempts + 1 WHERE uri = ?",
                    arrayOf(uri.toString()),
                )
                return@transaction
            }
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put("size", stamp.size)
            row.put("date_modified", stamp.dateModified)
            row.put("generation_modified", stamp.generationModified)
            row.put("outcome", TRYING)
            row.put("attempts", 1)
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
        return true
    }

    /**
     * The step of [uri] has ended, whatever its result: no attempt is counted any more, and a row
     * that only held the attempts goes (one that holds a count of further failures stays).
     */
    fun endAttempt(uri: Uri) {
        db.writableDatabase.transaction {
            delete(
                TABLE,
                "uri = ? AND outcome = ? AND later_failures = 0",
                arrayOf(uri.toString(), TRYING),
            )
            execSQL(
                "UPDATE $TABLE SET attempts = 0 WHERE uri = ? AND attempts <> 0",
                arrayOf(uri.toString()),
            )
        }
    }

    /**
     * The step of [uri] threw: its attempt stays counted, and the song is remembered as
     * [Memory.Failed] when that was the last one allowed.
     */
    fun attemptFailed(uri: Uri, stamp: FileStamp) {
        val counted = attempts(uri, stamp)
        if (counted != null && counted >= MAX_ATTEMPTS) remember(uri, stamp, Memory.Failed)
    }

    /**
     * Takes back the attempt just counted for [uri], which ended in an I/O error that proved to be
     * the system's fault, not the song's (SPEC-pipeline, "One song never stops the others"). A row
     * that only held the count goes; a song that this very attempt parked as [Memory.Failed] reads
     * as [Memory.New] again with two attempts counted (what it was remembered as before is not kept
     * once it is parked). Only for a song whose step ended in an I/O error: a song that is
     * [Memory.Failed] for another reason is not one.
     */
    fun takeBackAttempt(uri: Uri) {
        db.writableDatabase.transaction {
            val args = arrayOf(uri.toString())
            val (outcome, counted, later) =
                rawQuery(
                        "SELECT outcome, attempts, later_failures FROM $TABLE WHERE uri = ?",
                        args,
                    )
                    .use {
                        if (it.moveToFirst()) Triple(it.getString(0), it.getInt(1), it.getInt(2))
                        else return@transaction
                    }
            // A parked song lost its count when it was parked; the attempt that parked it was the
            // last one allowed.
            val left = if (outcome == FAILED) MAX_ATTEMPTS - 1 else maxOf(counted - 1, 0)
            if (left == 0 && later == 0 && (outcome == TRYING || outcome == FAILED)) {
                delete(TABLE, "uri = ?", args)
                return@transaction
            }
            val row = ContentValues()
            row.put("attempts", left)
            if (outcome == FAILED) row.put("outcome", TRYING)
            update(TABLE, row, "uri = ?", args)
        }
    }

    /**
     * Counts one lookup of [uri], for the file as it is ([stamp]), that ended "try later" only
     * because a further request failed (SPEC-lyrics-artist-fallback 9), on the day [day], and
     * returns how many were counted before it. At most one a day: null, and nothing written, when a
     * failure is counted for [day] already (a day that differs from the stored one counts, also an
     * earlier one, so a clock set back cannot block the count) or when there is no row of this
     * stamp. The count sits on the song's row; the end of the step keeps a row that holds nothing
     * else.
     */
    fun countFurtherFailure(uri: Uri, stamp: FileStamp, day: Long): Int? =
        db.writableDatabase.transaction {
            val args = stampArgs(uri, stamp)
            val (before, last) =
                rawQuery("SELECT later_failures, later_day FROM $TABLE WHERE $STAMPED", args).use {
                    if (it.moveToFirst()) it.getInt(0) to it.getLong(1) else return@transaction null
                }
            if (last == day) return@transaction null
            execSQL(
                "UPDATE $TABLE SET later_failures = later_failures + 1, later_day = ? WHERE $STAMPED",
                arrayOf(day.toString()) + args,
            )
            before
        }

    /**
     * A lookup of [uri] was answered, or the song has a new name, for the file as it is ([stamp]):
     * the count starts over, and so does its day.
     */
    fun resetFurtherFailures(uri: Uri, stamp: FileStamp) {
        db.writableDatabase.execSQL(
            """
            UPDATE $TABLE SET later_failures = 0, later_day = 0
            WHERE $STAMPED AND (later_failures <> 0 OR later_day <> 0)
            """
                .trimIndent(),
            stampArgs(uri, stamp),
        )
    }

    private fun stampArgs(uri: Uri, stamp: FileStamp) =
        arrayOf(
            uri.toString(),
            stamp.size.toString(),
            stamp.dateModified.toString(),
            stamp.generationModified.toString(),
        )

    /** The attempts counted for [uri] as the file is ([stamp]); null when there is no row. */
    private fun attempts(uri: Uri, stamp: FileStamp): Int? =
        db.readableDatabase
            .rawQuery(
                """
                SELECT attempts FROM pipeline
                WHERE uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?
                """
                    .trimIndent(),
                arrayOf(
                    uri.toString(),
                    stamp.size.toString(),
                    stamp.dateModified.toString(),
                    stamp.generationModified.toString(),
                ),
            )
            .use { if (it.moveToFirst()) it.getInt(0) else null }

    /**
     * Forgets what is remembered for [uri] (Retry, SPEC-pipeline "For app-shell"): the next run
     * treats the song as new. A waiting text goes too.
     */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    /**
     * Forgets what is remembered of the lyrics of [uri], whatever its stamp: a miss, a text that
     * waits, aligned lines, a check. The owner brought a text of his own (SPEC-own-lyrics 4). A
     * failure, a write taken back and a count of attempts are not about the lyrics alone and stay.
     */
    fun forgetLyrics(uri: Uri) {
        db.writableDatabase.delete(
            TABLE,
            "uri = ? AND outcome IN ('$NO_LYRICS', '$WAITING', '$WAITING_OTHER', '$ALIGNED', " +
                "'$CHECK')",
            arrayOf(uri.toString()),
        )
    }

    /**
     * Remembers [lines], LRCLIB's synced lyrics just written to the file as it now is ([stamp]),
     * for a check on the phone (SPEC-pipeline, "Checking LRCLIB's synced lyrics"). The job reads
     * the row as [Memory.New]: it is not an outcome the core decides on, only a note for the
     * service. The lines are kept as LRC text in the text column.
     */
    fun rememberCheck(uri: Uri, stamp: FileStamp, lines: List<TimedLine>) {
        db.writableDatabase.transaction {
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put("size", stamp.size)
            row.put("date_modified", stamp.dateModified)
            row.put("generation_modified", stamp.generationModified)
            row.put("outcome", CHECK)
            row.put("text", formatLrc(lines))
            row.put("since", nextSince(this))
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /**
     * Remembers that the owner took the app's write of [uri] back, for the file as it is after that
     * ([stamp]) (SPEC-undo, 9). The job and the service read the row as [Memory.Failed], so the
     * song is left alone until it changes or the owner asks for Retry; a waiting text or a check of
     * the song goes with the row it replaces.
     */
    fun rememberTakenBack(uri: Uri, stamp: FileStamp) {
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        row.put("outcome", TAKEN_BACK)
        db.writableDatabase.insertWithOnConflict(
            TABLE,
            null,
            row,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /**
     * Remembers that the owner is taking the app's write of [uri] back, before the undo changes the
     * file (SPEC-undo, 9; review of release 2, finding 3): the stamp the file will have is not
     * known yet, so the song is taken back for whatever stamp the job finds it with first
     * ([settleTakingBack]). The undo then remembers the stamp it saw ([rememberTakenBack]); a
     * process that dies before that still leaves the song alone.
     */
    fun rememberTakingBack(uri: Uri) = rememberTakenBack(uri, UNKNOWN)

    /**
     * A song whose undo began without its stamp being remembered (the process died) is taken back
     * for [stamp], the one the job reads it with before any work: the stamp the undo gave the file,
     * or the one the start gave it when it settled the undo. Both are the app's doing. Who else can
     * change the stamp in between: another app or the user, while the app is not running; their
     * change is then taken for the undo's, and the song left alone until Retry or the next change.
     * Nothing happens for a song without such a memory.
     */
    fun settleTakingBack(uri: Uri, stamp: FileStamp) {
        val row = ContentValues()
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        db.writableDatabase.update(
            TABLE,
            row,
            "uri = ? AND outcome = ? AND size = ? AND date_modified = ? AND generation_modified = ?",
            arrayOf(
                uri.toString(),
                TAKEN_BACK,
                UNKNOWN.size.toString(),
                UNKNOWN.dateModified.toString(),
                UNKNOWN.generationModified.toString(),
            ),
        )
    }

    /**
     * Whether [uri], as the file is ([stamp]), is remembered as taken back; an undo that began and
     * whose stamp is not known yet counts for any stamp.
     */
    fun isTakenBack(uri: Uri, stamp: FileStamp): Boolean =
        listOf(stamp, UNKNOWN).any { candidate ->
            db.readableDatabase
                .rawQuery(
                    """
                    SELECT 1 FROM $TABLE WHERE uri = ? AND outcome = ? AND size = ?
                        AND date_modified = ? AND generation_modified = ?
                    """
                        .trimIndent(),
                    arrayOf(
                        uri.toString(),
                        TAKEN_BACK,
                        candidate.size.toString(),
                        candidate.dateModified.toString(),
                        candidate.generationModified.toString(),
                    ),
                )
                .use { it.moveToFirst() }
        }

    /**
     * Whether the job leaves [uri] alone as the file is ([stamp]): it failed, or the owner took the
     * app's write back. [leftAlone] says the same for every song of the index.
     */
    fun isLeftAlone(uri: Uri, stamp: FileStamp): Boolean =
        recall(uri, stamp) == Memory.Failed || isTakenBack(uri, stamp)

    /**
     * Drops what is remembered for [uri], except a check of the file as it is ([stamp]): a song
     * found done keeps its check until the service has made it (a check of an older file goes).
     */
    fun settle(uri: Uri, stamp: FileStamp) {
        db.writableDatabase.delete(
            TABLE,
            """
            uri = ? AND NOT (outcome = ? AND size = ? AND date_modified = ?
                AND generation_modified = ?)
            """
                .trimIndent(),
            arrayOf(
                uri.toString(),
                CHECK,
                stamp.size.toString(),
                stamp.dateModified.toString(),
                stamp.generationModified.toString(),
            ),
        )
    }

    /**
     * The app's own write changed [uri] from [before] to [after]: what is remembered for the file
     * as it was goes along (SPEC-identify rule 8: the app's own writes move the memory).
     */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) {
        val moved = ContentValues()
        moved.put("size", after.size)
        moved.put("date_modified", after.dateModified)
        moved.put("generation_modified", after.generationModified)
        db.writableDatabase.update(
            TABLE,
            moved,
            "uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?",
            arrayOf(
                uri.toString(),
                before.size.toString(),
                before.dateModified.toString(),
                before.generationModified.toString(),
            ),
        )
    }

    /**
     * The owner had the lyrics of [uri] cleaned up, whose file now is [stamp]: a text that waits
     * for its alignment goes through [text], the lines of a check still to make through [lines], so
     * that neither brings back what was removed (SPEC-lyrics-cleanup 17). Its place among the
     * waiting songs stays.
     */
    fun cleanUp(
        uri: Uri,
        stamp: FileStamp,
        text: (String) -> String,
        lines: (List<TimedLine>) -> List<TimedLine>,
    ) {
        db.writableDatabase.transaction {
            val where =
                "uri = ? AND size = ? AND date_modified = ? AND generation_modified = ? " +
                    "AND outcome IN ('$WAITING', '$WAITING_OTHER', '$CHECK', '$ALIGNED') " +
                    "AND text IS NOT NULL"
            val args =
                arrayOf(
                    uri.toString(),
                    stamp.size.toString(),
                    stamp.dateModified.toString(),
                    stamp.generationModified.toString(),
                )
            val (outcome, old) =
                rawQuery("SELECT outcome, text FROM $TABLE WHERE $where", args).use {
                    if (it.moveToFirst()) it.getString(0) to it.getString(1) else return@transaction
                }
            val new =
                if (outcome == WAITING || outcome == WAITING_OTHER) text(old)
                else parseLrc(old)?.let { formatLrc(lines(it.lines)) } ?: old
            val row = ContentValues()
            row.put("text", new)
            update(TABLE, row, where, args)
        }
    }

    /**
     * The songs waiting for alignment: new songs before existing ones, each the longest waiting
     * first; without [includeBacklog] new songs only (SPEC-pipeline, "For app-shell").
     */
    fun waiting(includeBacklog: Boolean = true): List<WaitingSong> =
        rows(setOf(WAITING, WAITING_OTHER), includeBacklog) { row ->
            WaitingSong(
                row.song,
                row.stamp,
                row.text,
                row.origin,
                other = row.outcome == WAITING_OTHER,
                misses = row.misses,
            )
        }

    /**
     * Keeps the aligned [lines] of [uri] for the file as it is ([stamp]), because they could not be
     * written for want of a write grant (SPEC-write-grants, second slice): the song's row of a
     * waiting text or of a check becomes an `aligned` row holding the lines as LRC text, in one
     * statement, with its place ([since]) and its stamp as they are. Nothing happens for another
     * stamp or another outcome (a file that changed meanwhile, a song that was forgotten): the
     * lines are for the file they were made for. Says whether the lines were kept.
     */
    fun keepAligned(uri: Uri, stamp: FileStamp, lines: List<TimedLine>): Boolean {
        val row = ContentValues()
        row.put("outcome", ALIGNED)
        row.put("text", formatLrc(lines))
        return db.writableDatabase.update(
            TABLE,
            row,
            """
            uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?
                AND outcome IN ('$WAITING', '$WAITING_OTHER', '$CHECK')
            """
                .trimIndent(),
            arrayOf(
                uri.toString(),
                stamp.size.toString(),
                stamp.dateModified.toString(),
                stamp.generationModified.toString(),
            ),
        ) > 0
    }

    /**
     * The songs whose aligned lines wait for a write grant, in the order of [waiting]. A row whose
     * lines cannot be read back is left out.
     */
    fun aligned(includeBacklog: Boolean = true): List<AlignedSong> =
        rows(setOf(ALIGNED), includeBacklog) { row ->
            parseLrc(row.text)?.let { AlignedSong(row.song, row.stamp, it.lines, row.origin) }
        }

    /**
     * The songs to check, in the order of [waiting]. A row whose lines cannot be read back is left
     * out.
     */
    fun checks(includeBacklog: Boolean = true): List<CheckSong> =
        rows(setOf(CHECK), includeBacklog) { row ->
            parseLrc(row.text)?.let { CheckSong(row.song, row.stamp, it.lines) }
        }

    /**
     * How many songs the service has work for: those waiting to be aligned, those to check and
     * those with aligned lines to write, of which only the ones [canWrite] says the app may write
     * to now (SPEC-write-grants, second slice: a song without a grant is no work for the service).
     */
    fun toAlign(includeBacklog: Boolean = true, canWrite: (Song) -> Boolean = { true }): Int =
        waiting(includeBacklog).count { canWrite(it.song) } +
            checks(includeBacklog).count { canWrite(it.song) } +
            aligned(includeBacklog).count { canWrite(it.song) }

    /** A row of `pipeline` that holds a text, with its song. */
    private class TextRow(
        val song: Song,
        val stamp: FileStamp,
        val text: String,
        val origin: Origin,
        val outcome: String,
        val misses: UInt,
    )

    private fun <T : Any> rows(
        outcomes: Set<String>,
        includeBacklog: Boolean,
        build: (TextRow) -> T?,
    ): List<T> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT s.uri, s.relative_path, s.display_name, s.mime_type, s.duration_ms,
                       s.generation_added, p.size, p.date_modified, p.generation_modified, p.text, s.origin,
                       p.outcome, p.misses
                FROM pipeline p JOIN songs s ON s.uri = p.uri
                WHERE p.outcome IN (${outcomes.joinToString { "'$it'" }}) AND (s.origin = ? OR ? = '1')
                  AND s.state <> '${QueueState.WAITING_FOR_GRANT.name}'
                  AND NOT EXISTS (SELECT 1 FROM owners_lyrics o WHERE o.uri = p.uri)
                  AND NOT EXISTS (
                    SELECT 1 FROM suggestions g
                    WHERE g.uri = p.uri AND g.item = 'LYRICS' AND g.size = p.size
                      AND g.date_modified = p.date_modified
                      AND g.generation_modified = p.generation_modified)
                  AND NOT EXISTS (
                    SELECT 1 FROM declined d
                    WHERE d.uri = p.uri AND d.item = 'LYRICS' AND NOT EXISTS (
                      SELECT 1 FROM song_index i
                      WHERE i.uri = p.uri AND i.size = p.size AND i.date_modified = p.date_modified
                        AND i.generation_modified = p.generation_modified
                        AND d.file_said <> lower(i.lyrics)))
                ORDER BY CASE s.origin WHEN ? THEN 0 ELSE 1 END, p.since, p.uri
                """
                    .trimIndent(),
                arrayOf(
                    Origin.NEW.name,
                    if (includeBacklog) "1" else "0",
                    Origin.NEW.name,
                ),
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val song =
                            Song(
                                Uri.parse(cursor.getString(0)),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                cursor.getLong(4),
                                cursor.getLong(5),
                            )
                        val stamp =
                            FileStamp(cursor.getLong(6), cursor.getLong(7), cursor.getLong(8))
                        build(
                                TextRow(
                                    song,
                                    stamp,
                                    cursor.getString(9),
                                    Origin.valueOf(cursor.getString(10)),
                                    cursor.getString(11),
                                    cursor.getLong(12).toUInt(),
                                ),
                            )
                            ?.let(::add)
                    }
                }
            }

    private fun nextSince(writable: SQLiteDatabase): Long =
        writable.rawQuery("SELECT COALESCE(MAX(since), 0) + 1 FROM $TABLE", null).use {
            it.moveToFirst()
            it.getLong(0)
        }

    private fun android.database.Cursor.toMemory(): Memory =
        when (getString(0)) {
            NO_LYRICS -> Memory.NoLyrics(getLong(1).toUInt(), getLong(2))
            WAITING -> Memory.Waiting(getString(3))
            WAITING_OTHER -> Memory.WaitingOther(getString(3), getLong(1).toUInt())
            // The text is gone into the lines; the song still waits for its lyrics to be written.
            ALIGNED ->
                Memory.Waiting(
                    parseLrc(getString(3))?.lines.orEmpty().joinToString("\n") { it.text },
                )
            // A check is a note for the service, not an outcome of the job; a count has no outcome.
            CHECK,
            TRYING -> Memory.New
            else -> Memory.Failed
        }

    private fun Memory.outcome(): String =
        when (this) {
            is Memory.NoLyrics -> NO_LYRICS
            is Memory.Waiting -> WAITING
            is Memory.WaitingOther -> WAITING_OTHER
            else -> FAILED
        }

    companion object {
        /** Attempts counted for one file before the song is [Memory.Failed]. */
        const val MAX_ATTEMPTS = 3

        private const val TABLE = "pipeline"
        private const val STAMPED =
            "uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?"
        private const val NO_LYRICS = "no_lyrics"
        private const val WAITING = "waiting"

        /** Waits with another version's text (SPEC-lyrics-wider-search 4). */
        private const val WAITING_OTHER = "waiting_other"
        private const val CHECK = "check"
        private const val ALIGNED = "aligned"
        private const val FAILED = "failed"
        private const val TRYING = "trying"

        /** The owner took the app's write back; read as [Memory.Failed] (SPEC-undo, 9). */
        private const val TAKEN_BACK = "taken_back"

        /** The stamp of a song whose undo began and whose stamp after it is not known yet. */
        private val UNKNOWN = FileStamp(-1, -1, -1)
    }
}
