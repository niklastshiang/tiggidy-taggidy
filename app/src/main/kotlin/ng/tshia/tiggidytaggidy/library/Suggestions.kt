package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import java.io.File
import java.io.IOException
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** What a suggestion is about (SPEC-suggestions 1); the title and artist are one item. */
enum class SuggestionItem {
    NAME,
    ALBUM,
    YEAR,
    TRACK,
    COVER,
    LYRICS,
    GENRE,
    MOOD,
    BPM,
    ALBUM_ARTIST,
    DISC,
    LOUDNESS,
}

/** How a suggestion relates to what the file says (SPEC-suggestions 1 to 3). */
enum class SuggestionKind {
    /** The item is missing in the file. */
    FILLS,

    /** What the automatic mode changes by itself today (junk, a small cover, a top category). */
    MENDS,

    /** Something is there and the app knows another. */
    DIFFERS,
}

/**
 * One suggestion: the plan of one item of a write, kept instead of being written. [stamp] is the
 * file it was found for, [before] what the file said then (null: nothing), [after] what it would
 * say, in the form of [SuggestionCodec]; for the cover it is the name of the picture's file.
 * [source] says where it comes from; [ticked] whether "Accept" takes it.
 */
data class Suggestion(
    val uri: Uri,
    val stamp: FileStamp,
    val item: SuggestionItem,
    val kind: SuggestionKind,
    val before: String?,
    val after: String,
    val source: String?,
    val ticked: Boolean,
    /** For the cover item only: the bookkeeping of the write it stands for; null: none. */
    val coverNotes: CoverNotes? = null,
)

/**
 * One suggestion that waits for a song of the index, without its value
 * ([Suggestions.waitingKinds]): what the list needs to count and to colour, read for every song at
 * once.
 */
data class WaitingKind(
    val uri: Uri,
    val stamp: FileStamp,
    val item: SuggestionItem,
    val kind: SuggestionKind,
)

/**
 * One no of the owner ([Declined.all]): [item] of [uri], given while the file said [fileSaid]. The
 * [value] is what was suggested and declined; null is a no for whatever is suggested for the item.
 */
data class DeclinedNo(
    val uri: Uri,
    val item: SuggestionItem,
    val fileSaid: String,
    val value: String? = null,
)

/** Which noes of an item a take-back takes (SPEC-standings 9). */
sealed interface NoOf {
    /** Every no of the item given while the file said what the view showed, whatever its value. */
    data object Every : NoOf

    /** The one no for [value] (null: the no for whatever is suggested). */
    data class Given(val value: String?) : NoOf
}

/** One suggestion that waits for a song of the index ([Suggestions.waitingInTheIndex]). */
data class WaitingRow(
    val uri: Uri,
    val stamp: FileStamp,
    val item: SuggestionItem,
    val kind: SuggestionKind,
    /** What the file would say, as [Suggestion.after]. */
    val after: String,
)

/**
 * The suggestions of the queue's database (SPEC-suggestions 1, 5, 13), one row per song and item,
 * and the covers that wait as files in [folder] (`filesDir/suggestions/`), named by the row. A file
 * is written before its row and a row goes before its file, so a death between the two leaves a
 * file without a row, which [sweep] removes; a row whose file is missing is dropped when it is
 * read. Every read and change is for the stamp the caller holds: a row of another stamp is neither
 * returned nor deleted (the caller's stamp may be behind a write the rows followed; CLAUDE.md,
 * "Memories").
 */
class Suggestions(private val db: QueueDatabase, private val folder: File) {

    /**
     * Keeps [suggestion] in the place of the one of the same song and item; a cover item needs its
     * picture [cover] (and is given the name of its file as [Suggestion.after]). Returns the row as
     * kept.
     */
    fun put(suggestion: Suggestion, cover: ByteArray? = null): Suggestion =
        synchronized(LOCK) {
            require((suggestion.item == SuggestionItem.COVER) == (cover != null)) {
                "a cover, and only a cover, comes with its picture"
            }
            val kept =
                if (cover == null) {
                    suggestion
                } else {
                    suggestion.copy(after = writeCover(cover))
                }
            val old: String?
            try {
                old = coverFileOf(kept.uri, kept.item)
                db.writableDatabase.insertWithOnConflict(
                    TABLE,
                    null,
                    row(kept),
                    android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                )
            } catch (e: RuntimeException) {
                if (cover != null) File(folder, kept.after).delete()
                throw e
            }
            if (old != null && old != kept.after) File(folder, old).delete()
            kept
        }

