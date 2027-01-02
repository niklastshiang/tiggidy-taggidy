package ng.tshia.tiggidytaggidy.update

import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageInstaller.SessionParams
import android.content.pm.PackageManager
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** Copies [input] to [output]; throws [IOException] when the bytes do not have [sha256] (hex). */
internal fun copyChecked(input: InputStream, output: OutputStream, sha256: String) {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(input, digest).copyTo(output)
    val found = digest.digest().joinToString("") { "%02x".format(it) }
    if (found != sha256) throw IOException("the file has the hash $found, not $sha256")
}

/**
 * [Installer] on Android's `PackageInstaller`. Android is asked not to ask the owner, which it
 * grants an app that updates itself; [answer] gets what came of a release.
 * https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams
 */
class PlatformInstaller(
    private val context: Context,
    private val answer: (Release) -> IntentSender,
) : Installer {
    private val installer
        get() = context.packageManager.packageInstaller

    override fun prepare(file: File, release: Release): Prepared {
        dropOldSessions()
        val params =
            SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(release.bytes)
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        val id = installer.createSession(params)
        var filled = false
        try {
            installer.openSession(id).use { session ->
                session.openWrite(release.file, 0, release.bytes).use { output ->
                    file.inputStream().use { copyChecked(it, output, release.sha256) }
                    session.fsync(output)
                }
            }
            filled = true
        } finally {
            if (!filled) installer.abandonSession(id)
        }
        return Filled(id, release)
    }

    /** Sessions a killed process left behind: they hold the size of an APK each. */
    private fun dropOldSessions() {
        for (session in installer.mySessions) {
            try {
                installer.abandonSession(session.sessionId)
            } catch (e: SecurityException) {
                Log.w(TAG, "session ${session.sessionId} stays: $e")
            }
        }
    }

    private inner class Filled(private val id: Int, private val release: Release) : Prepared {
        override fun commit() = installer.openSession(id).use { it.commit(answer(release)) }

        override fun abandon() = installer.abandonSession(id)
    }
}
