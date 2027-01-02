package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.backup.AwaitedSongs

/** Where a queued song came from. */
enum class Origin {
    BACKLOG,
    NEW,
}

/** Progress of a song through the pipeline. */
enum class QueueState {
    QUEUED,
    DONE,
    SKIPPED,

    /**
     * The app has no write grant for the song: it is not looked up, heard or aligned until the app
     * was opened and took the grant (SPEC-write-grants 3). Neither skipped nor failed. The state is
     * a value of the existing text column, so it needs no new column and no version step.
     */
    WAITING_FOR_GRANT,

    /**
     * The song was worked on as far as it goes, and only a lookup is left that waits for a network
     * it may use (SPEC-work-offline 3). A value of the same text column.
     */
    WAITING_FOR_NETWORK,
}

/**
 * The one definition of a song a run can take now: queued, not set aside, and of the origin the run
 * works on. [SongQueue.next] takes from it and [SongQueue.toHandOver] counts it (the run's y,
 * SPEC-status 2a), so the two cannot differ. Arguments: see [SongQueue.takeableArgs].
 */
private const val TAKEABLE = "state = ? AND set_aside = 0 AND (origin = ? OR ? = '1')"

/** The tables that remember what was found or measured for a song. */
private val MEMORIES =
    listOf("pipeline", "identity", "cover", "tempo", "loudness", "quality_check", "genre_mood")

/** The persistent song queue: new songs first, then the backlog (SPEC-library). */
class SongQueue(private val db: QueueDatabase) : WrittenStamps {

    /** The generation stored for [volume], or null when it was never filled. */
    fun storedGeneration(volume: String): Long? =
        db.readableDatabase
            .rawQuery("SELECT generation FROM generations WHERE volume = ?", arrayOf(volume))
            .use { if (it.moveToFirst()) it.getLong(0) else null }

    /**
     * Queues [songs] of [volume] and moves the stored generation to [newGeneration], in one
     * transaction. The first fill is all backlog; on later fills every song whose URI is unknown is
     * new, whatever its generationAdded (a download that was pending in an earlier run). A known
     * URI whose song is done is queued again, its origin kept: its file changed, and `pipeline`
     * looks at it once more (SPEC-library, "A known song whose file changed"), unless its current
     * stamp in [stamps] is the one the app's own write left (see [keep]). A song without a kept
     * stamp, or without a current one in [stamps], is queued again. Queued and skipped songs stay
     * as they are. A known URI takes the folder, name and type of its row (SPEC-library, "A known
     * song that moved or was renamed"); its state, origin and `generationAdded` stay. A song that
     * is [LeftOut] when the transaction runs is not queued. A new song is [unseen] until
     * [markSeen]; the backlog never is.
     */
    fun enqueue(
        volume: String,
        songs: List<Song>,
        newGeneration: Long,
        stamps: Map<Uri, FileStamp> = emptyMap(),
    ) {
        db.writableDatabase.transaction {
            val stored = storedGeneration(volume)
            val origin = if (stored == null) Origin.BACKLOG else Origin.NEW
            for (song in songs) {
                insert(this, volume, song, origin, stamps[song.uri], seen = stored == null)
            }
            val row = ContentValues()
            row.put("generation", newGeneration)
            // An update, not a replacement: the row also says whether to read in full ([rereads]).
            if (update("generations", row, "volume = ?", arrayOf(volume)) == 0) {
                row.put("volume", volume)
                insertOrThrow("generations", null, row)
            }
        }
    }

    /**
     * How often [volume] was marked to be read in full since it last was (SPEC-leave-out 6); 0 for
     * none, and for a volume that was never filled: its first fill reads everything.
     */
    fun rereads(volume: String): Int =
        db.readableDatabase
            .rawQuery("SELECT reread FROM generations WHERE volume = ?", arrayOf(volume))
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /**
     * After [volume] was read in full: queues the songs of [songs] the queue does not know as new
     * ones, the left-out ones excepted, and takes the volume's mark away unless it was marked again
     * since [seen] was read; all in one transaction. Known songs stay as they are. A song that was
     * on the phone at the last refresh is no news to the owner, who took it back in himself; one
     * that came since is [unseen]. A song of a backup that waits for its file is found by its stamp
     * in [stamps]. Returns the songs queued.
     */
    fun enqueueUnknown(
        volume: String,
        songs: List<Song>,
        seen: Int,
        stamps: Map<Uri, FileStamp> = emptyMap(),
    ): List<Song> =
        db.writableDatabase.transaction {
            val stored = storedGeneration(volume) ?: 0
            val queued = songs.filter { song ->
                val there = song.generationAdded <= stored
                !knows(this, song.uri) &&
                    insert(this, volume, song, Origin.NEW, stamps[song.uri], seen = there)
            }
            val row = ContentValues()
            row.put("reread", 0)
            update("generations", row, "volume = ? AND reread = ?", arrayOf(volume, "$seen"))
            queued
        }

