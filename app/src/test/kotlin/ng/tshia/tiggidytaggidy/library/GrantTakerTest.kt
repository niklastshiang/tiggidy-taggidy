package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/**
 * The taker of write grants (SPEC-write-grants 1): what it sends, when, in which batches, how long
 * it waits. A fake media store grants after a number of looks and the taker's clock is a list of
 * the pauses it asked for, so nothing sleeps and every test returns when its work has ended.
 */
@RunWith(RobolectricTestRunner::class)
class GrantTakerTest {
    private val store = GrantStore()
    private val waits = mutableListOf<Long>()
    private var visible = true
    private val taker = GrantTaker(store, { visible }) { waits += it }

    private fun uris(count: Int, from: Int = 1) =
        (from until from + count).map { Uri.parse("content://media/external/audio/media/$it") }

    @Test
    fun songsThatAllHaveTheirGrantSendNoRequestAndWaitForNothing() = runBlocking {
        val all = uris(3)
        store.granted += all
        assertEquals(all.toSet(), taker.take(all))
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(emptyList<Long>(), waits)
        // One question to the system for the whole list, not a second one at the end (every look
        // costs a call to the system per song).
        assertEquals(1, store.looks)
    }

    @Test
    fun songsWithoutAGrantAreRequestedInOneRequestAndWaitedForUntilTheyHaveIt() = runBlocking {
        val all = uris(5)
        store.grantAfterLooks = 3
        assertEquals(all.toSet(), taker.take(all))
        assertEquals(listOf(all), store.requests)
        // Three looks went by without the grant: three pauses of 100 ms, the fourth look had it.
        assertEquals(listOf(100L, 100L, 100L), waits)
    }

    @Test
    fun onlyTheSongsWithoutAGrantAreRequested() = runBlocking {
        val all = uris(5)
        store.granted += all.take(2)
        assertEquals(all.toSet(), taker.take(all))
        assertEquals(listOf(all.drop(2)), store.requests)
    }

    @Test
    fun twoHundredAndFiftySongsAreOneBatchAndTwoHundredAndFiftyOneAreTwoInOrder() = runBlocking {
        val first = uris(250)
        assertEquals(first.toSet(), taker.take(first))
        assertEquals(listOf(first), store.requests)

        store.requests.clear()
        store.granted.clear()
        val more = uris(251)
        assertEquals(more.toSet(), taker.take(more))
        assertEquals(listOf(more.take(250), more.drop(250)), store.requests)
    }

    @Test
    fun theSecondBatchIsSentOnlyAfterTheFirstHasItsGrant() = runBlocking {
        val all = uris(251)
        store.grantAfterLooks = 2
        val sentWhenTheSecondWasRequested = mutableListOf<Int>()
        store.onRequest = { sentWhenTheSecondWasRequested += store.granted.size }
        taker.take(all)
        assertEquals(listOf(0, 250), sentWhenTheSecondWasRequested)
    }

    @Test
    fun aBatchThatIsNotGrantedIsWaitedForFiveSecondsThenLeftAndTheNextOneGoesOn() = runBlocking {
        val all = uris(251)
        store.grantAfterLooks = null
        val result = taker.take(all)
        assertEquals(emptySet<Uri>(), result)
        // Fifty pauses of 100 ms (5 s) for each of the two batches; no second request of a batch.
        assertEquals(List(100) { 100L }, waits)
        assertEquals(listOf(all.take(250), all.drop(250)), store.requests)
    }

    @Test
    fun aRequestThatGrantsOnlySomeLeavesTheOthersOutOfTheResultWithoutAnError() = runBlocking {
        val all = uris(10)
        store.only = 4
        assertEquals(all.take(4).toSet(), taker.take(all))
        assertEquals(1, store.requests.size)
        assertEquals(List(50) { 100L }, waits)
    }

    @Test
    fun withoutAVisibleWindowNothingIsSent() = runBlocking {
        val all = uris(4)
        store.granted += all.take(1)
        visible = false
        assertEquals(all.take(1).toSet(), taker.take(all))
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(emptyList<Long>(), waits)
    }

