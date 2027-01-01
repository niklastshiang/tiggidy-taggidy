package ng.tshia.tiggidytaggidy.update

import android.content.Context
import ng.tshia.tiggidytaggidy.models.modelStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What is remembered of the updates (SPEC-auto-update 1, 2, 6). */
@RunWith(RobolectricTestRunner::class)
class UpdateStoreTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("updates-test", Context.MODE_PRIVATE)

    private fun store(current: Int = INSTALLED) = UpdateStore(prefs, current)

    @Test
    fun atFirstTheSwitchIsOffAndTheCardIsOpen() {
        assertFalse(store().wanted)
        assertFalse(store().answered)
        assertNull(store().checkedAt)
        assertNull(store().found)
        assertNull(store().problem)
        assertEquals(0, store().leftAlone)
    }

    @Test
    fun noThanksAnswersTheCardAndLeavesTheSwitchOff() {
        store().answer()
        assertTrue(store().answered)
        assertFalse(store().wanted)
    }

    @Test
    fun theSwitchIsKeptAndAnswersTheCardAndOffDoesNotOpenItAgain() {
        store().wanted = true
        assertTrue(store().wanted)
        assertTrue(store().answered)
        store().wanted = false
        assertFalse(store().wanted)
        assertTrue(store().answered)
    }

    @Test
    fun aMissedRunIsNotedUntilTheSwitchIsTurnedEitherWay() {
        assertFalse(store().missed)
        for (on in listOf(true, false)) {
            store().missed = true
            assertTrue(store().missed)
            store().wanted = on
            assertFalse("$on", store().missed)
        }
    }

    @Test
    fun aFoundReleaseIsKeptWithTheTimeOfTheAnswer() {
        store().checked(7L, releaseOf("14.1"))
        assertEquals(releaseOf("14.1"), store().found)
        assertEquals(7L, store().checkedAt)
        store().checked(8L, null)
        assertNull(store().found)
        assertEquals(8L, store().checkedAt)
    }

    @Test
    fun whatWasFoundIsSettledOnceItRunsAndNothingFoundIsNot() {
        assertFalse(store().settled)
        store().checked(7L, releaseOf("14.1"))
        assertFalse(store().settled)
        assertTrue(store(14_001).settled)
        assertTrue(store(15_000).settled)
        store(15_000).forget()
        assertFalse(store(15_000).settled)
    }

    @Test
    fun onceTheFoundReleaseOrANewerOneRunsItIsNoUpdateAnyMore() {
        store().checked(7L, releaseOf("14.1"))
        assertNull(store(current = 14_001).found)
        assertNull(store(current = 15_000).found)
        assertEquals(releaseOf("14.1"), store().found)
    }

    @Test
    fun aProblemAndAVersionLeftAloneAreKeptUntilTheyAreForgottenButNotTheSwitch() {
        store().wanted = true
        store().checked(7L, releaseOf("14.1"))
        store().problem = UpdateProblem.NOT_OURS
        store().leftAlone = 14_001
        assertEquals(UpdateProblem.NOT_OURS, store().problem)
        assertEquals(14_001, store().leftAlone)
        store().forget()
        assertNull(store().problem)
        assertNull(store().found)
        assertEquals(0, store().leftAlone)
        assertTrue(store().wanted)
        assertEquals(7L, store().checkedAt)
    }

    private fun UpdateStore.setAll() {
        news = "{}"
        ready = true
        shown = true
        skipped = true
        waited = true
    }

    private fun UpdateStore.all() = listOf(news != null, ready, shown, skipped, waited)

    private val nothing = List(5) { false }

    @Test
    fun whatIsKeptAboutAVersionStaysWithItAndGoesWithIt() {
        assertEquals(nothing, store().all())
        store().checked(7L, releaseOf("14.1"))
        store().setAll()
        store().checked(8L, releaseOf("14.1"))
        assertEquals(List(5) { true }, store().all())
        store().checked(9L, releaseOf("14.2"))
        assertEquals("another version", nothing, store().all())
        store().setAll()
        store().checked(9L, releaseOf("14.2", bytes = byteArrayOf(1)))
        assertEquals("another file of the same version", nothing, store().all())
        store().setAll()
        store().checked(10L, null)
        assertEquals("no version", nothing, store().all())
        store().checked(11L, releaseOf("14.1"))
        store().setAll()
        store().forget()
        assertEquals("installed", nothing, store().all())
    }

    @Test
    fun withTheFilesGoesOnlyThatTheyAreHere() {
        store().checked(7L, releaseOf("14.1"))
        store().setAll()
        store().forgetDownloads()
        assertEquals(listOf(true, false, true, true, true), store().all())
    }

    @Test
    fun whatWasWrittenByAnotherVersionAndCannotBeReadCountsAsNothing() {
        prefs.edit().putString("found.number", "x.y").putString("problem", "UNHEARD_OF").commit()
        assertNull(store().found)
        assertNull(store().problem)
    }

    @Test
    fun theModelsPreferencesAreNotTouched() {
        store().wanted = true
        store().checked(7L, releaseOf("14.1"))
        assertFalse(modelStore(app).hasConsent)
    }
}