    /**
     * Keeps every plan of [items] (a suggestion, with its picture for a cover) in one transaction
     * under the lock of every change, or none: [stillCurrent] is asked first, inside the
     * transaction, and when it says no (the file is not at the plans' stamp any more) nothing is
     * kept and false is returned, so that a plan for a stamp that is behind never replaces the row
     * of a newer one (SPEC-suggestions, "Review of phase 2, races", 3). A plan that fails half way
     * leaves no row and no picture file; the pictures of replaced rows go after the commit. The
     * pictures are written to their files before the lock is taken and before the transaction
     * begins; only the stamp check and the rows are under them. As the files are there before their
     * rows, their names are in [IN_FLIGHT] from before the first byte until the rows are in (or the
     * files are gone), and [sweep] leaves them alone.
     */
    fun putAll(items: List<Pair<Suggestion, ByteArray?>>, stillCurrent: () -> Boolean): Boolean {
        val written = mutableListOf<String>()
        try {
            return putAllReserving(items, stillCurrent, written)
        } finally {
            // The row is in (or the plan failed and the files are gone): [sweep] may look at the
            // names again.
            synchronized(LOCK) { IN_FLIGHT.removeAll(written.toSet()) }
        }
    }

    private fun putAllReserving(
        items: List<Pair<Suggestion, ByteArray?>>,
        stillCurrent: () -> Boolean,
        written: MutableList<String>,
    ): Boolean {
        try {
            // The pictures go to their files first, outside the lock and the transaction (a file
            // write is slow, and the stamp is to be read as late as can be). Whatever comes of the
            // plan, they are removed again when it keeps no row for them.
            val ready = items.map { (suggestion, cover) ->
                require((suggestion.item == SuggestionItem.COVER) == (cover != null)) {
                    "a cover, and only a cover, comes with its picture"
                }
                if (cover == null) {
                    suggestion
                } else {
                    // The name is told to [sweep] before the file exists (a file in the folder
                    // without a row is what the sweep deletes): it is taken up again when the row
                    // is in, or the files are gone.
                    val name = "${UUID.randomUUID()}.pic"
                    synchronized(LOCK) { IN_FLIGHT += name }
                    written += name
                    suggestion.copy(after = writeCover(cover, name))
                }
            }
            return synchronized(LOCK) {
                val replaced = mutableListOf<String>()
                val kept =
                    db.writableDatabase.transaction {
                        if (!stillCurrent()) return@transaction false
                        for (suggestion in ready) {
                            coverFileOf(suggestion.uri, suggestion.item)?.let {
                                if (it != suggestion.after) replaced += it
                            }
                            insertWithOnConflict(
                                TABLE,
                                null,
                                row(suggestion),
                                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                            )
                        }
                        true
                    }
                if (kept) replaced.forEach { File(folder, it).delete() } else cleanUp(written)
                kept
            }
        } catch (e: RuntimeException) {
            cleanUp(written)
            throw e
        } catch (e: IOException) {
            cleanUp(written)
            throw e
        }
    }

    private fun cleanUp(names: List<String>) = names.forEach { File(folder, it).delete() }

    /** The suggestions kept for [uri] as the file is now ([stamp]), in the order of the items. */
    fun of(uri: Uri, stamp: FileStamp): List<Suggestion> =
        synchronized(LOCK) {
            query("uri = ? AND $SAME_FILE", arrayOf(uri.toString()) + stamp.args()).filter {
                it.hasItsPicture()
            }
        }

