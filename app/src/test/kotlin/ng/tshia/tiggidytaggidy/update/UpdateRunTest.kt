package ng.tshia.tiggidytaggidy.update

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The updater's run by itself and on the owner's word (SPEC-auto-update 3, 5, 6, 7). */
@RunWith(RobolectricTestRunner::class)
class UpdateRunTest {
    private val app = RuntimeEnvironment.getApplication()
    private val store =
        UpdateStore(app.getSharedPreferences("updates-test", Context.MODE_PRIVATE), INSTALLED)
    private val folder = File(app.filesDir, "updates-test")
    private val github = FakeGitHub()
    private val installer = FakeInstaller()
    private val progress = UpdateProgress()
    private var at = 1_000_000_000L
    private var allowed = true
    private var busy = false
    private var writing = false
    private var fault: String? = null
    private var room = Long.MAX_VALUE

    private val run =
        UpdateRun(
            store,
            UpdateLook(store, github, INSTALLED) { at },
            folder,
            github,
            installer,
            UpdateWorld({ allowed }, { busy }, { writing }, { _, _ -> fault }, { it > room }),
            progress,
            { at },
        )

    @Before
    fun theSwitchIsOn() {
        store.wanted = true
    }

    private fun byItself(attempt: Int = 0) = run.byItself(attempt) { false }

    private fun byOwner(attempt: Int = 0) = run.byOwner(attempt) { false }

    private fun files() = folder.walkTopDown().filter { it.isFile }.toList()

    @Test
    fun aNewerReleaseIsDownloadedAndInstalledWithExactlyItsBytes() {
        assertEquals(Step.OVER, byItself())
        assertArrayEquals(APK, installer.prepared.single())
        assertEquals(1, installer.committed)
        assertNull(store.problem)
    }

    @Test
    fun anOwnersDownloadThatIsCutOffIsShownAsWaitingForTheInternet() {
        store.checked(at, releaseOf("14.1"))
        var pieces = 0
        assertEquals(Step.LATER, run.byOwner(0) { ++pieces > 2 })
        assertEquals(UpdateWork.Queued, progress.now.value)
        github.failure = UnknownHostException("github.com")
        assertEquals(Step.LATER, byOwner())
        assertEquals(UpdateWork.Queued, progress.now.value)
    }

    @Test
    fun withTheSwitchOffNobodyIsAsked() {
        store.wanted = false
        assertEquals(Step.OVER, byItself())
        assertEquals(emptyList<Any>(), github.asked)
    }

    @Test
    fun anUpToDateAppDownloadsNothingAndClearsUpWhatIsLeft() {
        github.newest = releaseOf("14.0")
        folder.mkdirs()
        File(folder, "old.apk.part").writeText("x")
        assertEquals(Step.OVER, byItself())
        assertEquals(0, github.downloads)
        assertEquals(emptyList<File>(), files())
    }

    @Test
    fun withoutAndroidsPermissionItLooksAndDownloadsNothing() {
        allowed = false
        assertEquals(Step.OVER, byItself())
        assertEquals(releaseOf("14.1"), store.found)
        assertEquals(0, github.downloads)
        assertTrue("it begins anew once the permission is there", store.missed)
        store.missed = false
        assertEquals(Step.OVER, byOwner())
        assertEquals(0, github.downloads)
        assertFalse("the owner's tap is no run by itself", store.missed)
    }

    @Test
    fun withoutThePermissionNothingIsMissedWhereNothingWouldHaveBeenInstalled() {
        allowed = false
        github.newest = releaseOf("14.0")
        byItself()
        assertFalse("up to date", store.missed)
        github.newest = releaseOf("14.1")
        store.leftAlone = 14_001
        byItself()
        assertFalse("left alone", store.missed)
        store.leftAlone = 0
        store.skipped = true
        byItself()
        assertFalse("skipped", store.missed)
        store.skipped = false
        store.wanted = false
        byItself()
        assertFalse("switched off", store.missed)
    }

    @Test
    fun withThePermissionNothingIsMissed() {
        byItself()
        assertFalse(store.missed)
    }

