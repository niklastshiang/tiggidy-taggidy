package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine

/** What the core reads from a song: an MP3 of one second, with [synced] lyrics when given. */
internal fun details(
    codec: Codec = Codec.MP3,
    durationMs: ULong = 1_000u,
    sampleRate: UInt? = 44_100u,
    channels: UByte? = 2u,
    synced: List<TimedLine>? = null,
) =
    SongDetails(
        tags =
            SongTags(
                title = null,
                artist = null,
                album = null,
                albumArtist = null,
                durationMs = durationMs,
                lyrics = LyricsState(synced, null, false),
            ),
        albumArtist = null,
        year = null,
        trackNumber = null,
        genre = null,
        mood = null,
        bpm = null,
        cover = null,
        explicit = false,
        file = FileFacts(codec, 128u, sampleRate, null, channels),
    )

/** The details every test song has unless a test says otherwise. */
internal val fixedDetails = details()

/** Songs that are real files, so that what a write does to their bytes can be seen. */
internal class ContentFiles(val songs: MutableMap<Uri, File>) : MediaFiles {
    var granted = true

    /** False: the read permission is gone, the index answers nothing for any song. */
    var visible = true
    val opened = mutableListOf<Uri>()

    override fun stamp(uri: Uri): FileStamp? =
        songs[uri]?.takeIf { visible && it.exists() }?.let { FileStamp(it.length(), 1, 1) }

    override fun canSee(): Boolean = visible

    override fun isGone(uri: Uri): Boolean = visible && songs[uri]?.exists() != true

    override fun openRead(uri: Uri): ParcelFileDescriptor =
        ParcelFileDescriptor.open(songs.getValue(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    /** The requests the code under test sent; the repair at start must send none. */
    val requests = mutableListOf<List<Uri>>()

    override fun requestWriteAccess(uris: List<Uri>) {
        requests += uris
    }

    /** The system's answer: a grant while [granted] (a file that cannot be opened has none). */
    override fun hasWriteGrant(uris: List<Uri>): Set<Uri> =
        if (granted) uris.toSet() else emptySet()

    override fun openWrite(uri: Uri): ParcelFileDescriptor? {
        if (!granted) return null
        opened += uri
        return ParcelFileDescriptor.open(
            songs.getValue(uri),
            ParcelFileDescriptor.MODE_READ_WRITE,
        )
    }

    override fun findLrc(placement: LrcPlacement): LrcFile? = null

    var lrcs = 0

    override fun createLrc(placement: LrcPlacement, text: String): Uri? {
        lrcs++
        return Uri.parse("content://media/external/file/900")
    }

    override fun updateLrc(uri: Uri, text: String) = Unit
}

/** The storage service the way the guard asks it; Robolectric's own does not answer. */
@org.robolectric.annotation.Implements(android.os.storage.StorageManager::class)
class ShadowRoomStorage {
    @org.robolectric.annotation.Implementation
    fun getUuidForPath(path: File): java.util.UUID = java.util.UUID(0, 0)

    @org.robolectric.annotation.Implementation
    fun getAllocatableBytes(storageUuid: java.util.UUID): Long {
        if (broken) throw IOException("no volume")
        return allocatable
    }

    companion object {
        var allocatable = 0L
        var broken = false
    }
}
