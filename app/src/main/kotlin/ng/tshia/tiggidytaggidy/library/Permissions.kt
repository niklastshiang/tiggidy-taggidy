package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.net.toUri

/** A permission the library needs; [runtime] ones are asked in a dialog, the others in Settings. */
enum class Requirement(val permission: String, val runtime: Boolean) {
    READ_MEDIA_AUDIO(Manifest.permission.READ_MEDIA_AUDIO, true),
    ACCESS_MEDIA_LOCATION(Manifest.permission.ACCESS_MEDIA_LOCATION, true),
    /** Granted in Settings, under "Media management apps". */
    MANAGE_MEDIA("android.permission.MANAGE_MEDIA", false),
    POST_NOTIFICATIONS(Manifest.permission.POST_NOTIFICATIONS, true),
}

/** Which requirements are granted, and whether the device runs GrapheneOS. */
data class PermissionState(val granted: Map<Requirement, Boolean>, val grapheneOs: Boolean) {
    /** The requirements not granted yet, in declaration order. */
    val missing: List<Requirement>
        get() = Requirement.entries.filter { granted[it] != true }

    /** True when nothing is missing. */
    val complete: Boolean
        get() = missing.isEmpty()
}

/** True when any of the build strings names GrapheneOS (unverified on the device). */
fun isGrapheneOs(host: String, fingerprint: String, display: String): Boolean =
    listOf(host, fingerprint, display).any { it.contains("grapheneos", ignoreCase = true) }

/** Reads every requirement from the system. */
fun readPermissionState(context: Context): PermissionState {
    val granted =
        Requirement.entries.associateWith {
            if (it.runtime) {
                context.checkSelfPermission(it.permission) == PackageManager.PERMISSION_GRANTED
            } else {
                MediaStore.canManageMedia(context)
            }
        }
    return PermissionState(granted, isGrapheneOs(Build.HOST, Build.FINGERPRINT, Build.DISPLAY))
}

/** The Settings page where [packageName] is allowed to manage media. */
fun manageMediaIntent(packageName: String): Intent =
    Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, "package:$packageName".toUri())