    @Test
    fun whileTheAppIsBusyItDownloadsAndInstallsAtALaterTryWithoutAskingOrDownloadingAgain() {
        busy = true
        assertEquals(Step.LATER, byItself())
        assertEquals(0, installer.committed)
        busy = false
        assertEquals(Step.OVER, byItself(attempt = 1))
        assertEquals(1, installer.committed)
        assertEquals(1, github.looks)
        assertEquals(1, github.downloads)
    }

    @Test
    fun whenTheAppIsOpenedWhileAndroidTakesTheFileNothingIsInstalled() {
        installer.onPrepare = { busy = true }
        assertEquals(Step.LATER, byItself())
        assertEquals(0, installer.committed)
        assertEquals(1, installer.abandoned)
        installer.onPrepare = {}
        busy = false
        byItself(attempt = 1)
        assertEquals(1, installer.committed)
    }

    @Test
    fun aLaterTryAsksAgainWhenTheAnswerIsOld() {
        busy = true
        byItself()
        at += 13 * 60 * 60 * 1000L
        github.newest = releaseOf("14.2")
        busy = false
        byItself(attempt = 9)
        assertEquals(2, github.looks)
        assertEquals(releaseOf("14.2"), store.found)
        assertEquals(1, installer.committed)
        assertEquals("only the newest release's file is kept", 1, files().size)
    }

    @Test
    fun aVersionIsInstalledByItselfOnceAndByTheOwnerAtAnyTime() {
        byItself()
        byItself()
        assertEquals(1, installer.committed)
        assertEquals(1, github.downloads)
        byOwner()
        assertEquals(2, installer.committed)
        github.newest = releaseOf("14.2")
        byItself()
        assertEquals(3, installer.committed)
    }

    @Test
    fun theOwnersRunInstallsWithTheAppOpenAndTheSwitchOff() {
        store.wanted = false
        store.checked(at, releaseOf("14.1"))
        busy = true
        assertEquals(Step.OVER, byOwner())
        assertEquals(1, installer.committed)
        assertEquals(0, github.looks)
    }

    @Test
    fun theOwnersRunWithNothingFoundDoesNothing() {
        assertEquals(Step.OVER, byOwner())
        assertEquals(emptyList<Any>(), github.asked)
        assertNull(progress.now.value)
    }

    @Test
    fun theOwnersRunWaitsForASongThatIsBeingWritten() {
        store.checked(at, releaseOf("14.1"))
        writing = true
        assertEquals(Step.LATER, byOwner())
        assertEquals(0, installer.committed)
        assertEquals(UpdateWork.WaitsForSong, progress.now.value)
        writing = false
        assertEquals(Step.OVER, byOwner(attempt = 1))
        assertEquals(1, installer.committed)
    }

    @Test
    fun anotherFileThanTheAnnouncedOneIsDeletedAndTheVersionLeftAlone() {
        github.apk = APK.copyOf().also { it[7] = 0 }
        assertEquals(Step.OVER, byItself())
        assertEquals(UpdateProblem.NOT_OURS, store.problem)
        assertEquals(emptyList<ByteArray>(), installer.prepared)
        assertEquals(emptyList<File>(), files())
        byItself()
        assertEquals(1, github.downloads)
    }

    @Test
    fun aFileLongerThanAnnouncedIsNotOurs() {
        github.apk = APK + 1
        byItself()
        assertEquals(UpdateProblem.NOT_OURS, store.problem)
        assertEquals(emptyList<File>(), files())
    }

    @Test
    fun anApkWithAFaultNeverReachesAndroid() {
        fault = "another certificate"
        assertEquals(Step.OVER, byItself())
        assertEquals(emptyList<ByteArray>(), installer.prepared)
        assertEquals(UpdateProblem.NOT_OURS, store.problem)
        assertEquals(emptyList<File>(), files())
        assertEquals(releaseOf("14.1").number.versionCode, store.leftAlone)
    }

    @Test
    fun aStoppedDownloadGoesOnFromWhereItWas() {
        store.checked(at, releaseOf("14.1"))
        var pieces = 0
        assertEquals(Step.LATER, run.byOwner(0) { ++pieces > 2 })
        assertNull("a stop is no problem", store.problem)
        val there = files().single().length()
        assertTrue("$there", there in 1 until APK.size)
        assertEquals(Step.OVER, byOwner())
        assertEquals(there, github.asked.last().second)
        assertArrayEquals(APK, installer.prepared.single())
    }

