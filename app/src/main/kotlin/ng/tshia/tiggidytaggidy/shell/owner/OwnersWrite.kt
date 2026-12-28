package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import android.util.Log
import java.io.IOException
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.cover.Pictures
import ng.tshia.tiggidytaggidy.library.DeclinedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.songEdit
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.extrasFollow

/** What the owner changed in one visit to a song's view; a part that is null stays as it is. */
data class OwnersChoice(
    val cover: Candidate? = null,
    val explicit: Boolean? = null,
    val bpm: UInt? = null,
    /** The title and artist suggested for the song, taken with "Use" (SPEC-names 8). */
    val names: NewNames? = null,
    /** Which song it is, as the owner said (SPEC-assign); its title and artist are in [names]. */
    val assigned: Assigned? = null,
)

/**
 * The song the owner chose: the album, year and track number to write in [tags] (null: none), and
 * the match's [identity] to remember, null when he only typed the name. [declined] is what he took
 * the tick from although the file has nothing there: his no, so that no run fills it from the
 * match.
 */
data class Assigned(
    val identity: Identity?,
    val tags: BasicTags? = null,
    val declined: List<DeclinedLine> = emptyList(),
)

/** A part of a song the owner changed. */
enum class ChangedPart {
    COVER,
    MARKED_EXPLICIT,
    UNMARKED_EXPLICIT,
    BPM,
    NAME,
    /** The album, the year or the track number of the match the owner chose. */
    ALBUM,
}

/** Why a part was not written. */
enum class NotWrittenWhy {
    /** The archive's picture could not be fetched, or the picture could not be read. */
    NO_PICTURE,
    CHANGED,
    GONE,
    REFUSED,
    FAILED,
    NO_ROOM,
    UNSUPPORTED,
}

/** The [parts] that were not written, and [why]. */
data class NotWritten(val parts: List<ChangedPart>, val why: NotWrittenWhy)

/** The owner's picture ready to write; [missing]: he chose one and it could not be had. */
internal class OwnersCover(val bytes: ByteArray?, val missing: Boolean)

/** What became of the owner's choice: the parts [written], and those that were not. */
data class OwnersResult(val written: List<ChangedPart>, val not: List<NotWritten> = emptyList())

/**
 * Writes what the owner changed when they leave the song view (SPEC-cover 13, SPEC-explicit 5), all
 * of it as one write with one undo step through the library. A new cover is the archive's 1200 px
 * front, or the picture itself, made smaller when it is over the owner's limit (SPEC-cover 6); the
 * cover the song had is kept as the one before the app (SPEC-cover 9), and the song's cover is then
 * the owner's ([CoverRecalled.KeptByOwner]), so the job leaves it alone until the file changes from
 * outside or Retry; so is the tempo's value ([rememberTempo], SPEC-tempo 6). A name taken with
 * "Use" has what was not found under the old one asked again ([newName], SPEC-names 10). A change
 * of the mark alone says nothing about the cover. Blocking parts run on the caller's dispatcher.
 */
