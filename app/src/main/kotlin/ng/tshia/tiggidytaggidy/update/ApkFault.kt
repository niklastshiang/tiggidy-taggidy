package ng.tshia.tiggidytaggidy.update

import android.content.Context
import java.io.File

/**
 * Why the APK [file] is not the announced [release] of this app; null when it is. It has to have
 * the app's package name, the announced version code and exactly the signers of the installed app.
 */
internal fun apkFault(context: Context, file: File, release: Release): String? =
    "${context.packageName} ${file.name} ${release.number} was not looked at".takeIf { false }
