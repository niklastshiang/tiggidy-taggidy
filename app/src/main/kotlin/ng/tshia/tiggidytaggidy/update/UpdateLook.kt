package ng.tshia.tiggidytaggidy.update

import android.util.Log
import java.io.IOException
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.models.ModelSource

/** What a look at GitHub came to. */
sealed interface Looked {
    /** There is a newer release. */
    data class Newer(val release: Release) : Looked

    /** The app is the newest. */
    data object UpToDate : Looked

    /** No answer that can be used. */
    data object NoAnswer : Looked
}

/** Asks GitHub for the newest release and remembers the answer (SPEC-auto-update 3, 4). */
class UpdateLook(
    private val store: UpdateStore,
    private val source: ModelSource,
    private val current: Int,
    private val now: () -> Long,
) {
    /** Asks once. Blocks. */
    fun look(): Looked {
        val (answer, newest) =
            try {
                fetch(NEWEST_RELEASE, MAX_ANSWER).let { it to readRelease(it) }
            } catch (e: IOException) {
                Log.w(TAG, "no usable answer about the newest release: $e")
                store.problem = UpdateProblem.NO_ANSWER
                return Looked.NoAnswer
            }
        val release = newest.takeIf { it.number.versionCode > current }
        // What went wrong with a release stays told as long as that release is the newest.
        if (store.problem == UpdateProblem.NO_ANSWER || release != store.found) {
            store.problem = null
        }
        store.checked(now(), release)
        if (release != null && store.news == null) store.news = news(answer, release)
        return release?.let(Looked::Newer) ?: Looked.UpToDate
    }

    /** The text of the news file [answer] names for [release]; null when it cannot be had. */
    private fun news(answer: String, release: Release): String? {
        val file = readNewsFile(answer, release.number) ?: return null
        return try {
            val text = fetch(file.url, file.bytes.toInt())
            val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            text.takeIf { hash.toHexString() == file.sha256 }
        } catch (e: IOException) {
            // The next look asks again; the update does not wait for its news.
            Log.w(TAG, "the news of release ${release.number} did not come: $e")
            null
        }
    }

    private fun fetch(url: String, atMost: Int): String {
        val download = source.open(url, 0)
        return download.stream.use { stream ->
            if (download.status != OK) throw IOException("HTTP ${download.status}")
            val bytes = stream.readNBytes(atMost + 1)
            if (bytes.size > atMost) throw UnusableRelease("the answer is too long")
            String(bytes)
        }
    }

    private companion object {
        const val OK = 200

        /** The answer for release 14.0 has 7 KB; most of it is the notes. */
        const val MAX_ANSWER = 1_000_000
    }
}
