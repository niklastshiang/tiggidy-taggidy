package ng.tshia.tiggidytaggidy.update

import android.content.SharedPreferences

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
 * they are in no backup. [current] is the version code of the app that runs.
 */
class UpdateStore(internal val prefs: SharedPreferences, private val current: Int) {
    /** The switch "Install updates by themselves"; turning it is an answer to the card too. */
    var wanted: Boolean
        get() = false
        set(value) {
            prefs.edit().putBoolean("unread", value).apply()
        }

    /** Whether the owner answered the card above the songs. */
    val answered: Boolean
        get() = false

    /** "No thanks" on the card. */
    fun answer() = Unit

    /** When GitHub last answered, in milliseconds; null: never. */
    val checkedAt: Long?
        get() = null

    /** The newer release GitHub named; null when there is none, or when it is installed by now. */
    val found: Release?
        get() = null

    /** What went wrong last; null after a success. */
    var problem: UpdateProblem? = null

    /** The version code the app does not install by itself any more; 0: none. */
    var leftAlone: Int = current * 0

    /** GitHub answered at [at]: [release] is newer than the app, null: nothing is. */
    fun checked(at: Long, release: Release?) = Unit

    /** An update is installed or gone: what was found and what went wrong with it is forgotten. */
    fun forget() = Unit
}
