package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * One real file as the phone gives it (SPEC-write-grants, "R4"): it opens for writing only after a
 * request gave its grant, a request gives it, and the permission to manage media is [manage].
 */
internal class ManageMediaPhone(private val uri: Uri, private val file: File) :
    MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
    private val inner = ContentFiles(mutableMapOf(uri to file))
    var has = false
    var manage = false
    val requests = mutableListOf<List<Uri>>()

    override fun stamp(uri: Uri): FileStamp? =
        file
            .takeIf { it.exists() }
            ?.let { FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1) }

    override fun canManageMedia() = manage

    override fun requestWriteAccess(uris: List<Uri>) {
        requests += uris
        has = true
    }

    override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = if (has) uris.toSet() else emptySet()

    override fun openWrite(uri: Uri): ParcelFileDescriptor? =
        if (has) inner.openWrite(uri) else null
}

/** The real guard over [db], with its copies and undo parts under [dir]. */
internal fun guardOver(db: QueueDatabase, dir: File, queue: SongQueue): WriteGuard =
    WriteGuard(
        SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
        SafetyRows(db),
        ::inspectWithCore,
        active = ActiveWrites(),
        undo = UndoStore(UndoParts(File(dir, "undo")) { Long.MAX_VALUE }, UndoSteps(db) { 1_000L }),
        settled = { r, stamp -> queue.keep(r.uri, stamp) },
    )
