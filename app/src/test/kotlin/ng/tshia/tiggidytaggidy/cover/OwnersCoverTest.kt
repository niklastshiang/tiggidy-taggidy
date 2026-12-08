package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Writing the cover the owner left the song view with (SPEC-cover rule 13). */
@RunWith(RobolectricTestRunner::class)
class OwnersCoverTest {
    private val uri = Uri.parse("content://media/external/audio/media/7")
    private val song = Song(uri, "Music/", "07 Gravity.mp3", "audio/mpeg", 1L, 1L)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val after = FileStamp(1_100, 1_700_000_100, 43)
    private val current = byteArrayOf(1)

    private val full = mutableMapOf<String, FrontResult>()
    private val fetched = mutableListOf<String>()
    private val archive =
        object : CoverArchive {
            override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

            override fun small(groupId: String) = FrontResult.NoneThere

            override fun full(path: String): FrontResult {
                fetched += path
                return full[path] ?: FrontResult.NoneThere
            }
        }
    private val kept = mutableListOf<Pair<Uri, ByteArray?>>()
    private val remembered = mutableListOf<Triple<Uri, FileStamp, CoverRecalled>>()
    private val written = mutableListOf<SongResult>()
    private var answer: WriteResult = WriteResult.WRITTEN
    private val followed = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()

    private val owners =
        OwnersCover(
            archive,
            keepBefore = { u, b -> kept += u to b },
            remember = { u, s, r -> remembered += Triple(u, s, r) },
            write = {
                written += it
                answer to (if (answer == WriteResult.WRITTEN) after else null)
            },
            // A picture of 9 is too large: it is made the picture 4.
            prepare = { if (it[0] == 9.toByte()) byteArrayOf(4) else it },
            follow = { u, b, a -> followed += Triple(u, b, a) },
        )

    private fun keep(candidate: Candidate) = runBlocking {
        owners.keep(song, stamp, current, candidate)
    }

    @Test
    fun aPictureFromTheSwipeIsWrittenAndTheSongIsTheOwnersFromThen() {
        assertEquals(CoverChange.Changed, keep(Candidate.BeforeApp(byteArrayOf(2))))
        assertArrayEquals(byteArrayOf(2), written.single().cover)
        assertEquals(stamp, written.single().stamp)
        // The cover the song had is kept as the one before the app (rule 9).
        assertEquals(uri, kept.single().first)
        assertArrayEquals(current, kept.single().second)
        assertEquals(Triple(uri, after, CoverRecalled.KeptByOwner), remembered.single())
    }

    @Test
    fun theOtherMemoriesFollowTheOwnersWriteSoTheJobDoesNotStartOver() {
        // Lesson of 2026-12-03: the app's own write must not read as a change from outside.
        keep(Candidate.BeforeApp(byteArrayOf(2)))
        assertEquals(listOf(Triple(uri, stamp, after)), followed)
        answer = WriteResult.FAILED
        keep(Candidate.BeforeApp(byteArrayOf(2)))
        assertEquals(1, followed.size)
    }

    @Test
    fun anArchivesCoverIsFetchedLargeForTheWrite() {
        full["release/r"] = FrontResult.Found(byteArrayOf(3))
        val change =
            keep(Candidate.FromArchive(byteArrayOf(30), "release/r", "Dirty Wings", 2007, false))
        assertEquals(CoverChange.Changed, change)
        assertEquals(listOf("release/r"), fetched)
        assertArrayEquals(byteArrayOf(3), written.single().cover)
    }

    @Test
    fun aLargePictureIsMadeSmallerFirst() {
        keep(Candidate.OwnPicture(byteArrayOf(9)))
        assertArrayEquals(byteArrayOf(4), written.single().cover)
    }

    @Test
    fun withoutTheArchivesPictureNothingIsWritten() {
        full["release/r"] = FrontResult.TryLater("network: down")
        val change =
            keep(Candidate.FromArchive(byteArrayOf(30), "release/r", "Dirty Wings", 2007, false))
        assertEquals(CoverChange.NotWritten(NotWrittenWhy.NO_PICTURE), change)
        assertEquals(emptyList<SongResult>(), written)
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun aWriteThatDidNotHappenSaysWhyAndRemembersNothing() {
        answer = WriteResult.CHANGED
        assertEquals(
            CoverChange.NotWritten(NotWrittenWhy.CHANGED),
            keep(Candidate.BeforeApp(byteArrayOf(2))),
        )
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun theFilesOwnCoverIsNotWrittenAgain() {
        assertNull(keep(Candidate.InFile(current)))
        assertEquals(emptyList<SongResult>(), written)
    }

    @Test
    fun withoutRoomForTheCoverBeforeNothingIsWrittenAndTheOwnerIsTold() {
        // Review of release 3, finding 10: the exception ended the app.
        val full =
            OwnersCover(
                archive,
                keepBefore = { _, _ -> throw IOException("no space left") },
                remember = { u, s, r -> remembered += Triple(u, s, r) },
                write = {
                    written += it
                    WriteResult.WRITTEN to after
                },
                prepare = { it },
            )
        val change = runBlocking {
            full.keep(song, stamp, current, Candidate.OwnPicture(byteArrayOf(2)))
        }
        assertEquals(CoverChange.NotWritten(NotWrittenWhy.NO_ROOM), change)
        assertEquals(emptyList<SongResult>(), written)
    }

    @Test
    fun aWriteThatThrowsIsToldAsNotWritten() {
        val failing =
            OwnersCover(
                archive,
                keepBefore = { _, _ -> },
                remember = { u, s, r -> remembered += Triple(u, s, r) },
                write = { throw IOException("cannot be opened") },
                prepare = { it },
            )
        val change = runBlocking {
            failing.keep(song, stamp, current, Candidate.OwnPicture(byteArrayOf(2)))
        }
        assertEquals(CoverChange.NotWritten(NotWrittenWhy.FAILED), change)
        assertEquals(emptyList<Any>(), remembered)
    }
}
