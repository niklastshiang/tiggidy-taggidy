package ng.tshia.tiggidytaggidy.library

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log

/** Ids in one query: well under SQLite's limit of variables of an older build (999). */
internal const val PRESENT_CHUNK = 500

/**
 * The URIs among [uris] whose row the media store still holds, found with one query per collection
 * and chunk of [PRESENT_CHUNK] ids (`_id IN (...)`, pending rows included). Null when it cannot
 * tell: a query that answers with no cursor or throws makes the **whole** answer unknown, never a
 * short list (what is not in a short list would be taken for gone). A URI that is no item (no
 * numeric id) is not asked about and counts as there. A trashed row is not there for the default
 * query, as for `MediaStoreFiles.stamp`; with [includeTrashed] it is (the queue's check of gone
 * songs must not take a song in the bin for deleted: its row comes back when it is restored;
 * SPEC-write-grants, "Found on the phone on 2026-12-18", rule 3). Logs hold counts and the
 * exception's class, never a URI.
 */
internal fun presentUris(
    resolver: ContentResolver,
    uris: Collection<Uri>,
    includeTrashed: Boolean = false,
): Set<Uri>? {
    val present = HashSet<Uri>()
    val byCollection = uris.distinct().groupBy { collectionOf(it) }
    for ((collection, group) in byCollection) {
        if (collection == null) {
            present += group
            continue
        }
        for (chunk in group.chunked(PRESENT_CHUNK)) {
            val ids = chunk.associateBy { ContentUris.parseId(it) }
            val held = heldIds(resolver, collection, ids.keys, includeTrashed) ?: return null
            for (id in held) ids[id]?.let { present += it }
        }
    }
    return present
}

/** The collection of an item URI (everything before its id), or null when it is no item. */
private fun collectionOf(uri: Uri): Uri? =
    if (uri.lastPathSegment?.toLongOrNull() != null) ContentUris.removeId(uri) else null

private fun heldIds(
    resolver: ContentResolver,
    collection: Uri,
    ids: Set<Long>,
    includeTrashed: Boolean,
): Set<Long>? {
    val args = Bundle()
    args.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
    if (includeTrashed) args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
    args.putString(
        ContentResolver.QUERY_ARG_SQL_SELECTION,
        "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",") { "?" }})",
    )
    args.putStringArray(
        ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
        ids.map { it.toString() }.toTypedArray(),
    )
    return try {
        resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), args, null)?.use { rows ->
            buildSet { while (rows.moveToNext()) add(rows.getLong(0)) }
        }
    } catch (e: RuntimeException) {
        Log.w(
            "TiggidyLibrary",
            "the media store could not be asked about ${ids.size} songs: ${e.javaClass.simpleName}",
        )
        null
    }
}
