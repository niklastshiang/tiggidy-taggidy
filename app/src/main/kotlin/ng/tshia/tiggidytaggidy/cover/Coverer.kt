package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import androidx.core.net.toUri
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.core.AlbumCover
import ng.tshia.tiggidytaggidy.core.Comparison
import ng.tshia.tiggidytaggidy.core.CoverFacts
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.CoverStep
import ng.tshia.tiggidytaggidy.core.Fetched
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.OtherCover
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.ReleaseRef
import ng.tshia.tiggidytaggidy.core.StandIn
import ng.tshia.tiggidytaggidy.core.fetchAgain
import ng.tshia.tiggidytaggidy.core.isGood
import ng.tshia.tiggidytaggidy.core.isTooLarge
import ng.tshia.tiggidytaggidy.core.plan
import ng.tshia.tiggidytaggidy.library.FileStamp

/** Where a cover to write comes from; [source] is what a suggestion kept of it says. */
enum class CoverOrigin(val source: String) {
    /** The Cover Art Archive. */
    ARCHIVE("cover_archive"),

    /** The file itself: its own cover, made smaller. */
    OWN("own_cover"),

    /** Another song of the album. */
    ALBUM("album_cover"),
}

/** What working on a song's cover came to. */
sealed interface CoverResult {
    /**
     * Write [bytes] as the song's cover; [replaced] names the release of a wrong cover, [standIn]
     * the release the picture is from when that is not the song's album, [origin] where the picture
     * was taken from.
     */
    class Write(
        val bytes: ByteArray,
        val replaced: String?,
        val standIn: String? = null,
        val origin: CoverOrigin = CoverOrigin.ARCHIVE,
    ) : CoverResult

    /** Nothing to write, for [reason]. */
    data class Nothing(val reason: String) : CoverResult