    @Test
    fun theWindowIsCheckedBeforeEveryBatchAndTheLeftOverWaitsForTheNextVisibleMoment() =
        runBlocking {
            val all = uris(600)
            store.onRequest = { if (store.requests.size == 1) visible = false }
            val result = taker.take(all)
            assertEquals(1, store.requests.size)
            assertEquals(all.take(250).toSet(), result)
            // The next visible moment takes the rest.
            visible = true
            store.onRequest = {}
            assertEquals(all.toSet(), taker.take(all))
            assertEquals(listOf(all.drop(250).take(250), all.drop(500)), store.requests.drop(1))
        }

    @Test
    fun aRequestThatThrowsForOneSongNeverEndsTheOthersOfItsBatchOrTheNextBatch() = runBlocking {
        val all = uris(251)
        store.failOn = { if (all[7] in it) IllegalArgumentException("gone") else null }
        assertEquals((all - all[7]).toSet(), taker.take(all))
        assertEquals(all.take(250), store.requests.first())
        assertEquals(all.drop(250), store.requests.last())
    }

    @Test
    fun aGoneSongAmongManyIsLeftOutBeforeTheRequestAndTheOthersGetTheirGrant() = runBlocking {
        // The Pixel 6: 133 rows, one of them for a file that is gone, one request, no grant at all.
        val all = uris(133)
        store.gone += all[40]
        val expected = all - all[40]
        assertEquals(expected.toSet(), taker.take(all))
        assertEquals(listOf(expected), store.requests)
    }

    @Test
    fun theMediaStoreIsAskedOnceForTheMissingSongsAndNotForTheOnesThatHaveTheirGrant() =
        runBlocking {
            val all = uris(10)
            store.granted += all.take(4)
            taker.take(all)
            assertEquals(listOf(all.drop(4)), store.presentCalls)
        }

    @Test
    fun whenTheMediaStoreCannotTellAThrowingRequestIsCutInHalvesDownToTheOneGoneSong() =
        runBlocking {
            val all = uris(250)
            store.cannotTell = true
            store.gone += all[100]
            val expected = all - all[100]
            assertEquals(expected.toSet(), taker.take(all))
            // The whole batch, then halves: one bad song among 250 costs at most 16 more requests.
            assertEquals(all, store.requests.first())
            assertTrue(store.requests.size in 2..17)
            assertEquals(1, store.requests.last { all[100] in it }.size)
            // Every other song was requested once in a request that worked.
            val worked = store.requests.filter { all[100] !in it }.flatten()
            assertEquals(expected.toSet(), worked.toSet())
            assertEquals(expected.size, worked.size)
        }

    @Test
    fun manyGoneSongsStayWithinTheBudgetOfExtraRequestsAndNeverEndInAnError() = runBlocking {
        val all = uris(250)
        store.cannotTell = true
        store.gone += all.filterIndexed { i, _ -> i % 6 == 0 }
        val result = taker.take(all)
        assertTrue("sent ${store.requests.size}", store.requests.size in 2..17)
        assertTrue(result.none { it in store.gone })
    }

    @Test
    fun aBatchOfOnlyGoneSongsSendsNothingWhenTheMediaStoreTellsAndStaysBoundedWhenItDoesNot() =
        runBlocking {
            val all = uris(250)
            store.gone += all
            assertEquals(emptySet<Uri>(), taker.take(all))
            assertEquals(emptyList<List<Uri>>(), store.requests)
            store.cannotTell = true
            assertEquals(emptySet<Uri>(), taker.take(all))
            assertTrue(store.requests.size in 1..17)
        }

    @Test
    fun anExceptionOfAnyKindCutsTheBatchInHalvesNotOnlyTheOneForAGoneFile() = runBlocking {
        val all = uris(8)
        store.cannotTell = true
        store.failOn = { if (all[5] in it) SecurityException("no") else null }
        assertEquals((all - all[5]).toSet(), taker.take(all))
    }

