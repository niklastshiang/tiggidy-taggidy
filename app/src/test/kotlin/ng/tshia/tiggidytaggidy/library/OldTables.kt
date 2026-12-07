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
