package ng.tshia.tiggidytaggidy.shell.song

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.readCover as coreReadCover
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.Song

/** Where a song's large cover comes from; the song's state does not hold it. */
interface CoverSource {
    /** The bytes of [song]'s chosen cover, or null when it has none or it cannot be read. */
    suspend fun cover(song: Song): ByteArray?
}

/**
 * [CoverSource] on `library.openForReading` and `readCover`, run on [io], never on the main thread.
 */
class LibraryCoverSource(
    private val library: Library,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val readCover: (Int) -> ByteArray? = ::coreReadCover,
) : CoverSource {
    override suspend fun cover(song: Song): ByteArray? =
        withContext(io) {
            try {
                library.openForReading(song).use { readCover(it.descriptor.fd) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
}
