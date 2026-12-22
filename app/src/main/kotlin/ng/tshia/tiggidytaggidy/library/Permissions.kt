package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.provider.Settings
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.StringRes
import androidx.core.net.toUri
import java.io.FileDescriptor
import ng.tshia.tiggidytaggidy.R

/** Where the user grants a [Requirement]. */
enum class GrantPath {
    /** A system dialog asked from the app. */
    RUNTIME_DIALOG,

    /** Settings, under "Media management apps". */
    MANAGE_MEDIA_SETTINGS,

    /** The app's own Settings page. */
    APP_SETTINGS,
}

/**
 * A permission the app needs, the way the user grants it ([grant]) and the string that names it to
 * the user ([label]).
 */
enum class Requirement(
    val permission: String,
    val grant: GrantPath,
    @StringRes val label: Int,
) {
    READ_MEDIA_AUDIO(
        Manifest.permission.READ_MEDIA_AUDIO,
        GrantPath.RUNTIME_DIALOG,
        R.string.requirement_read_media_audio,
    ),
    ACCESS_MEDIA_LOCATION(
        Manifest.permission.ACCESS_MEDIA_LOCATION,
        GrantPath.RUNTIME_DIALOG,
        R.string.requirement_access_media_location,
    ),
    MANAGE_MEDIA(
        "android.permission.MANAGE_MEDIA",
        GrantPath.MANAGE_MEDIA_SETTINGS,
        R.string.requirement_manage_media,
    ),
    POST_NOTIFICATIONS(
        Manifest.permission.POST_NOTIFICATIONS,
        GrantPath.RUNTIME_DIALOG,
        R.string.requirement_post_notifications,
    ),

    /**
     * GrapheneOS's Network permission. Without it no job with a network constraint starts (see
     * spikes/job-start).
     */
    INTERNET(
        Manifest.permission.INTERNET,
        GrantPath.APP_SETTINGS,
        R.string.requirement_internet,
    );

    /**
     * Whether a run of the job stops without it. Notifications do not (owner, 2026-12-18, "3 nur
     * hinweis"): the app works and the notice says what it cannot tell.
     */
    val blocksRuns: Boolean
        get() = this != POST_NOTIFICATIONS
}

/** Which requirements are granted, and whether the device runs GrapheneOS. */
data class PermissionState(val granted: Map<Requirement, Boolean>, val grapheneOs: Boolean) {
    /** The requirements not granted yet, in declaration order. */
    val missing: List<Requirement>
        get() = Requirement.entries.filter { granted[it] != true }

    /** The requirements not granted yet that stop a run of the job, in declaration order. */
    val blocking: List<Requirement>
        get() = missing.filter { it.blocksRuns }

    /** True when nothing is missing that stops a run. */
    val complete: Boolean
        get() = blocking.isEmpty()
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

/**
 * True when the app may open an `AF_INET` socket. GrapheneOS hides the Network switch from the
 * permission APIs (`checkSelfPermission` still answers granted); a socket shows it: opening one
 * fails with `EPERM` exactly when the switch is off, and sends no traffic
 * (spikes/network-permission). `EPERM` and `EACCES` mean no; any other error propagates.
 */
fun canOpenInetSocket(
    openSocket: () -> FileDescriptor = {
        Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, 0)
    },
): Boolean =
    try {
        Os.close(openSocket())
        true
    } catch (e: ErrnoException) {
        if (e.errno == OsConstants.EPERM || e.errno == OsConstants.EACCES) false else throw e
    }

/**
 * Reads every requirement from the system. INTERNET counts as granted only when the permission is
 * granted and [networkAllowed] says the Network switch is on.
 */
fun readPermissionState(
    context: Context,
    networkAllowed: () -> Boolean = ::canOpenInetSocket,
): PermissionState {
    val granted =
        Requirement.entries.associateWith {
            when (it) {
                Requirement.MANAGE_MEDIA -> MediaStore.canManageMedia(context)
                Requirement.INTERNET ->
                    context.checkSelfPermission(it.permission) ==
                        PackageManager.PERMISSION_GRANTED && networkAllowed()
                else ->
                    context.checkSelfPermission(it.permission) == PackageManager.PERMISSION_GRANTED
            }
        }
    return PermissionState(granted, isGrapheneOs(context.packageManager))
}

/** The Settings page where [packageName] is allowed to manage media. */
fun manageMediaIntent(packageName: String): Intent =
    Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, "package:$packageName".toUri())

/** The app's own Settings page, where the user switches permissions such as Network. */
fun appSettingsIntent(packageName: String): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
