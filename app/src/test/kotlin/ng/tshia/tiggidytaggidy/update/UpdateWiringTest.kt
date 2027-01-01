package ng.tshia.tiggidytaggidy.update

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.RunProgress
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The updater on the real app: the manifest, the gate, Android's answers, the notification. */
@RunWith(RobolectricTestRunner::class)
class UpdateWiringTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val store = updateStore(app)
    private val question = Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage("android")

    @After
    fun nothingIsAtWork() {
        AppOpen.stopped()
        RunProgress.shared.clear()
        AlignmentProgress.set(null)
        UpdateProgress.shared.set(null)
    }

    private fun answer(status: Int) =
        Intent(app, InstallAnswerReceiver::class.java)
            .setAction(InstallAnswerReceiver.ACTION)
            .putExtra(PackageInstaller.EXTRA_STATUS, status)
            .putExtra(Intent.EXTRA_INTENT, question)
            .putExtra(InstallAnswer.VERSION, 999_000)

    private fun shown(): Notification? =
        manager.activeNotifications.singleOrNull { it.id == UpdateNotifier.ID }?.notification

    private fun mayTell() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test
    fun theManifestHasTheTwoPermissionsAndTheReceiverOnlyInABuildThatUpdatesItself() {
        val flags =
            PackageManager.PackageInfoFlags.of(
                (PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS).toLong(),
            )
        val info = app.packageManager.getPackageInfo(app.packageName, flags)
        val asked = info.requestedPermissions.orEmpty().toSet()
        for (permission in
            listOf(
                Manifest.permission.REQUEST_INSTALL_PACKAGES,
                Manifest.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION,
            )) {
            assertEquals(permission, BuildConfig.UPDATES, permission in asked)
        }
        val receivers = info.receivers.orEmpty()
        val ours = receivers.filter { it.name == InstallAnswerReceiver::class.java.name }
        assertEquals(if (BuildConfig.UPDATES) 1 else 0, ours.size)
        assertFalse("another app could give the answer", ours.any { it.exported })
    }

    @Test
    fun theAppIsBusyWhileItIsOpenOrWorksOnSongs() {
        assertFalse(updateBusy(app))
        AppOpen.started()
        assertTrue(updateBusy(app))
        AppOpen.stopped()
        RunProgress.shared.looking(0, false)
        assertTrue(updateBusy(app))
        RunProgress.shared.clear()
        AlignmentProgress.set(AligningNow("a", 1, 1, 0, 100))
        assertTrue(updateBusy(app))
        AlignmentProgress.set(null)
        val song = "content://media/external/audio/media/1".toUri()
        assertTrue(ActiveWrites.PROCESS.claimWrite(song))
        assertTrue(updateBusy(app))
        ActiveWrites.PROCESS.releaseWrite(song)
        assertFalse(updateBusy(app))
    }

    @Test
    fun withTheAppClosedANotificationLeadsToAndroidsQuestion() {
        mayTell()
        store.checked(1L, releaseOf("999.0"))
        InstallAnswerReceiver().onReceive(app, answer(PackageInstaller.STATUS_PENDING_USER_ACTION))
        val notification = shown()!!
        assertEquals(
            "Version 999.0 is here",
            notification.extras.getString(Notification.EXTRA_TITLE),
        )
        val target = shadowOf(notification.contentIntent).savedIntent
        assertEquals(question.action, target.action)
        assertNull(shadowOf(app).nextStartedActivity)
        InstallAnswerReceiver().onReceive(app, answer(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertNull("the question is answered", shown())
    }

    @Test
    fun withTheAppOpenTheQuestionOpensAtOnce() {
        mayTell()
        AppOpen.started()
        store.checked(1L, releaseOf("999.0"))
        InstallAnswerReceiver().onReceive(app, answer(PackageInstaller.STATUS_PENDING_USER_ACTION))
        assertEquals(question.action, shadowOf(app).nextStartedActivity.action)
        assertNull(shown())
    }

    @Test
    fun withoutTheRightToTellNothingIsShownAndNothingBreaks() {
        store.checked(1L, releaseOf("999.0"))
        InstallAnswerReceiver().onReceive(app, answer(PackageInstaller.STATUS_PENDING_USER_ACTION))
        assertNull(shown())
        assertEquals(999_000, store.leftAlone)
    }

    @Test
    fun everyVersionHasAnAnswerOfItsOwnThatNamesIt() {
        val first = answerSender(app, releaseOf("998.0"))
        val second = answerSender(app, releaseOf("999.0"))
        for ((sender, code) in listOf(first to 998_000, second to 999_000)) {
            sender.sendIntent(app, 0, null, null, null)
            shadowOf(app.mainLooper).idle()
            val sent = shadowOf(app).broadcastIntents.last()
            assertEquals(code, sent.getIntExtra(InstallAnswer.VERSION, 0))
        }
    }

    @Test
    fun anIntentThatIsNoAnswerChangesNothing() {
        UpdateProgress.shared.set(UpdateWork.Installing)
        val foreign = answer(PackageInstaller.STATUS_FAILURE).setAction("another")
        InstallAnswerReceiver().onReceive(app, foreign)
        assertEquals(UpdateWork.Installing, UpdateProgress.shared.now.value)
        assertNull(store.problem)
    }

    @Test
    fun theFactoryBuildsTheJobOnTheRealAppAndLeavesOthersAlone() = runBlocking {
        val real = UpdateWorkerFactory(app)
        var other: ListenableWorker? = null
        val asking =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker? {
                    other = real.createWorker(appContext, "Another", workerParameters)
                    return real.createWorker(appContext, workerClassName, workerParameters)
                }
            }
        val worker = TestListenableWorkerBuilder<UpdateWorker>(app).setWorkerFactory(asking).build()
        // The switch is off: nobody is asked.
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertNull(other)
    }

    @Test
    fun theStoreIsAFileOfItsOwn() {
        store.wanted = true
        assertTrue(
            app.getSharedPreferences("updates", Context.MODE_PRIVATE).getBoolean("wanted", false),
        )
    }
}