    /** No answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : CoverResult
}

/**
 * Finds a song's cover (SPEC-cover rules 3–6, 9, 11): asks the core's `plan` one step at a time and
 * does what it says: compares with the archive's small fronts, fetches, takes the album's agreed
 * cover, shrinks. What it finds is remembered for the file as it is, except a cover to write: the
 * job remembers that once the write is done. Before a cover is changed, the one the song had is
 * kept ([BeforeCovers]). [readCover] reads a song's cover, [minSide] is the owner's step, [maxSide]
 * the owner's limit (null: none), [today] the day.
 */
class Coverer(
    private val archive: CoverArchive,
    private val memory: CoverMemory,
    private val before: BeforeCovers,
    private val readCover: (Uri) -> ByteArray?,
    private val minSide: () -> UInt,
    private val maxSide: () -> UInt?,
    private val today: () -> Long,
) {
    /**
     * Whether the cover of [uri], as the file is ([stamp]), is to be worked on: nothing is
     * remembered for it, or no cover was found and it is time to ask again (rule 11), or [cover],
     * the one the song has, does not suit the owner's sizes of today: it was done for a smaller
     * step and does not reach this one (SPEC-cover-steps 3), or it is over the limit and was not
     * done for it (7).
     */
    fun wantsWork(uri: Uri, stamp: FileStamp, cover: CoverInfo?): Boolean =
        when (val recalled = memory.recall(uri, stamp)) {
            CoverRecalled.New -> true
            is CoverRecalled.NoneFound ->
                fetchAgain(recalled.misses, recalled.lastDay, today()) || isOverLimit(cover)
            is CoverRecalled.Done -> {
                val below = cover != null && !reachesStep(cover)
                val over = isOverLimit(cover)
                (below || over) &&
                    memory.doneFor(uri, stamp).let {
                        (below && it.minSide < minSide()) || (over && !it.isForLimit(maxSide()))
                    }
            }
            is CoverRecalled.StandIn ->
                isOverLimit(cover) && !memory.doneFor(uri, stamp).isForLimit(maxSide())
            is CoverRecalled.FromAnotherRelease,
            CoverRecalled.KeptByOwner -> false
        }

    /** Whether [cover] is good for the owner's step of today (rule 1). */
    fun reachesStep(cover: CoverInfo): Boolean {
        val width = cover.width ?: return false
        val height = cover.height ?: return false
        return isGood(Picture(width, height, 0u), minSide())
    }

    private fun isOverLimit(cover: CoverInfo?): Boolean {
        val width = cover?.width ?: return false
        val height = cover.height ?: return false
        return isTooLarge(Picture(width, height, 0u), maxSide())
    }

    /** Whether the cover was looked at with [limit] or a smaller one. */
    private fun DoneFor.isForLimit(limit: UInt?): Boolean =
        limit == null || (this.maxSide != null && this.maxSide <= limit)

    /** Remembers [recalled] for the file the job wrote a cover into, now [stamp]. */
    fun written(uri: Uri, stamp: FileStamp, recalled: CoverRecalled) =
        memory.remember(uri, stamp, recalled, DoneFor(minSide(), maxSide()))

    /**
     * Works on the cover of [uri], whose file is [stamp] with the cover [current]; [identity] is
     * what `identify` found, [album] the album's other songs.
     */
    fun work(
        uri: Uri,
        stamp: FileStamp,
        current: ByteArray?,
        identity: Identity?,
        album: List<Uri>,
    ): CoverResult {
        // The same sizes for the whole work: the owner may choose others meanwhile.
        val sizes = DoneFor(minSide(), maxSide())
        val picture = current?.let(Pictures::facts)
        val recalled = memory.recall(uri, stamp)
        val misses =
            when (recalled) {
                CoverRecalled.New -> 0u
                is CoverRecalled.Done -> {
                    val good = picture != null && isGood(picture, sizes.minSide)
                    if (good || memory.doneFor(uri, stamp).minSide >= sizes.minSide) {
                        return onlyShrunk(uri, stamp, current, recalled, sizes)
                    }
                    0u
                }
                is CoverRecalled.NoneFound ->
                    if (fetchAgain(recalled.misses, recalled.lastDay, today())) {
                        recalled.misses
                    } else {
                        return onlyShrunk(uri, stamp, current, recalled, sizes)
                    }
                is CoverRecalled.StandIn -> return onlyShrunk(uri, stamp, current, recalled, sizes)
                is CoverRecalled.FromAnotherRelease,
                CoverRecalled.KeptByOwner -> return CoverResult.Nothing("remembered: $recalled")
            }
        val albumCovers = album.mapNotNull { other -> albumCover(other) }
        var facts =
            CoverFacts(
                current = picture,
                currentHash = current?.let(Pictures::hash),
                minSide = sizes.minSide,
                maxSide = sizes.maxSide,
                keptByOwner = false,
                release = identity?.release?.let { ReleaseRef(it.groupId, it.id) },
                standIns =
                    identity?.coverReleases.orEmpty().map {
                        StandIn(ReleaseRef(it.groupId, it.id), it.sameAlbum)
                    },
                album = albumCovers.map { it.first },
                comparison = null,
                fetched = null,
            )
        // Looked at again for a larger step, a cover put in for a wrong one keeps its line.
        val replaced = (recalled as? CoverRecalled.Done)?.replaced
        fun done(reason: String): CoverResult {
            memory.remember(uri, stamp, CoverRecalled.Done(replaced), sizes)
            return CoverResult.Nothing(reason)
        }
        var fetched: ByteArray? = null
        var standIn: String? = null
        repeat(MAX_STEPS) {
            when (val next = plan(facts)) {
                CoverStep.Keep -> return done("the cover is good")
                CoverStep.Shrink -> {
                    val shrunk =
                        madeSmaller(current, sizes.maxSide)
                            ?: return done("too large, and could not be made smaller")
                    return write(uri, current, shrunk, replaced, origin = CoverOrigin.OWN)
                }
                is CoverStep.TakeFromAlbum -> {
                    val bytes =
                        albumCovers.firstOrNull { it.first.song == next.from }?.second
                            ?: return CoverResult.Nothing("the album's cover could not be read")
                    val writable =
                        Pictures.prepared(bytes, sizes.maxSide)
                            ?: bytes.takeIf(Pictures::isWritable)
                            ?: return done("the album's cover cannot be written")
                    val theirs = memory.standIn(next.from.toUri())
                    return write(uri, current, writable, null, theirs, CoverOrigin.ALBUM)
                }
                is CoverStep.Compare -> {
                    val right =
                        when (val small = archive.small(next.groupId)) {
                            is FrontResult.Found -> Pictures.hash(small.bytes)
                            FrontResult.NoneThere -> null
                            is FrontResult.TryLater -> return CoverResult.TryLater(small.reason)
                        }
                    val others =
                        identity?.otherGroups.orEmpty().mapNotNull { group ->
                            when (val small = archive.small(group.id)) {
                                is FrontResult.Found ->
                                    Pictures.hash(small.bytes)?.let {
                                        OtherCover(group.id, group.title, group.year, it)
                                    }
                                FrontResult.NoneThere -> null
                                is FrontResult.TryLater -> return CoverResult.TryLater(small.reason)
                            }
                        }
                    facts = facts.copy(comparison = Comparison(right, others))
                }
                is CoverStep.Fetch -> {
                    fetched =
                        when (val front = archive.front(next.groupId, next.releaseId)) {
                            is FrontResult.Found -> Pictures.prepared(front.bytes, sizes.maxSide)
                            FrontResult.NoneThere -> null
                            is FrontResult.TryLater -> return CoverResult.TryLater(front.reason)
                        }
                    val front = fetched?.let(Pictures::facts)
                    facts =
                        if (front != null) {
                            facts.copy(fetched = Fetched.Picture(front))
                        } else {
                            // The next release the cover may come from is asked.
                            facts.copy(
                                fetched = Fetched.NoneThere,
                                standIns =
                                    facts.standIns.filter { it.release.groupId != next.groupId },
                            )
                        }
                    standIn =
                        identity
                            ?.coverReleases
                            ?.firstOrNull { it.groupId == next.groupId && !it.sameAlbum }
                            ?.let { r -> r.year?.let { "${r.title} ($it)" } ?: r.title }
                }
                CoverStep.UseFetched ->
                    return write(uri, current, checkNotNull(fetched), null, standIn)
                is CoverStep.ReplaceWrong ->
                    when (val front = archive.front(next.groupId, next.releaseId)) {
                        is FrontResult.Found -> {
                            val bytes =
                                Pictures.prepared(front.bytes, sizes.maxSide)
                                    ?: return wrongStays(uri, stamp, next.was)
                            return write(uri, current, bytes, next.was)
                        }
                        FrontResult.NoneThere -> return wrongStays(uri, stamp, next.was)
                        is FrontResult.TryLater -> return CoverResult.TryLater(front.reason)
                    }
                is CoverStep.WrongStays -> return wrongStays(uri, stamp, next.was)
                is CoverStep.NothingToDo -> {
                    if (replaced != null) return done(next.reason)
                    memory.remember(uri, stamp, CoverRecalled.NoneFound(misses + 1u, today()))
                    return CoverResult.Nothing(next.reason)
                }
            }
        }
        return CoverResult.Nothing("no decision after $MAX_STEPS steps")
    }

    /**
     * A cover that is settled ([recalled]) and only made smaller when it is over the owner's limit
     * (SPEC-cover-steps 7): nothing is asked of the archive. What cannot be made smaller is
     * remembered as done for these [sizes].
     */
    private fun onlyShrunk(
        uri: Uri,
        stamp: FileStamp,
        current: ByteArray?,
        recalled: CoverRecalled,
        sizes: DoneFor,
    ): CoverResult {
        val picture = current?.let(Pictures::facts)
        val tooLarge = picture != null && isTooLarge(picture, sizes.maxSide)
        val shrunk = if (tooLarge) madeSmaller(current, sizes.maxSide) else null
        val standIn = (recalled as? CoverRecalled.StandIn)?.release
        if (shrunk != null) {
            val replaced = (recalled as? CoverRecalled.Done)?.replaced
            return write(uri, current, shrunk, replaced, standIn, CoverOrigin.OWN)
        }
        if (recalled !is CoverRecalled.NoneFound) {
            // The larger step it was done for stays: going back to it is no new work.
            val step = maxOf(memory.doneFor(uri, stamp).minSide, sizes.minSide)
            memory.remember(uri, stamp, recalled, DoneFor(step, sizes.maxSide))
        } else if (tooLarge) {
            memory.remember(uri, stamp, CoverRecalled.Done(null), sizes)
        }
        return CoverResult.Nothing("remembered: $recalled")
    }

    private fun madeSmaller(current: ByteArray?, limit: UInt?): ByteArray? =
        if (current == null || limit == null) null else Pictures.shrink(current, limit.toInt())

    /** The cover of another song of the album, with its facts and SHA-256. */
    private fun albumCover(song: Uri): Pair<AlbumCover, ByteArray>? {
        val bytes = readCover(song) ?: return null
        val picture = Pictures.facts(bytes) ?: return null
        val standIn = memory.standIn(song) != null
        return AlbumCover(song.toString(), sha256(bytes), picture, standIn) to bytes
    }

    private fun write(
        uri: Uri,
        current: ByteArray?,
        bytes: ByteArray,
        replaced: String?,
        standIn: String? = null,
        origin: CoverOrigin = CoverOrigin.ARCHIVE,
    ): CoverResult {
        before.keep(uri, current)
        return CoverResult.Write(bytes, replaced, standIn, origin)
    }

    private fun wrongStays(uri: Uri, stamp: FileStamp, was: String): CoverResult {
        memory.remember(uri, stamp, CoverRecalled.FromAnotherRelease(was))
        return CoverResult.Nothing("the cover is $was's; the archive has none for the right one")
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        /** `plan` decides in at most five steps (four releases fetched, then the answer). */
        const val MAX_STEPS = 6
    }
}
