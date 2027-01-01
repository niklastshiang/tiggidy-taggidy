package ng.tshia.tiggidytaggidy.update

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber

/** What went wrong last, as the page says it. */
enum class UpdateProblem {
    /** GitHub gave no answer the app can use. */
    NO_ANSWER,

    /** The download did not come to its end. */
    DOWNLOAD,

    /** The phone has too little room. */
    NO_SPACE,

    /** The file is not the one that was announced, or not of this app. */
    NOT_OURS,

    /** Android did not install it. */
    INSTALL,
}

/**
 * What the app remembers of its updates, in preferences of its own (SPEC-auto-update 1, 2, 6, 11):
 * they are in no backup. What is kept about one version ([news], [ready], [shown], [skipped],
 * [waited]) goes with it (SPEC-update-sheet, "State"). [current] is the version code of the app
 * that runs.
 */
class UpdateStore(internal val prefs: SharedPreferences, private val current: Int) {
    /** The switch "Install updates by themselves"; turning it is an answer to the card too. */
    var wanted: Boolean
        get() = prefs.getBoolean(WANTED, false)
        set(value) = prefs.edit {
            putBoolean(WANTED, value)
            putBoolean(ANSWERED, true)
            remove(MISSED)
        }

    /** Whether the owner answered the card above the songs. */
    val answered: Boolean
        get() = prefs.getBoolean(ANSWERED, false)

    /** "No thanks" on the card. */
    fun answer() = prefs.edit { putBoolean(ANSWERED, true) }

    /** When GitHub last answered, in milliseconds; null: never. */
    val checkedAt: Long?
        get() = prefs.getLong(CHECKED, 0L).takeIf { it > 0 }

    /** The newer release GitHub named; null when there is none, or when it is installed by now. */
    val found: Release?
        get() {
            val number = prefs.getString(NUMBER, null) ?: return null
            val release =
                try {
                    Release(
                        ReleaseNumber.parse(number),
                        prefs.getString(URL, null).orEmpty(),
                        prefs.getLong(BYTES, 0L),
                        prefs.getString(SHA256, null).orEmpty(),
                    )
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "what was found before cannot be read: $e")
                    return null
                }
            return release.takeIf { it.number.versionCode > current }
        }

    /** Whether what was found is installed by now, so that it can be forgotten. */
    val settled: Boolean
        get() = prefs.contains(NUMBER) && found == null

    /** What went wrong last; null after a success. */
    var problem: UpdateProblem?
        get() =
            prefs.getString(PROBLEM, null).let { name ->
                UpdateProblem.entries.firstOrNull { it.name == name }
            }
        set(value) = prefs.edit {
            if (value == null) remove(PROBLEM) else putString(PROBLEM, value.name)
        }

    /** The version code the app does not install by itself any more; 0: none. */
    var leftAlone: Int
        get() = prefs.getInt(LEFT_ALONE, 0)
        set(value) = prefs.edit { putInt(LEFT_ALONE, value) }

    /** A run by itself found something newer and ended because Android's permission was missing. */
    var missed: Boolean
        get() = prefs.getBoolean(MISSED, false)
        set(value) = prefs.edit { putBoolean(MISSED, value) }

    /** The text of the news file of [found]; null: there is none, or it did not come yet. */
    var news: String?
        get() = prefs.getString(NEWS, null)
        set(value) = prefs.edit { putString(NEWS, value) }

    /** The APK of [found] lies here and has passed every check. */
    var ready: Boolean
        get() = prefs.getBoolean(READY, false)
        set(value) = prefs.edit { putBoolean(READY, value) }

    /** The sheet of [found] was open once, so it does not open by itself any more. */
    var shown: Boolean
        get() = prefs.getBoolean(SHOWN, false)
        set(value) = prefs.edit { putBoolean(SHOWN, value) }

    /** "Skip": [found] is not installed by itself and its sheet does not open by itself. */
    var skipped: Boolean
        get() = prefs.getBoolean(SKIPPED, false)
        set(value) = prefs.edit { putBoolean(SKIPPED, value) }

    /** The owner's download was begun, and the sheet has not said yet how it ended. */
    var waited: Boolean
        get() = prefs.getBoolean(WAITED, false)
        set(value) = prefs.edit { putBoolean(WAITED, value) }

    /** GitHub answered at [at]: [release] is newer than the app, null: nothing is. */
    fun checked(at: Long, release: Release?) = prefs.edit {
        putLong(CHECKED, at)
        if (release != found) OF_FOUND.forEach(::remove)
        if (release == null) {
            FOUND.forEach(::remove)
        } else {
            putString(NUMBER, release.number.toString())
            putString(URL, release.url)
            putLong(BYTES, release.bytes)
            putString(SHA256, release.sha256)
        }
    }

    /** An update is installed or gone: what was found and what went wrong with it is forgotten. */
    fun forget() = prefs.edit {
        (FOUND + OF_FOUND).forEach(::remove)
        remove(PROBLEM)
        remove(LEFT_ALONE)
    }

    /** What the downloads left here (`ModelStore`'s failures) goes with their files. */
    internal fun forgetDownloads() = prefs.edit {
        remove(READY)
        prefs.all.keys.filter { it.startsWith("failure.") }.forEach(::remove)
    }

    private companion object {
        const val WANTED = "wanted"
        const val ANSWERED = "answered"
        const val CHECKED = "checked"
        const val NUMBER = "found.number"
        const val URL = "found.url"
        const val BYTES = "found.bytes"
        const val SHA256 = "found.sha256"
        val FOUND = listOf(NUMBER, URL, BYTES, SHA256)
        const val NEWS = "found.news"
        const val READY = "found.ready"
        const val SHOWN = "found.shown"
        const val SKIPPED = "found.skipped"
        const val WAITED = "found.waited"
        val OF_FOUND = listOf(NEWS, READY, SHOWN, SKIPPED, WAITED)
        const val PROBLEM = "problem"
        const val LEFT_ALONE = "left_alone"
        const val MISSED = "missed"
    }
}

/** The tag of the updater's lines in the log. */
internal const val TAG = "TiggidyUpdates"
