package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * Whether the app is open: an activity of it is started (on the screen, even if covered). The
 * activity says so in `onStart` and `onStop`; the job and the service share the process and ask. A
 * run that ends while this is true announces nothing (SPEC-suggestions 16).
 */
object AppOpen {
    private val started = AtomicInteger()

    /** An activity was started. */
    fun started() {
        started.incrementAndGet()
    }

    /** An activity was stopped. */
    fun stopped() {
        started.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    /** Whether an activity is started now. */
    val isOpen: Boolean
        get() = started.get() > 0
}

/**
 * The work the app's own screens hand to the notice, one at a time and in the order given (the app
 * opened, then closed), off the main thread. A test joins it with [idle].
 */
object NoticeWork {
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "suggestion-notice").apply { isDaemon = true }
    }

    /** The app came to the front or went to the back: [noticeSeen], later. */
    fun seen(context: Context) {
        val app = context.applicationContext
        executor.execute { noticeSeen(app) }
    }

    /**
     * The activity stopped. A stop for a change of configuration (a turn of the screen) is no
     * leaving: the activity starts again at once, so nobody is told then, and the day's one notice
     * is not spent on it.
     */
    fun stopped(context: Context, changingConfigurations: Boolean) {
        if (changingConfigurations) seen(context) else left(context)
    }

    /** The app went to the back: [noticeLeft], later. */
    fun left(context: Context) {
        val app = context.applicationContext
        executor.execute { noticeLeft(app) }
    }

    /** Returns when everything handed over so far is done. */
    fun idle() {
        executor.submit {}.get()
    }
}

/**
 * The notice on the real stores: the rows the list's card counts, the write mode of the settings,
 * the preferences file `suggestion_notice` for its memory (no table, so no database version), the
 * songs of the index as the ones the library still has, and the notification of the phone. [now]
 * and [appOpen] are passed so that a test sets the clock and the screen.
 */
fun suggestionNotice(
    context: Context,
    database: QueueDatabase = QueueDatabase.shared(context.applicationContext),
    notifier: SuggestionNotifier = PlatformSuggestionNotifier(context.applicationContext),
    now: () -> Long = System::currentTimeMillis,
    appOpen: () -> Boolean = { AppOpen.isOpen },
): SuggestionNotice {
    val app = context.applicationContext
    val suggestions = suggestionStore(app, database)
    val index = SongIndex(database)
    return SuggestionNotice(
        memory =
            PreferencesNoticeMemory(
                app.getSharedPreferences("suggestion_notice", Context.MODE_PRIVATE),
            ),
        // The card's number: a cover row the switches do not want is no suggestion (review fix F6).
        waiting = {
            val switches = settingsStore(app).coverSwitches
            suggestions.waitingKinds().filter {
                it.item != SuggestionItem.COVER || switches.wants(it.kind)
            }
        },
        mode = { settingsStore(app).writeMode },
        appOpen = appOpen,
        liveSongs = { index.all().map { it.uri }.toSet() },
        notifier = notifier,
        now = now,
        settled = {
            // Nothing is being written, undone or followed: the rows are what they are.
            val rows = SafetyRows(database)
            !ActiveWrites.PROCESS.anyGoingOn() &&
                rows.writing().isEmpty() &&
                rows.following().isEmpty()
        },
    )
}

/**
 * A run of the job or the alignment service ended: the one call that may announce. Blocking; call
 * it off the main thread. What goes wrong is logged and never stops the caller.
 */
fun noticeRunEnded(context: Context) {
    guarded("the end of a run") { suggestionNotice(context).runEnded() }
    grantNoticeRunEnded(context)
    // With the app open, a song set aside in this run that no pass looked at gets one.
    grantPassAtRunEnd(context)
}

/** The app came to the front or went to the back: what waits counts as seen. Blocking. */
fun noticeSeen(context: Context) {
    guarded("the app opened or closed") { suggestionNotice(context).seen() }
    grantNoticeRefresh(context)
}

/**
 * The app went to the back: what waits counts as seen, and songs that still wait for the app are
 * told once (SPEC-write-grants, "Found on the phone on 2026-12-18", rule 5). Blocking.
 */
fun noticeLeft(context: Context) {
    guarded("the app went to the back") { suggestionNotice(context).seen() }
    grantNoticeLeft(context)
}

/**
 * Something that is no run changed what waits ("Accept all"): the number is kept true. Blocking.
 */
fun noticeRefresh(context: Context) =
    guarded("keeping the number true") {
        suggestionNotice(context).refresh()
    }

internal fun guarded(what: String, work: () -> Unit) {
    try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("TiggidyNotice", "the notice failed at $what: $e", e)
    }
}
