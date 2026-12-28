package ng.tshia.tiggidytaggidy.shell.duplicates

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.duplicates.SystemTrash
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.shell.TestRows

/** The song "Paper boats" as file [id]: a FLAC, or an MP3 of 128 kbps with a [red] light. */
internal fun paperBoats(id: Int, red: Boolean = false, album: String = "Album"): DuplicateFile {
    val row =
        TestRows.complete(id)
            .copy(title = "Paper boats", artist = "Lina Falter", album = album)
            .let {
                if (!red) it
                else
                    it.copy(
                        displayName = "file$id.mp3",
                        file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u.toUByte()),
                    )
            }
    return DuplicateFile(
        row,
        if (red) "Download/" else "Music/",
        if (red) Light.RED else Light.GREEN,
        damaged = false,
        items = if (red) 8 else 11,
        bar = 11,
    )
}

/**
 * A trash that does what it was asked for when the screen says so ([carryOut]), or not at all: the
 * system's own question may be answered with no.
 */
internal class FakeTrash(private val context: Context) : SystemTrash {
    val where = mutableMapOf<Uri, Whereabouts>()
    var refuses = false
    private var asked: Pair<List<Uri>, Boolean>? = null

    override fun where(uris: Collection<Uri>) = uris.associateWith {
        where[it] ?: Whereabouts.THERE
    }

    override fun request(uris: List<Uri>, into: Boolean): IntentSender {
        if (refuses) throw IllegalArgumentException("no such row")
        asked = uris to into
        return PendingIntent.getActivity(context, 0, Intent("trash"), PendingIntent.FLAG_IMMUTABLE)
            .intentSender
    }

    fun carryOut() {
        val (uris, into) = checkNotNull(asked)
        for (uri in uris) where[uri] = if (into) Whereabouts.IN_TRASH else Whereabouts.THERE
        asked = null
    }
}
