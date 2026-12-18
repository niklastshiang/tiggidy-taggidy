package ng.tshia.tiggidytaggidy.pipeline

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.LibraryRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The claim of the owner's lookup (SPEC-suggestions 17): never beside the alignment, "Accept all"
 * or a run of the job, and released on every ending (an answer, an exception, a cancel).
 */
class LookupClaimTest {
    private var ran = 0

    private fun claim(aligning: Boolean = false, acceptAll: Boolean = false) = runBlocking {
        lookupClaim({ aligning }, { acceptAll }) {
            ran++
            assertTrue("the job's place is held", LibraryRun.isRunning())
            "done"
        }
    }

    @Test
    fun itRunsInThePlaceOfARunAndLetsGoAtTheEnd() {
        assertEquals("done", claim())
        assertEquals(1, ran)
        assertFalse(LibraryRun.isRunning())
    }

    @Test
    fun itDoesNothingWhileTheAlignmentOrAcceptAllIsAtWork() {
        assertNull(claim(aligning = true))
        assertNull(claim(acceptAll = true))
        assertEquals(0, ran)
        assertFalse(LibraryRun.isRunning())
    }

    @Test
    fun itDoesNothingWhileARunOfTheJobHoldsThePlaceAndARunWaitsWhileItWorks() {
        runBlocking {
            val inRun = CompletableDeferred<Unit>()
            val endRun = CompletableDeferred<Unit>()
            val run = launch {
                LibraryRun.inPlaceOfARun {
                    inRun.complete(Unit)
                    endRun.await()
                }
            }
            inRun.await()
            assertNull(lookupClaim({ false }, { false }) { ran++ })
            assertEquals(0, ran)
            endRun.complete(Unit)
            run.join()
            // The other way round: while the lookup works, the job's place is taken.
            val inLook = CompletableDeferred<Unit>()
            val endLook = CompletableDeferred<Unit>()
            val look =
                async(start = CoroutineStart.UNDISPATCHED) {
                    lookupClaim({ false }, { false }) {
                        inLook.complete(Unit)
                        endLook.await()
                    }
                }
            inLook.await()
            assertNull(LibraryRun.inPlaceOfARun { ran++ })
            endLook.complete(Unit)
            look.await()
        }
        assertFalse(LibraryRun.isRunning())
    }

    @Test
    fun itIsReleasedWhenTheWorkThrowsAndWhenItIsCancelled() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking { lookupClaim({ false }, { false }) { error("boom") } }
        }
        assertFalse(LibraryRun.isRunning())
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val job = launch {
                lookupClaim({ false }, { false }) {
                    started.complete(Unit)
                    CompletableDeferred<Unit>().await()
                }
            }
            started.await()
            assertTrue(LibraryRun.isRunning())
            job.cancelAndJoin()
        }
        assertFalse(LibraryRun.isRunning())
        assertEquals("done", claim())
    }
}
