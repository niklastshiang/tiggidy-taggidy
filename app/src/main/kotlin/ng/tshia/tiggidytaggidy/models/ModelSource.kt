package ng.tshia.tiggidytaggidy.models

import java.io.InputStream

/**
 * An opened response: the body from the requested byte on, the HTTP [status] (200 full, 206
 * partial) and the length of the whole file when the server said it.
 */
class Download(val stream: InputStream, val status: Int, val totalLength: Long? = null)

/** Where model bytes come from; the real one uses HTTP, tests use a fake. */
fun interface ModelSource {
    /** Opens [url] from [fromByte]. Throws [java.io.IOException] when it cannot connect. */
    fun open(url: String, fromByte: Long): Download
}
