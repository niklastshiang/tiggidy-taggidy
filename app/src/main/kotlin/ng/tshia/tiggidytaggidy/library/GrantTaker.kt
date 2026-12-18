package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen

/**
 * The one place that sends a write request for the app's own work (SPEC-write-grants 1, ADR 0012).
 * The system lets the request's activity start only while a window of the app is visible, so the
 * taker sends only while [visible] says so; background code (the job, the service, expedited work)
 * never asks for a grant, it only checks for one ([MediaFiles.hasWriteGrant]).
 *
 * [wait] pauses between two looks at the grants (the test's clock replaces the real one).
 */
class GrantTaker(
    private val files: MediaFiles,
    private val visible: () -> Boolean,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    /**
     * Makes sure the app may write to [uris], as far as it can now: the songs without a grant are
     * requested in batches of [BATCH], one after the other, each batch waited for until all of it
     * has its grant or [POLLS] looks, [POLL_MS] apart, have passed (the grants arrive a little
     * after the request, SPEC-write-grants 1). Nothing is sent when every song has its grant, or
     * when no window of the app is visible (checked before every batch); a request that fails ends
     * its batch only. Returns the URIs that have a grant at the end: a refused or a missing one is
     * just not in the set, never an error.
     */
    suspend fun take(uris: Collection<Uri>): Set<Uri> {
        val all = uris.distinct()
        val granted = files.hasWriteGrant(all)
        val missing = all.filterNot { it in granted }
        // Every look is a call to the system for each song: no second one when nothing was sent.
        if (missing.isEmpty()) return granted
        for (batch in missing.chunked(BATCH)) {
            if (!visible()) break
            if (send(batch)) awaitGrants(batch)
        }
        return files.hasWriteGrant(all)
    }

    /** Whether the request was sent; a failure is logged and ends this batch only. */
    private fun send(batch: List<Uri>): Boolean =
        try {
            files.requestWriteAccess(batch)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the write request for ${batch.size} songs failed: $e")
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

        /** Time between two looks at the grants of a batch. */
        const val POLL_MS = 100L

        /** Looks at most: 5 seconds. */
        const val POLLS = 50

        private const val TAG = "TiggidyLibrary"
    }
}

/**
 * Takes the grants of [uris] at an owner's tap that goes on after the app is left ("Accept all"):
 * blocks until the taker is done, so call it off the main thread. The taker's rules are its own.
 */
fun takeGrantsAtTheTap(context: android.content.Context, uris: Collection<Uri>) {
    kotlinx.coroutines.runBlocking {
        appGrantTaker(MediaStoreFiles(context.applicationContext)).take(uris)
    }
}

/** The taker the app's own code uses: sends while an activity of the app is started. */
fun appGrantTaker(files: MediaFiles): GrantTaker = GrantTaker(files, { AppOpen.isOpen })
