package ng.tshia.tiggidytaggidy.library

import android.app.PendingIntent
import android.content.Context

/**
 * What a tap on a notification sends: the launcher's own intent, which brings the app to the front
 * where it was left (SPEC-app-shell, "A tap on a notification opens the app"). Null when the
 * package has no activity to launch.
 */
fun openApp(context: Context): PendingIntent? =
    context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
        PendingIntent.getActivity(
            context,
            0,
            it,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
