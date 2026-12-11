package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.samePicture
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp

/** A cover the swipe offers (SPEC-cover rule 12). */
sealed interface Candidate {
    /** The cover in the file now. */
    class InFile(val bytes: ByteArray) : Candidate

    /** The cover the song had before the app first changed it (rule 9). */
    class BeforeApp(val bytes: ByteArray) : Candidate

    /**
     * A front from the Cover Art Archive: its 500 px [preview], the release or release group at
     * [path] (`release-group/<id>` or `release/<id>`), named [title] and [year].
     */
    class FromArchive(
        val preview: ByteArray,
        val path: String,
        val title: String,
        val year: Int?,
        val compilation: Boolean,
    ) : Candidate

    /** A picture the owner picked from a file. */
    class OwnPicture(val bytes: ByteArray) : Candidate

    /**
     * A cover the file had earlier, kept with the covers found (rule 13, from release 6 on): the
     * one a write by leaving replaced, as the 1200 px version a write would use.
     */
    class Earlier(val bytes: ByteArray) : Candidate
}

/** Why the archive's candidates are missing (rule 14). */
enum class ArchiveNote {
    UNREACHABLE,
    NOT_RECOGNISED,
}

/** The swipe's candidates in their order, and the line when the archive's are missing. */
class Candidates(val list: List<Candidate>, val note: ArchiveNote?)

/**
 * Loads the swipe's candidates at the first swipe (rule 12): the file's cover, the one before the
 * app when it differs, the archive's fronts (the chosen release group's, the chosen release's,
 * those of the groups the job would take the cover from next, then the other release groups
 * `identify` kept, albums before compilations; the same picture once, at most [MAX_ARCHIVE]).
 * Blocking: called off the main thread.
 */
class CoverCandidates(
    private val archive: CoverArchive,
    private val before: (Uri) -> ByteArray?,
    private val identity: (Uri, FileStamp) -> Recalled,
    private val hash: (ByteArray) -> ULong? = Pictures::hash,
) {
    fun load(uri: Uri, stamp: FileStamp, inFile: ByteArray?): Candidates {
        val list = mutableListOf<Candidate>()
        val seen = mutableListOf<ULong>()
        fun isNew(bytes: ByteArray): Boolean {
            val h = hash(bytes) ?: return true
            if (seen.any { samePicture(it, h) }) return false
            seen += h
            return true
        }
        inFile?.let {
            isNew(it)
            list += Candidate.InFile(it)
        }
        before(uri)?.takeIf { isNew(it) }?.let { list += Candidate.BeforeApp(it) }
        val found = (identity(uri, stamp) as? Recalled.Found)?.identity
        val note =
            if (found == null) ArchiveNote.NOT_RECOGNISED
            else fromArchive(found, list) { isNew(it) }
        return Candidates(list, note)
    }

    /**
     * Adds the archive's fronts to [list]; [UNREACHABLE][ArchiveNote.UNREACHABLE] when it stopped.
     */
    private fun fromArchive(
        identity: Identity,
        list: MutableList<Candidate>,
        isNew: (ByteArray) -> Boolean,
    ): ArchiveNote? {
        val wanted = buildList {
            identity.release?.let { r ->
                val year = r.year?.toInt()
                add(Wanted("release-group/${r.groupId}", r.title, year, false))
                add(Wanted("release/${r.id}", r.title, year, false))
            }
            // Where the job takes the cover from when the release has none (rule 4).
            identity.coverReleases.forEach { r ->
                add(Wanted("$GROUP${r.groupId}", r.title, r.year?.toInt(), r.compilation))
            }
            identity.otherGroups
                .filter { group -> identity.coverReleases.none { it.groupId == group.id } }
                .sortedBy { it.compilation }
                .forEach {
                    add(
                        Wanted(
                            "release-group/${it.id}",
                            it.title,
                            it.year?.toInt(),
                            it.compilation,
                        ),
                    )
                }
        }
        var taken = 0
        for (w in wanted) {
            if (taken == MAX_ARCHIVE) break
            val answer =
                if (w.path.startsWith(GROUP)) archive.groupPreview(w.path.removePrefix(GROUP))
                else archive.releasePreview(w.path.removePrefix(RELEASE))
            when (answer) {
                is FrontResult.Found ->
                    if (isNew(answer.bytes)) {
                        list +=
                            Candidate.FromArchive(
                                answer.bytes,
                                w.path,
                                w.title,
                                w.year,
                                w.compilation,
                            )
                        taken++
                    }
                FrontResult.NoneThere -> Unit
                is FrontResult.TryLater -> return ArchiveNote.UNREACHABLE
            }
        }
        return null
    }

    private class Wanted(
        val path: String,
        val title: String,
        val year: Int?,
        val compilation: Boolean,
    )

    private companion object {
        const val MAX_ARCHIVE = 8
        const val GROUP = "release-group/"
        const val RELEASE = "release/"
    }
}
