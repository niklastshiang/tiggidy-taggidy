package ng.tshia.tiggidytaggidy.shell.owner

import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteMode

/** What the notice keeps between runs. */
interface NoticeMemory {
    /** When the last notification was announced, in epoch milliseconds; 0 when none was. */
    val lastAnnounced: Long

    /** The suggestions the owner was told about or has seen, as [noticeKey]s. */
    val known: Set<String>

    /** Keeps both in one write; false when the write failed. */
    fun store(lastAnnounced: Long, known: Set<String>): Boolean
}

/**
 * [NoticeMemory] on one preferences file: the time as a long, the keys as one sorted text. Both go
 * in one `commit`, so a reader never sees the one of this write and the other of the last.
 */
class PreferencesNoticeMemory(private val prefs: SharedPreferences) : NoticeMemory {
    override val lastAnnounced: Long
        get() = prefs.getLong(LAST, 0L)

    override val known: Set<String>
        get() = prefs.getString(KNOWN, "").orEmpty().split(',').filter { it.isNotEmpty() }.toSet()

    override fun store(lastAnnounced: Long, known: Set<String>): Boolean {
        val text = known.sorted().joinToString(",")
        prefs.edit(commit = true) {
            putLong(LAST, lastAnnounced)
            putString(KNOWN, text)
        }
        // The KTX edit does not say whether the write took; the file is read back instead.
        return prefs.getLong(LAST, 0L) == lastAnnounced && prefs.getString(KNOWN, "") == text
    }

    private companion object {
        const val LAST = "last_announced"
        const val KNOWN = "known"
    }
}

/** The notification about suggestions, as far as the notice needs it. */
interface SuggestionNotifier {
    /** Whether the notification is up. */
    fun isUp(): Boolean

    /**
     * Whether a notification can be shown now: the permission, the app and the channel allow it.
     */
    fun canShow(): Boolean

    /** Shows it for [songs] songs; false when it could not be shown. */
    fun announce(songs: Int): Boolean

    /** Shows the new number without a sound, only when it is up. */
    fun update(songs: Int)

    /** Takes it away. */
    fun cancel()
}

/** What [SuggestionNotice.runEnded] did. */
enum class NoticeOutcome {
    AUTOMATIC,
    NOTHING_WAITS,
    SEEN,
    NOTHING_NEW,
    WAITS_FOR_THE_DAY,
    COULD_NOT_SHOW,
    ANNOUNCED,
    STORE_FAILED,
    UNSETTLED,
}

/**
 * The key of one suggestion: its song and its item, without its stamp and without its value, so
 * that a row that moved along to a new stamp, came back, or was stored again is the same one. The
 * song is a short digest of its URI (the notice keeps thousands of keys and names no file); the
 * item is the first two letters of its name; the album artist, which begins as the album does, has
 * two of its own.
 */
internal fun noticeKey(uri: Uri, item: SuggestionItem): String =
    songKey(uri) + if (item == SuggestionItem.ALBUM_ARTIST) "AA" else item.name.take(2)

private const val SONG_KEY_LENGTH = 12

private fun songKey(uri: Uri): String =
    MessageDigest.getInstance("SHA-256")
        .digest(uri.toString().toByteArray())
        .take(SONG_KEY_LENGTH / 2)
        .joinToString("") { "%02x".format(it) }

private const val DAY = 24L * 60 * 60 * 1000

/**
 * When the owner is told that suggestions wait (SPEC-suggestions 16, "As built", app-shell-77).
 * Manual mode only; at most one announcement in 24 hours; only for suggestions that are new (not
 * announced before, not seen in the opened app); never while the app is open. [runEnded] is the one
 * place that may announce: the job's end and the alignment service's end call it. [seen] and
 * [refresh] only keep the memory and the number true and never announce. All of it runs under one
 * lock of the process, because the job and the service can end together.
 *
 * "Since the last one" means: not in [NoticeMemory.known], which holds a key of every song-and-item
 * that was announced or seen. [waiting] is what the list's card counts (`Suggestions.waitingKinds`:
 * rows at the stamp the index holds), so the number is the card's number. [now] is the wall clock
 * in milliseconds; [liveSongs] the songs the library still has (the memory lets go of the others).
 */
