package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLite file behind the song queue and `pipeline`'s memory; a null [name] gives an in-memory
 * database. Version 2 (pipeline-2) adds the `pipeline` table, version 3 (app-shell-2) the
 * `song_index` table, version 4 its `read_version` column, version 5 (library-12) the `kept_*`
 * columns of `songs`: the file stamp the app's own write left, version 6 (pipeline-10) the
 * `attempts` column of `pipeline`: the attempts counted for a song's file, version 7 (library-15)
 * the `safety` table: the copies made before a write ([SafetyRows]), version 8 the `set_aside`
 * column of `songs`, version 9 (SPEC-undo) the `undo` and `counters` tables, version 10 (review of
 * release 2, finding 1) the `sha_before` and `sha_after` columns of `safety`: the checksums of the
 * file before and after the write, null in rows of older versions, version 11 (identify-8, cover-4)
 * the `identity` and `cover` tables: what `identify` found and `cover` did per song and file,
 * version 12 (app-shell-48) the `explicit` column of `song_index`, version 13 (tempo-3) the `tempo`
 * table: what was measured per song and file, and the value the owner chose, version 14 (cover-5,
 * -6) no column: it forgets the songs not found, recognised without a release or left without a
 * cover, which are now searched and given a cover in another way, version 15 (library-24) the
 * `genre_mood` table: the genres and moods found per song and file, and the `names_kept` table: the
 * title and artist the owner kept against a suggestion, version 16 (library-28) the `quality_check`
 * table: what the deep check found per song and file, and the `covers_found` table: the covers the
 * swipe found for a song, version 17 (library-29) the `suggestions` and `declined` tables
 * (SPEC-suggestions 1 and 9); the title and artist the owner kept (`names_kept`, version 15) move
 * into `declined`, version 18 (lyrics-16) the `later_failures` column of `pipeline`: the lookups of
 * a song's file that ended "try later" because a further request failed
 * (SPEC-lyrics-artist-fallback 9), version 19 (lyrics-17) its `later_day`: the day of the last one,
 * version 20 (library-33) the `run_journal` table: one row for each run of the job and of the
 * service ([RunJournal], SPEC-status 9), version 21 (library-84) the column `undo.changes`: the
 * change record of a step, JSON text (SPEC-changes-shown 1), version 22 (review fix F3) the column
 * `songs.requeues`: how often the owner's taps put the song back in the queue (SPEC-standings 15),
 * version 23 (library-87) the `left_out` table and the column `generations.reread`: what the owner
 * left out, and how often a volume was marked to be read in full since it last was
 * (SPEC-leave-out), version 24 (loudness-2) the `loudness` table: what was measured per song and
 * file, the columns `disc_number` and `track_gain` of `song_index`, and `loudness` of
 * `run_journal`: the songs left to measure (SPEC-more-tags), version 25 (library-88) the column
 * `songs.seen`: whether the owner has seen a new song in the list (SPEC-new-songs-badge), version
 * 26 (library-90) the `restore_waiting` and `restore_step` tables: the songs of a backup that are
 * not on the phone yet, and what the last restore did (SPEC-backup 10, 11 and 15), version 27
 * (duplicates-2) the tables `sound_print`, `kept_duplicates` and `trashed` (SPEC-duplicates),
 * version 28 (lyrics-25, lyrics-27) the `owners_lyrics` table: the texts the owner pasted
 * (SPEC-own-lyrics); the songs LRCLIB had nothing for are due once more, for it is asked more
 * broadly now (SPEC-lyrics-wider-search 7), version 29 (library-100) the `wrap_counts` and
 * `wrap_share` tables: what the app improved per day, and how many songs met the bar on a day
 * ([WrapCounts], SPEC-wrap-up 3 to 6).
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
                state TEXT NOT NULL,
                kept_size INTEGER,
                kept_date_modified INTEGER,
                kept_generation_modified INTEGER,
                set_aside INTEGER NOT NULL DEFAULT 0,
                requeues INTEGER NOT NULL DEFAULT 0,
                seen INTEGER NOT NULL DEFAULT 0
            )
            """
                .trimIndent(),
        )
        db.execSQL(
            "CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL, " +
                "reread INTEGER NOT NULL DEFAULT 0)",
        )
        createLeftOut(db)
        createPipeline(db)
        createIndex(db)
        createSafety(db)
        createUndo(db)
        createIdentity(db)
        createCover(db)
        createTempo(db)
        createLoudness(db)
        createGenreMood(db)
        createQualityCheck(db)
        createCoversFound(db)
        createSuggestions(db)
        createDeclined(db)
        createRunJournal(db)
        createRestore(db)
        createDuplicates(db)
        createOwnersLyrics(db)
        WrapCounts.create(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createPipeline(db)
        if (oldVersion < 3) {
            createIndex(db)
        } else if (oldVersion < 4) {
            db.execSQL("ALTER TABLE song_index ADD COLUMN read_version INTEGER NOT NULL DEFAULT 1")
        }
        if (oldVersion < 5) {
            for (column in listOf("size", "date_modified", "generation_modified")) {
                db.execSQL("ALTER TABLE songs ADD COLUMN kept_$column INTEGER")
            }
        }
        if (oldVersion in 2..5) {
            db.execSQL("ALTER TABLE pipeline ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion in 2..17) {
            db.execSQL("ALTER TABLE pipeline ADD COLUMN later_failures INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion in 2..18) {
            db.execSQL("ALTER TABLE pipeline ADD COLUMN later_day INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 7) createSafety(db)
        if (oldVersion < 8) {
            db.execSQL("ALTER TABLE songs ADD COLUMN set_aside INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 9) createUndo(db)
        if (oldVersion in 7..9) {
            db.execSQL("ALTER TABLE safety ADD COLUMN sha_before TEXT")
            db.execSQL("ALTER TABLE safety ADD COLUMN sha_after TEXT")
        }
        if (oldVersion < 11) {
            createIdentity(db)
            createCover(db)
        }
        if (oldVersion in 3..11) {
            db.execSQL("ALTER TABLE song_index ADD COLUMN explicit INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 13) createTempo(db)
        if (oldVersion in 11..13) {
            db.execSQL(
                "DELETE FROM identity WHERE outcome = 'not_found' " +
                    "OR (outcome = 'found' AND (identity LIKE '%\"release\":null%' " +
                    "OR uri IN (SELECT uri FROM cover WHERE outcome = 'none_found')))",
            )
            db.execSQL("DELETE FROM cover WHERE outcome = 'none_found'")
        }
        if (oldVersion < 15) createGenreMood(db)
        if (oldVersion < 16) {
            createQualityCheck(db)
            createCoversFound(db)
        }
        if (oldVersion < 17) {
            createSuggestions(db)
            createDeclined(db)
            if (oldVersion >= 15) moveNamesKept(db)
        }
        if (oldVersion < 20) createRunJournal(db)
        // A step written before has no record (SPEC-changes-shown 12); a database older than 9
        // got the column with its table.
        if (oldVersion in 9..20) db.execSQL("ALTER TABLE undo ADD COLUMN changes TEXT")
        // How often the owner's taps put a song back in the queue (SPEC-standings 15); a row of
        // an older version starts at 0.
        if (oldVersion < 22) {
            db.execSQL("ALTER TABLE songs ADD COLUMN requeues INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 23) {
            createLeftOut(db)
            db.execSQL("ALTER TABLE generations ADD COLUMN reread INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 24) createLoudness(db)
        // An older database got these columns with their tables.
        if (oldVersion in 3..23) {
            db.execSQL("ALTER TABLE song_index ADD COLUMN disc_number INTEGER")
            db.execSQL("ALTER TABLE song_index ADD COLUMN track_gain INTEGER")
        }
        if (oldVersion in 20..23) db.execSQL("ALTER TABLE run_journal ADD COLUMN loudness INTEGER")
        // Whether the owner has seen a new song in the list; every song of an older version counts
        // as seen, or the update itself would announce them all (SPEC-new-songs-badge 3).
        if (oldVersion < 25) {
            db.execSQL("ALTER TABLE songs ADD COLUMN seen INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE songs SET seen = 1")
        }
        if (oldVersion < 26) createRestore(db)
        if (oldVersion < 27) createDuplicates(db)
        if (oldVersion < 28) {
            createOwnersLyrics(db)
            askOnceMore(db)
        }
        if (oldVersion < 29) WrapCounts.create(db)
    }

    /**
     * Restoring a backup (SPEC-backup): the songs that are not here yet, each with the name and
     * size it is looked for by and the whole `song` as it is in the file, and the steps of the last
     * restore with the value `before` and `after` each (`kind` says what `key` names).
     */
    private fun createRestore(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE restore_waiting (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                size INTEGER NOT NULL,
                song TEXT NOT NULL
            )
            """
                .trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE restore_step (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                key TEXT NOT NULL,
                before TEXT,
                after TEXT
            )
            """
                .trimIndent(),
        )
    }

    /**
     * Songs that are there twice (SPEC-duplicates, "Data"): the fingerprint of a song's sound for
     * the file as it was (null: it cannot be compared), the pairs the owner keeps both of (`a`
     * sorts before `b`), and the files he put into the trash, with what the log says of them and
     * whether the system confirmed it (`done`).
     */
    private fun createDuplicates(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sound_print (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                print BLOB
            )
            """
                .trimIndent(),
        )
        db.execSQL(
            "CREATE TABLE kept_duplicates (a TEXT NOT NULL, b TEXT NOT NULL, PRIMARY KEY (a, b))",
        )
        db.execSQL(
            """
            CREATE TABLE trashed (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT,
                path TEXT NOT NULL,
                at INTEGER NOT NULL,
                done INTEGER NOT NULL
            )
            """
                .trimIndent(),
        )
    }

    /**
     * The texts the owner pasted (SPEC-own-lyrics 4): `state` is the name of an `OwnTextState`,
     * `since` its place among those that wait, `attempts` the tries to time it that did not end. A
     * text belongs to the song, not to a stamp of its file.
     */
    private fun createOwnersLyrics(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE owners_lyrics (
                uri TEXT PRIMARY KEY,
                text TEXT NOT NULL,
                state TEXT NOT NULL,
                since INTEGER NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0
            )
            """
                .trimIndent(),
        )
    }

    /**
     * Every remembered miss of LRCLIB is due today (SPEC-lyrics-wider-search 7): the day of the
     * last one is set back by the wait that follows it (7 days after the first, 30 after the
     * second; a third, after which nothing is asked, counts as a second). One that is due already
     * stays as it is. The day is that of UTC: at most a few hours beside the phone's.
     */
    private fun askOnceMore(db: SQLiteDatabase) {
        db.execSQL(
            """
            UPDATE pipeline SET
                last_day = CAST(strftime('%s', 'now') AS INTEGER) / 86400
                    - CASE WHEN misses < 2 THEN 7 ELSE 30 END,
                misses = MIN(misses, 2)
            WHERE outcome = 'no_lyrics' AND (
                misses > 2 OR last_day > CAST(strftime('%s', 'now') AS INTEGER) / 86400
                    - CASE WHEN misses < 2 THEN 7 ELSE 30 END
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What the owner left out (SPEC-leave-out): `kind` is `folder` (`key` is its path) or `song`
     * (`key` is its URI, with the title and artist it had then).
     */
    private fun createLeftOut(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE left_out (
                kind TEXT NOT NULL,
                key TEXT NOT NULL,
                title TEXT,
                artist TEXT,
                PRIMARY KEY (kind, key)
            )
            """
                .trimIndent(),
        )
    }

    /**
     * The last runs of the job and of the service (SPEC-status 9): when, how they ended, how many
     * songs were done and left, what was queued after them. Names of enums, numbers and the names
     * of services only; the counts are null where they could not be read.
     */
    private fun createRunJournal(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE run_journal (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                started INTEGER NOT NULL,
                ended INTEGER NOT NULL,
                manual INTEGER NOT NULL,
                outcome TEXT NOT NULL,
                stop TEXT,
                done INTEGER NOT NULL,
                queued INTEGER,
                to_align INTEGER,
                to_check INTEGER,
                tempo INTEGER,
                quality INTEGER,
                genre_mood INTEGER,
                set_aside INTEGER,
                waiting_for_app INTEGER,
                follow_up TEXT NOT NULL,
                why_not TEXT,
                closed TEXT NOT NULL,
                loudness INTEGER
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What the app would write into a song and has not (SPEC-suggestions 1): one row per song and
     * item, for the file stamp it was found for. `kind` is `fills`, `mends` or `differs`; `before`
     * is what the file said then and `after` what it would say (for the cover: the name of the
     * picture's file in `filesDir/suggestions/`); `source` says where it comes from; `ticked` is
     * whether "Accept" takes it; `cover_notes` (the cover's row only, else null) is the JSON of
     * what the automatic write of a cover hands to the extras: `replaced`, `standIn` and `album`
     * (the album's other songs as URIs).
     */
    private fun createSuggestions(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE suggestions (
                uri TEXT NOT NULL,
                item TEXT NOT NULL,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                kind TEXT NOT NULL,
                before TEXT,
                after TEXT NOT NULL,
                source TEXT,
                ticked INTEGER NOT NULL,
                cover_notes TEXT,
                PRIMARY KEY (uri, item)
            )
            """
                .trimIndent(),
        )
    }

    /**
     * The owner's noes (SPEC-suggestions 9), per song, item and suggested `value` (null: whatever
     * is suggested for the item), with what the file said then (`file_said`): the no holds while it
     * says the same.
     */
    private fun createDeclined(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE declined (
                uri TEXT NOT NULL,
                item TEXT NOT NULL,
                value TEXT,
                file_said TEXT NOT NULL,
                PRIMARY KEY (uri, item, value)
            )
            """
                .trimIndent(),
        )
    }

    /**
     * The names the owner kept since release 5 become noes of the item `name` with no value, which
     * hold for every suggestion while the file says the same title and artist (SPEC-suggestions 9);
     * the old table goes.
     */
    private fun moveNamesKept(db: SQLiteDatabase) {
        val exists =
            db.rawQuery(
                    "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'names_kept'",
                    null,
                )
                .use { it.moveToFirst() }
        if (!exists) return
        db.rawQuery("SELECT uri, title, artist FROM names_kept", null).use {
            while (it.moveToNext()) {
                db.execSQL(
                    "INSERT OR REPLACE INTO declined (uri, item, value, file_said) " +
                        "VALUES (?, 'NAME', NULL, ?)",
                    arrayOf(it.getString(0), Declined.nameSaid(it.getString(1), it.getString(2))),
                )
            }
        }
        db.execSQL("DROP TABLE names_kept")
    }

    /**
     * What the deep quality check found per song, for the file as it was (SPEC-quality-check rules
     * 1 and 5): where the spectrum ends (`cutoff_hz`, none when it could not be estimated), the
     * number of damaged places, and whether the file could not be read at all; `unsupported` is a
     * format the core cannot check (rule 7), remembered so that it is not tried again.
     */
    private fun createQualityCheck(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE quality_check (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                cutoff_hz INTEGER,
                damaged INTEGER NOT NULL,
                unreadable INTEGER NOT NULL,
                unsupported INTEGER NOT NULL
            )
            """
                .trimIndent(),
        )
    }

    /**
     * The covers the swipe found for a song, kept across a restart (SPEC-cover rule 13, "From
     * release 6 on"): one row per candidate in the order of the swipe, each with the stamp of the
     * file it was found for. `kind` is `archive` (with `title`, `year`, `compilation`, and `path`,
     * the release or release group), `earlier` (a cover the file had before a write) or `own` (a
     * picture the owner picked from a file); `hash` is the picture's difference hash, `width` and
     * `height` its size, `thumbnail` the name of the thumbnail's file in the app's own storage.
     */
    private fun createCoversFound(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE covers_found (
                uri TEXT NOT NULL,
                position INTEGER NOT NULL,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                kind TEXT NOT NULL,
                title TEXT,
                year INTEGER,
                compilation INTEGER NOT NULL,
                path TEXT,
                hash INTEGER,
                width INTEGER,
                height INTEGER,
                thumbnail TEXT NOT NULL,
                PRIMARY KEY (uri, position)
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What `genre-mood` found per song, for the file as it was (SPEC-genre-mood rule 11): the
     * genres and the moods, each list joined by "; " as in the file, with the genres' source
     * (`musicbrainz`, `heard`); an outcome says whether a list was asked for yet and, without one,
     * why there is none.
     */
    private fun createGenreMood(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE genre_mood (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                genre_outcome TEXT NOT NULL,
                genres TEXT,
                genre_source TEXT,
                mood_outcome TEXT NOT NULL,
                moods TEXT
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What `tempo` heard per song, for the file as it was (SPEC-tempo rule 10): `outcome` is
     * `measured` (with the BPM in `measured`), `no_tempo`, `unsupported`, or `not_yet` for a song
     * that has only `owners`, the value the owner chose.
     */
    private fun createTempo(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE tempo (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                outcome TEXT NOT NULL,
                measured REAL,
                owners INTEGER
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What `loudness` measured per song, for the file as it was (SPEC-more-tags 11): `outcome` is
     * `measured` (with the `gain` in hundredths of a decibel and the `peak` in millionths of full
     * scale), `none` or `unsupported`.
     */
    private fun createLoudness(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE loudness (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                outcome TEXT NOT NULL,
                gain INTEGER,
                peak INTEGER
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What `cover` did per song, for the file as it was (SPEC-cover rule 11): `outcome` is `done`
     * (`note`: the release of a wrong cover replaced; `misses` and `last_day`: the owner's step and
     * limit in pixels it was done for, 0 when not known or without a limit, SPEC-cover-steps 3 and
     * 7), `stand_in` (`note`: the release the cover is from; the limit as for `done`), `none_found`
     * (`misses`, `last_day`), `from_another` (`note`: that release) or `kept` (the owner chose the
     * cover).
     */
    private fun createCover(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE cover (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                outcome TEXT NOT NULL,
                note TEXT,
                misses INTEGER NOT NULL DEFAULT 0,
                last_day INTEGER NOT NULL DEFAULT 0
            )
            """
                .trimIndent(),
        )
    }

    /**
     * What `identify` found per song, for the file as it was (SPEC-identify rule 8): `outcome` is
     * `found` (with the identity as JSON in `identity`), `not_found` (with `misses` and `last_day`)
     * or `unsure` (with its reason in `identity`).
     */
    private fun createIdentity(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE identity (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                outcome TEXT NOT NULL,
                identity TEXT,
                misses INTEGER NOT NULL DEFAULT 0,
                last_day INTEGER NOT NULL DEFAULT 0
            )
            """
                .trimIndent(),
        )
    }

    /** The steps a write can be taken back by, and the counters of runs (SPEC-undo, 8). */
    private fun createUndo(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE undo (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT NOT NULL,
                part TEXT,
                prefix INTEGER NOT NULL,
                size_before INTEGER NOT NULL,
                size_after INTEGER NOT NULL,
                sha_before TEXT NOT NULL,
                sha_after TEXT NOT NULL,
                after_size INTEGER,
                after_date_modified INTEGER,
                after_generation_modified INTEGER,
                lrc TEXT NOT NULL,
                lrc_text TEXT,
                run INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                changes TEXT
            )
            """
                .trimIndent(),
        )
        db.execSQL("CREATE INDEX undo_uri ON undo (uri)")
        db.execSQL("CREATE TABLE counters (name TEXT PRIMARY KEY, value INTEGER NOT NULL)")
    }

    /**
     * The copies made before a write (SPEC-library, "A copy before every write, a check after it"):
     * per copy the song's URI, the name of the file in `filesDir/safety/`, the stamp the song had
     * at reading and the [state] of the row. `writing` is a write that has not ended; release 2's
     * undo keeps copies longer under another state (`kept`), so the table and the folder are laid
     * out for that. A row of its own per copy, not per song, for the same reason. `sha_before` and
     * `sha_after` are the SHA-256 of the file before the write (the copy) and after it, as soon as
     * each is known.
     */
    private fun createSafety(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE safety (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT NOT NULL,
                copy TEXT NOT NULL,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                state TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                sha_before TEXT,
                sha_after TEXT
            )
            """
                .trimIndent(),
        )
        db.execSQL("CREATE INDEX safety_uri ON safety (uri)")
    }

    /**
     * `pipeline`'s memory (SPEC-pipeline, *Memory*): per song the file stamp it is about, the
     * outcome, the misses and the day of the last one, the text waiting for alignment, and when it
     * started waiting. An outcome `check` (SPEC-pipeline, "Checking LRCLIB's synced lyrics") keeps
     * LRCLIB's lines as LRC text in the text column; it needs no column of its own. [attempts]
     * counts the attempts made on this file that have not ended (SPEC-pipeline, "One song never
     * stops the others"); an outcome `trying` is such a count on a song with no outcome.
     * [later_failures] counts the lookups of this file that ended "try later" only because a
     * further request failed, at most one a day (SPEC-lyrics-artist-fallback 9); a `trying` row
     * stays while it is above 0. [later_day] is the day of the last one counted (0: none).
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
                since INTEGER NOT NULL DEFAULT 0,
                attempts INTEGER NOT NULL DEFAULT 0,
                later_failures INTEGER NOT NULL DEFAULT 0,
                later_day INTEGER NOT NULL DEFAULT 0
            )
            """
                .trimIndent(),
        )
    }

    /**
     * The app's index (SPEC-app-shell, *The index*): per in-scope song the facts of its file, read
     * once, so the list, the bar and the song view are drawn without opening it. Keyed by URI and
     * valid for the stamp and read version it holds.
     */
    private fun createIndex(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE song_index (
                uri TEXT PRIMARY KEY,
                size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL,
                generation_modified INTEGER NOT NULL,
                display_name TEXT NOT NULL,
                title TEXT,
                artist TEXT,
                album TEXT,
                album_artist TEXT,
                year INTEGER,
                track_number INTEGER,
                genre TEXT,
                mood TEXT,
                bpm INTEGER,
                duration_ms INTEGER NOT NULL,
                has_cover INTEGER NOT NULL,
                cover_width INTEGER,
                cover_height INTEGER,
                cover_mime TEXT,
                lyrics TEXT NOT NULL,
                synced_lines TEXT,
                plain_lyrics TEXT,
                codec TEXT NOT NULL,
                bitrate_kbps INTEGER,
                sample_rate_hz INTEGER,
                bit_depth INTEGER,
                channels INTEGER,
                light TEXT NOT NULL,
                date_added INTEGER NOT NULL,
                origin TEXT NOT NULL,
                thumbnail TEXT,
                read_version INTEGER NOT NULL DEFAULT 1,
                explicit INTEGER NOT NULL DEFAULT 0,
                disc_number INTEGER,
                track_gain INTEGER
            )
            """
                .trimIndent(),
        )
        db.execSQL("CREATE INDEX song_index_date_added ON song_index (date_added)")
    }

    companion object {
        /** Default database file name. */
        const val FILE_NAME = "queue.db"
        private const val VERSION = 29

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
