package ng.tshia.tiggidytaggidy.update

import android.util.Log
import java.io.IOException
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
        val newest =
            try {
                readRelease(answer())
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
        return release?.let(Looked::Newer) ?: Looked.UpToDate
    }

    private fun answer(): String {
        val download = source.open(NEWEST_RELEASE, 0)
        return download.stream.use { stream ->
            if (download.status != OK) throw IOException("HTTP ${download.status}")
            val bytes = stream.readNBytes(MAX_ANSWER + 1)
            if (bytes.size > MAX_ANSWER) throw UnusableRelease("the answer is too long")
            String(bytes)
        }
    }

    private companion object {
        const val OK = 200

        /** The answer for release 14.0 has 7 KB; most of it is the notes. */
        const val MAX_ANSWER = 1_000_000
    }
}