    /**
     * Every suggestion that waits for a song of the index, at the stamp the index holds for it. The
     * pictures of the cover rows are looked at after the lock is let go (a stat per cover would
     * hold up every other reader of the store): a picture is a file of its own name that goes only
     * with its row, so a row replaced meanwhile is at worst counted once more, as the answer of a
     * moment ago, which the run reads again for every song.
     */
    fun waitingInTheIndex(): List<WaitingRow> =
        rowsInTheIndex().filter { it.item != SuggestionItem.COVER || File(folder, it.after).isFile }

    /**
     * [waitingInTheIndex] without the values, for the whole list at once (one query, no value read
     * but a cover's file name, whose picture must still be there). The same rows, the same order.
     */
    fun waitingKinds(): List<WaitingKind> {
        val rows =
            synchronized(LOCK) {
                db.readableDatabase
                    .rawQuery(
                        """
                    SELECT s.uri, s.item, s.size, s.date_modified, s.generation_modified, s.kind,
                        CASE WHEN s.item = '${SuggestionItem.COVER.name}' THEN s.after END
                    FROM $TABLE s
                    JOIN song_index i ON i.uri = s.uri AND i.size = s.size AND
                        i.date_modified = s.date_modified AND
                        i.generation_modified = s.generation_modified
                    JOIN songs q ON q.uri = s.uri
                    ORDER BY s.uri, s.item
                    """
                            .trimIndent(),
                        null,
                    )
                    .use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(
                                    WaitingKind(
                                        Uri.parse(cursor.getString(0)),
                                        FileStamp(
                                            cursor.getLong(2),
                                            cursor.getLong(3),
                                            cursor.getLong(4),
                                        ),
                                        SuggestionItem.valueOf(cursor.getString(1)),
                                        SuggestionKind.valueOf(cursor.getString(5)),
                                    ) to cursor.getString(6),
                                )
                            }
                        }
                    }
            }
        // The pictures of the covers are looked at after the lock is let go, as in
        // waitingInTheIndex.
        return rows
            .filter { (kind, picture) ->
                kind.item != SuggestionItem.COVER ||
                    (picture != null && File(folder, picture).isFile)
            }
            .map { it.first }
    }

    private fun rowsInTheIndex(): List<WaitingRow> =
        synchronized(LOCK) {
            db.readableDatabase
                .rawQuery(
                    """
                    SELECT s.uri, s.item, s.size, s.date_modified, s.generation_modified, s.kind,
                        s.after
                    FROM $TABLE s
                    JOIN song_index i ON i.uri = s.uri AND i.size = s.size AND
                        i.date_modified = s.date_modified AND
                        i.generation_modified = s.generation_modified
                    JOIN songs q ON q.uri = s.uri
                    ORDER BY s.uri, s.item
                    """
                        .trimIndent(),
                    null,
                )
                .use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            val item = SuggestionItem.valueOf(cursor.getString(1))
                            val after = cursor.getString(6)
                            add(
                                WaitingRow(
                                    Uri.parse(cursor.getString(0)),
                                    FileStamp(
                                        cursor.getLong(2),
                                        cursor.getLong(3),
                                        cursor.getLong(4),
                                    ),
                                    item,
                                    SuggestionKind.valueOf(cursor.getString(5)),
                                    after,
                                ),
                            )
                        }
                    }
                }
        }

    /** Every suggestion kept for [uri], whatever stamp it was found for. */
    fun all(uri: Uri): List<Suggestion> =
        synchronized(LOCK) {
            query("uri = ?", arrayOf(uri.toString())).filter { it.hasItsPicture() }
        }

    /**
     * Whether a suggestion of [item] is waiting for [uri] as the file is now ([stamp]); with
     * [exceptDiffers] only one that fills or mends counts.
     */
    fun has(
        uri: Uri,
        stamp: FileStamp,
        item: SuggestionItem,
        exceptDiffers: Boolean = false,
    ): Boolean =
        synchronized(LOCK) {
            db.readableDatabase
                .rawQuery(
                    "SELECT 1 FROM $TABLE WHERE uri = ? AND item = ? AND $SAME_FILE" +
                        if (exceptDiffers) " AND kind <> '${SuggestionKind.DIFFERS.name}'" else "",
                    arrayOf(uri.toString(), item.name) + stamp.args(),
                )
                .use { it.moveToFirst() }
        }

    /** The picture of the cover suggestion [suggestion], or null when its file is gone. */
    fun cover(suggestion: Suggestion): ByteArray? =
        try {
            File(folder, suggestion.after).readBytes()
        } catch (e: IOException) {
            null
        }

    /** Takes the suggestion of [item] of [uri] for [stamp] away; true when there was one. */
    fun remove(uri: Uri, stamp: FileStamp, item: SuggestionItem): Boolean =
        remove(
            "uri = ? AND item = ? AND $SAME_FILE",
            arrayOf(uri.toString(), item.name) + stamp.args(),
        ) > 0

    /**
     * Takes the row of [item] of [kind] for [stamp] away, and only that kind: a row of another kind
     * that arrived meanwhile stays.
     */
    fun remove(uri: Uri, stamp: FileStamp, item: SuggestionItem, kind: SuggestionKind): Boolean =
        remove(
            "uri = ? AND item = ? AND kind = ? AND $SAME_FILE",
            arrayOf(uri.toString(), item.name, kind.name) + stamp.args(),
        ) > 0

    /** Takes every suggestion of [uri] for [stamp] away; those of another stamp stay. */
    fun removeAll(uri: Uri, stamp: FileStamp): Int =
        remove("uri = ? AND $SAME_FILE", arrayOf(uri.toString()) + stamp.args())

    /**
     * Declines [rows] (read for [stamp]) in one transaction (SPEC-suggestions 8, "Decline all"):
     * each row goes only when it is still the very row that was read (same item, stamp and value),
     * and the [noes] are given in the same transaction. When fewer rows went than were given,
     * nothing is changed and false is returned (the card is not what waits). The pictures of the
     * cover rows that went are deleted after the commit, so no declined picture stays behind as a
     * file. Under the lock of every change; the caller holds the song's claim, so no write of the
     * song moves these rows meanwhile.
     */
    fun declineRows(
        uri: Uri,
        stamp: FileStamp,
        rows: List<Suggestion>,
        noes: List<DeclinedLine>,
    ): Boolean =
        synchronized(LOCK) {
            val kept =
                try {
                    db.writableDatabase.transaction {
                        if (consumeIn(this, uri, stamp, rows) != rows.size) throw ShortOfRows()
                        for (no in noes) Declined.declineIn(
                            this,
                            uri,
                            no.item,
                            no.value,
                            no.fileSaid,
                        )
                    }
                    true
                } catch (e: ShortOfRows) {
                    false
                }
            // The row went first: a death before this leaves a file without a row, which [sweep]
            // removes.
            if (kept) deletePictures(rows)
            kept
        }

    /**
     * The rows [consumed] are gone (a write or a no took them): the pictures of the cover rows
     * among them are deleted, after the commit that took the rows (a death before this leaves a
     * file without a row, which [sweep] removes).
     */
    fun deletePictures(consumed: List<Suggestion>) {
        synchronized(LOCK) {
            consumed
                .filter { it.item == SuggestionItem.COVER }
                .forEach { File(folder, it.after).delete() }
        }
    }

    /** The transaction of [declineRows] found fewer rows than the card showed. */
    private class ShortOfRows : RuntimeException()

    /** Takes every suggestion of [uri] away, whatever its stamp (Retry, the song is gone). */
    fun forget(uri: Uri): Int = remove("uri = ?", arrayOf(uri.toString()))

    /**
     * The app's own write, its putting back of a copy or its undo changed the file from [before] to
     * [after]: the suggestions found for [before] go along. Those of another stamp stay.
     */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) = moveRows(db, uri, before, after)

    /** The songs with a suggestion, each with the stamps its suggestions were found for. */
    fun stamps(): Map<Uri, Set<FileStamp>> =
        synchronized(LOCK) {
            db.readableDatabase
                .rawQuery(
                    "SELECT DISTINCT uri, size, date_modified, generation_modified FROM $TABLE",
                    null,
                )
                .use {
                    val found = mutableMapOf<Uri, MutableSet<FileStamp>>()
                    while (it.moveToNext()) {
                        found
                            .getOrPut(Uri.parse(it.getString(0))) { mutableSetOf() }
                            .add(FileStamp(it.getLong(1), it.getLong(2), it.getLong(3)))
                    }
                    found
                }
        }

    /**
     * Removes the files in the folder that no row names (a death between a picture's file and its
     * row, or between a row's end and its file's), and the half-written ones. Run at the start of a
     * run and of the service; safe at any time. It holds the lock of every change, but [putAll]
     * writes its pictures before it takes the lock, so a file without a row may be one whose row is
     * about to come: it decides on the answers of two reads, under the lock. (1) The rows' names
     * (an error ends the sweep, nothing is deleted; no row at all means every file not in flight
     * goes). (2) [IN_FLIGHT], the names of pictures a [putAll] of this process is writing or has
     * written and whose rows are not in yet (the file and its `.tmp`): those stay. A folder that
     * cannot be listed ends the sweep without deleting. A file of a process that died stays in no
     * set, so it goes.
     */
    fun sweep() {
        synchronized(LOCK) {
            val named =
                db.readableDatabase
                    .rawQuery(
                        "SELECT after FROM $TABLE WHERE item = ?",
                        arrayOf(SuggestionItem.COVER.name),
                    )
                    .use {
                        val names = mutableSetOf<String>()
                        while (it.moveToNext()) names += it.getString(0)
                        names
                    }
            folder
                .listFiles()
                ?.filter {
                    it.isFile && it.name !in named && it.name.removeSuffix(".tmp") !in IN_FLIGHT
                }
                ?.forEach { it.delete() }
        }
    }

    private fun remove(where: String, args: Array<String>): Int =
        synchronized(LOCK) {
            val pictures =
                query(where, args).filter { it.item == SuggestionItem.COVER }.map { it.after }
            val removed = db.writableDatabase.delete(TABLE, where, args)
            // Inside the caller's transaction the rows may still come back (a later statement
            // throws and the transaction rolls back), and then the files would be gone with the
            // rows alive: the files stay, and the caller's [sweep] after its commit, or the next
            // run's, takes them (review fix F5).
            if (!db.writableDatabase.inTransaction()) {
                // The row goes first: a death before this leaves a file without a row.
                pictures.forEach { File(folder, it).delete() }
            }
            removed
        }

    private fun Suggestion.hasItsPicture(): Boolean {
        if (item != SuggestionItem.COVER || File(folder, after).isFile) return true
        // A row without its file is no suggestion; it goes without harm.
        db.writableDatabase.delete(
            TABLE,
            "uri = ? AND item = ? AND $SAME_FILE",
            arrayOf(uri.toString(), item.name) + stamp.args(),
        )
        return false
    }

    private fun coverFileOf(uri: Uri, item: SuggestionItem): String? =
        if (item != SuggestionItem.COVER) {
            null
        } else {
            db.readableDatabase
                .rawQuery(
                    "SELECT after FROM $TABLE WHERE uri = ? AND item = ?",
                    arrayOf(uri.toString(), item.name),
                )
                .use { if (it.moveToFirst()) it.getString(0) else null }
        }

    private fun writeCover(bytes: ByteArray, name: String = "${UUID.randomUUID()}.pic"): String {
        folder.mkdirs()
        val temporary = File(folder, "$name.tmp")
        try {
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(File(folder, name)))
                throw IOException("cannot rename $temporary")
        } catch (e: IOException) {
            temporary.delete()
            throw e
        }
        return name
    }

    private fun query(where: String, args: Array<String>): List<Suggestion> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri, item, size, date_modified, generation_modified, kind, before, after, " +
                    "source, ticked, cover_notes FROM $TABLE WHERE $where ORDER BY item",
                args,
            )
            .use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.read() else null }
                    .toList()
                    .sortedBy { it.item.ordinal }
            }

    private fun Cursor.read() =
        Suggestion(
            uri = Uri.parse(getString(0)),
            stamp = FileStamp(getLong(2), getLong(3), getLong(4)),
            item = SuggestionItem.valueOf(getString(1)),
            kind = SuggestionKind.valueOf(getString(5)),
            before = if (isNull(6)) null else getString(6),
            after = getString(7),
            source = if (isNull(8)) null else getString(8),
            ticked = getInt(9) == 1,
            coverNotes = if (isNull(10)) null else notesOf(getString(10)),
        )

    private fun row(s: Suggestion) =
        ContentValues().apply {
            put("uri", s.uri.toString())
            put("item", s.item.name)
            put("size", s.stamp.size)
            put("date_modified", s.stamp.dateModified)
            put("generation_modified", s.stamp.generationModified)
            put("kind", s.kind.name)
            put("before", s.before)
            put("after", s.after)
            put("source", s.source)
            put("ticked", if (s.ticked) 1 else 0)
            put("cover_notes", s.coverNotes?.let(::notesText))
        }

    companion object {
        private const val TABLE = "suggestions"

        private fun notesText(notes: CoverNotes): String =
            JSONObject()
                .put("replaced", notes.replaced ?: JSONObject.NULL)
                .put("standIn", notes.standIn ?: JSONObject.NULL)
                .put("album", JSONArray(notes.album.map { it.toString() }))
                .toString()

        private fun notesOf(text: String): CoverNotes {
            val json = JSONObject(text)
            val album = json.getJSONArray("album")
            return CoverNotes(
                if (json.isNull("replaced")) null else json.getString("replaced"),
                if (json.isNull("standIn")) null else json.getString("standIn"),
                List(album.length()) { Uri.parse(album.getString(it)) },
            )
        }

        private const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"

        /** One lock for every instance: the rows and the files change together. */
        private val LOCK = Any()

        /**
         * Names of pictures a `putAll` is writing or has written whose rows are not in yet; guarded
         * by [LOCK]. In memory on purpose: a process that dies takes its half-done plan with it,
         * and the next sweep removes the files.
         */
        private val IN_FLIGHT = mutableSetOf<String>()

        /**
         * The suggestions of [uri] found for [before] go along to [after], in one statement; those
         * of any other stamp stay (the one place that moves rows: the gate, the owner's write, the
         * safety rows' settling, the putting back). Needs no folder, as no file moves.
         */
        fun moveRows(db: QueueDatabase, uri: Uri, before: FileStamp, after: FileStamp) {
            synchronized(LOCK) {
                db.writableDatabase.update(
                    TABLE,
                    ContentValues().apply {
                        put("size", after.size)
                        put("date_modified", after.dateModified)
                        put("generation_modified", after.generationModified)
                    },
                    "uri = ? AND $SAME_FILE",
                    arrayOf(uri.toString()) + before.args(),
                )
            }
        }

        /**
         * The suggestions of [uri] found for [stamp] go, those of any other stamp stay (an undo, or
         * a caller that found its file changed: it speaks for its own stamp only). The pictures of
         * cover rows stay as files until the next [sweep], which names none of them.
         */
        fun dropRows(db: QueueDatabase, uri: Uri, stamp: FileStamp) {
            synchronized(LOCK) {
                db.writableDatabase.delete(
                    TABLE,
                    "uri = ? AND $SAME_FILE",
                    arrayOf(uri.toString()) + stamp.args(),
                )
            }
        }

        /**
         * The owner changed [items] of [uri] himself, in the file as it is now ([stamp]): a
         * suggestion waiting for one of them is ended, so that "Accept all" cannot overwrite his
         * choice later. The rows of other items stay (they were moved along already).
         */
        fun endItems(db: QueueDatabase, uri: Uri, stamp: FileStamp, items: Set<SuggestionItem>) {
            if (items.isEmpty()) return
            synchronized(LOCK) { endItemsIn(db.writableDatabase, uri, stamp, items) }
        }

        /** [endItems], inside the caller's transaction on [w] (the one of an accepted write). */
        fun endItemsIn(w: SQLiteDatabase, uri: Uri, stamp: FileStamp, items: Set<SuggestionItem>) {
            for (item in items) {
                w.delete(
                    TABLE,
                    "uri = ? AND item = ? AND $SAME_FILE",
                    arrayOf(uri.toString(), item.name) + stamp.args(),
                )
            }
        }

        /**
         * The suggestion for [item] of [uri] ends whatever its stamp, in the transaction on [w].
         */
        fun endItemIn(w: SQLiteDatabase, uri: Uri, item: SuggestionItem) {
            w.delete(TABLE, "uri = ? AND item = ?", arrayOf(uri.toString(), item.name))
        }

        /**
         * Inside the caller's transaction: the suggestions [taken] (read for [stamp]) are consumed
         * by a write that has been made. A row goes only when it is still the very row that was
         * read (same item, same stamp, same value, same kind), so that a newer find for the item
         * that came meanwhile is not lost, and a difference that replaced a fill never goes for the
         * fill's sake; the pictures of cover rows stay as files until the next [sweep]. Returns how
         * many rows went.
         */
        fun consumeIn(w: SQLiteDatabase, uri: Uri, stamp: FileStamp, taken: List<Suggestion>): Int {
            var gone = 0
            for (s in taken) {
                gone +=
                    w.delete(
                        TABLE,
                        "uri = ? AND item = ? AND after = ? AND kind = ? AND $SAME_FILE",
                        arrayOf(uri.toString(), s.item.name, s.after, s.kind.name) + stamp.args(),
                    )
            }
            return gone
        }

        private fun FileStamp.args() =
            arrayOf(size.toString(), dateModified.toString(), generationModified.toString())
    }
}

