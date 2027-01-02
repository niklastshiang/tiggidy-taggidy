package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.R

/** Shows how far the background job has got. */
interface Progress {
    /**
     * The run holds the lock and has not counted its songs yet (or cannot): [done] songs of its
     * stretch are finished. [handsOver]: it may hand songs over, so the notification shows too.
     */
    fun looking(done: Int, handsOver: Boolean) = Unit

    /** Why the songs of the stretch are in it, told before the first [update] (SPEC-why-again). */
    fun because(reasons: Map<RunReason, Int>) = Unit

    /** [done] songs of the stretch are finished; [total] is [done] plus what can still be taken. */
    fun update(done: Int, total: Int)

    /** The run is over; the progress goes away. */
    fun clear()
}

/**
 * [Progress] as one ordinary, ongoing, quiet notification (no foreground service). Android sheds
 * the notifications of an app that posts too many ("Package enqueue rate is 6.14. Shedding"), and a
 * run that ends song after song with no work posted one after every song: the posting is limited to
 * one a second ([minGapMs], by [now]). The first value of a run and the last one (all songs ended)
 * are always posted; a value inside the second is held, and the last one held is posted when the
 * second is over, or the notification would stand still while a long song follows quick ones
 * (SPEC-status, F13). `clear` always removes the notification and what is held. What the run knows
 * is not limited: `RunProgress` keeps every value.
 */
class ProgressNotifier(
    private val context: Context,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val minGapMs: Long = MIN_GAP_MS,
) : Progress {
    private val manager = NotificationManagerCompat.from(context)

    /** Opens the app; asked for once, not for every song. */
    private val tap by lazy { openApp(context) }

    /** When the notification was last posted in this run; null before the first post. */
    private var postedAt: Long? = null

    /** The stretch's reasons, for the unfolded notification. */
    private var reasons: Map<RunReason, Int> = emptyMap()

    /** What the run said inside the second, done and total; null when nothing is held. */
    private var held: Pair<Int, Int>? = null

    /** The run speaks from its own thread, and what is held is posted from the main thread. */
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private val postHeld = Runnable {
        synchronized(lock) { held?.let { (done, total) -> show(done, total) } }
    }

    private fun forgetHeld() {
        held = null
        main.removeCallbacks(postHeld)
    }

    override fun because(reasons: Map<RunReason, Int>) {
        synchronized(lock) { this.reasons = reasons }
    }

    override fun looking(done: Int, handsOver: Boolean) {
        // A run that only brings the queue up to date hands nothing over: no notification.
        if (!handsOver) return
        // Posted always (twice in a run at most) and it makes the next value the first of the run.
        synchronized(lock) {
            forgetHeld()
            postedAt = null
            post(context.getString(R.string.progress_looking)) { setProgress(0, 0, true) }
        }
    }

    override fun update(done: Int, total: Int) {
        synchronized(lock) {
            val wait = postedAt?.let { it + minGapMs - now() } ?: 0L
            if (done >= total || wait <= 0L) {
                show(done, total)
            } else {
                if (held == null) main.postDelayed(postHeld, wait)
                held = done to total
            }
        }
    }

    /** Posts [done] of [total] now; what was held is older and is dropped. */
    private fun show(done: Int, total: Int) {
        forgetHeld()
        postedAt = now()
        val text =
            context.resources.getQuantityString(
                R.plurals.notification_progress_text,
                total,
                done,
                total,
            )
        val why = reasonsText(context.resources, reasons)
        post(text) {
            setProgress(total, done, false)
            if (why != null) {
                setStyle(NotificationCompat.BigTextStyle().bigText("$text\n$why"))
            }
        }
    }

    private fun post(text: String, bar: NotificationCompat.Builder.() -> Unit) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_progress),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val notification: Notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_progress_title))
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(tap)
                .setOnlyAlertOnce(true)
                .apply(bar)
                .build()
        manager.notify(ID, notification)
    }

    override fun clear() {
        synchronized(lock) {
            forgetHeld()
            postedAt = null
            manager.cancel(ID)
        }
    }

    companion object {
        /** The least time between two postings of one run. */
        const val MIN_GAP_MS = 1_000L

        private const val CHANNEL = "progress"
        private const val ID = 1
    }
}

/** Tells the owner that the job is paused because a permission is missing. */
interface PermissionNotice {
    /** Shows the notice naming the [missing] requirements. */
    fun show(missing: List<Requirement>)

    /** The permissions are back; the notice goes away. */
    fun clear()
}

/**
 * [PermissionNotice] as one ordinary notification that opens the app. Without POST_NOTIFICATIONS
 * nothing can be posted, so the pause is only logged; the setup screen shows the state.
 */
class PermissionNotifier(private val context: Context) : PermissionNotice {
    private val manager = NotificationManagerCompat.from(context)

    override fun show(missing: List<Requirement>) {
        val blocking = missing.filter { it.blocksRuns }
        if (blocking.isEmpty()) return
        val names = blocking.joinToString(", ") { context.getString(it.label) }
        val text = context.getString(R.string.notification_paused_text, names)
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, "paused, missing: ${blocking.joinToString(", ") { it.name }}")
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_notices),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_paused_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp(context))
                .build()
        manager.notify(ID, notification)
    }

    override fun clear() = manager.cancel(ID)

    private companion object {
        const val TAG = "TiggidyLibrary"
        const val CHANNEL = "notices"
        const val ID = 2
    }
}
