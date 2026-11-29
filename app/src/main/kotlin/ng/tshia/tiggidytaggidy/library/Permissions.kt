package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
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

/**
 * The setup wizard GrapheneOS ships as a system app. No build string names GrapheneOS on the
 * owner's phone (checked 2026-11-29: host, fingerprint and display look like a Google build).
 */
const val GRAPHENEOS_SYSTEM_PACKAGE = "app.grapheneos.setupwizard"

/** True when GrapheneOS's setup wizard is installed as a system app. */
fun isGrapheneOs(packageManager: PackageManager): Boolean =
    try {
        packageManager.getApplicationInfo(GRAPHENEOS_SYSTEM_PACKAGE, 0).flags and
            ApplicationInfo.FLAG_SYSTEM != 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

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
    return PermissionState(granted, isGrapheneOs(context.packageManager))
}

/** The Settings page where [packageName] is allowed to manage media. */
fun manageMediaIntent(packageName: String): Intent =
    Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, "package:$packageName".toUri())
