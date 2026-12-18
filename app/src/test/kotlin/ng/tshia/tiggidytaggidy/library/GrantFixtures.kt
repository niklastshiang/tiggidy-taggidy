package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor

/**
 * A media store for the tests of write grants: a request gives its URIs the grant after
 * [grantAfterLooks] looks at them (null: never), or only the first [only] of them.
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

    /** Of a request, only the first [only] URIs are granted; null: all. */
    var only: Int? = null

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

    override fun requestWriteAccess(uris: List<Uri>) {
        requests += uris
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
