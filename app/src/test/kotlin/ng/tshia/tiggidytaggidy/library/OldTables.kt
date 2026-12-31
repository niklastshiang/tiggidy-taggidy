package ng.tshia.tiggidytaggidy.library

import android.database.sqlite.SQLiteDatabase

/** The index table as version 3 of the database made it, for the tests of the upgrades. */
internal fun createVersionThreeIndex(v: SQLiteDatabase) {
    v.execSQL(
        """
        CREATE TABLE song_index (uri TEXT PRIMARY KEY, size INTEGER NOT NULL,
            date_modified INTEGER NOT NULL, generation_modified INTEGER NOT NULL,
            display_name TEXT NOT NULL, title TEXT, artist TEXT, album TEXT,
            album_artist TEXT, year INTEGER, track_number INTEGER, genre TEXT, mood TEXT,
            bpm INTEGER, duration_ms INTEGER NOT NULL, has_cover INTEGER NOT NULL,
            cover_width INTEGER, cover_height INTEGER, cover_mime TEXT,
            lyrics TEXT NOT NULL, synced_lines TEXT, plain_lyrics TEXT, codec TEXT NOT NULL,
            bitrate_kbps INTEGER, sample_rate_hz INTEGER, bit_depth INTEGER,
            channels INTEGER, light TEXT NOT NULL, date_added INTEGER NOT NULL,
            origin TEXT NOT NULL, thumbnail TEXT)
        """
            .trimIndent(),
    )
    v.execSQL("CREATE INDEX song_index_date_added ON song_index (date_added)")
}

/**
 * The `pipeline` table as version 10 of the database had it (with `attempts`, before
 * `later_failures`), for the tests of the upgrades from a database that the fixture builds without
 * one.
 */
internal fun createVersionTenPipeline(v: SQLiteDatabase) {
    v.execSQL(
        """
        CREATE TABLE pipeline (uri TEXT PRIMARY KEY, size INTEGER NOT NULL,
            date_modified INTEGER NOT NULL, generation_modified INTEGER NOT NULL,
            outcome TEXT NOT NULL, misses INTEGER NOT NULL DEFAULT 0,
            last_day INTEGER NOT NULL DEFAULT 0, text TEXT,
            since INTEGER NOT NULL DEFAULT 0, attempts INTEGER NOT NULL DEFAULT 0)
        """
            .trimIndent(),
    )
}

/** Takes away what version 23 added, for a test that makes an older database of a new one. */
internal fun dropLeftOut(v: SQLiteDatabase) {
    v.execSQL("DROP TABLE left_out")
    v.execSQL("ALTER TABLE generations DROP COLUMN reread")
}

/** Takes away what versions 24 to 26 added, as [dropLeftOut]; the journal may be gone already. */
internal fun dropMoreTags(v: SQLiteDatabase) {
    dropSeen(v)
    v.execSQL("DROP TABLE loudness")
    v.execSQL("ALTER TABLE song_index DROP COLUMN disc_number")
    v.execSQL("ALTER TABLE song_index DROP COLUMN track_gain")
    val journal =
        v.rawQuery("SELECT 1 FROM sqlite_master WHERE name = 'run_journal'", null).use {
            it.moveToFirst()
        }
    if (journal) v.execSQL("ALTER TABLE run_journal DROP COLUMN loudness")
}

/** Takes away what versions 25 to 29 added. */
internal fun dropSeen(v: SQLiteDatabase) {
    dropRestore(v)
    dropDuplicates(v)
    v.execSQL("ALTER TABLE songs DROP COLUMN seen")
}

/** Takes away what version 26 added. */
internal fun dropRestore(v: SQLiteDatabase) {
    v.execSQL("DROP TABLE restore_waiting")
    v.execSQL("DROP TABLE restore_step")
}

/** Takes away what version 29 added. */
internal fun dropWrapUp(v: SQLiteDatabase) {
    v.execSQL("DROP TABLE wrap_counts")
    v.execSQL("DROP TABLE wrap_share")
    v.execSQL("DELETE FROM counters WHERE name = 'wrap_not_counted'")
}

/** Takes away what versions 28 and 29 added; what 28 changed in the misses stays. */
internal fun dropOwnLyrics(v: SQLiteDatabase) {
    dropWrapUp(v)
    v.execSQL("DROP TABLE owners_lyrics")
}

/** Takes away what versions 27 to 29 added. */
internal fun dropDuplicates(v: SQLiteDatabase) {
    dropOwnLyrics(v)
    for (table in listOf("sound_print", "kept_duplicates", "trashed")) {
        v.execSQL("DROP TABLE $table")
    }
}

/** The `generations` table as every version before 23 had it. */
internal fun createOldGenerations(v: SQLiteDatabase) =
    v.execSQL("CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL)")