class SuggestionNotice(
    private val memory: NoticeMemory,
    private val waiting: () -> List<WaitingKind>,
    private val mode: () -> WriteMode,
    private val appOpen: () -> Boolean,
    private val liveSongs: () -> Set<Uri>,
    private val notifier: SuggestionNotifier,
    private val now: () -> Long,
    private val settled: () -> Boolean = { true },
) {
    /** A run of the job, or the alignment service, ended. */
    fun runEnded(): NoticeOutcome =
        synchronized(LOCK) {
            val calmBefore = settled()
            val rows = waiting()
            val songs = rows.map { it.uri }.toSet().size
            val keys = rows.map { noticeKey(it.uri, it.item) }.toSet()
            when {
                mode() != WriteMode.MANUAL -> {
                    // The automatic mode is quiet (rule 14): what waits now is not news later.
                    notifier.cancel()
                    remember(keys, keys)
                    NoticeOutcome.AUTOMATIC
                }
                keys.isEmpty() -> {
                    // The known keys stay: rows are away while a write is followed or after an undo
                    // and come back as the same ones. An empty read counts only when nothing was
                    // being written before it and after it: otherwise the notification stays for
                    // the next refresh.
                    if (calmBefore && settled()) {
                        notifier.cancel()
                        NoticeOutcome.NOTHING_WAITS
                    } else NoticeOutcome.UNSETTLED
                }
                appOpen() -> {
                    remember(keys, keys)
                    notifier.update(songs)
                    NoticeOutcome.SEEN
                }
                (keys - memory.known).isEmpty() -> {
                    notifier.update(songs)
                    NoticeOutcome.NOTHING_NEW
                }
                else -> announceIfDue(songs, keys)
            }
        }

    /**
     * The app came to the front or went to the back: whatever waits counts as seen (the quiet
     * reading; the app being open is all that is asked), and the number is made true.
     */
    fun seen() =
        synchronized(LOCK) {
            if (mode() == WriteMode.MANUAL) {
                val keys = waiting().map { noticeKey(it.uri, it.item) }.toSet()
                remember(keys, keys)
            }
            refreshNumber()
        }

    /** The number of the notification is made true, or it goes; nothing is announced. */
    fun refresh() = synchronized(LOCK) { refreshNumber() }

    private fun refreshNumber() {
        val calmBefore = settled()
        val songs = waiting().map { it.uri }.toSet().size
        when {
            mode() != WriteMode.MANUAL -> notifier.cancel()
            songs > 0 -> notifier.update(songs)
            // An empty read while a write is followed may be a moment only: it stays.
            calmBefore && settled() -> notifier.cancel()
        }
    }

    private fun announceIfDue(songs: Int, keys: Set<String>): NoticeOutcome {
        val t = now()
        var last = memory.lastAnnounced
        if (last > t) {
            // The clock was set back: the day is counted from now, not from a time to come.
            last = t
            save(last, memory.known, emptySet())
        }
        if (last != 0L && t - last < DAY) {
            notifier.update(songs)
            return NoticeOutcome.WAITS_FOR_THE_DAY
        }
        // A notification that cannot be shown leaves the day and the news as they were.
        if (!notifier.canShow()) return NoticeOutcome.COULD_NOT_SHOW
        // The memory first, then the post: a memory that cannot be kept never announces (the next
        // run of the day would announce again), and a post that is refused gives the day back.
        val before = memory.known
        if (!save(t, before + keys, keys)) return NoticeOutcome.STORE_FAILED
        if (!notifier.announce(songs)) {
            if (!memory.store(last, before)) Log.w(TAG, "the notice could not give the day back")
            return NoticeOutcome.COULD_NOT_SHOW
        }
        return NoticeOutcome.ANNOUNCED
    }

    private fun remember(keys: Set<String>, current: Set<String>) {
        val known = memory.known
        if (keys.all { it in known }) return
        save(memory.lastAnnounced, known + keys, current)
    }

    /**
     * Keeps [known] with [last]. A key goes only when its song is certainly gone: the index is
     * read, is not empty, nothing is being written, and the key is not one of [current] (the
     * suggestions that wait now).
     */
    private fun save(last: Long, known: Set<String>, current: Set<String>): Boolean {
        val live = liveSongs().map(::songKey).toSet()
        val kept =
            if (live.isEmpty() || !settled()) known
            else known.filter { it in current || it.take(SONG_KEY_LENGTH) in live }.toSet()
        val stored = memory.store(last, kept)
        if (!stored) Log.w(TAG, "the notice could not keep its memory")
        return stored
    }

    private companion object {
        const val TAG = "TiggidyNotice"
        val LOCK = Any()
    }
}
