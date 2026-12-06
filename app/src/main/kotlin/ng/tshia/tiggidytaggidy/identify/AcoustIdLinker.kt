package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Why the owner's key is not connected. */
enum class KeyProblem {
    /** The link was not approved in time. */
    EXPIRED,

    /** The owner declined the link on acoustid.org. */
    DECLINED,

    /** A lookup was refused with error 6: AcoustID no longer accepts the key. */
    NOT_ACCEPTED,
}

/** Where the owner's AcoustID key stands, as the settings show it. */
sealed interface KeyStanding {
    /** No key, nothing under way. */
    data object None : KeyStanding

    /** A key waits for the owner's approval at [url]. */
    data class Waiting(val url: String) : KeyStanding

    /** The owner's key is kept; [ending] is its last three characters. */
    data class Connected(val ending: String) : KeyStanding

    /** No key, and the last attempt ended for [problem]. */
    data class Failed(val problem: KeyProblem) : KeyStanding
}

/**
 * The owner's AcoustID key and the connection under way, in the app's private preferences
 * (SPEC-identify, app-shell). The key is never logged.
 */
class AcoustIdKeys(private val prefs: SharedPreferences) {
    /** The owner's approved key, for lookups; null without one. */
    val userKey: String?
        get() = prefs.getString(USER, null)

    /** A key kept at once from `request_link`, waiting for its approval. */
    val pendingKey: String?
        get() = prefs.getString(PENDING, null)

    /** Where the key stands. */
    val standing: KeyStanding
        get() {
            val user = userKey
            val pending = pendingKey
            val problem =
                KeyProblem.entries.firstOrNull { it.name == prefs.getString(PROBLEM, null) }
            return when {
                user != null -> KeyStanding.Connected(user.takeLast(ENDING))
                pending != null -> KeyStanding.Waiting(prefs.getString(URL, null).orEmpty())
                problem != null -> KeyStanding.Failed(problem)
                else -> KeyStanding.None
            }
        }

    /** [key] waits for its approval at [url]. */
    fun waiting(key: String, url: String) = prefs.edit {
        putString(PENDING, key)
        putString(URL, url)
        remove(PROBLEM)
    }

    /** [key] is the owner's. */
    fun connected(key: String) = prefs.edit {
        putString(USER, key)
        remove(PENDING)
        remove(URL)
        remove(PROBLEM)
    }

    /** The wait ended for [problem]. */
    fun failed(problem: KeyProblem) = prefs.edit {
        remove(PENDING)
        remove(URL)
        putString(PROBLEM, problem.name)
    }

    /** AcoustID refused the owner's key in a lookup (error 6): it is forgotten, with the reason. */
    fun refused() = prefs.edit {
        remove(USER)
        putString(PROBLEM, KeyProblem.NOT_ACCEPTED.name)
    }

    /** The pending key is forgotten ("Cancel"). */
    fun forgetPending() = prefs.edit {
        remove(PENDING)
        remove(URL)
    }

    /** Everything is forgotten ("Remove key"). */
    fun clear() = prefs.edit { clear() }

    private companion object {
        const val USER = "user_key"
        const val PENDING = "pending_key"
        const val URL = "pending_url"
        const val PROBLEM = "problem"
        const val ENDING = 3
    }
}

/** The store on the app's private "acoustid" preferences. */
fun acoustIdKeys(context: Context) =
    AcoustIdKeys(context.getSharedPreferences("acoustid", Context.MODE_PRIVATE))

/** What a step of connecting came to, for the settings. */
sealed interface LinkStep {
    /** Open [url] in the browser; the key waits for its approval. */
    data class Open(val url: String) : LinkStep

    /** The key is the owner's; [newChances] songs not found get a new chance. */
    data class Connected(val newChances: Int) : LinkStep

    /** Still waiting for the approval. */
    data object Waiting : LinkStep

    /** The wait ended; the store says why. */
    data object Failed : LinkStep

    /** AcoustID does not accept a pasted key; nothing was kept. */
    data object Refused : LinkStep

    /** AcoustID did not answer; nothing changed. */
    data object NoAnswer : LinkStep

    /** Nothing was under way. */
    data object Nothing : LinkStep
}

/**
 * Connects the owner's AcoustID key (SPEC-identify, app-shell): by a link the owner approves in the
 * browser ([connect], then [check] until it is decided), or by a pasted key that AcoustID must call
 * approved. A key that becomes the owner's gives every song not found a new chance ([newChance],
 * rule 8). Blocking: called off the main thread.
 */
class AcoustIdLinker(
    private val keys: AcoustIdKeys,
    private val requestLink: (device: String) -> LinkResult,
    private val linkStatus: (key: String) -> LinkStatusResult,
    private val newChance: () -> Int,
) {
    /** Asks for a link for [device]; its key is kept at once, as AcoustID asks. */
    fun connect(device: String): LinkStep =
        when (val link = requestLink(device)) {
            is LinkResult.Link -> {
                keys.waiting(link.userKey, link.url)
                LinkStep.Open(link.url)
            }
            is LinkResult.TryLater -> LinkStep.NoAnswer
        }

    /** Asks whether the waiting key was approved. */
    fun check(): LinkStep {
        val pending = keys.pendingKey ?: return LinkStep.Nothing
        return when (val status = linkStatus(pending)) {
            is LinkStatusResult.TryLater -> LinkStep.Waiting
            is LinkStatusResult.State ->
                when (status.state) {
                    KeyState.APPROVED -> become(pending)
                    KeyState.PENDING -> LinkStep.Waiting
                    KeyState.DECLINED,
                    KeyState.REVOKED -> fail(KeyProblem.DECLINED)
                    KeyState.EXPIRED,
                    KeyState.UNKNOWN -> fail(KeyProblem.EXPIRED)
                }
        }
    }

    /** A key pasted by the owner: kept only when AcoustID calls it approved. */
    fun paste(text: String): LinkStep {
        val key = text.trim()
        if (key.isEmpty()) return LinkStep.Refused
        return when (val status = linkStatus(key)) {
            is LinkStatusResult.TryLater -> LinkStep.NoAnswer
            is LinkStatusResult.State ->
                if (status.state == KeyState.APPROVED) become(key) else LinkStep.Refused
        }
    }

    /** "Cancel": the waiting key is forgotten. */
    fun cancel() = keys.forgetPending()

    /** "Remove key": songs are searched by text again. */
    fun remove() = keys.clear()

    private fun become(key: String): LinkStep {
        val changed = keys.userKey != key
        keys.connected(key)
        return LinkStep.Connected(if (changed) newChance() else 0)
    }

    private fun fail(problem: KeyProblem): LinkStep {
        keys.failed(problem)
        return LinkStep.Failed
    }
}
