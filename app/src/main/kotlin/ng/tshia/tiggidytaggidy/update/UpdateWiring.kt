package ng.tshia.tiggidytaggidy.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.storage.StorageManager
import android.util.Log
import java.io.File
import java.io.IOException
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.RunProgress
import ng.tshia.tiggidytaggidy.models.HttpModelSource
import ng.tshia.tiggidytaggidy.models.userAgent
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.shell.owner.AppOpen
import ng.tshia.tiggidytaggidy.shell.owner.acceptAllAtWork

/** The app's own memory of its updates. */
fun updateStore(context: Context) =
    UpdateStore(
        context.getSharedPreferences("updates", Context.MODE_PRIVATE),
        BuildConfig.VERSION_CODE,
    )

/** Where a downloaded APK lies until Android has it. */
internal fun updateFolder(context: Context) = File(context.filesDir, "updates")

/** A look at GitHub that is kept in the app's own store. */
fun updateLook(context: Context) =
    UpdateLook(
        updateStore(context),
        HttpModelSource(userAgent()),
        BuildConfig.VERSION_CODE,
        System::currentTimeMillis,
    )

/** Whether Android lets the app install packages; false in a build that never asks for it. */
fun mayInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

/** Whether the app is open or works on songs: then nothing is installed by itself (rule 3). */
internal fun updateBusy(context: Context): Boolean =
    AppOpen.isOpen ||
        AlignmentProgress.now.value != null ||
        RunProgress.shared.state.value.phase != null ||
        ActiveWrites.PROCESS.anyGoingOn() ||
        acceptAllAtWork(context)

/** Whether Android could not make room for [bytes], caches it may delete counted in. */
internal fun noRoomFor(context: Context, bytes: Long): Boolean =
    try {
        val storage = context.getSystemService(StorageManager::class.java)
        storage.getAllocatableBytes(StorageManager.UUID_DEFAULT) < bytes
    } catch (e: IOException) {
        Log.w(TAG, "the free space cannot be read: $e")
        false
    }

/** The updater's run on the real app. */
fun updateRun(context: Context): UpdateRun {
    val app = context.applicationContext
    return UpdateRun(
        updateStore(app),
        updateLook(app),
        updateFolder(app),
        HttpModelSource(userAgent()),
        PlatformInstaller(app) { release -> answerSender(app, release) },
        UpdateWorld(
            allowed = { mayInstall(app) },
            busy = { updateBusy(app) },
            writing = { ActiveWrites.PROCESS.anyGoingOn() },
            fault = { file, release -> apkFault(app, file, release) },
            full = { bytes -> noRoomFor(app, bytes) },
        ),
        UpdateProgress.shared,
        System::currentTimeMillis,
    )
}

/**
 * Where Android's answer about [release] goes. It is mutable because the installer writes the
 * answer into it, and names the receiver, which no other app can reach. Each version has one of its
 * own, so that a late answer about an older version is not taken for one about this.
 */
internal fun answerSender(context: Context, release: Release): IntentSender =
    PendingIntent.getBroadcast(
            context,
            release.number.versionCode,
            Intent(context, InstallAnswerReceiver::class.java)
                .setAction(InstallAnswerReceiver.ACTION)
                .putExtra(InstallAnswer.VERSION, release.number.versionCode),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        .intentSender

/** Gets Android's answer about an installation; only a build that updates itself registers it. */
class InstallAnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val app = context.applicationContext
        val store = updateStore(app)
        val notifier = UpdateNotifier(app)
        // Whatever Android says now, an older question is over.
        notifier.cancel()
        InstallAnswer(
                store,
                UpdateProgress.shared,
                open = { AppOpen.isOpen },
                ask = { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                tell = notifier::show,
                clear = { clear(updateFolder(app), store) },
            )
            .came(intent)
    }

    companion object {
        const val ACTION = "ng.tshia.tiggidytaggidy.update.ANSWER"
    }
}