    /** The new songs the owner has not seen in the list yet (SPEC-new-songs-badge 1). */
    fun unseen(): Set<Uri> =
        db.readableDatabase.rawQuery("SELECT uri FROM songs WHERE seen = 0", null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
        }

    /** The owner has seen the songs at [uris]; one the queue does not know is ignored. */
    fun markSeen(uris: Collection<Uri>) {
        val row = ContentValues()
        row.put("seen", 1)
        db.writableDatabase.transaction {
            for (uri in uris) update("songs", row, "uri = ?", arrayOf(uri.toString()))
        }
    }

    /** Whether the owner left [song] out (SPEC-leave-out 4). */
    override fun leftOut(song: Song): Boolean =
        LeftOut.holdsIn(db.readableDatabase, song.uri, song.relativePath)

    /**
     * Up to [limit] queued songs: all new before any backlog, oldest generation first; without
     * [includeBacklog], new songs only (SPEC-library-existing-songs, 1). Songs that are [setAside]
     * are left out.
     */
    fun next(limit: Int, includeBacklog: Boolean = true): List<Song> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT uri, relative_path, display_name, mime_type, duration_ms, generation_added
                FROM songs WHERE $TAKEABLE
                ORDER BY CASE origin WHEN ? THEN 0 ELSE 1 END, generation_added, uri
                LIMIT ?
                """
                    .trimIndent(),
                takeableArgs(includeBacklog) + arrayOf(Origin.NEW.name, limit.toString()),
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            Song(
                                Uri.parse(cursor.getString(0)),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                cursor.getLong(4),
                                cursor.getLong(5),
                            ),
                        )
                    }
                }
            }

    /** Every song the queue holds, in any state: the in-scope songs the app knows of. */
    fun all(): List<Song> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT uri, relative_path, display_name, mime_type, duration_ms, generation_added
                FROM songs ORDER BY generation_added, uri
                """
                    .trimIndent(),
                null,
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            Song(
                                Uri.parse(cursor.getString(0)),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                cursor.getLong(4),
                                cursor.getLong(5),
                            ),
                        )
                    }
                }
            }

    /** Marks [song] as processed. */
    fun markDone(song: Song) = setState(song, QueueState.DONE)

    /** Marks [song] as skipped. */
    fun markSkipped(song: Song) = setState(song, QueueState.SKIPPED)

    /**
     * Sets a queued [song] aside as waiting for the app's write grant. Only a row that is still
     * queued changes (a compare and set): a song that was done, skipped or removed meanwhile is not
     * touched, and nothing else of the row is.
     */
    fun markWaiting(song: Song) {
        val row = ContentValues()
        row.put("state", QueueState.WAITING_FOR_GRANT.name)
        db.writableDatabase.update(
            "songs",
            row,
            "uri = ? AND state = ?",
            arrayOf(song.uri.toString(), QueueState.QUEUED.name),
        )
    }

    /**
     * Puts the songs of [uris] that wait for a grant back in the queue, in one transaction; only
     * rows that are still waiting change, whatever else a URI is by now. Says how many came back.
     */
    fun returnWaiting(uris: Collection<Uri>): Int {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        var back = 0
        db.writableDatabase.transaction {
            for (uri in uris) {
                back +=
                    update(
                        "songs",
                        row,
                        "uri = ? AND state = ?",
                        arrayOf(uri.toString(), QueueState.WAITING_FOR_GRANT.name),
                    )
            }
        }
        return back
    }

    /** The URIs of the songs that wait for a write grant. */
    fun waitingUris(): Set<Uri> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri FROM songs WHERE state = ?",
                arrayOf(QueueState.WAITING_FOR_GRANT.name),
            )
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
            }

    /**
     * Keeps the songs at [uris] that are done or skipped as waiting for a network: only a lookup is
     * due for them, and it may not be made now (SPEC-work-offline 3). Any other row stays.
     */
    fun waitForNetwork(uris: Collection<Uri>) {
        val row = ContentValues()
        row.put("state", QueueState.WAITING_FOR_NETWORK.name)
        db.writableDatabase.transaction {
            for (uri in uris) {
                update(
                    "songs",
                    row,
                    "uri = ? AND state IN (?, ?)",
                    arrayOf(uri.toString(), QueueState.DONE.name, QueueState.SKIPPED.name),
                )
            }
        }
    }

    /**
     * Puts the songs that wait for a network back in the queue: all of them, or with [only] those
     * among it. Rows in any other state stay as they are.
     */
    fun returnFromNetwork(only: Collection<Uri>? = null) {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        val waiting = QueueState.WAITING_FOR_NETWORK.name
        db.writableDatabase.transaction {
            if (only == null) {
                update("songs", row, "state = ?", arrayOf(waiting))
            } else {
                for (uri in only) {
                    update("songs", row, "uri = ? AND state = ?", arrayOf(uri.toString(), waiting))
                }
            }
        }
    }

    /** The songs that wait for a network, with the filter of [next]. */
    fun networkWaitingUris(includeBacklog: Boolean = true): Set<Uri> =
        urisIn(QueueState.WAITING_FOR_NETWORK, includeBacklog)

    /**
     * Deletes [song] from the queue, and `pipeline`'s memory of it; its state and origin then read
     * as null.
     */
    fun remove(song: Song) {
        val uri = arrayOf(song.uri.toString())
        db.writableDatabase.transaction {
            delete("songs", "uri = ?", uri)
            delete("pipeline", "uri = ?", uri)
            delete("owners_lyrics", "uri = ?", uri)
        }
    }

    /**
     * Drops `pipeline`'s memory rows of songs the queue does not know (left by songs that went
     * before the memory left with them). The two share the database, not their classes.
     */
    fun forgetOrphanedMemory() {
        db.writableDatabase.transaction {
            for (table in listOf("pipeline", "owners_lyrics")) {
                execSQL("DELETE FROM $table WHERE uri NOT IN (SELECT uri FROM songs)")
            }
        }
    }

    /**
     * Sets [songs] aside: they stay queued, but [next] leaves them out until [returnSetAside]
     * (SPEC-pipeline, "Those three are set aside").
     */
    fun setAside(songs: List<Song>) {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        row.put("set_aside", 1)
        db.writableDatabase.transaction {
            for (song in songs) update("songs", row, "uri = ?", arrayOf(song.uri.toString()))
        }
    }

    /** Brings every song that was set aside back; says how many there were. */
    fun returnSetAside(): Int {
        val row = ContentValues()
        row.put("set_aside", 0)
        return db.writableDatabase.update("songs", row, "set_aside = 1", null)
    }

    /** Puts [song] back in the queue; its origin stays. */
    fun requeue(song: Song) = setState(song, QueueState.QUEUED)

    /**
     * How many times the owner's taps put the song at [uri] back in the queue ([requeueIn]), or
     * null when the queue does not know it. A run reads it when it takes the song and gives it to
     * [end] (SPEC-standings 10, 15 and part D).
     */
    fun requeues(uri: Uri): Int? = requeuesIn(db.readableDatabase, uri)

    private fun requeuesIn(from: SQLiteDatabase, uri: Uri): Int? =
        from.rawQuery("SELECT requeues FROM songs WHERE uri = ?", arrayOf(uri.toString())).use {
            if (it.moveToFirst()) it.getInt(0) else null
        }

    /**
     * Ends the run's or the service's turn with [song]: sets [state] only when the owner's taps did
     * not put the song back in the queue since the run took it ([seen], read by [requeues] at the
     * take; null: no check), in one statement that compares the counter. When they did, the song
     * stays queued, whatever the run learned about it is dropped by [discard] in the same
     * transaction (what the run remembered for the old state must not put back what the tap
     * forgot), and the answer is false: the song is work left, not an ended one. A song the queue
     * does not know any more is true, and nothing is done.
     */
    fun end(song: Song, state: QueueState, seen: Int?, discard: (Uri) -> Unit = {}): Boolean {
        if (seen == null) {
            setState(song, state)
            return true
        }
        return db.writableDatabase.transaction {
            val row = ContentValues()
            row.put("state", state.name)
            val changed =
                update(
                    "songs",
                    row,
                    "uri = ? AND requeues = ?",
                    arrayOf(song.uri.toString(), "$seen"),
                )
            if (changed > 0 || requeuesIn(this, song.uri) == null) {
                true
            } else {
                discard(song.uri)
                false
            }
        }
    }

    /**
     * For a turn that does not end a queue state (the alignment service's): when the owner's taps
     * put [uri] back in the queue since [seen], [discard] drops what the turn remembered, in one
     * transaction with the check; true when nothing changed.
     */
    fun settle(uri: Uri, seen: Int?, discard: (Uri) -> Unit): Boolean {
        if (seen == null) return true
        return db.writableDatabase.transaction {
            val now = requeuesIn(this, uri)
            if (now == null || now == seen) {
                true
            } else {
                discard(uri)
                false
            }
        }
    }

    /** Puts the song at [uri] back in the queue, when the queue knows it; its origin stays. */
    fun requeue(uri: Uri) {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        db.writableDatabase.update("songs", row, "uri = ?", arrayOf(uri.toString()))
    }

    /**
     * The owner's tap puts the song back in the queue inside the caller's transaction on [w]
     * (SPEC-standings 15): the song at [uri] goes back to work with the rest of that transaction,
     * or not at all; its origin stays, and its counter ([requeues]) goes up in the same statement.
     * Says how many rows changed: 0 when the queue does not know the song.
     */
    fun requeueIn(w: android.database.sqlite.SQLiteDatabase, uri: Uri): Int {
        // Counted: a run that holds the song since before the tap sees that it must not end it.
        val statement =
            w.compileStatement("UPDATE songs SET state = ?, requeues = requeues + 1 WHERE uri = ?")
        statement.bindString(1, QueueState.QUEUED.name)
        statement.bindString(2, uri.toString())
        return statement.executeUpdateDelete()
    }

    /**
     * Puts every skipped song back in the queue, except those at [except]: a song whose remembered
     * answer says nothing is due stays skipped, and is not work.
     */
    fun requeueSkipped(except: Set<Uri> = emptySet()) {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        db.writableDatabase.transaction {
            // The ones left alone are named first, then put back: there are few, and a list in the
            // statement could grow past SQLite's limit of variables.
            val kept = except.filter { uri ->
                rawQuery(
                        "SELECT 1 FROM songs WHERE uri = ? AND state = ?",
                        arrayOf(uri.toString(), QueueState.SKIPPED.name),
                    )
                    .use { it.moveToFirst() }
            }
            update("songs", row, "state = ?", arrayOf(QueueState.SKIPPED.name))
            val back = ContentValues()
            back.put("state", QueueState.SKIPPED.name)
            for (uri in kept) update("songs", back, "uri = ?", arrayOf(uri.toString()))
        }
    }

    /**
     * Sets the songs at [uris] that are queued back to skipped, in one transaction: songs the job
     * leaves alone are no work for a run (SPEC-status, review fix F15). Only a queued row changes.
     */
    fun skipQueued(uris: Collection<Uri>) {
        val row = ContentValues()
        row.put("state", QueueState.SKIPPED.name)
        db.writableDatabase.transaction {
            for (uri in uris) {
                update(
                    "songs",
                    row,
                    "uri = ? AND state = ?",
                    arrayOf(uri.toString(), QueueState.QUEUED.name),
                )
            }
        }
    }

    /**
     * Puts the songs at [uris] that are done back in the queue, their origin kept (SPEC-library, "A
     * done song with more to do"); songs in any other state, and unknown ones, stay as they are.
     */
    fun requeueDone(uris: Collection<Uri>) {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        db.writableDatabase.transaction {
            for (uri in uris) {
                val done = arrayOf(uri.toString(), QueueState.DONE.name)
                update("songs", row, "uri = ? AND state = ?", done)
            }
        }
    }

    /** The state of [song], or null when it is unknown. */
    fun state(song: Song): QueueState? = column(song, "state")?.let(QueueState::valueOf)

    /** The origin of [song], or null when it is unknown. */
    fun origin(song: Song): Origin? = column(song, "origin")?.let(Origin::valueOf)

    /** The URIs of the songs waiting in the queue (the app marks them "queued"). */
    fun queuedUris(): Set<Uri> =
        db.readableDatabase
            .rawQuery("SELECT uri FROM songs WHERE state = ?", arrayOf(QueueState.QUEUED.name))
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
            }

    /**
     * The URIs of the queued songs, those set aside included, with the filter of [next]: the songs
     * a run for the charger would try (SPEC-status 5).
     */
    fun queuedWork(includeBacklog: Boolean = true): Set<Uri> =
        urisIn(QueueState.QUEUED, includeBacklog)

    private fun urisIn(state: QueueState, includeBacklog: Boolean): Set<Uri> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri FROM songs WHERE state = ? AND (origin = ? OR ? = '1')",
                arrayOf(
                    state.name,
                    Origin.NEW.name,
                    if (includeBacklog) "1" else "0",
                ),
            )
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
            }

    /**
     * How many songs [next] can still take: queued, not set aside, and new ones only without
     * [includeBacklog] (the run's y, SPEC-status 2a).
     */
    fun toHandOver(includeBacklog: Boolean = true): Int =
        db.readableDatabase
            .rawQuery("SELECT COUNT(*) FROM songs WHERE $TAKEABLE", takeableArgs(includeBacklog))
            .use {
                it.moveToFirst()
                it.getInt(0)
            }

    /** The songs [next] can still take, those [toHandOver] counts. */
    fun takeable(includeBacklog: Boolean = true): Set<Uri> =
        urisOf("SELECT uri FROM songs WHERE $TAKEABLE", takeableArgs(includeBacklog))

    /** The songs a run has ended: done, skipped, or waiting for nothing but a network. */
    fun ended(): Set<Uri> =
        urisOf(
            "SELECT uri FROM songs WHERE state IN (?, ?, ?)",
            arrayOf(
                QueueState.DONE.name,
                QueueState.SKIPPED.name,
                QueueState.WAITING_FOR_NETWORK.name,
            ),
        )

    /** The songs no module remembers anything about, whatever their file's stamp. */
    fun unremembered(): Set<Uri> =
        urisOf(
            "SELECT uri FROM songs WHERE " +
                MEMORIES.joinToString(" AND ") { "uri NOT IN (SELECT uri FROM $it)" },
            emptyArray(),
        )

    private fun urisOf(sql: String, args: Array<String>): Set<Uri> =
        db.readableDatabase.rawQuery(sql, args).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
        }

    /**
     * How many songs are set aside: still queued, but left out of [next]; with the filter of [next]
     * ([includeBacklog] false leaves the backlog's out).
     */
    fun setAsideCount(includeBacklog: Boolean = true): Int =
        db.readableDatabase
            .rawQuery(
                "SELECT COUNT(*) FROM songs WHERE state = ? AND set_aside = 1 " +
                    "AND (origin = ? OR ? = '1')",
                arrayOf(
                    QueueState.QUEUED.name,
                    Origin.NEW.name,
                    if (includeBacklog) "1" else "0",
                ),
            )
            .use {
                it.moveToFirst()
                it.getInt(0)
            }

    /** Number of songs waiting in the queue. */
    fun queuedCount(): Int =
        db.readableDatabase
            .rawQuery("SELECT COUNT(*) FROM songs WHERE state = ?", arrayOf(QueueState.QUEUED.name))
            .use {
                it.moveToFirst()
                it.getInt(0)
            }

    /**
     * Keeps [stamp], the file's stamp as the app's own write left it, on the row of [uri]; null
     * clears it. A song the queue does not know keeps nothing.
     */
    override fun keep(uri: Uri, stamp: FileStamp?) {
        val row = ContentValues()
        row.put("kept_size", stamp?.size)
        row.put("kept_date_modified", stamp?.dateModified)
        row.put("kept_generation_modified", stamp?.generationModified)
        db.writableDatabase.update("songs", row, "uri = ?", arrayOf(uri.toString()))
    }

    /** The stamp kept for [uri] by [keep], or null when there is none. */
    fun keptStamp(uri: Uri): FileStamp? =
        db.readableDatabase
            .rawQuery(
                "SELECT kept_size, kept_date_modified, kept_generation_modified " +
                    "FROM songs WHERE uri = ? AND kept_size IS NOT NULL",
                arrayOf(uri.toString()),
            )
            .use {
                if (it.moveToFirst()) FileStamp(it.getLong(0), it.getLong(1), it.getLong(2))
                else null
            }

    private fun knows(from: SQLiteDatabase, uri: Uri): Boolean =
        from.rawQuery("SELECT 1 FROM songs WHERE uri = ?", arrayOf(uri.toString())).use {
            it.moveToFirst()
        }

    /**
     * Queues [song], or brings a known one up to date; false when it is left out. A song the queue
     * does not know may be one a backup waits for: what the backup says of it is there before it is
     * queued, and may leave it out (SPEC-backup 10).
     */
    private fun insert(
        writable: SQLiteDatabase,
        volume: String,
        song: Song,
        origin: Origin,
        current: FileStamp?,
        seen: Boolean,
    ): Boolean {
        if (current != null && !knows(writable, song.uri)) {
            AwaitedSongs(db).arrived(writable, song, current)
        }
        if (LeftOut.holdsIn(writable, song.uri, song.relativePath)) return false
        val row = ContentValues()
        row.put("uri", song.uri.toString())
        row.put("volume", volume)
        row.put("relative_path", song.relativePath)
        row.put("display_name", song.displayName)
        row.put("mime_type", song.mimeType)
        row.put("duration_ms", song.durationMs)
        row.put("generation_added", song.generationAdded)
        row.put("origin", origin.name)
        row.put("state", QueueState.QUEUED.name)
        row.put("seen", if (seen) 1 else 0)
        val inserted =
            writable.insertWithOnConflict("songs", null, row, SQLiteDatabase.CONFLICT_IGNORE)
        if (inserted == -1L) {
            // A known song may have moved or been renamed: it takes the row's folder, name and
            // type, so the `.lrc` goes where the file is now. State, origin and generation stay.
            val place = ContentValues()
            place.put("relative_path", song.relativePath)
            place.put("display_name", song.displayName)
            place.put("mime_type", song.mimeType)
            writable.update("songs", place, "uri = ?", arrayOf(song.uri.toString()))
            val again = ContentValues()
            again.put("state", QueueState.QUEUED.name)
            // A song that waits for a grant is a new song when its file changed from outside
            // (SPEC-write-grants, "Who can change what"); the app's own write left the kept
            // stamp, which changes nothing, as for a done song. So is one that waits for a network.
            // IS NOT compares with NULL as a value: a row without a kept stamp is queued again.
            val unlessOwn =
                if (current == null) ""
                else
                    " AND (kept_size IS NOT ? OR kept_date_modified IS NOT ? OR " +
                        "kept_generation_modified IS NOT ?)"
            val args =
                listOfNotNull(
                    song.uri.toString(),
                    QueueState.DONE.name,
                    QueueState.WAITING_FOR_GRANT.name,
                    QueueState.WAITING_FOR_NETWORK.name,
                    current?.size?.toString(),
                    current?.dateModified?.toString(),
                    current?.generationModified?.toString(),
                )
            writable.update(
                "songs",
                again,
                "uri = ? AND state IN (?, ?, ?)$unlessOwn",
                args.toTypedArray(),
            )
        }
        return true
    }

    private fun takeableArgs(includeBacklog: Boolean): Array<String> =
        arrayOf(QueueState.QUEUED.name, Origin.NEW.name, if (includeBacklog) "1" else "0")

    private fun setState(song: Song, state: QueueState) {
        val row = ContentValues()
        row.put("state", state.name)
        db.writableDatabase.update("songs", row, "uri = ?", arrayOf(song.uri.toString()))
    }

    private fun column(song: Song, name: String): String? =
        db.readableDatabase
            .rawQuery("SELECT $name FROM songs WHERE uri = ?", arrayOf(song.uri.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null }
}