/**
 * A no to give: [value] of [item] (null: whatever is suggested for it) while the file says
 * [fileSaid].
 */
data class DeclinedLine(val item: SuggestionItem, val value: String?, val fileSaid: String)

/**
 * The owner's noes (SPEC-suggestions 9): per song, item and suggested value, with what the file
 * said then. A no holds while the file says the same for that item; it survives the app's own
 * writes, an undo and a change of other parts of the file, because it is not tied to a stamp, and
 * only Retry ([forget]) takes it away.
 */
class Declined(private val db: QueueDatabase) {

    /**
     * The owner declines [value] for [item] of [uri] while the file says [fileSaid]; a null [value]
     * declines whatever is suggested for the item (the names kept since release 5).
     */
    fun decline(uri: Uri, item: SuggestionItem, value: String?, fileSaid: String) {
        db.writableDatabase.transaction { declineIn(this, uri, item, value, fileSaid) }
    }

    /**
     * Whether [value] for [item] of [uri] is declined while the file says [fileSays]: a no for this
     * value, or for any value, that was given when the file said the same; null [fileSays]: see
     * [holds].
     */
    fun isDeclined(uri: Uri, item: SuggestionItem, value: String, fileSays: String?): Boolean =
        db.readableDatabase
            .rawQuery(
                "SELECT 1 FROM $TABLE WHERE uri = ? AND item = ? AND (CAST(? AS INTEGER) = 0 OR file_said = ?) " +
                    "AND (value IS NULL OR value = ?)",
                arrayOf(
                    uri.toString(),
                    item.name,
                    if (fileSays == null) "0" else "1",
                    fileSays ?: "",
                    value,
                ),
            )
            .use { it.moveToFirst() }

