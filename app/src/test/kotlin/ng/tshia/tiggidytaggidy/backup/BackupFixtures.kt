package ng.tshia.tiggidytaggidy.backup

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.util.UUID
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.core.identityToJson
import ng.tshia.tiggidytaggidy.identify.AcoustIdKeys
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaRow
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.toSong
import ng.tshia.tiggidytaggidy.pipeline.OwnersWords
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore

/** The identity of a song called [title]. */
fun identityOf(title: String) =
    Identity(
        "recording-$title",
        title,
        "Band",
        Release("release", "group", "LP", 1990u, 3u),
        Via.TEXT,
        emptyList(),
    )

/** [identityOf] as a backup has it. */
fun identityJson(title: String): String = identityToJson(identityOf(title))

/** A song of a backup, 1,000 bytes and three minutes long unless said otherwise. */
fun backupSong(
    name: String,
    folder: String = "Music/",
    size: Long = 1_000,
    durationMs: Long = 180_000,
) = BackupSong(folder, name, size, durationMs)

/**
 * The media store of a phone, answering as the real one was seen to: without the permission no rows
 * and no error, an error when a volume cannot be read, and pending rows among the others.
 */
class PhoneMedia : MediaSource {
    val rows = mutableListOf<MediaRow>()
    var permitted = true
    var fails = false

    /** Runs once after the rows were read: what happens on the phone meanwhile. */
    var meanwhile: () -> Unit = {}
    private var generation = 10L

    /** Puts a file on the phone, or a new state of one; its URI. */
    fun put(
        name: String,
        folder: String = "Music/",
        size: Long = 1_000,
        durationMs: Long = 180_000,
        uri: Uri = Uri.parse("content://media/primary/audio/media/${rows.size + 1}"),
        pending: Boolean = false,
    ): Uri {
        generation++
        rows.removeAll { it.uri == uri }
        val stamp = FileStamp(size, 1_700_000_000 + generation, generation)
        rows +=
            MediaRow(uri, folder, name, "audio/mpeg", durationMs, generation, pending, stamp)
        return uri
    }

    fun stamp(uri: Uri): FileStamp = checkNotNull(rows.first { it.uri == uri }.stamp)

    override fun volumes() = setOf("primary")

    override fun generation(volume: String) = generation

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
        if (fails) throw IOException("the media store does not answer")
        if (!permitted) return emptyList()
        val found = rows.filter {
            generation == null || checkNotNull(it.stamp).generationModified > generation
        }
        meanwhile.also { meanwhile = {} }()
        return found
    }

    override fun readable() = permitted

    override fun song(uri: Uri) = rows.firstOrNull { it.uri == uri }?.toSong()

    override fun exists(uri: Uri) = rows.any { it.uri == uri }

    override fun present(uris: List<Uri>) = uris.filter(::exists).toSet()
}

/** A phone with the app: its songs, its queue's database and its settings, all empty at first. */
class Phone(context: Context, setupFinished: Boolean = true) {
    private val prefs = { name: String ->
        context.getSharedPreferences("$name-${UUID.randomUUID()}", Context.MODE_PRIVATE)
    }
    val media = PhoneMedia()
    val database = QueueDatabase(context, null)
    val queue = SongQueue(database)
    val index = MediaIndex(media, queue)
    val words = OwnersWords()
    val keys = AcoustIdKeys(prefs("acoustid"))
    private val library = prefs("library")
    val store =
        SettingsStore(
            prefs("settings"),
            ExistingSongsStore(library),
            CheckIntervalStore(library),
            setupFinished = { setupFinished },
        )
    val settings = BackupSettings(store) { store.interval = it }
    val restore = Restore(database, media, store, settings, keys, words)
}

/** When and by which release the tests' backups were made. */
val HEAD = BackupHead(12, 1_798_466_400_000)
