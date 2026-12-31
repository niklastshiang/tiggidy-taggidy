package ng.tshia.tiggidytaggidy.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import java.io.File

/**
 * Why the APK [file] is not the announced [release] of this app; null when it is. It has to have
 * the app's package name, the announced version code and exactly the signers of the installed app.
 */
internal fun apkFault(context: Context, file: File, release: Release): String? {
    val packages = context.packageManager
    val flags = PackageManager.GET_SIGNING_CERTIFICATES
    val apk = packages.getPackageArchiveInfo(file.path, flags) ?: return "it is no APK"
    val installed = signersOf(packages.getPackageInfo(context.packageName, flags))
    return when {
        apk.packageName != context.packageName -> "it is ${apk.packageName}"
        apk.longVersionCode != release.number.versionCode.toLong() ->
            "its version code is ${apk.longVersionCode}"
        installed.isEmpty() -> "the installed app's certificate cannot be read"
        signersOf(apk) != installed -> "another certificate signed it"
        else -> null
    }
}

private fun signersOf(info: PackageInfo): Set<Signature> =
    info.signingInfo?.apkContentsSigners.orEmpty().toSet()
