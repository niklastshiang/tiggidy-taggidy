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
import ng.tshia.tiggidytaggidy.update.NEWS_991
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

            override fun download() {
                asked += "download"
            }

            override fun install(here: Boolean) {
                asked += if (here) "install" else "install, fetch first"
            }

            override fun stop() {
                asked += "stop"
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
            language = { "en" },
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
                language = { "en" },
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

    private fun found(number: String = "14.1") {
        store.checked(1L, releaseOf(number))
        controller.reload()
    }

    @Test
    fun aDownloadIsQueuedAtOnceAndFollowsTheJobToItsEnd() {
        found()
        store.problem = UpdateProblem.DOWNLOAD
        controller.reload()
        assertEquals(SheetStep.STOPPED, state.step)
        controller.download()
        assertEquals(UpdateWork.Queued, state.work)
        assertEquals(SheetStep.LOADING, state.step)
        assertNull("the old problem is over", state.problem)
        assertEquals(listOf("download"), asked)
        progress.set(UpdateWork.Downloading(1, 2))
        assertEquals(SheetStep.LOADING, state.step)
        store.ready = true
        progress.set(null)
        assertEquals(SheetStep.READY, state.step)
        controller.install()
        assertEquals("nothing is fetched any more", SheetStep.INSTALLING, state.step)
        assertEquals(listOf("download", "install"), asked)
        store.problem = UpdateProblem.INSTALL
        progress.set(null)
        assertEquals("it can be tried again", SheetStep.READY, state.step)
        assertEquals(UpdateProblem.INSTALL, state.problem)
    }

    @Test
    fun withNothingFoundNoTapAsksForAJobOrOpensTheSheet() {
        controller.download()
        controller.install()
        controller.open()
        controller.skip()
        controller.cameToFront()
        assertNull(state.work)
        assertFalse(state.open)
        assertFalse(store.skipped)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun cancelEndsTheDownloadAndOffersItAgain() {
        found()
        controller.open()
        controller.download()
        controller.cancel()
        assertEquals(listOf("download", "stop"), asked)
        assertEquals(SheetStep.OFFER, state.step)
        // What the job says while it ends.
        progress.set(UpdateWork.Queued)
        assertNull(state.work)
        controller.close()
        controller.cameToFront()
        assertFalse("nothing is waited for", state.open)
    }

    @Test
    fun theSheetOpensByItselfOncePerVersionAndOnlyWithTheSwitchOn() {
        found()
        controller.cameToFront()
        assertFalse("the switch is off", state.open)
        controller.setWanted(true)
        assertFalse("turning it on opens nothing", state.open)
        controller.cameToFront()
        assertTrue(state.open)
        controller.close()
        controller.cameToFront()
        assertFalse("once", state.open)
        found("14.2")
        controller.cameToFront()
        assertTrue("a newer version", state.open)
    }

    @Test
    fun aVersionWhoseSheetTheOwnerOpenedDoesNotComeAgainByItself() {
        store.wanted = true
        found()
        controller.open()
        assertTrue(state.open)
        controller.close()
        controller.cameToFront()
        assertFalse(state.open)
    }

    @Test
    fun aSkippedVersionStaysAwayAndTheCardStillLeadsToIt() {
        store.wanted = true
        found()
        assertTrue(state.comesByItself)
        controller.skip()
        assertFalse(state.comesByItself)
        controller.cameToFront()
        assertFalse(state.open)
        controller.open()
        assertTrue(state.open)
    }

    @Test
    fun theSheetDoesNotOpenByItselfWhileAJobIsAtWork() {
        store.wanted = true
        found()
        progress.set(UpdateWork.Installing)
        controller.cameToFront()
        assertFalse(state.open)
    }

    @Test
    fun aDownloadLeftInTheBackgroundComesBackWhenItEndsWhicheverWay() {
        found()
        controller.open()
        controller.download()
        controller.close()
        progress.set(UpdateWork.Downloading(1, 2))
        assertFalse(state.open)
        store.ready = true
        progress.set(null)
        assertTrue(state.open)
        controller.close()
        progress.set(UpdateWork.Queued)
        progress.set(null)
        assertFalse("said once", state.open)
        store.ready = false
        controller.download()
        store.problem = UpdateProblem.DOWNLOAD
        progress.set(null)
        assertTrue(state.open)
        assertEquals(SheetStep.STOPPED, state.step)
    }

    @Test
    fun aDownloadThatEndedWithoutTheAppIsToldAtTheNextStart() {
        store.checked(1L, releaseOf("14.1"))
        store.shown = true
        store.waited = true
        store.ready = true
        controller.cameToFront()
        assertTrue(state.open)
        assertFalse(store.waited)
    }

    @Test
    fun aLookOfTheOwnerThatFindsSomethingOpensTheSheet() {
        val finds =
            UpdateController(
                rule.scope,
                Dispatchers.Unconfined,
                store,
                look = {
                    store.checked(7L, releaseOf("14.1"))
                    Looked.Newer(releaseOf("14.1"))
                },
                allowed = { true },
                jobs = jobs,
                progress = progress,
                language = { "en" },
            )
        finds.look()
        assertTrue(finds.state.value!!.open)
        assertFalse(finds.state.value!!.looking)
        controller.look()
        assertFalse("this one finds nothing", state.open)
    }

    @Test
    fun theNewsAreReadInTheLanguageOfTheScreenAndMayBeMissing() {
        found("99.1")
        assertNull(state.news)
        store.news = NEWS_991
        controller.reload()
        assertEquals("A sheet", state.news?.points?.first()?.title)
        store.news = "broken"
        controller.reload()
        assertNull(state.news)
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
