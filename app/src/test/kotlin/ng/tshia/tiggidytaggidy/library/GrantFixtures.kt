package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor

/**
 * A media store for the tests of write grants: a request gives its URIs the grant after
 * [grantAfterLooks] looks at them (null: never), or only the first [only] of them. It behaves as
 * the media provider of Android 17 did on the Pixel 6 (SPEC-write-grants, "Found on the phone on
 * 2026-12-18"): a request whose list holds one URI of a file that is [gone] throws
 * `IllegalArgumentException("Invalid Uri: ...")` for the **whole** list, and nothing is granted.
 */
internal class GrantStore : MediaFiles {
    val granted = mutableSetOf<Uri>()
    val requests = mutableListOf<List<Uri>>()
    var looks = 0

    /** Requests that grant their URIs when the Nth look after them is made; null: never. */
    var grantAfterLooks: Int? = 0
    private var pending: Pair<List<Uri>, Int>? = null
    var failOn: ((List<Uri>) -> Throwable?) = { null }
    var onRequest: (List<Uri>) -> Unit = {}

    /** Called at the start of every request, also of one that then throws. */
    var onAttempt: (List<Uri>) -> Unit = {}

    /** The URIs of files the media store no longer holds. */
    val gone = mutableSetOf<Uri>()

    /** The media store cannot say what it holds: [present] answers null. */
    var cannotTell = false
    val presentCalls = mutableListOf<List<Uri>>()

    /** Of a request, only the first [only] URIs are granted; null: all. */
    var only: Int? = null

    /** The permission to manage media (SPEC-write-grants, "R4"). */
    var manageMedia = true

    override fun canManageMedia() = manageMedia

    override fun hasWriteGrant(uris: List<Uri>): Set<Uri> {
        looks++
        pending?.let { (batch, at) ->
            if (looks >= at) {
                granted += batch.take(only ?: batch.size)
                pending = null
            }
        }
        return uris.filter { it in granted }.toSet()
    }

    override fun present(uris: List<Uri>): Set<Uri>? {
        presentCalls += uris
        return if (cannotTell) null else uris.filterNot { it in gone }.toSet()
    }

    override fun requestWriteAccess(uris: List<Uri>) {
        requests += uris
        onAttempt(uris)
        uris
            .firstOrNull { it in gone }
            ?.let {
                throw IllegalArgumentException(
                    "Invalid Uri: $it",
                    java.io.FileNotFoundException("No item at $it"),
                )
            }
        failOn(uris)?.let { throw it }
        onRequest(uris)
        val after = grantAfterLooks ?: return
        pending = uris to looks + 1 + after
    }

    override fun stamp(uri: Uri): FileStamp? = null

    override fun canSee() = true

    override fun openRead(uri: Uri): ParcelFileDescriptor = error("not used")

    override fun openWrite(uri: Uri): ParcelFileDescriptor? = error("not used")

    override fun findLrc(placement: LrcPlacement): LrcFile? = error("not used")

    override fun createLrc(placement: LrcPlacement, text: String): Uri? = error("not used")

    override fun updateLrc(uri: Uri, text: String) = error("not used")
}
