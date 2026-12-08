package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import androidx.core.net.toUri
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.core.AlbumCover
import ng.tshia.tiggidytaggidy.core.Comparison
import ng.tshia.tiggidytaggidy.core.CoverFacts
import ng.tshia.tiggidytaggidy.core.CoverStep
import ng.tshia.tiggidytaggidy.core.Fetched
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.OtherCover
import ng.tshia.tiggidytaggidy.core.ReleaseRef
import ng.tshia.tiggidytaggidy.core.StandIn
import ng.tshia.tiggidytaggidy.core.fetchAgain
import ng.tshia.tiggidytaggidy.core.plan
import ng.tshia.tiggidytaggidy.library.FileStamp

/** What working on a song's cover came to. */
sealed interface CoverResult {
    /**
     * Write [bytes] as the song's cover; [replaced] names the release of a wrong cover, [standIn]
     * the release the picture is from when that is not the song's album.
     */
    class Write(val bytes: ByteArray, val replaced: String?, val standIn: String? = null) :
        CoverResult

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
 * kept ([BeforeCovers]). [readCover] reads a song's cover, [minSide] is the owner's step, [today]
 * the day.
 */
class Coverer(
    private val archive: CoverArchive,
    private val memory: CoverMemory,
    private val before: BeforeCovers,
    private val readCover: (Uri) -> ByteArray?,
    private val minSide: () -> UInt,
    private val today: () -> Long,
) {
    /**
     * Whether the cover of [uri], as the file is ([stamp]), is to be worked on: nothing is
     * remembered for it, or no cover was found and it is time to ask again (rule 11).
     */
    fun wantsWork(uri: Uri, stamp: FileStamp): Boolean =
        when (val recalled = memory.recall(uri, stamp)) {
            CoverRecalled.New -> true
            is CoverRecalled.NoneFound -> fetchAgain(recalled.misses, recalled.lastDay, today())
            else -> false
        }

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
        val misses =
            when (val recalled = memory.recall(uri, stamp)) {
                CoverRecalled.New -> 0u
                is CoverRecalled.NoneFound ->
                    if (fetchAgain(recalled.misses, recalled.lastDay, today())) {
                        recalled.misses
                    } else {
                        return CoverResult.Nothing("no cover found; not asked again yet")
                    }
                else -> return CoverResult.Nothing("remembered: $recalled")
            }
        val albumCovers = album.mapNotNull { other -> albumCover(other) }
        var facts =
            CoverFacts(
                current = current?.let(Pictures::facts),
                currentHash = current?.let(Pictures::hash),
                minSide = minSide(),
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
        var fetched: ByteArray? = null
        var standIn: String? = null
        repeat(MAX_STEPS) {
            when (val step = plan(facts)) {
                CoverStep.Keep -> return done(uri, stamp, "the cover is good")
                CoverStep.Shrink -> {
                    val shrunk =
                        current?.let(Pictures::shrink)
                            ?: return done(uri, stamp, "too large, and could not be made smaller")
                    return write(uri, current, shrunk, null)
                }
                is CoverStep.TakeFromAlbum -> {
                    val bytes =
                        albumCovers.firstOrNull { it.first.song == step.from }?.second
                            ?: return CoverResult.Nothing("the album's cover could not be read")
                    val writable =
                        Pictures.prepared(bytes)
                            ?: bytes.takeIf(Pictures::isWritable)
                            ?: return done(uri, stamp, "the album's cover cannot be written")
                    return write(uri, current, writable, null, memory.standIn(step.from.toUri()))
                }
                is CoverStep.Compare -> {
                    val right =
                        when (val small = archive.small(step.groupId)) {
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
                        when (val front = archive.front(step.groupId, step.releaseId)) {
                            is FrontResult.Found -> Pictures.prepared(front.bytes)
                            FrontResult.NoneThere -> null
                            is FrontResult.TryLater -> return CoverResult.TryLater(front.reason)
                        }
                    val picture = fetched?.let(Pictures::facts)
                    facts =
                        when {
                            picture != null -> facts.copy(fetched = Fetched.Picture(picture))
                            facts.release != null -> facts.copy(fetched = Fetched.NoneThere)
                            // The next release the cover may come from is asked.
                            else ->
                                facts.copy(
                                    standIns =
                                        facts.standIns.filter {
                                            it.release.groupId != step.groupId
                                        },
                                )
                        }
                    standIn =
                        identity
                            ?.coverReleases
                            ?.firstOrNull { it.groupId == step.groupId && !it.sameAlbum }
                            ?.let { r -> r.year?.let { "${r.title} ($it)" } ?: r.title }
                }
                CoverStep.UseFetched ->
                    return write(uri, current, checkNotNull(fetched), null, standIn)
                is CoverStep.ReplaceWrong ->
                    when (val front = archive.front(step.groupId, step.releaseId)) {
                        is FrontResult.Found -> {
                            val bytes =
                                Pictures.prepared(front.bytes)
                                    ?: return wrongStays(uri, stamp, step.was)
                            return write(uri, current, bytes, step.was)
                        }
                        FrontResult.NoneThere -> return wrongStays(uri, stamp, step.was)
                        is FrontResult.TryLater -> return CoverResult.TryLater(front.reason)
                    }
                is CoverStep.WrongStays -> return wrongStays(uri, stamp, step.was)
                is CoverStep.NothingToDo -> {
                    memory.remember(uri, stamp, CoverRecalled.NoneFound(misses + 1u, today()))
                    return CoverResult.Nothing(step.reason)
                }
            }
        }
        return CoverResult.Nothing("no decision after $MAX_STEPS steps")
    }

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
    ): CoverResult {
        before.keep(uri, current)
        return CoverResult.Write(bytes, replaced, standIn)
    }

    private fun done(uri: Uri, stamp: FileStamp, reason: String): CoverResult {
        memory.remember(uri, stamp, CoverRecalled.Done(null))
        return CoverResult.Nothing(reason)
    }

    private fun wrongStays(uri: Uri, stamp: FileStamp, was: String): CoverResult {
        memory.remember(uri, stamp, CoverRecalled.FromAnotherRelease(was))
        return CoverResult.Nothing("the cover is $was's; the archive has none for the right one")
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        /** `plan` decides in at most four steps (three releases fetched, then the answer). */
        const val MAX_STEPS = 6
    }
}