    @Test
    fun turningTheSwitchOffStopsTheRunByItself() {
        assertEquals(
            Step.LATER,
            run.byItself(0) {
                store.wanted = false
                false
            },
        )
        assertEquals(0, installer.committed)
        assertEquals(Step.OVER, byItself(attempt = 1))
        assertEquals(1, github.downloads)
    }

    @Test
    fun withoutAnAnswerOrWithABrokenDownloadThreeMoreTriesAreMade() {
        github.failure = UnknownHostException("api.github.com")
        assertEquals(
            listOf(Step.LATER, Step.LATER, Step.LATER, Step.OVER),
            (0..3).map { byItself(it) },
        )
        github.failure = null
        github.apkStatus = 503
        assertEquals(
            listOf(Step.LATER, Step.LATER, Step.LATER, Step.OVER),
            (0..3).map { byItself(it) },
        )
        assertEquals(UpdateProblem.DOWNLOAD, store.problem)
        assertEquals("the next day may try again", 0, store.leftAlone)
        github.apkStatus = 200
        byItself()
        assertEquals(1, installer.committed)
        assertNull(store.problem)
    }

    @Test
    fun aPhoneWithoutRoomIsToldAndTheNextDayTriesAgain() {
        // What a full disk makes of a write (Linux: ENOSPC), as the platform words it.
        github.failure = IOException("write failed: ENOSPC (No space left on device)")
        store.checked(at, releaseOf("14.1"))
        assertEquals(Step.OVER, byOwner())
        assertEquals(UpdateProblem.NO_SPACE, store.problem)
        assertEquals(0, store.leftAlone)
    }

    @Test
    fun whenAndroidDoesNotTakeTheFileItIsToldAndNotTriedAgainByItself() {
        for (thrown in
            listOf(IOException("no"), SecurityException("no"), IllegalStateException())) {
            store.forget()
            installer.failure = thrown
            assertEquals(Step.OVER, byItself())
            assertEquals(UpdateProblem.INSTALL, store.problem)
            assertEquals(14_001, store.leftAlone)
            assertNull(progress.now.value)
        }
    }

    @Test
    fun aFullPhoneIsNoReasonToLeaveTheVersionAlone() {
        installer.failure = IOException("write failed: ENOSPC (No space left on device)")
        byItself()
        assertEquals(UpdateProblem.NO_SPACE, store.problem)
        assertEquals(0, store.leftAlone)
    }

    /** Android's installer words it without ENOSPC (AOSP's PackageInstallerSession, 2027-01-01). */
    @Test
    fun aPhoneWithoutRoomForAndroidsCopyIsFullWhateverAndroidCallsIt() {
        val needs = APK.size.toLong()
        installer.failure =
            IOException("Failed to allocate $needs because only ${needs - 1} allocatable")
        room = needs - 1
        byItself()
        assertEquals(UpdateProblem.NO_SPACE, store.problem)
        assertEquals("the next day tries again", 0, store.leftAlone)
        room = needs
        byItself()
        assertEquals("there is room: it is another reason", UpdateProblem.INSTALL, store.problem)
        assertEquals(14_001, store.leftAlone)
    }

    @Test
    fun theProgressTellsTheDownloadAndTheInstallationAndEndsWithTheRun() {
        val seen = mutableListOf<UpdateWork?>()
        store.checked(at, releaseOf("14.1"))
        installer.onPrepare = { seen += progress.now.value }
        run.byOwner(0) {
            seen += progress.now.value
            false
        }
        val downloads = seen.filterIsInstance<UpdateWork.Downloading>()
        assertTrue(downloads.isNotEmpty())
        assertTrue(downloads.all { it.total == APK.size.toLong() })
        assertEquals(UpdateWork.Installing, seen.last())
        assertEquals(UpdateWork.Installing, progress.now.value)
        fault = "x"
        byOwner()
        assertNull(progress.now.value)
    }

