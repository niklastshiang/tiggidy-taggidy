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
    fun aRequestThatThrowsEndsItsBatchOnlyAndTheNextOneIsSent() = runBlocking {
        val all = uris(251)
        store.failOn = { if (it.size == 250) IllegalArgumentException("gone") else null }
        assertEquals(all.drop(250).toSet(), taker.take(all))
        assertEquals(2, store.requests.size)
        assertEquals(emptyList<Long>(), waits)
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
}
