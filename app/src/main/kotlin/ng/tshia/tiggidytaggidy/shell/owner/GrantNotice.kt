package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * How long the notification "songs wait for you to open the app" keeps quiet after it was posted:
 * once per 24 hours of its own (SPEC-write-grants 7, "As built in the third slice"; owner not
 * asked: its own budget, not shared with the suggestions' notification).
 */
const val GRANT_NOTICE_INTERVAL_MS = 24L * 60 * 60 * 1000

/** What the grant notice keeps between runs. */
interface GrantNoticeMemory {
    /** When the notification was last posted, in epoch milliseconds; 0 when never. */
    val lastAnnounced: Long

    /** How many songs waited when it was posted, lowered when fewer wait later. */
    val count: Int

    /** Keeps both in one write; false when the write failed. */
    fun store(lastAnnounced: Long, count: Int): Boolean
}

/** [GrantNoticeMemory] on one preferences file, both values in one `commit`. */
class PreferencesGrantNoticeMemory(private val prefs: SharedPreferences) : GrantNoticeMemory {
    override val lastAnnounced: Long
        get() = prefs.getLong(LAST, 0L)

    override val count: Int
        get() = prefs.getInt(COUNT, 0)

    override fun store(lastAnnounced: Long, count: Int): Boolean {
        prefs.edit(commit = true) {
            putLong(LAST, lastAnnounced)
            putInt(COUNT, count)
        }
        return prefs.getLong(LAST, 0L) == lastAnnounced && prefs.getInt(COUNT, 0) == count
    }

    private companion object {
        const val LAST = "last_announced"
        const val COUNT = "count"
    }
}

/** The notification, as far as the notice needs it. */
interface GrantNotifier {
    /** Whether a notification can be shown now (permission, app and channel allow it). */
    fun canShow(): Boolean

    /** Shows it for [songs] songs; false when it could not be shown. */
    fun announce(songs: Int): Boolean

    /** Takes it away. */
    fun cancel()
}

/** What [GrantNotice.runEnded] did. */
enum class GrantNoticeOutcome {
    APP_OPEN,
    NOTHING_WAITS,
    NOT_GROWN,
    WAITS_FOR_THE_DAY,
    COULD_NOT_SHOW,
    STORE_FAILED,
    ANNOUNCED,
}

/**
 * Tells the owner once that songs wait for the app to be opened (SPEC-write-grants 7,
 * app-shell-91): the system lets the app write to the songs only while it is open. Only the end of
 * a run of the job or of the alignment service ([runEnded]) and the app's leaving the front
 * ([appLeft]) may post it, and only when no window of the app is visible, when [count] is more than
 * it was when the owner was told last, and when [GRANT_NOTICE_INTERVAL_MS] have passed since,
 * unless everything that was announced has been settled since (the remembered number fell to 0):
 * then the day begins anew (R3, owner, 2026-12-19). [refresh] only takes it away (the pass took the
 * grants, the app is open, nothing waits) and lowers the remembered number; it never posts, so the
 * app's own pass cannot raise the notification it then cancels. All of it runs under one lock of
 * the process, because the job and the service can end together.
 */
class GrantNotice(
    private val memory: GrantNoticeMemory,
    private val count: () -> Int,
    private val appOpen: () -> Boolean,
    private val notifier: GrantNotifier,
    private val now: () -> Long,
) {
    /** A run of the job, or the alignment service, ended. */
    fun runEnded(): GrantNoticeOutcome =
        synchronized(LOCK) {
            val songs = count()
            when {
                appOpen() -> {
                    notifier.cancel()
                    GrantNoticeOutcome.APP_OPEN
                }
                songs == 0 -> {
                    notifier.cancel()
                    forgetCount(0)
                    GrantNoticeOutcome.NOTHING_WAITS
                }
                songs <= memory.count -> GrantNoticeOutcome.NOT_GROWN
                else -> announceIfDue(songs)
            }
        }

    /**
     * The app went to the back (`onStop`): the same as [runEnded], so an owner who opened the app,
     * where the pass failed or was refused, and left again is told once, under the same limits
     * (SPEC-write-grants, "Found on the phone on 2026-12-18", rule 5). If the app was started again
     * before this runs, the app is open and it only cancels.
     */
    fun appLeft(): GrantNoticeOutcome = runEnded()

    /**
     * The pass took grants, the app opened or closed: the notification goes when it is not true.
     */
    fun refresh() =
        synchronized(LOCK) {
            val songs = count()
            if (appOpen() || songs == 0) notifier.cancel()
            forgetCount(songs)
        }

    private fun forgetCount(songs: Int) {
        if (songs < memory.count && !memory.store(memory.lastAnnounced, songs)) {
            Log.w(TAG, "the grant notice could not keep its number")
        }
    }

    private fun announceIfDue(songs: Int): GrantNoticeOutcome {
        val t = now()
        var last = memory.lastAnnounced
        if (last > t) {
            // The clock was set back: the day is counted from now, not from a time to come.
            last = t
            memory.store(last, memory.count)
        }
        // The day holds only while songs of the announced batch still wait: when the remembered
        // number has fallen to 0, everything announced was settled and the day begins anew
        // (SPEC-write-grants, "R3"; the app's own refresh can lift the day, never post).
        if (memory.count > 0 && last != 0L && t - last < GRANT_NOTICE_INTERVAL_MS) {
            return GrantNoticeOutcome.WAITS_FOR_THE_DAY
        }
        // A notification that cannot be shown leaves the day and the number as they were.
        if (!notifier.canShow()) return GrantNoticeOutcome.COULD_NOT_SHOW
        // The memory first, then the post: a memory that cannot be kept never posts, and a post
        // that is refused gives the day back.
        val before = memory.count
        if (!memory.store(t, songs)) return GrantNoticeOutcome.STORE_FAILED
        if (!notifier.announce(songs)) {
            if (!memory.store(last, before))
                Log.w(TAG, "the grant notice could not give the day back")
            return GrantNoticeOutcome.COULD_NOT_SHOW
        }
        return GrantNoticeOutcome.ANNOUNCED
    }

    private companion object {
        const val TAG = "TiggidyNotice"
        val LOCK = Any()
    }
}

/**
 * The notification "n songs wait for you to open the app": its own low-importance channel `grants`,
 * id [ID], no song name, the lock-screen visibility left to the system; a tap opens the app, whose
 * start takes the grants.
 */
class PlatformGrantNotifier(private val context: Context) : GrantNotifier {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun canShow(): Boolean {
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        // Created only when it is not there: what the owner set for it stays as he set it.
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.channel_grants),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL).importance !=
                NotificationManager.IMPORTANCE_NONE
    }

    override fun announce(songs: Int): Boolean {
        if (!canShow()) return false
        val text = context.getString(R.string.notification_grants_text)
        manager.notify(
            ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(
                    context.resources.getQuantityString(
                        R.plurals.notification_grants_title,
                        songs,
                        songs,
                    ),
                )
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            ),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .build(),
        )
        return true
    }

    override fun cancel() = manager.cancel(ID)

    companion object {
        /** The id of the notification (1 to 7 are the others'). */
        const val ID = 8
        const val CHANNEL = "grants"
    }
}