    /** The owner's job waits for the daily one: its download is what the sheet shows. */
    @Test
    fun theRunByItselfTellsItsDownloadOnlyToAnOwnerWhoWaitsForIt() {
        busy = true
        byItself()
        assertNull("nobody waits", progress.now.value)
        for (work in listOf(UpdateWork.Installing, UpdateWork.WaitsForSong)) {
            progress.set(work)
            byItself()
            assertEquals(work, progress.now.value)
        }
        run.clear()
        progress.begin()
        byItself()
        val total = APK.size.toLong()
        assertEquals(UpdateWork.Downloading(total, total), progress.now.value)
        run.clear()
        progress.begin()
        progress.cancel()
        byItself()
        assertNull("cancelled", progress.now.value)
    }

    private fun download(attempt: Int = 0) = run.download(attempt) { false }

    @Test
    fun aDownloadEndsWithTheFileReadyAndInstallsNothing() {
        store.checked(at, releaseOf("14.1"))
        assertFalse(store.ready)
        assertEquals(Step.OVER, download())
        assertTrue(store.ready)
        assertNull(progress.now.value)
        assertEquals(0, installer.prepared.size)
        // The installation takes what is here.
        assertEquals(Step.OVER, byOwner())
        assertEquals(1, installer.committed)
        assertEquals(1, github.downloads)
    }

    @Test
    fun theRunByItselfLeavesTheFileReadyForTheOwner() {
        busy = true
        byItself()
        assertTrue(store.ready)
        assertEquals(0, installer.committed)
    }

    @Test
    fun aFileThatIsNotOursIsNeverReady() {
        store.checked(at, releaseOf("14.1"))
        fault = "another certificate"
        download()
        assertFalse(store.ready)
        assertEquals(UpdateProblem.NOT_OURS, store.problem)
        assertNull(progress.now.value)
        // Ready before, and then it is not ours after all.
        fault = null
        download()
        assertTrue(store.ready)
        fault = "another certificate"
        byOwner()
        assertFalse(store.ready)
    }

    @Test
    fun aReadyFileThatWentMissingIsFetchedAgain() {
        store.checked(at, releaseOf("14.1"))
        download()
        folder.deleteRecursively()
        assertEquals(Step.OVER, byOwner())
        assertEquals(2, github.downloads)
        assertEquals(1, installer.committed)
    }

    @Test
    fun aSkippedVersionComesOnTheOwnersWordOnly() {
        store.checked(at, releaseOf("14.1"))
        store.skipped = true
        assertEquals(Step.OVER, byItself())
        assertEquals(0, github.downloads)
        byOwner()
        assertEquals(1, installer.committed)
        github.newest = releaseOf("14.2")
        byItself()
        assertEquals("a newer version is a new question", 2, installer.committed)
    }

    @Test
    fun skippingAVersionStopsTheRunThatBringsIt() {
        val step =
            run.byItself(0) {
                store.skipped = store.found != null
                false
            }
        assertEquals(Step.LATER, step)
        assertEquals(0, installer.committed)
        assertEquals(Step.OVER, byItself(attempt = 1))
        assertEquals(0, installer.committed)
    }

    @Test
    fun whatACancelledJobStillSaysIsNotShownUntilTheNextBegins() {
        store.checked(at, releaseOf("14.1"))
        progress.begin()
        var pieces = 0
        val step =
            run.download(0) {
                if (++pieces > 2) progress.cancel()
                pieces > 2
            }
        assertEquals(Step.LATER, step)
        assertNull(progress.now.value)
        assertTrue("what is here stays", files().single().length() > 0)
        progress.begin()
        assertEquals(UpdateWork.Queued, progress.now.value)
        download()
        assertTrue(store.ready)
    }

    @Test
    fun anInstallationThatWasStoppedGivesAndroidNothing() {
        store.checked(at, releaseOf("14.1"))
        download()
        assertEquals(Step.LATER, run.byOwner(0) { true })
        assertEquals(0, installer.prepared.size)
    }

    @Test
    fun theRunByItselfShowsNoProgressThatWouldHideTheButton() {
        busy = true
        byItself()
        assertNull(progress.now.value)
        assertFalse(store.leftAlone > 0)
    }
}