    /**
     * Whether [item] of [uri] counts as settled by a no: there is one, for any value, that holds
     * while the file says [fileSays]. A null [fileSays] (the file's current value is not known, as
     * no row of the index is for its stamp) lets every no hold: the owner's no is never lost on the
     * word of a view that may be behind.
     */
    fun holds(uri: Uri, item: SuggestionItem, fileSays: String?): Boolean =
        db.readableDatabase
            .rawQuery(
                "SELECT 1 FROM $TABLE WHERE uri = ? AND item = ? AND (CAST(? AS INTEGER) = 0 OR file_said = ?)",
                arrayOf(
                    uri.toString(),
                    item.name,
                    if (fileSays == null) "0" else "1",
                    fileSays ?: "",
                ),
            )
            .use { it.moveToFirst() }

    /**
     * Whether the owner declined whatever is suggested for [item] of [uri] while the file says
     * [fileSays].
     */
    fun isDeclinedAnyway(uri: Uri, item: SuggestionItem, fileSays: String): Boolean =
        db.readableDatabase
            .rawQuery(
                "SELECT 1 FROM $TABLE WHERE uri = ? AND item = ? AND file_said = ? AND value IS NULL",
                arrayOf(uri.toString(), item.name, fileSays),
            )
            .use { it.moveToFirst() }

