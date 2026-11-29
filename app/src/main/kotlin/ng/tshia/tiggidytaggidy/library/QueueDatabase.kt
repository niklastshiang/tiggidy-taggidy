package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** SQLite file behind the song queue; a null [name] gives an in-memory database. */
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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    companion object {
        /** Default database file name. */
        const val FILE_NAME = "queue.db"
        private const val VERSION = 1
    }
}
