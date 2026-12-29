package ng.tshia.tiggidytaggidy.shell.duplicates

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.DuplicateGroup
import ng.tshia.tiggidytaggidy.core.DuplicateSong
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Sound
import ng.tshia.tiggidytaggidy.core.Verdict
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.isDamaged

/** A file of a group, with what tells it from the others (SPEC-duplicates 14). */
data class DuplicateFile(
    val song: IndexedSong,
    /** Its folder, with a slash at the end; empty when it is not known. */
    val folder: String,
    val light: Light,
    /** The light is red because the file is broken, not because it is small. */
    val damaged: Boolean,
    /** How many items of the bar it has, of how many ([bar]). */
    val items: Int,
    val bar: Int,
    /** Its quality is not measured yet, so [light] is only what the file says of itself. */
    val awaitsMeasuring: Boolean = false,
) {
    val uri: Uri
        get() = song.uri

    /** Its folder and name. */
    val path: String
        get() = folder + song.displayName

    /** Its title, or its name where it has none. */
    val title: String
        get() = song.title?.takeIf { it.isNotBlank() } ?: song.displayName
}

/** The files of one song. */
data class DuplicateSet(
    val files: List<DuplicateFile>,
    /** They name different albums (SPEC-duplicates 6). */
    val otherAlbums: Boolean = false,
    /** They were compared by their sound, not only by their names (SPEC-duplicates 5). */
    val soundCompared: Boolean = true,
    /** The file to keep, when one is clearly better (SPEC-duplicates 7). */
    val recommended: Uri? = null,
)

/** Two files the owner keeps both of, as they are listed. */
data class KeptSongs(val pair: KeptPair, val a: IndexedSong, val b: IndexedSong)

/** The question before files go to the trash: [keep] stays, [go] go. */
data class TrashQuestion(val keep: DuplicateFile, val go: List<DuplicateFile>)

/** Why the last tap did nothing. */
enum class DuplicatesNote {
    /** A file is not as it was compared, not there, or being written to. */
    CHANGED,

    /** The system did not do it. */
    FAILED,
}

/** What the card and the pages show. */
data class DuplicatesState(
    val sets: List<DuplicateSet> = emptyList(),
    val kept: List<KeptSongs> = emptyList(),
    val question: TrashQuestion? = null,
    val note: DuplicatesNote? = null,
) {
    /** The group the file at [uri] is in. */
    fun setOf(uri: Uri): DuplicateSet? = sets.firstOrNull { set -> set.files.any { it.uri == uri } }
}

/** The file as the core compares it, with its [sound]. */
internal fun DuplicateFile.toCompare(sound: Sound) =
    DuplicateSong(
        id = uri.toString(),
        title = song.title,
        artist = song.artist,
        album = song.album,
        fileName = song.displayName,
        durationMs = song.durationMs,
        explicit = song.explicit,
        codec = song.file.codec,
        bitrateKbps = song.file.audioBitrateKbps,
        light = light,
        items = items.toUInt(),
        sound = sound,
    )

/** The file of [song], judged by its [view] on the bar. */
internal fun duplicateFile(
    song: IndexedSong,
    folder: String,
    verdict: Verdict,
    view: BarView,
    awaitsMeasuring: Boolean = false,
) =
    DuplicateFile(
        song,
        folder,
        verdict.light,
        damaged = isDamaged(verdict.light, verdict.reasons),
        // An open measurement is no lack of the file: it must not lose to one that was measured.
        items =
            view.marks.count {
                it.state == MarkState.MET || it.state == MarkState.NOT_MEASURED
            },
        bar = view.marks.size,
        awaitsMeasuring = awaitsMeasuring,
    )

/** The core's [groups] with the files of [files]. */
internal fun duplicateSets(
    groups: List<DuplicateGroup>,
    files: List<DuplicateFile>,
): List<DuplicateSet> {
    val byId = files.associateBy { it.uri.toString() }
    return groups.map { group ->
        DuplicateSet(
            group.ids.mapNotNull { byId[it] },
            group.otherAlbums,
            group.soundCompared,
            group.recommended?.let { byId[it] }?.uri,
        )
    }
}