/** The one count of songs that wait for the app, on the real stores. */
fun waitingForTheApp(
    context: Context,
    database: QueueDatabase = QueueDatabase.shared(context.applicationContext),
): SongsWaitingForTheApp {
    val app = context.applicationContext
    val files = MediaStoreFiles(app)
    val memory = PipelineMemory(database)
    return SongsWaitingForTheApp(
        SongQueue(database),
        memory,
        SafetyRows(database),
        { files.hasWriteGrant(it) },
        { settingsStore(app).writeMode },
        { files.present(it) },
        sweepable = {
            // What AutomaticSweep writes: not a difference, and not a song left alone.
            suggestionStore(app, database)
                .waitingKinds()
                .filter { it.kind != SuggestionKind.DIFFERS }
                // A cover row the switches do not want is not written (review fix F6).
                .filter {
                    it.item != SuggestionItem.COVER ||
                        settingsStore(app).coverSwitches.wants(it.kind)
                }
                // The answer is per song, not per suggestion row.
                .distinctBy { it.uri }
                .filterNot {
                    memory.recall(it.uri, it.stamp) == Memory.Failed ||
                        memory.isTakenBack(it.uri, it.stamp)
                }
                .map { it.uri }
        },
        ownTexts = { OwnersLyrics(database).waiting().map { it.song.uri } },
    )
}

/** The grant notice on the real stores; [now] and [appOpen] are passed so that a test sets them. */
fun grantNotice(
    context: Context,
    database: QueueDatabase = QueueDatabase.shared(context.applicationContext),
    notifier: GrantNotifier = PlatformGrantNotifier(context.applicationContext),
    now: () -> Long = System::currentTimeMillis,
    appOpen: () -> Boolean = { AppOpen.isOpen },
): GrantNotice {
    val app = context.applicationContext
    return GrantNotice(
        PreferencesGrantNoticeMemory(
            app.getSharedPreferences("grant_notice", Context.MODE_PRIVATE),
        ),
        waitingForTheApp(app, database)::count,
        appOpen,
        notifier,
        now,
    )
}

/**
 * A run of the job or the service ended: the one call that may post. Blocking, off the main thread.
 */
fun grantNoticeRunEnded(context: Context) =
    guarded("the end of a run (grants)") {
        grantNotice(context).runEnded()
    }

/** The app went to the back: the one other call that may post. Blocking, off the main thread. */
fun grantNoticeLeft(context: Context) =
    guarded("the app left the front (grants)") {
        grantNotice(context).appLeft()
    }

/** The pass took grants, or the app opened or closed: the notification is made true. Blocking. */
fun grantNoticeRefresh(context: Context) =
    guarded("keeping the grant notice true") {
        grantNotice(context).refresh()
    }
