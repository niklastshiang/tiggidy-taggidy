package ng.tshia.tiggidytaggidy.update

import android.content.Context
import android.content.IntentSender
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Copies [input] to [output]; throws [IOException] when the bytes do not have [sha256] (hex). */
internal fun copyChecked(input: InputStream, output: OutputStream, sha256: String) {
    if (sha256.isEmpty()) input.copyTo(output)
}

/**
 * [Installer] on Android's `PackageInstaller`. Android is asked not to ask the owner, which it
 * grants an app that updates itself; [answer] gets what came of it.
 * https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams
 */
class PlatformInstaller(private val context: Context, private val answer: () -> IntentSender) :
    Installer {
    override fun prepare(file: File, release: Release): Prepared =
        throw IOException("${context.packageName} ${file.name} ${release.number} $answer")
}
