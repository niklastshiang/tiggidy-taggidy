package ng.tshia.tiggidytaggidy.shell.news

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the news window shows: the [entries], newest first, and the tick as it stands. [missed]: they
 * are what came since the last time, not the overview of every version.
 */
data class NewsWindow(
    val entries: List<NewsEntry>,
    val tick: Boolean,
    val missed: Boolean = true,
)

/**
 * The highest version code the app was opened with, kept in its own preferences ("news"). Only the
 * news code reads or writes it: not the job, not a notification, not the settings (SPEC-whats-new,
 * the trigger table).
 */
class NewsStore(private val prefs: SharedPreferences) {
    /** The highest version code opened; null before the first start of a build that stores it. */
    val opened: Int?
        get() = if (prefs.contains(OPENED_KEY)) prefs.getInt(OPENED_KEY, 0) else null

    /** Sets the number to [code] unless it is already higher: a downgrade never lowers it. */
    fun set(code: Int) {
        val now = opened
        if (now == null || code > now) prefs.edit { putInt(OPENED_KEY, code) }
    }

    private companion object {
        const val OPENED_KEY = "opened"
    }
}

/** The store on the app's "news" preferences. */
fun newsStore(context: Context) =
    NewsStore(context.getSharedPreferences("news", Context.MODE_PRIVATE))

/**
 * The state holder of the news window, without Compose. It decides once, when it is built (the
 * start of the app), whether the window shows ([decideNews]); a setup that ends later in the run
 * does not ask again. [wanted] and [setWanted] are the tick, which is the setting "News after an
 * update". Closing, however it comes (a swipe down, the button, Back, a tap above), is [close]: the
 * tick is set as it stands and the version is set. Nothing here runs in the background.
 */
class NewsController(
    private val store: NewsStore,
    private val code: Int,
    setupFinished: () -> Boolean,
    private val wanted: () -> Boolean,
    private val setWanted: (Boolean) -> Unit,
    private val entries: List<NewsEntry> = NEWS_ENTRIES,
) {
    private val window = MutableStateFlow<NewsWindow?>(null)

    /** The window to show; null when none is open. */
    val shown: StateFlow<NewsWindow?> = window

    init {
        val decision = decideNews(code, store.opened, setupFinished(), wanted(), entries)
        if (decision.setNow) store.set(code)
        if (decision.show.isNotEmpty()) window.value = NewsWindow(decision.show, wanted())
    }

    /** "What is new" in the settings: every version (SPEC-update-sheet 10), whenever. */
    fun openAll() {
        if (entries.isEmpty()) return
        val all = entries.sortedByDescending { it.release }
        window.value = NewsWindow(all, wanted(), missed = false)
    }

    /** What one [release] brought, from the Wrap-Up (SPEC-wrap-up 12). */
    fun open(release: ReleaseNumber) {
        val entry = entries.firstOrNull { it.release == release } ?: return
        window.value = NewsWindow(listOf(entry), wanted())
    }

    /** The window was closed with [tick] as it stands. */
    fun close(tick: Boolean) {
        if (window.value == null) return
        setWanted(tick)
        store.set(code)
        window.value = null
    }
}
