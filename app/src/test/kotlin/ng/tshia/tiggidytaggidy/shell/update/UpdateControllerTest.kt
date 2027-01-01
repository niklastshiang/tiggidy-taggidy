package ng.tshia.tiggidytaggidy.shell.update

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.ControllerScopeRule
import ng.tshia.tiggidytaggidy.update.INSTALLED
import ng.tshia.tiggidytaggidy.update.Looked
import ng.tshia.tiggidytaggidy.update.UpdateJobs
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateProgress
import ng.tshia.tiggidytaggidy.update.UpdateStore
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.releaseOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The state holder of the updates, for the page and the card (SPEC-auto-update 1, 2, 4 to 7). */
@RunWith(RobolectricTestRunner::class)
class UpdateControllerTest {
    @get:Rule val rule = ControllerScopeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val store =
        UpdateStore(app.getSharedPreferences("updates-ui", Context.MODE_PRIVATE), INSTALLED)
    private val progress = UpdateProgress()
    private val asked = mutableListOf<String>()
    private val jobs =
        object : UpdateJobs {
            override fun follow(wanted: Boolean) {
                asked += "follow $wanted"
            }

            override fun again() {
                asked += "again"
            }

            override fun now() {
                asked += "now"
            }
        }
    private var allowed = true

    private val controller =
        UpdateController(
            rule.scope,
            Dispatchers.Unconfined,
            store,
            look = { Looked.UpToDate },
            allowed = { allowed },
            jobs = jobs,
            progress = progress,
        )

    private val state
        get() = controller.state.value!!

    @Test
    fun atFirstTheSwitchIsOffTheCardAsksAndNothingWasLookedFor() {
        assertEquals(UpdateState(asks = true), state)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun turningItOnAnswersTheCardAndBeginsTheDailyJob() {
        controller.setWanted(true)
        assertTrue(state.wanted)
        assertFalse(state.asks)
        assertTrue(store.wanted)
        controller.setWanted(false)
        assertFalse(state.wanted)
        assertFalse("the card never comes back", state.asks)
        assertEquals(listOf("follow true", "follow false"), asked)
    }

    @Test
    fun noThanksLeavesTheSwitchOffAndAsksForNoJob() {
        controller.decline()
        assertFalse(state.asks)
        assertFalse(store.wanted)
        assertTrue(store.answered)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aLookSaysThatItLooksAndThenWhatItFound() {
        val answer = CompletableDeferred<Looked>()
        val slow =
            UpdateController(
                rule.scope,
                Dispatchers.IO,
                store,
                look = {
                    runBlocking { answer.await() }
                        .also { store.checked(7L, (it as Looked.Newer).release) }
                },
                allowed = { true },
                jobs = jobs,
                progress = progress,
            )
        runBlocking {
            val job = slow.look()
            slow.awaitState { it.looking }
            // A second tap is no second question.
            slow.look().join()
            answer.complete(Looked.Newer(releaseOf("14.1")))
            job.join()
        }
        val found = slow.state.value!!
        assertFalse(found.looking)
        assertEquals(releaseOf("14.1"), found.found)
        assertEquals(7L, found.checkedAt)
        // Looking installs nothing.
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun itSaysWhetherTheVersionComesByItself() {
        store.checked(1L, releaseOf("14.1"))
        controller.reload()
        assertFalse(state.comesByItself)
        controller.setWanted(true)
        assertTrue(state.comesByItself)
        allowed = false
        controller.reload()
        assertFalse(state.comesByItself)
        assertFalse(state.allowed)
        allowed = true
        store.leftAlone = 14_001
        controller.reload()
        assertFalse(state.comesByItself)
    }

    @Test
    fun theDailyJobBeginsAnewOnceWhenThePermissionItMissedIsThere() {
        allowed = false
        controller.setWanted(true)
        store.missed = true
        controller.reload()
        assertEquals("still not allowed", listOf("follow true"), asked)
        allowed = true
        controller.reload()
        assertEquals(listOf("follow true", "again"), asked)
        controller.reload()
        assertEquals("once", listOf("follow true", "again"), asked)
    }

    @Test
    fun thePermissionAloneBeginsNoJob() {
        allowed = false
        controller.setWanted(true)
        allowed = true
        controller.reload()
        assertEquals("no run missed it", listOf("follow true"), asked)
        controller.setWanted(false)
        store.missed = true
        controller.reload()
        assertEquals("the switch is off", listOf("follow true", "follow false"), asked)
    }

    @Test
    fun installNowIsQueuedAtOnceAndFollowsTheJob() {
        store.checked(1L, releaseOf("14.1"))
        store.problem = UpdateProblem.DOWNLOAD
        controller.reload()
        assertEquals(UpdateProblem.DOWNLOAD, state.problem)
        controller.install()
        assertEquals(UpdateWork.Queued, state.work)
        assertEquals(listOf("now"), asked)
        progress.set(UpdateWork.Downloading(1, 2))
        assertEquals(UpdateWork.Downloading(1, 2), state.work)
        store.problem = UpdateProblem.NO_SPACE
        progress.set(null)
        assertNull(state.work)
        assertEquals(UpdateProblem.NO_SPACE, state.problem)
    }

    @Test
    fun installNowWithoutAnythingFoundAsksForNoJob() {
        controller.install()
        assertNull(state.work)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aBuildForAStoreHasNoUpdates() {
        assertNull(updateController(app, rule.scope, on = false))
    }

    private suspend fun UpdateController.awaitState(wanted: (UpdateState) -> Boolean) {
        withTimeout(10_000) {
            while (state.value?.let(wanted) != true) delay(5)
        }
    }
}