    /**
     * The items of [uri] with a no that holds while the file says what [fileSays] gives for them.
     */
    fun items(uri: Uri, fileSays: (SuggestionItem) -> String?): Set<SuggestionItem> =
        db.readableDatabase
            .rawQuery(
                "SELECT item, file_said FROM $TABLE WHERE uri = ?",
                arrayOf(uri.toString()),
            )
            .use {
                val found = mutableSetOf<SuggestionItem>()
                while (it.moveToNext()) {
                    val item = SuggestionItem.valueOf(it.getString(0))
                    if (fileSays(item) == it.getString(1)) found += item
                }
                found
            }

    /** Every no there is, in one query: the list reads them for all its songs at once. */
    fun all(): List<DeclinedNo> = noes("", emptyArray())

    /** The noes of one song, for the single question. */
    fun of(uri: Uri): List<DeclinedNo> = noes(" WHERE uri = ?", arrayOf(uri.toString()))

    private fun noes(where: String, args: Array<String>): List<DeclinedNo> =
        db.readableDatabase
            .rawQuery("SELECT uri, item, file_said, value FROM $TABLE$where", args)
            .use {
                buildList {
                    while (it.moveToNext()) {
                        add(
                            DeclinedNo(
                                Uri.parse(it.getString(0)),
                                SuggestionItem.valueOf(it.getString(1)),
                                it.getString(2),
                                if (it.isNull(3)) null else it.getString(3),
                            ),
                        )
                    }
                }
            }

