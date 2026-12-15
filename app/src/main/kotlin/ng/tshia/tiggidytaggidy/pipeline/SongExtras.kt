package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Song

/**
 * What `identify`, `cover` and `tempo` add to a song's one write (SPEC-identify "pipeline",
 * SPEC-cover rule 8, SPEC-tempo 8). The job asks in two steps: [read] while the song is open,
 * [PendingExtras.find] after the lyrics step (lyrics, then `Identifier`, then `Coverer`); [written]
 * once the song's file has another stamp by the app's write.
 */
interface SongExtras {
    /** Whether any item of the bar is theirs to fill; read for every song. */
    fun wanted(): Boolean = true

    /**
     * Reads what is needed of [song], open as [fd] with [stamp]; null when nothing on the bar is
     * theirs to fill for this song. [names] are the title and artist this run's write gives the
     * song in the place of its own (SPEC-names 5): the services are asked with them, and what was
     * not found under the old name is forgotten (10).
     */
    fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames? = null): PendingExtras?

    /**
     * A song the job leaves alone (it failed, or the owner took its change back) is not read for a
     * write, but its file may still be checked: only what reads and writes nothing, its own state
     * untouched (SPEC-quality-check 8). Nothing by default; `QualityStep` answers it, and every
     * step that wraps another passes it on. Never throws: whatever goes wrong is the step's own.
     */
    fun checkOnly(song: Song, stamp: FileStamp, fd: Int) {}

    /**
     * The app's own write of [song] went through: the file went from [before] to [after] (null: the
     * media index did not say); [found] is what the write carried of the extras (null: the lyrics
     * only). Also told when the write did not go through and the copy went back over the file,
     * which then has the stamp [after] as well; [found] is null then, because nothing of it is in
     * the file.
     */
    fun written(song: Song, before: FileStamp, after: FileStamp?, found: ExtrasFound.Write?)
}

/** What [SongExtras.read] leaves for after the lyrics step. */
fun interface PendingExtras {
    /** Asks the services; what to write. */
    fun find(): ExtrasFound
}

/** What the extras found for a song. */
sealed interface ExtrasFound {
    /** Nothing to write. */
    data object Nothing : ExtrasFound

    /**
     * Write [basic], [cover], the tempo [bpm], the [genres] and the [moods] (each may be null);
     * [replaced] names the release of a wrong cover, [standIn] the release of a cover that is not
     * the song's album's; [album] are the album's other songs (SPEC-cover rule 4).
     */
    class Write(
        val basic: BasicTags?,
        val cover: ByteArray?,
        val replaced: String?,
        val album: List<Uri>,
        val bpm: UInt? = null,
        val standIn: String? = null,
        val genres: List<String>? = null,
        val moods: List<String>? = null,
    ) : ExtrasFound {
        /** This write with the tempo [bpm]. */
        fun withBpm(bpm: UInt?) = Write(basic, cover, replaced, album, bpm, standIn, genres, moods)

        /** This write with the [genres] and the [moods] (SPEC-genre-mood 7). */
        fun withGenreMood(genres: List<String>?, moods: List<String>?) =
            Write(basic, cover, replaced, album, bpm, standIn, genres, moods)
    }

    /** No answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : ExtrasFound
}
