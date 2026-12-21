package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen

/**
 * The one place that sends a write request for the app's own work (SPEC-write-grants 1, ADR 0012).
 * The system lets the request's activity start only while a window of the app is visible, so the
 * taker sends only while [visible] says so; background code (the job, the service, expedited work)
 * never asks for a grant, it only checks for one ([MediaFiles.hasWriteGrant]). Without the
 * permission to manage media ([MediaFiles.canManageMedia]) a request makes the system show its own
 * dialog, so a taker that is not [atTheTap] sends nothing then; only the owner's own tap may
 * (SPEC-write-grants, "R4").
 *
 * [wait] pauses between two looks at the grants (the test's clock replaces the real one). The
 * question which songs the media store still holds ([MediaFiles.present]) is asked on [io].
 */
class GrantTaker(
    private val files: MediaFiles,
    private val visible: () -> Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val atTheTap: Boolean = false,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    /**
     * Makes sure the app may write to [uris], as far as it can now: the songs without a grant that
     * the media store still holds are requested in batches of [BATCH], one after the other, each
     * batch waited for until all of it has its grant or [POLLS] looks, [POLL_MS] apart, have passed
     * (the grants arrive a little after the request, SPEC-write-grants 1). Nothing is sent when
     * every song has its grant, when no window of the app is visible, or, unless the taker is
     * [atTheTap], when the permission to manage media is missing (checked before every request). A
     * request that throws does not end its batch: the media provider of Android 17 refuses the
     * **whole** list for one URI it does not hold (measured on the Pixel 6, 2026-12-18), so the
     * batch is cut in halves down to single songs, a song that fails alone is dropped, and at most
     * [MAX_EXTRA_REQUESTS] requests beyond the first are made for a batch (what is left waits for
     * the next visible moment). Returns the URIs that have a grant at the end: a refused or a
     * missing one is just not in the set, never an error.
     */
    suspend fun take(uris: Collection<Uri>): Set<Uri> {
        val all = uris.distinct()
        val granted = files.hasWriteGrant(all)
        val missing = all.filterNot { it in granted }
        // Every look is a call to the system for each song: no second one when nothing was sent.
        if (missing.isEmpty()) return granted
        for (batch in stillThere(missing).chunked(BATCH)) {
            if (!mayRequest()) break
            requestBatch(batch)
        }
        return files.hasWriteGrant(all)
    }

    /**
     * Whether a request may be sent now: a window of the app is visible, and the app holds the
     * permission to manage media or the owner's tap started this ([atTheTap]; the system then shows
     * its own dialog, which the owner accepted, SPEC-write-grants, "R4").
     */
    private fun mayRequest(): Boolean = visible() && (atTheTap || files.canManageMedia())

    /**
     * [missing] without the songs the media store no longer holds; all of them when it cannot tell.
     */
    private suspend fun stillThere(missing: List<Uri>): List<Uri> {
        val held =
            withContext(io) {
                try {
                    files.present(missing)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(
                        TAG,
                        "the media store could not say which songs it holds: ${e.javaClass.simpleName}",
                    )
                    null
                }
            } ?: return missing
        val there = missing.filter { it in held }
        if (there.size < missing.size) {
            Log.i(
                TAG,
                "${missing.size - there.size} of ${missing.size} songs are gone, left out of the request",
            )
        }
        return there
    }

    /**
     * Requests [batch], and, when the request throws, its halves in turn (the left one first), each
     * waited for before the next. Songs that fail alone, and songs left when the budget or the
     * window is gone, are counted in the log and never named.
     */
    private suspend fun requestBatch(batch: List<Uri>) {
        val parts = ArrayDeque<List<Uri>>()
        parts.addLast(batch)
        var extra = 0
        var dropped = 0
        var left = 0
        while (parts.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            if (!mayRequest()) {
                left += parts.sumOf { it.size }
                break
            }
            val part = parts.removeFirst()
            if (send(part)) {
                awaitGrants(part)
            } else if (part.size == 1) {
                dropped++
            } else if (extra + 2 > MAX_EXTRA_REQUESTS) {
                left += part.size
            } else {
                extra += 2
                val half = (part.size + 1) / 2
                parts.addFirst(part.drop(half))
                parts.addFirst(part.take(half))
            }
        }
        if (dropped > 0 || left > 0) {
            Log.w(
                TAG,
                "of ${batch.size} songs, $dropped were refused alone and $left wait for the next visit",
            )
        }
    }

    /**
     * Whether the request was sent; a failure is logged (its class only) and cut in halves by the
     * caller.
     */
    private fun send(batch: List<Uri>): Boolean =
        try {
            files.requestWriteAccess(batch)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(
                TAG,
                "the write request for ${batch.size} songs failed: ${e.javaClass.simpleName}",
            )
            false
        }

    private suspend fun awaitGrants(batch: List<Uri>) {
        repeat(POLLS) {
            if (files.hasWriteGrant(batch).size == batch.size) return
            wait(POLL_MS)
        }
    }

    companion object {
        /** Songs in one request (the system allows 2000 for an app of this target). */
        const val BATCH = 250

        /**
         * Requests beyond the first for one batch of [BATCH]: 2 for every halving, so one song the
         * provider refuses among 250 costs 16 (2 times log2 of 256).
         */
        const val MAX_EXTRA_REQUESTS = 16

        /** Time between two looks at the grants of a batch. */
        const val POLL_MS = 100L

        /** Looks at most: 5 seconds. */
        const val POLLS = 50

        private const val TAG = "TiggidyLibrary"
    }
}

/**
 * Takes the grants of [uris] at an owner's tap that goes on after the app is left ("Accept all"):
 * blocks until the taker is done, so call it off the main thread. The taker is not [atTheTap]: the
 * run cannot write without the permission to manage media, so without it nothing is sent and no
 * dialog shows (SPEC-write-grants, "R4").
 */
fun takeGrantsAtTheTap(context: android.content.Context, uris: Collection<Uri>) =
    takeGrantsAtTheTap(MediaStoreFiles(context.applicationContext), uris)

internal fun takeGrantsAtTheTap(files: MediaFiles, uris: Collection<Uri>) {
    kotlinx.coroutines.runBlocking { appGrantTaker(files).take(uris) }
}

/** The taker the app's own code uses: sends while an activity of the app is started. */
fun appGrantTaker(files: MediaFiles, atTheTap: Boolean = false): GrantTaker =
    GrantTaker(files, { AppOpen.isOpen }, atTheTap = atTheTap)
