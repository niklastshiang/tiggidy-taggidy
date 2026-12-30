package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.util.Log
import androidx.core.database.sqlite.transaction

/** Who made a journal row. */
enum class JournalKind {
    /** A run of the library's job. */
    JOB,

    /** A run of the alignment service. */
    SERVICE,
}

/** What a job's run queued when it ended (SPEC-status 9). */
enum class JournalFollowUp {
    /** No run was queued. */
    NONE,

    /** A follow-up run (a continuation, or the run of a service's wait). */
    FOLLOW_UP,

    /** A run that waits for the charger. */
    CHARGING,

    /** A run for the lookups, which waits for a network (SPEC-work-offline 4). */
    NETWORK,
}

/** Why no run was queued, when none was (SPEC-status 9). */
enum class JournalWhyNot {
    PLUGGED,
    NOTHING_LEFT,
    MANUAL,
    PERMISSION_MISSING,
    RUN_FAILED,

    /** A service did not answer, but the retries are used up until the next regular run. */
    RETRIES_USED,
}

/**
 * How many songs were left when a run ended, in the groups of the work-left summary (SPEC-status
 * 9); null for a group that could not be read.
 */
data class JournalCounts(
    val queued: Int? = null,
    val toAlign: Int? = null,
    val toCheck: Int? = null,
    val tempo: Int? = null,
    val quality: Int? = null,
    val genreMood: Int? = null,
    val setAside: Int? = null,
    val waitingForTheApp: Int? = null,
    val loudness: Int? = null,
)

/**
 * One run of the job or of the service (SPEC-status 9). Only names of enums, numbers, times and the
 * names of services: no song, title, artist, URI or text (SPEC-status 10).
 */
data class JournalRow(
    val kind: JournalKind,
    val started: Long,
    val ended: Long,
    val manual: Boolean,
    /** A `RunOutcome` name, or "failed" when the run threw; for the service, its end. */
    val outcome: String,
    /** A `StopReason` or `LoopEnd` name; null where the run had none. */
    val stop: String? = null,
    val done: Int = 0,
    val left: JournalCounts = JournalCounts(),
    val followUp: JournalFollowUp = JournalFollowUp.NONE,
    val whyNot: JournalWhyNot? = null,
    /** The names of the services whose door was closed at the end. */
    val closed: List<String> = emptyList(),
)

/**
 * The `run_journal` table (SPEC-status 9 to 11): the last [KEPT] runs. It is kept per run, not per
 * file stamp, and nothing but the limit drops a row.
 */
class RunJournal(private val db: QueueDatabase) {

    /**
     * Adds [row] (appends it) and removes the rows beyond the last [KEPT], in one transaction. A
     * write that fails is logged and answers false: a journal never fails or delays a run
     * (SPEC-status 10).
     */
    fun append(row: JournalRow): Boolean =
        try {
            db.writableDatabase.transaction {
                insertOrThrow(TABLE, null, values(row))
                execSQL(
                    "DELETE FROM $TABLE WHERE id NOT IN (SELECT id FROM $TABLE ORDER BY id DESC LIMIT $KEPT)",
                )
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "the run journal could not be written: $e", e)
            false
        }

    /** The last [n] rows, the newest first. A failure to read throws: the caller says "unknown". */
    fun last(n: Int): List<JournalRow> =
        db.readableDatabase
            .rawQuery("SELECT $COLUMNS FROM $TABLE ORDER BY id DESC LIMIT $n", null)
            .use { rows ->
                generateSequence { if (rows.moveToNext()) read(rows) else null }.toList()
            }

    private fun values(row: JournalRow) =
        ContentValues().apply {
            put("kind", row.kind.name)
            put("started", row.started)
            put("ended", row.ended)
            put("manual", if (row.manual) 1 else 0)
            put("outcome", row.outcome)
            put("stop", row.stop)
            put("done", row.done)
            put("queued", row.left.queued)
            put("to_align", row.left.toAlign)
            put("to_check", row.left.toCheck)
            put("tempo", row.left.tempo)
            put("quality", row.left.quality)
            put("genre_mood", row.left.genreMood)
            put("set_aside", row.left.setAside)
            put("waiting_for_app", row.left.waitingForTheApp)
            put("loudness", row.left.loudness)
            put("follow_up", row.followUp.name)
            put("why_not", row.whyNot?.name)
            put("closed", row.closed.joinToString(","))
        }

    private fun read(c: android.database.Cursor): JournalRow {
        fun int(i: Int): Int? = if (c.isNull(i)) null else c.getInt(i)
        return JournalRow(
            kind = JournalKind.valueOf(c.getString(0)),
            started = c.getLong(1),
            ended = c.getLong(2),
            manual = c.getInt(3) != 0,
            outcome = c.getString(4),
            stop = c.getString(5),
            done = c.getInt(6),
            left =
                JournalCounts(
                    int(7),
                    int(8),
                    int(9),
                    int(10),
                    int(11),
                    int(12),
                    int(13),
                    int(14),
                    int(18),
                ),
            followUp = JournalFollowUp.valueOf(c.getString(15)),
            whyNot = c.getString(16)?.let(JournalWhyNot::valueOf),
            closed = c.getString(17).split(",").filter { it.isNotEmpty() },
        )
    }

    companion object {
        /** How many rows the journal keeps. */
        const val KEPT = 100
        const val TABLE = "run_journal"
        private const val TAG = "TiggidyLibrary"
        private const val COLUMNS =
            "kind, started, ended, manual, outcome, stop, done, queued, to_align, to_check, " +
                "tempo, quality, genre_mood, set_aside, waiting_for_app, follow_up, why_not, " +
                "closed, loudness"
    }
}
