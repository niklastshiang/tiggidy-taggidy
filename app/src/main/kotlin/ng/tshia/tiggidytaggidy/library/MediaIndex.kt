package ng.tshia.tiggidytaggidy.library

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException

/** One audio row of the media index, before the scope rules are applied. */
data class MediaRow(
    val uri: Uri,
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val durationMs: Long,
    val generationAdded: Long,
    val isPending: Boolean,
    /** SIZE, DATE_MODIFIED and GENERATION_MODIFIED of the row; null when not known. */
    val stamp: FileStamp? = null,
)

/** Where [MediaIndex] reads the media index from. */
interface MediaSource {
    /** The external volumes, such as `external_primary`. */
    fun volumes(): Set<String>

    /** The current generation of [volume]. */
    fun generation(volume: String): Long

    /** Audio rows of [volume] with a GENERATION_MODIFIED above [generation]; all rows if null. */
    fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow>

    /**
     * Whether an answer says anything: without the permission every query answers nothing or a
     * part, without an error, which is no word about the library.
     */
    fun readable(): Boolean = true

    /** The song at [uri] as its row says now; null when there is none, or none to be read. */
    fun song(uri: Uri): Song? = null

    /** Whether the media index still has a row for [uri]; a pending row counts. */
    fun exists(uri: Uri): Boolean

    /**
     * The URIs among [uris] whose row the media store still holds (a pending row counts); null when
     * it cannot tell (no cursor, an error): then nothing may be taken for gone.
     */
    fun present(uris: List<Uri>): Set<Uri>? = null

    /**
     * How many songs of the phone are in scope now, for a sentence that says "the N songs"
     * (SPEC-says-what-it-does 3); null when that cannot be told (no permission, no cursor, an
     * error): never a guess and never zero for "do not know". The default is "do not know", for a
     * source that cannot count.
     */
    fun countInScope(): Int? = folders()?.values?.sum()

    /**
     * The folders that hold songs now, by path, each with the number of songs directly in it, the
     * left-out ones included (SPEC-leave-out 9); null when that cannot be told, never an empty
     * answer for "do not know".
     */
    fun folders(): Map<String, Int>? = null
}

/**
 * What one [MediaIndex.refresh] found: the in-scope [songs] it saw, new ones and known ones whose
 * row changed, and the known songs that [gone] left the queue because they moved out of scope.
 */
data class IndexChanges(val songs: List<Song>, val gone: List<Uri>)

/** Reads the media index into the song queue (SPEC-library, scope rules). */
class MediaIndex(private val source: MediaSource, private val queue: SongQueue) {

    /**
     * Queues the in-scope rows modified since the last run, per volume. The generation is read
     * before the query, so a change made in between is found again next time. A known song whose
     * row now lies outside the scope (another folder or type; a pending row is no such move) leaves
     * the queue and `pipeline`'s memory, as a deleted one does. Returns the in-scope songs it saw,
     * new ones and known ones whose row changed (a moved or renamed one with its new folder and
     * name), and the known songs that left. What the owner left out is outside the scope
     * (SPEC-leave-out 2), and what came back in is read first ([readAgain]).
     */
    fun refresh(): IndexChanges {
        val seen = mutableListOf<Song>()
        val gone = mutableListOf<Uri>()
        val volumes = source.volumes()
        seen += readAgain(volumes)
        for (volume in volumes) {
            val generation = source.generation(volume)
            val stored = queue.storedGeneration(volume)
            val all = source.rowsModifiedAbove(volume, stored)
            val rows = all.filter {
                inScope(it.relativePath, it.mimeType, it.isPending) && !queue.leftOut(it.toSong())
            }
            for (row in all) {
                val song = row.toSong()
                // Only the folder and the type take a known song out of scope, not "pending".
                if (row.isPending) continue
                if (inScope(row.relativePath, row.mimeType, false) && !queue.leftOut(song)) continue
                if (queue.state(song) == null) continue
                queue.remove(song)
                gone += song.uri
            }
            val songs = rows.map { it.toSong() }
            val stamps = rows.mapNotNull { row -> row.stamp?.let { row.uri to it } }.toMap()
            queue.enqueue(volume, songs, generation, stamps)
            // One a backup waited for may have been left out just now (SPEC-backup 10).
            seen += songs.filterNot(queue::leftOut)
        }
        gone += dropGone(volumes)
        return IndexChanges(seen.distinctBy { it.uri }, gone)
    }

    /**
     * Reads every one of [volumes] in full that was marked since something left out came back in,
     * and queues the songs in scope the queue does not know as new ones (SPEC-leave-out 6). The
     * mark goes with that, so an error, a death or a volume that is not mounted leaves it for the
     * next refresh. So does an answer that says nothing: a missing permission, and a volume without
     * a single row (an index being built anew; for an empty card the next look costs as little).
     * Returns the songs queued.
     */
    fun readAgain(volumes: Set<String> = source.volumes()): List<Song> {
        if (!source.readable()) return emptyList()
        return volumes.flatMap { volume ->
            val marked = queue.rereads(volume)
            if (marked == 0) return@flatMap emptyList()
            val rows = source.rowsModifiedAbove(volume, null)
            if (rows.isEmpty()) return@flatMap emptyList()
            val songs =
                rows
                    .filter { inScope(it.relativePath, it.mimeType, it.isPending) }
                    .map { it.toSong() }
            val stamps = rows.mapNotNull { row -> row.stamp?.let { row.uri to it } }.toMap()
            queue.enqueueUnknown(volume, songs, marked, stamps)
        }
    }