    /** Forgets every no of [uri] (Retry; the song is gone). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    companion object {
        private const val TABLE = "declined"

        /** [decline], inside the caller's transaction on [w]. */
        fun declineIn(
            w: SQLiteDatabase,
            uri: Uri,
            item: SuggestionItem,
            value: String?,
            fileSaid: String,
        ) {
            if (value == null) {
                w.delete(
                    TABLE,
                    "uri = ? AND item = ? AND value IS NULL",
                    arrayOf(uri.toString(), item.name),
                )
            }
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put("item", item.name)
            row.put("value", value)
            row.put("file_said", fileSaid)
            w.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }

        /**
         * The owner takes back his no for [item] of [uri] ("Suggest it after all", SPEC-standings
         * 9), inside the caller's transaction on [w]: every no of the item that was given while the
         * file said [fileSaid], whatever its value (a no without a value and a no for one value are
         * both the item's no, as [holds] reads them). A no given while the file said something
         * else, a no of another item and every no of another song stay. Says how many rows went; 0
         * is a no that was gone already, or one the view that asked was behind.
         */
        fun takeBackIn(
            w: SQLiteDatabase,
            uri: Uri,
            item: SuggestionItem,
            fileSaid: String,
            which: NoOf = NoOf.Every,
        ): Int =
            when (which) {
                NoOf.Every ->
                    w.delete(
                        TABLE,
                        "uri = ? AND item = ? AND file_said = ?",
                        arrayOf(uri.toString(), item.name, fileSaid),
                    )
                // Only the line's own no: two noes of one item (two values) are two lines.
                is NoOf.Given ->
                    w.delete(
                        TABLE,
                        "uri = ? AND item = ? AND file_said = ? AND " +
                            if (which.value == null) "value IS NULL" else "value = ?",
                        listOfNotNull(uri.toString(), item.name, fileSaid, which.value)
                            .toTypedArray(),
                    )
            }

        /**
         * What the file says for the item `name`: its title and artist, as one string. A missing
         * and an empty value are the same thing here (a song without a title is one whose title is
         * null in the index and "" in a tag), so a no and a card agree about it.
         */
        fun nameSaid(title: String?, artist: String?): String =
            JSONArray()
                .put(title?.takeIf { it.isNotBlank() } ?: org.json.JSONObject.NULL)
                .put(artist?.takeIf { it.isNotBlank() } ?: org.json.JSONObject.NULL)
                .toString()
    }
}
