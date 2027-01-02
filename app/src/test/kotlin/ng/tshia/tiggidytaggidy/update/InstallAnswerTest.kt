package ng.tshia.tiggidytaggidy.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What Android can say about an installation (SPEC-auto-update, "What each source can answer"). */
@RunWith(RobolectricTestRunner::class)
class InstallAnswerTest {
    private val store =
        UpdateStore(
            RuntimeEnvironment.getApplication()
                .getSharedPreferences("updates-test", Context.MODE_PRIVATE),
            INSTALLED,
        )
    private val progress = UpdateProgress()
    private var open = false
    private val done = mutableListOf<String>()
    private val question = Intent("android.content.pm.action.CONFIRM_INSTALL")

    private val answer =
        InstallAnswer(
            store,
            progress,
            { open },
            { done += "asks ${it.action}" },
            { release, intent -> done += "tells ${release.number} ${intent.action}" },
            { done += "clears" },
        )

    private fun came(status: Int, about: Int = 14_001, extra: Intent.() -> Unit = {}) =
        answer.came(
            Intent()
                .putExtra(PackageInstaller.EXTRA_STATUS, status)
                .putExtra(InstallAnswer.VERSION, about)
                .apply(extra),
        )

    @Before
    fun anUpdateWasHandedOver() {
        store.checked(1L, releaseOf("14.1"))
        store.leftAlone = 14_001
        progress.set(UpdateWork.Installing)
    }

    @Test
    fun aSuccessForgetsTheUpdateAndItsFile() {
        came(PackageInstaller.STATUS_SUCCESS)
        assertNull(store.found)
        assertNull(progress.now.value)
        assertEquals(listOf("clears"), done)
    }

    @Test
    fun aQuestionOpensInTheOpenAppAndIsANotificationOtherwise() {
        val asks: Intent.() -> Unit = { putExtra(Intent.EXTRA_INTENT, question) }
        open = true
        came(PackageInstaller.STATUS_PENDING_USER_ACTION, extra = asks)
        open = false
        progress.set(UpdateWork.Installing)
        came(PackageInstaller.STATUS_PENDING_USER_ACTION, extra = asks)
        assertEquals(listOf("asks ${question.action}", "tells 14.1 ${question.action}"), done)
        assertNull("the button comes back", progress.now.value)
        assertNull(store.problem)
        assertEquals(releaseOf("14.1"), store.found)
        assertEquals("no second question by itself", 14_001, store.leftAlone)
    }

    @Test
    fun aQuestionWithoutAWayToItIsAFailure() {
        came(PackageInstaller.STATUS_PENDING_USER_ACTION)
        assertEquals(UpdateProblem.INSTALL, store.problem)
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun theOwnersNoIsNoProblem() {
        came(PackageInstaller.STATUS_FAILURE_ABORTED)
        assertNull(store.problem)
        assertEquals(14_001, store.leftAlone)
        assertEquals(releaseOf("14.1"), store.found)
        assertNull(progress.now.value)
    }

    @Test
    fun aFullPhoneIsToldAndTriedAgain() {
        came(PackageInstaller.STATUS_FAILURE_STORAGE)
        assertEquals(UpdateProblem.NO_SPACE, store.problem)
        assertEquals(0, store.leftAlone)
    }

    @Test
    fun everyOtherFailureIsToldAndLeftAlone() {
        for (status in
            listOf(
                PackageInstaller.STATUS_FAILURE,
                PackageInstaller.STATUS_FAILURE_BLOCKED,
                PackageInstaller.STATUS_FAILURE_CONFLICT,
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
                PackageInstaller.STATUS_FAILURE_INVALID,
                PackageInstaller.STATUS_FAILURE_TIMEOUT,
                99,
            )) {
            store.problem = null
            store.leftAlone = 0
            progress.set(UpdateWork.Installing)
            came(status)
            assertEquals("$status", UpdateProblem.INSTALL, store.problem)
            assertEquals("$status", 14_001, store.leftAlone)
            assertNull("$status", progress.now.value)
        }
    }

    /** An old question declined, or an old session dropped, while a newer version is at work. */
    @Test
    fun anAnswerAboutAnOlderVersionChangesNothing() {
        store.checked(2L, releaseOf("14.2"))
        store.leftAlone = 0
        for (status in
            listOf(
                PackageInstaller.STATUS_PENDING_USER_ACTION,
                PackageInstaller.STATUS_FAILURE_ABORTED,
                PackageInstaller.STATUS_FAILURE_STORAGE,
                PackageInstaller.STATUS_FAILURE,
            )) {
            came(status) { putExtra(Intent.EXTRA_INTENT, question) }
            assertEquals("$status", UpdateWork.Installing, progress.now.value)
            assertEquals("$status", 0, store.leftAlone)
            assertNull("$status", store.problem)
        }
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun anAnswerWithoutAStatusChangesNothing() {
        answer.came(Intent())
        assertEquals(UpdateWork.Installing, progress.now.value)
        assertNull(store.problem)
        assertEquals(emptyList<String>(), done)
    }
}
