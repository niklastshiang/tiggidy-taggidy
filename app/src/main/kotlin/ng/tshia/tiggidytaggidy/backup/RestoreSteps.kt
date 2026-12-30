package ng.tshia.tiggidytaggidy.backup

import android.content.ContentValues
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** What a step of a restore was about; the names are stored. */
enum class StepKind {
    /** The restore itself: when the backup was made, and by which release. */
    BACKUP,

    /** AcoustID was connected where the backup was made. */
    CONNECTED,

    /** The settings are not all applied yet. */
    PENDING,

    /** A setting, by its name. */
    SETTING,

    /** A folder left out, by its path. */
    FOLDER,

    /**
     * A folder taken in, by its path: [RestoreStep.after] is set when the restore took it in,
     * [RestoreStep.before] when it was taken in here and the restore left it out (SPEC-folders 13).
     */
    FOLDER_IN,

    /** A folder left out whose songs were not found yet, by its path (SPEC-backup 11). */
    OPEN_FOLDER,

    /** A song left out by itself, by its URI, as the ones below. */
    SONG,
    IDENTITY,
    OWN_COVER,
    TEMPO,
    NO,

    /** A pair the owner keeps both of, by the URI of one of the two; after: the other's. */
    KEPT,

    /** One song of a pair, by its URI, for when the other one comes; after: the pair's number. */
    HALF_KEPT,

    /** The owner's AcoustID key; only its checksum is kept. */
    KEY,
}

/** One thing the last restore did: [key] says to what, with the value [before] and [after]. */
data class RestoreStep(
    val kind: StepKind,
    val key: String,
    val before: String? = null,
    val after: String? = null,
)

/** What the last restore did (SPEC-backup 15), in the queue's database, in the order it did it. */
class RestoreSteps(private val db: QueueDatabase) {

    /** Adds [step]; inside the transaction of what it is about, when there is one. */
    fun add(step: RestoreStep) {
        val row = ContentValues()
        row.put("kind", step.kind.name)
        row.put("key", step.key)
        row.put("before", step.before)
        row.put("after", step.after)
        db.writableDatabase.insertOrThrow(TABLE, null, row)
    }

    /** Every step of [kind], or of every kind. */
    fun all(kind: StepKind? = null): List<RestoreStep> =
        db.readableDatabase
            .rawQuery(
                "SELECT kind, key, before, after FROM $TABLE WHERE kind = ? OR ? = '' ORDER BY id",
                arrayOf(kind?.name.orEmpty(), kind?.name.orEmpty()),
            )
            .use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        val step =
                            RestoreStep(
                                StepKind.valueOf(rows.getString(0)),
                                rows.getString(1),
                                rows.getString(2),
                                rows.getString(3),
                            )
                        add(step)
                    }
                }
            }

    /** Forgets the steps of [kind] for [key]. */
    fun forget(kind: StepKind, key: String) {
        db.writableDatabase.delete(TABLE, "kind = ? AND key = ?", arrayOf(kind.name, key))
    }

    /** Forgets the last restore. */
    fun clear() {
        db.writableDatabase.delete(TABLE, null, null)
    }

    private companion object {
        const val TABLE = "restore_step"
    }
}
