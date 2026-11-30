package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLite file behind the song queue and `pipeline`'s memory; a null [name] gives an in-memory
 * database. Version 2 (pipeline-2) adds the `pipeline` table.
 */
class QueueDatabase(context: Context, name: String? = FILE_NAME) :
    SQLiteOpenHelper(context, name, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE songs (
                uri TEXT PRIMARY KEY,
                volume TEXT NOT NULL,
                relative_path TEXT,
                display_name TEXT,
                mime_type TEXT,
                duration_ms INTEGER,
                generation_added INTEGER,
                origin TEXT NOT NULL,
                state TEXT NOT NULL
            )
            """
                .trimIndent(),
        )
        db.execSQL(
            "CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL)",
        )
        createPipeline(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createPipeline(db)
    }

    /**
     * `pipeline`'s memory (SPEC-pipeline, *Memory*): per song the file stamp it is about, the
     * outcome, the misses and the day of the last one, the text waiting for alignment, and when it
     * started waiting.
     */
    private fun createPipeline(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE pipeline (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                outcome TEXT NOT NULL,
                misses INTEGER NOT NULL DEFAULT 0,
                last_day INTEGER NOT NULL DEFAULT 0,
                text TEXT,
                since INTEGER NOT NULL DEFAULT 0
            )
            """
                .trimIndent(),
        )
    }

    companion object {
        /** Default database file name. */
        const val FILE_NAME = "queue.db"
        private const val VERSION = 2

        @Volatile private var shared: QueueDatabase? = null

        /**
         * The process's one database on [FILE_NAME], shared by the job and the alignment service.
         */
        fun shared(context: Context): QueueDatabase =
            shared
                ?: synchronized(this) {
                    shared ?: QueueDatabase(context.applicationContext).also { shared = it }
                }
    }
}
