package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.CoverRelease
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.OtherGroup
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The swipe's candidates, in the order of SPEC-cover rule 12, with the lines of rule 14. */
@RunWith(RobolectricTestRunner::class)
class CoverCandidatesTest {
    private val uri = Uri.parse("content://media/external/audio/media/7")
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)

    /**
     * Each picture is one byte; its hash is a random number seeded by it, so only equal bytes
     * match.
     */
    private fun picture(n: Int) = byteArrayOf(n.toByte())

    private val hash = { bytes: ByteArray ->
        java.util.Random(bytes[0].toLong()).nextLong().toULong()
    }

    private val previews = mutableMapOf<String, FrontResult>()
    private val asked = mutableListOf<String>()

    private val archive =
        object : CoverArchive {
            override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

            override fun small(groupId: String) = FrontResult.NoneThere

            override fun groupPreview(groupId: String) = answer("release-group/$groupId")

            override fun releasePreview(releaseId: String) = answer("release/$releaseId")

            private fun answer(path: String): FrontResult {
                asked += path
                return previews[path] ?: FrontResult.NoneThere
            }
        }

    private var before: ByteArray? = null
    private var identity: Recalled = Recalled.New

    private fun load(inFile: ByteArray? = picture(1)) =
        CoverCandidates(archive, { before }, { _, _ -> identity }, hash).load(uri, stamp, inFile)

    private val gravity =
        Identity(
            "rec",
            "Gravity",
            "Josh Woodward",
            Release("rel", "group", "Dirty Wings", 2007u, 4u),
            Via.TEXT,
            listOf(
                OtherGroup("sampler", "Free Music Sampler Vol. 2", 2011u, true),
                OtherGroup("single", "Gravity", 2006u, false),
            ),
        )

    private fun List<Candidate>.kinds() = map {
        when (it) {
            is Candidate.InFile -> "file"
            is Candidate.BeforeApp -> "before"
            is Candidate.FromArchive -> "archive:${it.path}"
            is Candidate.OwnPicture -> "own"
            is Candidate.Earlier -> "earlier"
        }
    }

    @Test
    fun anUnrecognisedSongHasItsOwnCoverOnlyAndSaysWhy() {
        identity = Recalled.NotFound(1u, 20_000)
        val candidates = load()
        assertEquals(listOf("file"), candidates.list.kinds())
        assertEquals(ArchiveNote.NOT_RECOGNISED, candidates.note)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun theCoverBeforeTheAppComesSecondWhenItDiffers() {
        before = picture(2)
        assertEquals(listOf("file", "before"), load().list.kinds())
        before = picture(1)
        assertEquals(listOf("file"), load().list.kinds())
        // A song without a cover now still offers the one it had.
        before = picture(2)
        assertEquals(listOf("before"), load(inFile = null).list.kinds())
    }

    @Test
    fun theArchiveGivesTheGroupTheReleaseThenTheOtherGroupsAlbumsBeforeCompilations() {
        identity = Recalled.Found(gravity)
        previews["release-group/group"] = FrontResult.Found(picture(3))
        previews["release/rel"] = FrontResult.Found(picture(4))
        previews["release-group/single"] = FrontResult.Found(picture(5))
        previews["release-group/sampler"] = FrontResult.Found(picture(6))
        val candidates = load()
        assertEquals(
            listOf(
                "file",
                "archive:release-group/group",
                "archive:release/rel",
                "archive:release-group/single",
                "archive:release-group/sampler",
            ),
            candidates.list.kinds(),
        )
        assertNull(candidates.note)
        val sampler = candidates.list[4] as Candidate.FromArchive
        assertEquals("Free Music Sampler Vol. 2", sampler.title)
        assertEquals(2011, sampler.year)
        assertEquals(true, sampler.compilation)
        val group = candidates.list[1] as Candidate.FromArchive
        assertEquals("Dirty Wings", group.title)
        assertEquals(false, group.compilation)
    }

    @Test
    fun theSamePictureIsOfferedOnce() {
        identity = Recalled.Found(gravity)
        previews["release-group/group"] = FrontResult.Found(picture(1))
        previews["release/rel"] = FrontResult.Found(picture(3))
        previews["release-group/single"] = FrontResult.Found(picture(3))
        assertEquals(
            listOf("file", "archive:release/rel"),
            load().list.kinds(),
        )
    }

    @Test
    fun withoutANetworkTheArchiveStopsAndALineSaysSo() {
        identity = Recalled.Found(gravity)
        previews["release-group/group"] = FrontResult.Found(picture(3))
        previews["release/rel"] = FrontResult.TryLater("network: down")
        val candidates = load()
        assertEquals(
            listOf("file", "archive:release-group/group"),
            candidates.list.kinds(),
        )
        assertEquals(ArchiveNote.UNREACHABLE, candidates.note)
        assertEquals(listOf("release-group/group", "release/rel"), asked)
    }

    @Test
    fun aSongFoundOnlyOnSamplersOffersTheSamplersCovers() {
        identity = Recalled.Found(gravity.copy(release = null))
        previews["release-group/sampler"] = FrontResult.Found(picture(6))
        assertEquals(
            listOf("file", "archive:release-group/sampler"),
            load().list.kinds(),
        )
    }

    @Test
    fun withoutAReleaseTheGroupsTheJobTakesACoverFromComeFirstAndOnce() {
        val releases =
            listOf(
                CoverRelease("a", "album", "Dirty Wings", 2007u, true, false),
                CoverRelease("b", "sampler", "Free Music Sampler Vol. 2", 2011u, false, true),
            )
        identity = Recalled.Found(gravity.copy(release = null, coverReleases = releases))
        listOf("album", "sampler", "single").forEachIndexed { i, group ->
            previews["release-group/$group"] = FrontResult.Found(picture(3 + i))
        }
        val archived = load().list.filterIsInstance<Candidate.FromArchive>()
        assertEquals(
            listOf("release-group/album", "release-group/sampler", "release-group/single"),
            archived.map { it.path },
        )
        assertEquals(listOf(false, true, false), archived.map { it.compilation })
        assertEquals(archived.map { it.path }, asked)
    }

    @Test
    fun atMostEightComeFromTheArchive() {
        val many = (1..20).map { OtherGroup("g$it", "Album $it", null, false) }
        identity = Recalled.Found(gravity.copy(otherGroups = many))
        previews["release-group/group"] = FrontResult.Found(picture(30))
        previews["release/rel"] = FrontResult.Found(picture(31))
        many.forEachIndexed { i, g ->
            previews["release-group/${g.id}"] = FrontResult.Found(picture(40 + i))
        }
        val archived = load().list.filterIsInstance<Candidate.FromArchive>()
        assertEquals(8, archived.size)
        assertEquals(8, asked.size)
    }
}