    @Test
    fun theWindowIsCheckedBeforeEveryHalf() = runBlocking {
        val all = uris(250)
        store.cannotTell = true
        store.gone += all[100]
        store.onAttempt = { if (store.requests.size == 1) visible = false }
        assertEquals(emptySet<Uri>(), taker.take(all))
        assertEquals(1, store.requests.size)
    }

    @Test
    fun aCancelledTakerSendsNoMoreHalves() = runBlocking {
        val all = uris(250)
        store.cannotTell = true
        store.gone += all[100]
        lateinit var job: kotlinx.coroutines.Job
        store.onAttempt = { if (store.requests.size == 2) job.cancel() }
        job = launch { taker.take(all) }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(2, store.requests.size)
    }

    @Test
    fun theLogHoldsCountsAndNoUri() = runBlocking {
        ShadowLog.clear()
        val all = uris(10)
        store.cannotTell = true
        store.gone += all[3]
        taker.take(all)
        val logged = ShadowLog.getLogsForTag("TiggidyLibrary").map { it.msg }
        assertTrue(logged.isNotEmpty())
        assertTrue(logged.joinToString("; "), logged.none { "content:" in it || "/media/" in it })
    }

    @Test
    fun aSongListedTwiceIsAskedForOnce() = runBlocking {
        val all = uris(2)
        assertEquals(all.toSet(), taker.take(all + all))
        assertEquals(listOf(all), store.requests)
    }

    @Test
    fun noSongsSendNothing() = runBlocking {
        assertEquals(emptySet<Uri>(), taker.take(emptyList()))
        assertTrue(store.requests.isEmpty())
    }

    @Test
    fun aTakerThatIsCancelledWhileItWaitsAsksForNothingMore() = runBlocking {
        val all = uris(251)
        store.grantAfterLooks = null
        val waiting = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val stopping =
            GrantTaker(store, { visible }) {
                waiting.complete(Unit)
                release.await()
            }
        val job = launch { stopping.take(all) }
        withTimeout(10_000) { waiting.await() }
        job.cancel()
        job.join()
        assertEquals(1, store.requests.size)
        assertTrue(job.isCancelled)
        assertFalse(release.isCompleted)
    }

    @Test
    fun withoutTheManageMediaPermissionTheTakerSendsNothingAndTheSongsStayWithoutGrant() =
        runBlocking {
            val all = uris(3)
            store.manageMedia = false
            assertEquals(emptySet<Uri>(), taker.take(all))
            assertEquals(emptyList<List<Uri>>(), store.requests)
            assertEquals(emptyList<Long>(), waits)
            // The permission comes back: the next visible moment takes them (SPEC-write-grants,
            // "R4").
            store.manageMedia = true
            assertEquals(all.toSet(), taker.take(all))
            assertEquals(listOf(all), store.requests)
        }

    @Test
    fun theOwnersTapSendsTheRequestEvenWithoutThePermissionAndTheSystemShowsItsDialog() =
        runBlocking {
            val all = uris(3)
            store.manageMedia = false
            val atTheTap = GrantTaker(store, { visible }, atTheTap = true) { waits += it }
            assertEquals(all.toSet(), atTheTap.take(all))
            assertEquals(listOf(all), store.requests)
        }

    @Test
    fun theTapStillSendsNothingWhenNoWindowIsVisible() = runBlocking {
        visible = false
        store.manageMedia = false
        val atTheTap = GrantTaker(store, { visible }, atTheTap = true) { waits += it }
        assertEquals(emptySet<Uri>(), atTheTap.take(uris(2)))
        assertEquals(emptyList<List<Uri>>(), store.requests)
    }

    @Test
    fun thePermissionIsAskedBeforeEveryRequestNotOnlyBeforeTheFirst() = runBlocking {
        // 251 songs are two batches; the owner takes the permission away while the first is out.
        val all = uris(251)
        store.onRequest = { store.manageMedia = false }
        taker.take(all)
        assertEquals(listOf(all.take(250)), store.requests)
    }
}
