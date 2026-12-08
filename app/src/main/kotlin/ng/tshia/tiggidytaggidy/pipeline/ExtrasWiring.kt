package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.readCoverToReplace
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchiveClient
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.HttpPictureHttp
import ng.tshia.tiggidytaggidy.identify.HttpServiceHttp
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.MusicBrainzClient
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.acoustIdLookUp
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * The job's real [TagsAndCover]: MusicBrainz and the Cover Art Archive over HTTP, the memories in
 * the queue's database, the covers before the app in `filesDir/covers/before/`, the album's songs
 * from the index, the bar and the cover step from the settings, read again for every song.
 */
fun tagsAndCover(context: Context, database: QueueDatabase, queue: SongQueue): TagsAndCover {
    val identities = IdentityMemory(database)
    val covers = CoverMemory(database)
    val index = SongIndex(database)
    val files = MediaStoreFiles(context)
    val today = { LocalDate.now().toEpochDay() }
    val minSide = { settingsStore(context).coverQuality.minPx.toUInt() }
    return TagsAndCover(
        // AcoustID is asked only with the app's and the owner's key (decision 2), read for every
        // song; without them songs are searched by text.
        identifier =
            Identifier(
                MusicBrainzClient(HttpServiceHttp())::search,
                identities,
                today,
                lookUp = { acoustIdLookUp(context) },
            ),
        identities = identities,
        coverer =
            Coverer(
                CoverArchiveClient(HttpPictureHttp()),
                covers,
                BeforeCovers(File(context.filesDir, "covers/before")),
                readCover = { uri -> coverOf(files, uri) },
                minSide = minSide,
                today = today,
            ),
        covers = covers,
        albumSongs =
            AlbumSongs(index::all) { uri, stamp ->
                (identities.recall(uri, stamp) as? Recalled.Found)?.identity
            },
        indexed = index::get,
        allIndexed = index::all,
        requeue = queue::requeue,
        bar = { settingsStore(context).barItems.toSet() },
        minSide = minSide,
    )
}

/**
 * The cover of the song at [uri], a back cover alone not counted; null when it has none or cannot
 * be read.
 */
private fun coverOf(files: MediaStoreFiles, uri: Uri): ByteArray? =
    try {
        files.openRead(uri).use { readCoverToReplace(it.fd) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.i("TiggidyPipeline", "the cover of $uri cannot be read: $e")
        null
    }
