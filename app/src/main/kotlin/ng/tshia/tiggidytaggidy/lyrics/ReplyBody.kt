package ng.tshia.tiggidytaggidy.lyrics

import java.net.HttpURLConnection

/** The most an answer of a service may have: 16 MB; the largest real ones have a few hundred KB. */
private const val MAX_BODY_BYTES = 16_000_000
private const val ERROR_STATUS = 400
private const val TOO_LARGE = 413

/**
 * The answer of this connection as text, never more than [MAX_BODY_BYTES] of it in memory. A longer
 * one is left unread: a success becomes a 413 (it speaks for this one query, not for the service),
 * a refusal keeps its status and its `Retry-After`.
 */
internal fun HttpURLConnection.readReply(): HttpReply {
    val status = responseCode
    val stream = if (status < ERROR_STATUS) inputStream else errorStream
    val bytes = stream?.use { it.readNBytes(MAX_BODY_BYTES + 1) } ?: ByteArray(0)
    val retryAfter = getHeaderField("Retry-After")
    if (bytes.size <= MAX_BODY_BYTES) {
        return HttpReply(status, String(bytes, Charsets.UTF_8), retryAfter)
    }
    return HttpReply(if (status < ERROR_STATUS) TOO_LARGE else status, "", retryAfter)
}
