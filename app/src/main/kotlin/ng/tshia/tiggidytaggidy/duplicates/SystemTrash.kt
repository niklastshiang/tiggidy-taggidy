package ng.tshia.tiggidytaggidy.duplicates

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import ng.tshia.tiggidytaggidy.library.PRESENT_CHUNK
import ng.tshia.tiggidytaggidy.library.Requirement

/** Where the system says a file is. */
enum class Whereabouts {
    /** At its place. */
    THERE,

    /** In Android's trash. */
    IN_TRASH,

    /** Neither: deleted for good. */
    GONE,

    /** The system cannot tell now; nothing may be concluded from it. */
    UNKNOWN,
}

/** Android's trash, as the app asks for it (SPEC-duplicates 16 to 19). */
interface SystemTrash {
    /** Where each of [uris] is. Never throws: what cannot be told is [Whereabouts.UNKNOWN]. */
    fun where(uris: Collection<Uri>): Map<Uri, Whereabouts>

    /** The request that puts [uris] into the trash ([into]) or takes them out of it. */
    fun request(uris: List<Uri>, into: Boolean): IntentSender
}

/** The trash of the phone, through MediaStore. */
class MediaStoreTrash(private val context: Context) : SystemTrash {

    override fun where(uris: Collection<Uri>): Map<Uri, Whereabouts> {
        val unknown = uris.associateWith { Whereabouts.UNKNOWN }
        // Without the permission every query answers nothing, which says nothing of a file.
        val readable =
            context.checkSelfPermission(Requirement.READ_MEDIA_AUDIO.permission) ==
                PackageManager.PERMISSION_GRANTED
        if (!readable || uris.isEmpty()) return unknown
        return try {
            val mounted = MediaStore.getExternalVolumeNames(context) + MediaStore.VOLUME_EXTERNAL
            unknown +
                uris
                    .filter { it.pathSegments.firstOrNull() in mounted }
                    .filter { it.lastPathSegment?.toLongOrNull() != null }
                    .groupBy { ContentUris.removeId(it) }
                    .flatMap { (collection, files) ->
                        files.chunked(PRESENT_CHUNK).flatMap { ask(collection, it) }
                    }
        } catch (e: RuntimeException) {
            Log.w("TiggidyTrash", "the system cannot be asked: ${e.javaClass.simpleName}")
            unknown
        }
    }

    private fun ask(collection: Uri, uris: List<Uri>): List<Pair<Uri, Whereabouts>> {
        val args = Bundle()
        args.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        args.putString(
            ContentResolver.QUERY_ARG_SQL_SELECTION,
            "${MediaStore.MediaColumns._ID} IN (${uris.joinToString(",") { "?" }})",
        )
        args.putStringArray(
            ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
            uris.map { "${ContentUris.parseId(it)}" }.toTypedArray(),
        )
        // No cursor is no answer, never "gone".
        val rows = context.contentResolver.query(collection, COLUMNS, args, null)
        val held =
            rows?.use {
                buildMap<Long, Whereabouts> {
                    while (it.moveToNext()) {
                        val where =
                            when {
                                it.getInt(2) != 0 -> Whereabouts.UNKNOWN
                                it.getInt(1) != 0 -> Whereabouts.IN_TRASH
                                else -> Whereabouts.THERE
                            }
                        put(it.getLong(0), where)
                    }
                }
            } ?: return emptyList()
        return uris.map { it to (held[ContentUris.parseId(it)] ?: Whereabouts.GONE) }
    }

    override fun request(uris: List<Uri>, into: Boolean): IntentSender =
        MediaStore.createTrashRequest(context.contentResolver, uris, into).intentSender

    private companion object {
        val COLUMNS =
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.IS_TRASHED,
                MediaStore.MediaColumns.IS_PENDING,
            )
    }
}