    /**
     * Takes every queue row of a mounted volume whose row the media store no longer holds out of
     * the queue, in any state: a deleted file returns no row at all, so nothing above finds it, and
     * only a queued song next in line was ever dropped for it (SPEC-write-grants, "Found on the
     * phone on 2026-12-18", rule 3). Nothing is removed when the media store cannot tell (no
     * cursor, an error), and a row of a volume that is not mounted stays. Returns the songs that
     * left. A trashed song counts as there (its row comes back when it is restored), and so many
     * rows all missing at once ([IMPLAUSIBLE_ALL_GONE]) count as "cannot tell".
     */
    private fun dropGone(volumes: Set<String>): List<Uri> {
        val rows = queue.all().filter { it.uri.pathSegments.firstOrNull() in volumes }
        if (rows.isEmpty()) return emptyList()
        val held =
            try {
                source.present(rows.map { it.uri })
            } catch (e: RuntimeException) {
                Log.w("TiggidyLibrary", "gone songs not looked for: ${e.javaClass.simpleName}")
                null
            } ?: return emptyList()
        // Zero of many is the shape of a media store that shows the app nothing (a permission
        // taken away, a scope, a scan after an update), not of a library that was emptied: it
        // counts as "cannot tell" and the rows stay until some of them are seen again.
        if (rows.size >= IMPLAUSIBLE_ALL_GONE && rows.none { it.uri in held }) {
            Log.w(
                "TiggidyLibrary",
                "the media store holds none of ${rows.size} queued songs: taken for cannot tell",
            )
            return emptyList()
        }
        val missing = rows.filter { it.uri !in held }
        missing.forEach(queue::remove)
        if (missing.isNotEmpty()) {
            Log.i(
                "TiggidyLibrary",
                "${missing.size} songs are gone from the media store, out of the queue",
            )
        }
        return missing.map { it.uri }
    }
}

/** So many queued songs, all missing at once, are not believed (see [MediaIndex.dropGone]). */
internal const val IMPLAUSIBLE_ALL_GONE = 5

internal fun MediaRow.toSong() =
    Song(uri, relativePath, displayName, mimeType, durationMs, generationAdded)

/** The media index of the phone, through MediaStore. */
class MediaStoreSource(private val context: Context) : MediaSource {

    override fun volumes(): Set<String> = MediaStore.getExternalVolumeNames(context)

    override fun generation(volume: String): Long = MediaStore.getGeneration(context, volume)

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
        val contentUri = MediaStore.Audio.Media.getContentUri(volume)
        val args = Bundle()
        // Pending rows are visible here and dropped by inScope, so the rule lives in one place.
        args.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        if (generation != null) {
            args.putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Audio.Media.GENERATION_MODIFIED} > ?",
            )
            args.putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(generation.toString()),
            )
        }
        // No cursor must not look like an empty library: MediaIndex would store the new
        // generation and lose every row below it.
        val cursor =
            checkNotNull(context.contentResolver.query(contentUri, PROJECTION, args, null)) {
                "The media index returned no cursor for $contentUri"
            }
        return cursor.use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    add(rows.mediaRow(ContentUris.withAppendedId(contentUri, rows.getLong(0))))
                }
            }
        }
    }

    private fun Cursor.mediaRow(uri: Uri) =
        MediaRow(
            uri,
            getString(1).orEmpty(),
            getString(2).orEmpty(),
            getString(3).orEmpty(),
            getLong(4),
            getLong(5),
            getInt(6) != 0,
            FileStamp(getLong(7), getLong(8), getLong(9)),
        )

    override fun readable(): Boolean =
        context.checkSelfPermission(Requirement.READ_MEDIA_AUDIO.permission) ==
            PackageManager.PERMISSION_GRANTED

    override fun song(uri: Uri): Song? =
        try {
            context.contentResolver.query(uri, PROJECTION, null, null)?.use {
                if (it.moveToFirst()) it.mediaRow(uri).toSong() else null
            }
        } catch (e: RuntimeException) {
            Log.w("TiggidyLibrary", "$uri cannot be read: ${e.javaClass.simpleName}")
            null
        }

    override fun present(uris: List<Uri>): Set<Uri>? =
        presentUris(context.contentResolver, uris, includeTrashed = true)

    override fun folders(): Map<String, Int>? {
        // Without the permission every query answers nothing, which says nothing of the library.
        if (!readable()) return null
        return try {
            volumes()
                .flatMap { volume -> rowsModifiedAbove(volume, null) }
                .filter { inScope(it.relativePath, it.mimeType, it.isPending) }
                .groupingBy { it.relativePath }
                .eachCount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No cursor, a row that cannot be read, a volume that went: "do not know", not zero.
            Log.w("TiggidyLibrary", "the songs could not be counted: ${e.javaClass.simpleName}")
            null
        }
    }

    override fun exists(uri: Uri): Boolean {
        val args = Bundle()
        args.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        // No cursor must not look like a deleted file: the song would be dropped from the queue.
        val cursor =
            checkNotNull(
                context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), args, null),
            ) {
                "The media index returned no cursor for $uri"
            }
        return cursor.use { it.moveToFirst() }
    }

    private companion object {
        val PROJECTION =
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.RELATIVE_PATH,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.GENERATION_ADDED,
                MediaStore.Audio.Media.IS_PENDING,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.GENERATION_MODIFIED,
            )
    }
}
