package ng.tshia.tiggidytaggidy.backup

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.inScope

/** A song's file on this phone, as the media index has it now. */
data class PhoneFile(
    val uri: Uri,
    val folder: String,
    val name: String,
    val durationMs: Long,
    val stamp: FileStamp,
)

/**
 * Every file of the phone the app looks at, the left-out ones included; null when the media index
 * cannot tell (no permission, no cursor, an error), which is never "no songs".
 */
fun phoneFiles(media: MediaSource): List<PhoneFile>? {
    if (!media.readable()) return null
    return try {
        media
            .volumes()
            .flatMap { media.rowsModifiedAbove(it, null) }
            .filter { inScope(it.relativePath, it.mimeType, it.isPending) }
            .mapNotNull { row ->
                row.stamp?.let {
                    PhoneFile(row.uri, row.relativePath, row.displayName, row.durationMs, it)
                }
            }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("TiggidyBackup", "the songs could not be read: ${e.javaClass.simpleName}")
        null
    }
}

/** The ways a song of a backup is this phone's file, the surest first (SPEC-backup 9). */
private val WAYS: List<(BackupSong, PhoneFile) -> Boolean> =
    listOf(
        { song, file -> song.name == file.name && song.size == file.stamp.size },
        { song, file -> song.name == file.name && song.folder == file.folder },
        { song, file -> song.size == file.stamp.size && song.durationMs == file.durationMs },
    )

private const val NEAR_MS = 1_000L

/**
 * The songs of a backup on this phone: [found] with its file each, and [unclear] those that could
 * be more than one file, or share one. The rest are not here.
 */
data class FoundSongs(val found: Map<BackupSong, PhoneFile>, val unclear: Set<BackupSong>)

/**
 * Which of [files] each of [songs] is (SPEC-backup 9). The ways are tried one after the other, the
 * same folder first in each; a pair counts only when neither side has another partner left.
 */
fun findSongs(songs: List<BackupSong>, files: List<PhoneFile>): FoundSongs {
    val found = LinkedHashMap<BackupSong, PhoneFile>()
    val taken = HashSet<Uri>()
    val byName = files.groupBy { it.name }
    val bySize = files.groupBy { it.stamp.size }
    fun partners(song: BackupSong): List<PhoneFile> =
        (byName[song.name].orEmpty() + bySize[song.size].orEmpty())
            .distinctBy { it.uri }
            .filter { it.uri !in taken && abs(song.durationMs - it.durationMs) <= NEAR_MS }
    fun pair(fits: (BackupSong, PhoneFile) -> Boolean) {
        val fitting =
            songs
                .filter { it !in found }
                .associateWith { song -> partners(song).filter { fits(song, it) } }
        val wanted = fitting.values.flatten().groupingBy { it.uri }.eachCount()
        for ((song, own) in fitting) {
            val file = own.singleOrNull() ?: continue
            if (wanted.getValue(file.uri) > 1) continue
            found[song] = file
            taken += file.uri
        }
    }
    for (way in WAYS) {
        pair { song, file -> song.folder == file.folder && way(song, file) }
        pair(way)
    }
    val unclear =
        songs.filterTo(HashSet()) { song ->
            song !in found && partners(song).any { file -> WAYS.any { it(song, file) } }
        }
    return FoundSongs(found, unclear)
}