class OwnersWrite(
    private val archive: CoverArchive,
    /** The cover the file has now. */
    private val current: suspend (Song) -> ByteArray?,
    private val keepBefore: (Uri, ByteArray?) -> Unit,
    private val remember: (Uri, FileStamp, CoverRecalled) -> Unit,
    private val rememberTempo: (Uri, FileStamp, UInt) -> Unit,
    /** Writes one song; its result and the stamp after the write, when there is one. */
    private val write: suspend (SongResult) -> Pair<WriteResult, FileStamp?>,
    /** Moves the memories to the stamp after the write ([memoriesFollow]). */
    private val follow: (Uri, FileStamp, FileStamp) -> Unit,
    private val prepare: (ByteArray) -> ByteArray? = { Pictures.prepared(it, null) },
    /** The song has a new name in the file with this stamp (SPEC-names 10). */
    private val newName: (Song, FileStamp) -> Unit = { _, _ -> },
    /** The owner said which song the file with this stamp is (SPEC-assign 8). */
    private val assigned: (Song, FileStamp, Assigned) -> Unit = { _, _, _ -> },
    /**
     * The owner changed these items himself, in the file with this stamp: a suggestion waiting for
     * one of them ends (SPEC-suggestions 5, 6).
     */
    private val ended: (Uri, FileStamp, Set<SuggestionItem>) -> Unit = { _, _, _ -> },
) {
    /**
     * The picture [choice] brings, ready to write (null: it has none, or it could not be had:
     * [OwnersCover.missing]). "Accept" asks it before its write, which takes the owner's picture in
     * the place of a suggested one.
     */
    internal suspend fun coverOf(choice: OwnersChoice): OwnersCover {
        val candidate = choice.cover.takeIf { it !is Candidate.InFile }
        val cover = candidate?.let { pictureOf(it) }?.let(prepare)
        return OwnersCover(cover, missing = candidate != null && cover == null)
    }

    /** Keeps the cover [song] has now as the one before the app; throws when it cannot. */
    @Throws(IOException::class)
    internal suspend fun keepCoverBefore(song: Song) = keepBefore(song.uri, current(song))

    /**
     * What is remembered of an owner's write that is in the file with the stamp [after]: the cover
     * kept by the owner, the tempo, the new name's lookups. Not the follow of the memories, and not
     * the ending of suggestions.
     */
    internal fun remembered(song: Song, after: FileStamp, choice: OwnersChoice, cover: ByteArray?) {
        if (cover != null) remember(song.uri, after, CoverRecalled.KeptByOwner)
        if (choice.bpm != null) rememberTempo(song.uri, after, choice.bpm)
        if (choice.assigned != null) assigned(song, after, choice.assigned)
        else if (choice.names != null) newName(song, after)
    }

    /** The parts of [choice] a write with [cover] holds. */
    internal fun partsOf(choice: OwnersChoice, cover: ByteArray?): List<ChangedPart> = buildList {
        if (cover != null) add(ChangedPart.COVER)
        choice.explicit?.let {
            add(if (it) ChangedPart.MARKED_EXPLICIT else ChangedPart.UNMARKED_EXPLICIT)
        }
        if (choice.bpm != null) add(ChangedPart.BPM)
        if (choice.names != null) add(ChangedPart.NAME)
        if (choice.assigned?.tags != null) add(ChangedPart.ALBUM)
    }

    /** What became of [choice] when the file is not the one it was made for: nothing is written. */
    fun behind(choice: OwnersChoice): OwnersResult {
        val parts = buildList {
            if (choice.cover != null) add(ChangedPart.COVER)
            addAll(partsOf(choice, cover = null))
        }
        return OwnersResult(emptyList(), listOf(NotWritten(parts, NotWrittenWhy.CHANGED)))
    }

    /** Writes [choice] into [song]; null when there is nothing to write. */
    suspend fun keep(song: Song, stamp: FileStamp, choice: OwnersChoice): OwnersResult? {
        val owned = coverOf(choice)
        val cover = owned.bytes
        // The other parts do not wait for a picture that cannot be had.
        val missing =
            if (owned.missing)
                listOf(NotWritten(listOf(ChangedPart.COVER), NotWrittenWhy.NO_PICTURE))
            else emptyList()
        val parts = partsOf(choice, cover)
        if (parts.isEmpty()) {
            return if (missing.isEmpty()) null else OwnersResult(emptyList(), missing)
        }
        try {
            if (cover != null) keepCoverBefore(song)
        } catch (e: IOException) {
            Log.w(TAG, "the cover before cannot be kept, nothing is written: $e")
            return OwnersResult(emptyList(), missing + NotWritten(parts, NotWrittenWhy.NO_ROOM))
        }
        val tags = choice.assigned?.tags
        val edit =
            songEdit(
                null,
                null,
                cover,
                choice.explicit,
                choice.bpm,
                names = choice.names,
                replacing = tags,
            )
        val wanted =
            SongResult(
                song,
                stamp,
                edit,
                basic = tags,
                cover = cover,
                explicit = choice.explicit,
                bpm = choice.bpm,
                names = choice.names,
            )
        val (result, after) =
            try {
                write(wanted)
            } catch (e: IOException) {
                Log.w(TAG, "what the owner changed is not written: $e")
                return OwnersResult(emptyList(), missing + NotWritten(parts, NotWrittenWhy.FAILED))
            }
        // After a failed write the copy went back over the file: a new stamp too, the app's doing.
        after?.let { follow(song.uri, stamp, it) }
        val refused = why(result)
        if (refused != null) {
            return OwnersResult(emptyList(), missing + NotWritten(parts, refused))
        }
        after?.let {
            remembered(song, it, choice, cover)
            ended(
                song.uri,
                it,
                buildSet {
                    if (cover != null) add(SuggestionItem.COVER)
                    if (choice.bpm != null) add(SuggestionItem.BPM)
                    if (choice.names != null) add(SuggestionItem.NAME)
                    if (tags?.album != null) add(SuggestionItem.ALBUM)
                    if (tags?.year != null) add(SuggestionItem.YEAR)
                    if (tags?.trackNumber != null) add(SuggestionItem.TRACK)
                },
            )
        }
        return OwnersResult(parts, missing)
    }

    private fun pictureOf(candidate: Candidate): ByteArray? =
        when (candidate) {
            is Candidate.InFile -> null
            is Candidate.BeforeApp -> candidate.bytes
            is Candidate.OwnPicture -> candidate.bytes
            is Candidate.Earlier -> candidate.bytes
            is Candidate.FromArchive -> (archive.full(candidate.path) as? FrontResult.Found)?.bytes
        }

    private fun why(result: WriteResult): NotWrittenWhy? =
        when (result) {
            WriteResult.WRITTEN -> null
            WriteResult.CHANGED -> NotWrittenWhy.CHANGED
            WriteResult.GONE -> NotWrittenWhy.GONE
            WriteResult.REFUSED -> NotWrittenWhy.REFUSED
            WriteResult.FAILED -> NotWrittenWhy.FAILED
            WriteResult.NO_ROOM -> NotWrittenWhy.NO_ROOM
            WriteResult.UNSUPPORTED -> NotWrittenWhy.UNSUPPORTED
        }

    private companion object {
        const val TAG = "TiggidyOwner"
    }
}

/**
 * The owner's write changed a file from one stamp to another: everything remembered of the song
 * goes along, so the app's own write does not make the job start over (SPEC-identify 8,
 * SPEC-explicit 8).
 */
fun memoriesFollow(database: QueueDatabase): (Uri, FileStamp, FileStamp) -> Unit =
    { song, before, after ->
        PipelineMemory(database).follow(song, before, after)
        extrasFollow(database)(song, before, after)
    }
