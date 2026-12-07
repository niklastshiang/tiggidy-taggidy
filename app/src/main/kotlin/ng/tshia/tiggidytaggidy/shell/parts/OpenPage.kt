package ng.tshia.tiggidytaggidy.shell.parts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri

/** Opens [url] in the browser; a phone without one stays where it is, and the answer is false. */
internal fun openPage(context: Context, url: String): Boolean =
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        true
    } catch (none: ActivityNotFoundException) {
        Log.w("OpenPage", "no app opens a web page", none)
        false
    }
